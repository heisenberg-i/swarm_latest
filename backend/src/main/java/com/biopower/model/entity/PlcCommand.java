// PURPOSE: Audit row for a PLC write attempt; reported state is not taken from the click alone.
package com.biopower.model.entity;

import com.biopower.model.enums.PlcCommandState;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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

    @Column(name = "operation_id", length = 64)
    private String operationId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private JsonNode parameters;

    @Enumerated(EnumType.STRING)
    @Column(name = "command_state", nullable = false, length = 32)
    private PlcCommandState commandState;

    @Column(name = "message_id", nullable = false, length = 128)
    private String messageId;

    @Column(name = "in_reply_to", length = 128)
    private String inReplyTo;

    @Column(name = "write_topic", length = 255)
    private String writeTopic;

    @Column(name = "payload_excerpt", length = 1024)
    private String payloadExcerpt;

    @Column(name = "publish_error", length = 512)
    private String publishError;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result_payload", columnDefinition = "jsonb")
    private JsonNode resultPayload;

    @Column(name = "error_code", length = 64)
    private String errorCode;

    @Column(name = "error_message", length = 512)
    private String errorMessage;

    @Column(name = "requested_by")
    private Long requestedBy;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @Column(name = "accepted_at")
    private LocalDateTime acceptedAt;

    @Column(name = "executed_at")
    private LocalDateTime executedAt;

    @Column(name = "acknowledged_at")
    private LocalDateTime acknowledgedAt;

    @Column(name = "timed_out_at")
    private LocalDateTime timedOutAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
