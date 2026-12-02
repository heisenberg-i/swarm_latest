// PURPOSE: Audit row for a PLC write attempt; reported ON/OFF is not taken from this row.
package com.biopower.model.entity;

import com.biopower.model.enums.PlcCommandState;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "plc_commands")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PlcCommand {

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

    @Column(name = "requested_status", nullable = false, length = 32)
    private String requestedStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "command_state", nullable = false, length = 32)
    private PlcCommandState commandState;

    @Column(name = "message_id", nullable = false, length = 128)
    private String messageId;

    @Column(name = "write_topic", length = 255)
    private String writeTopic;

    @Column(name = "payload_excerpt", length = 1024)
    private String payloadExcerpt;

    @Column(name = "publish_error", length = 512)
    private String publishError;

    @Column(name = "requested_by")
    private Long requestedBy;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @Column(name = "acknowledged_at")
    private LocalDateTime acknowledgedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
