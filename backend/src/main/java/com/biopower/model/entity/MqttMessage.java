// PURPOSE: Raw MQTT ingest/command log for diagnostics (JSONB payload, no secrets).
package com.biopower.model.entity;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "mqtt_messages")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MqttMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "plant_id")
    private Long plantId;

    @Column(name = "device_id")
    private Long deviceId;

    @Column(name = "device_uid", length = 128)
    private String deviceUid;

    @Column(nullable = false, length = 16)
    private String direction;

    @Column(length = 255)
    private String topic;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private JsonNode payload;

    @Builder.Default
    @Column(nullable = false)
    private boolean valid = true;

    @Column(name = "error_detail", length = 1024)
    private String errorDetail;

    @Column(name = "config_version")
    private Integer configVersion;

    @CreationTimestamp
    @Column(name = "received_at", updatable = false)
    private LocalDateTime receivedAt;
}
