// PURPOSE: Latest reported PLC equipment status associated with a registered ESP32 device.
package com.biopower.model.entity;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "plc_equipment", uniqueConstraints = @UniqueConstraint(columnNames = {"device_id", "equipment"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PlcEquipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "plant_id", nullable = false)
    private Long plantId;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(nullable = false, length = 64)
    private String equipment;

    @Column(name = "reported_status", length = 32)
    private String reportedStatus;

    @Column(name = "reported_at")
    private LocalDateTime reportedAt;

    @Column(name = "pending_status", length = 32)
    private String pendingStatus;

    @Column(name = "pending_command_id")
    private Long pendingCommandId;

    @Column(name = "pending_since")
    private LocalDateTime pendingSince;

    @Column(name = "last_command_error", length = 512)
    private String lastCommandError;

    @Column(name = "last_topic", length = 255)
    private String lastTopic;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private JsonNode parameters;

    @Column(name = "config_version")
    private Integer configVersion;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
