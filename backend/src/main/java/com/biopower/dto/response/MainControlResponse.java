// PURPOSE: Super Admin Main Control snapshot: existing IoT MQTT status plus PLC enablement.
package com.biopower.dto.response;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class MainControlResponse {
    private IotSnapshot iot;
    private MqttPlaceholders mqttPlaceholders;
    private List<PlantToggle> plants;

    @Data
    @Builder
    public static class IotSnapshot {
        /** Existing MQTT_ENABLED flag. There is no separate plant-level IoT kill switch. */
        private boolean mqttEnabled;
        private boolean mqttConfigured;
        private boolean mqttConnected;
        private String brokerUrl;
        private String swarmTopicPattern;
        private String legacyTopicPattern;
        private String lastError;
        private long messagesReceived;
    }

    @Data
    @Builder
    public static class MqttPlaceholders {
        private boolean placeholder;
        private String plcReadTopic;
        private String plcWriteTopicTemplate;
        private String note;
    }

    @Data
    @Builder
    public static class PlantToggle {
        private Long plantId;
        private String plantName;
        private boolean plcEnabled;
        private boolean hmiEnabled;
        private int plcEquipmentCount;
    }
}
