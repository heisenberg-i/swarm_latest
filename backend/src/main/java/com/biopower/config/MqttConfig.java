// PURPOSE: Spring Boot MQTT configuration for SWARM.
// Supports legacy and device-centric MQTT subscriptions.

package com.biopower.config;

import com.biopower.mqtt.HardwareMqttTelemetryHandler;
import com.biopower.mqtt.MqttConnectionHealth;
import com.biopower.mqtt.MqttIngestRetry;
import com.biopower.mqtt.MqttTelemetryHandler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.eclipse.paho.client.mqttv3.MqttConnectOptions;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

import org.springframework.integration.annotation.ServiceActivator;
import org.springframework.integration.channel.DirectChannel;
import org.springframework.integration.core.MessageProducer;

import org.springframework.integration.mqtt.core.DefaultMqttPahoClientFactory;
import org.springframework.integration.mqtt.core.MqttPahoClientFactory;

import org.springframework.integration.mqtt.event.MqttConnectionFailedEvent;
import org.springframework.integration.mqtt.event.MqttSubscribedEvent;

import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter;

import org.springframework.integration.mqtt.support.DefaultPahoMessageConverter;
import org.springframework.integration.mqtt.support.MqttHeaders;

import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;

@Configuration
@ConditionalOnProperty(
        name = "mqtt.enabled",
        havingValue = "true",
        matchIfMissing = false
)
@RequiredArgsConstructor
@Slf4j
public class MqttConfig {

    @Value("${mqtt.broker-url}")
    private String brokerUrl;

    @Value("${mqtt.client-id}")
    private String clientId;

    @Value("${mqtt.topic}")
    private String legacyTopic;

    @Value("${mqtt.swarm-topic:swarm/v1/+/+/+/telemetry}")
    private String swarmTopic;

    @Value("${mqtt.plc-read-topic:swarm/v1/+/+/+/plc}")
    private String plcReadTopic;

    @Value("${mqtt.username:}")
    private String username;

    @Value("${mqtt.password:}")
    private String password;

    // Device-centric MQTT subscriptions.

    private static final String HARDWARE_TELEMETRY_TOPIC =
            "swarm/v1/devices/+/telemetry";

    private static final String HARDWARE_STATUS_TOPIC =
            "swarm/v1/devices/+/status";

    private static final String HARDWARE_PLC_TOPIC =
            "swarm/v1/devices/+/plc";

    // MQTT handler dependencies.

    private final MqttTelemetryHandler mqttTelemetryHandler;

    private final HardwareMqttTelemetryHandler
            hardwareMqttTelemetryHandler;

    private final MqttConnectionHealth mqttConnectionHealth;

    private final MqttIngestRetry mqttIngestRetry;

    // ---------------------------------------------------------
    // MQTT connection configuration
    // ---------------------------------------------------------

    @Bean
    public MqttPahoClientFactory mqttClientFactory() {

        DefaultMqttPahoClientFactory factory =
                new DefaultMqttPahoClientFactory();

        MqttConnectOptions options =
                new MqttConnectOptions();

        options.setServerURIs(
                new String[]{brokerUrl}
        );

        options.setAutomaticReconnect(true);

        options.setConnectionTimeout(10);

        options.setKeepAliveInterval(30);

        options.setMaxReconnectDelay(60_000);

        if (!username.isBlank()) {

            options.setUserName(username);

            options.setPassword(
                    password.toCharArray()
            );
        }

        factory.setConnectionOptions(options);

        return factory;
    }

    // ---------------------------------------------------------
    // MQTT input channel
    // ---------------------------------------------------------

    @Bean
    public MessageChannel mqttInputChannel() {

        return new DirectChannel();
    }

    // ---------------------------------------------------------
    // MQTT subscriptions
    // ---------------------------------------------------------

    @Bean
    public MessageProducer inbound() {

        String[] topics = distinctTopics(

                // Existing subscriptions.

                swarmTopic,

                legacyTopic,

                plcReadTopic,

                // New device-centric subscriptions.

                HARDWARE_TELEMETRY_TOPIC,

                HARDWARE_STATUS_TOPIC,

                HARDWARE_PLC_TOPIC
        );

        MqttPahoMessageDrivenChannelAdapter adapter =

                new MqttPahoMessageDrivenChannelAdapter(

                        clientId + "-inbound",

                        mqttClientFactory(),

                        topics
                );

        adapter.setCompletionTimeout(5000);

        adapter.setConverter(
                new DefaultPahoMessageConverter()
        );

        adapter.setQos(1);

        adapter.setOutputChannel(
                mqttInputChannel()
        );

        mqttConnectionHealth.markConfigured(
                brokerUrl,
                topics
        );

        return adapter;
    }

    // ---------------------------------------------------------
    // MQTT message routing
    // ---------------------------------------------------------

    @Bean
    @ServiceActivator(inputChannel = "mqttInputChannel")
    public MessageHandler handler() {

        return message -> {

            Object topicHeader =
                    message.getHeaders()
                            .get(MqttHeaders.RECEIVED_TOPIC);

            String topic = topicHeader != null

                    ? topicHeader.toString()

                    : "unknown";

            try {

                mqttConnectionHealth.markMessageReceived();

                String payload = message.getPayload() == null

                        ? ""

                        : message.getPayload().toString();

                if (HardwareMqttTelemetryHandler
                        .isHardwareTopic(topic)) {

                    // Ignore retained messages replayed
                    // when subscribing.

                    if (Boolean.TRUE.equals(

                            message.getHeaders()

                                    .get(
                                            MqttHeaders.RECEIVED_RETAINED
                                    )
                    )) {

                        return;
                    }

                    // Route device-centric telemetry
                    // through hardware inventory resolution.

                    mqttIngestRetry.run(

                            () -> hardwareMqttTelemetryHandler.handle(

                                    topic,

                                    payload
                            )
                    );

                } else {

                    // Preserve existing legacy telemetry routing.

                    mqttIngestRetry.run(

                            () -> mqttTelemetryHandler.handle(

                                    topic,

                                    payload,

                                    null,

                                    null
                            )
                    );
                }

            } catch (Exception ex) {

                mqttConnectionHealth.markFailure(
                        ex.getMessage()
                );

                log.warn(

                        "MQTT ingest failed topic={}: {}",

                        topic,

                        ex.getMessage()
                );
            }
        };
    }

    // ---------------------------------------------------------
    // MQTT connection health events
    // ---------------------------------------------------------

    @EventListener
    public void onMqttSubscribed(
            MqttSubscribedEvent event
    ) {

        mqttConnectionHealth.markConnected();

        log.info(

                "MQTT subscribed to {}",

                String.join(

                        ", ",

                        mqttConnectionHealth.getTopics()
                )
        );
    }

    @EventListener
    public void onMqttConnectionFailed(
            MqttConnectionFailedEvent event
    ) {

        Throwable cause = event.getCause();

        String detail =

                cause != null && cause.getMessage() != null

                        ? cause.getMessage()

                        : "MQTT connection failed";

        mqttConnectionHealth.markDisconnected(detail);

        log.warn(
                "MQTT connection failed: {}",
                detail
        );
    }

    // ---------------------------------------------------------
    // Remove blank and duplicate subscriptions
    // ---------------------------------------------------------

    private static String[] distinctTopics(
            String... topics
    ) {

        return java.util.Arrays.stream(topics)

                .filter(
                        topic -> topic != null
                                && !topic.isBlank()
                )

                .distinct()

                .toArray(String[]::new);
    }
}
