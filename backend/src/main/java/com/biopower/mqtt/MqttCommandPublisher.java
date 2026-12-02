// PURPOSE: Publishes SWARM command JSON on the existing MQTT client factory (no second broker).
package com.biopower.mqtt;

import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.integration.mqtt.core.MqttPahoClientFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Component
@Slf4j
public class MqttCommandPublisher {

    private final MqttBrokerProperties properties;
    private final ObjectProvider<MqttPahoClientFactory> clientFactory;

    public MqttCommandPublisher(MqttBrokerProperties properties,
                                ObjectProvider<MqttPahoClientFactory> clientFactory) {
        this.properties = properties;
        this.clientFactory = clientFactory;
    }

    public Result publish(String topic, String payload) {
        if (topic == null || topic.isBlank()) {
            return Result.failed("MQTT write topic is not configured");
        }
        if (!properties.isEnabled()) {
            return Result.failed("MQTT is disabled (MQTT_ENABLED=false). Command was not published.");
        }
        MqttPahoClientFactory factory = clientFactory.getIfAvailable();
        if (factory == null) {
            return Result.failed("MQTT client is not available");
        }
        String clientId = properties.getClientId() + "-plc-" + UUID.randomUUID().toString().substring(0, 8);
        IMqttClient client = null;
        try {
            client = factory.getClientInstance(properties.getBrokerUrl(), clientId);
            if (!client.isConnected()) {
                client.connect(factory.getConnectionOptions());
            }
            MqttMessage message = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
            message.setQos(1);
            message.setRetained(false);
            client.publish(topic, message);
            return Result.ok();
        } catch (MqttException ex) {
            String detail = ex.getMessage() == null ? "MQTT publish failed" : ex.getMessage();
            log.warn("MQTT PLC publish failed topic={}: {}", topic, detail);
            return Result.failed(detail);
        } catch (Exception ex) {
            String detail = ex.getMessage() == null ? "MQTT publish failed" : ex.getMessage();
            log.warn("MQTT PLC publish failed topic={}: {}", topic, detail);
            return Result.failed(detail);
        } finally {
            if (client != null) {
                try {
                    client.disconnect();
                } catch (MqttException ignored) {
                    // best-effort close
                }
                try {
                    client.close();
                } catch (MqttException ignored) {
                    // best-effort close
                }
            }
        }
    }

    public record Result(boolean published, String error) {
        static Result ok() {
            return new Result(true, null);
        }

        static Result failed(String error) {
            return new Result(false, error);
        }
    }
}
