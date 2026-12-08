package com.biopower.model.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;

import com.biopower.model.enums.DeviceCapability;
import com.biopower.model.enums.HardwareStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "hardware_inventory")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HardwareInventory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_uid", nullable = false,
            unique = true, length = 64)
    private String deviceUid;

    @Column(name = "chip_id", unique = true, length = 64)
    private String chipId;

    @Column(name = "hardware_model", length = 100)
    private String hardwareModel;
    @JsonIgnore
    @Column(name = "secret_hash", nullable = false, length = 128)
    private String secretHash;
    @Enumerated(EnumType.STRING)
    @Column(name = "device_type", nullable = false, length = 16)
    private DeviceCapability deviceType;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private HardwareStatus status = HardwareStatus.AVAILABLE;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_pk", unique = true)
    private Device device;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "assigned_at")
    private Instant assignedAt;

    @Column(name = "last_seen_at")
    private Instant lastSeenAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;

        if (status == null) {
            status = HardwareStatus.AVAILABLE;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
