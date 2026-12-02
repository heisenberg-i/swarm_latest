// PURPOSE: Always-available MQTT settings so PLC can read placeholders when the client is disabled.
package com.biopower.mqtt;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Getter
@Component
public class MqttBrokerProperties {

    @Value("${mqtt.enabled:false}")
    private boolean enabled;

    @Value("${mqtt.broker-url:tcp://localhost:1883}")
    private String brokerUrl;

    @Value("${mqtt.client-id:swarm-backend}")
    private String clientId;

    @Value("${mqtt.topic:biopower/sensors/#}")
    private String legacyTopic;

    @Value("${mqtt.swarm-topic:swarm/v1/+/+/+/telemetry}")
    private String swarmTopic;

    /** PLACEHOLDER — not a live PLC broker address; subscribe pattern for PLC reports. */
    @Value("${mqtt.plc-read-topic:swarm/v1/+/+/+/plc}")
    private String plcReadTopic;

    /** PLACEHOLDER write template. Tokens: {tenantId} {plantId} {deviceUid}. */
    @Value("${mqtt.plc-write-topic-template:swarm/v1/{tenantId}/{plantId}/{deviceUid}/plc/command}")
    private String plcWriteTopicTemplate;
}
