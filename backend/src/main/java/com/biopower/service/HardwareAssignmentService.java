package com.biopower.service;

import com.biopower.dto.request.HardwareAssignmentRequest;
import com.biopower.dto.response.HardwareInventoryResponse;

import com.biopower.exception.BadRequestException;
import com.biopower.exception.ResourceNotFoundException;

import com.biopower.model.entity.Company;
import com.biopower.model.entity.Device;
import com.biopower.model.entity.DeviceAuditEvent;
import com.biopower.model.entity.HardwareInventory;
import com.biopower.model.entity.Plant;
import com.biopower.model.entity.User;

import com.biopower.model.enums.DeviceCapability;
import com.biopower.model.enums.DeviceLifecycle;
import com.biopower.model.enums.HardwareStatus;
import com.biopower.model.enums.UserRole;
import com.biopower.model.enums.UserStatus;

import com.biopower.repository.DeviceRepository;
import com.biopower.repository.DeviceAuditEventRepository;
import com.biopower.repository.HardwareInventoryRepository;
import com.biopower.repository.PlantRepository;
import com.biopower.repository.UserRepository;

import com.biopower.security.UserPrincipal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class HardwareAssignmentService {

    private final HardwareInventoryRepository hardwareRepository;

    private final DeviceRepository deviceRepository;

    private final PlantRepository plantRepository;

    private final UserRepository userRepository;

    private final DeviceAuditEventRepository auditRepository;

    // ---------------------------------------------------------
    // List authorized commissioning plants
    // ---------------------------------------------------------

    @Transactional(readOnly = true)
    public List<CommissioningPlant> listAuthorizedPlants(
            UserPrincipal principal
    ) {

        User user = requireAuthorizedUser(principal);

        UUID companyId = user.getCompany().getId();

        return user.getAssignedPlants()

                .stream()

                .filter(plant -> plant.getCompany() != null)

                .filter(plant ->
                        companyId.equals(
                                plant.getCompany().getId()
                        )
                )

                .map(plant ->
                        new CommissioningPlant(
                                plant.getCompany().getId(),
                                plant.getCompany().getName(),
                                plant.getPlantId(),
                                plant.getPlantName()
                        )
                )

                .sorted(
                        Comparator.comparing(
                                CommissioningPlant::plantName
                        )
                )

                .toList();
    }

    // ---------------------------------------------------------
    // Scan QR code or enter hardware UID manually
    // ---------------------------------------------------------

    @Transactional(readOnly = true)
    public HardwareInventoryResponse lookupHardware(
            String deviceUid,
            UserPrincipal principal
    ) {

        requireAuthorizedUser(principal);

        String uid = normalizeUid(deviceUid);

        HardwareInventory hardware =
                hardwareRepository.findByDeviceUid(uid)

                        .orElseThrow(
                                () -> new ResourceNotFoundException(
                                        "Hardware not found"
                                )
                        );

        validateAvailableHardware(hardware);

        return HardwareInventoryResponse.from(hardware);
    }

    // ---------------------------------------------------------
    // Assign physical hardware to tenant and plant
    // ---------------------------------------------------------

    @Transactional
    public HardwareInventoryResponse assignHardware(
            HardwareAssignmentRequest request,
            UserPrincipal principal
    ) {

        User user = requireAuthorizedUser(principal);

        String uid = normalizeUid(
                request.getDeviceUid()
        );

        if (request.getTenantId() == null
                || request.getPlantId() == null) {

            throw new BadRequestException(
                    "Tenant and plant are required"
            );
        }

        Plant plant = requireAuthorizedPlant(
                user,
                request.getTenantId(),
                request.getPlantId()
        );

        Company tenant = plant.getCompany();

        // Lock the hardware row to prevent simultaneous assignment.

        HardwareInventory hardware =
                hardwareRepository
                        .findByDeviceUidForUpdate(uid)

                        .orElseThrow(
                                () -> new ResourceNotFoundException(
                                        "Hardware not found"
                                )
                        );

        validateAvailableHardware(hardware);

        if (deviceRepository.existsByDeviceUid(uid)) {

            throw new BadRequestException(
                    "Device UID already exists in device registry"
            );
        }

        String chipId = hardware.getChipId();

        if (chipId != null
                && !deviceRepository.findByChipId(chipId).isEmpty()) {

            throw new BadRequestException(
                    "Hardware chip ID is already registered"
            );
        }

        String deviceName = resolveDeviceName(
                request.getDeviceName(),
                hardware.getDeviceUid()
        );

        // Create the application device registry entry.
        // Reuse the permanent MQTT credential hash.

        Device device = Device.builder()

                .tenantId(tenant.getId())

                .plantId(plant.getPlantId())

                .deviceUid(hardware.getDeviceUid())

                .chipId(hardware.getChipId())

                .deviceName(deviceName)

                .deviceKind(
                        DeviceCapability.registrationKind(
                                hardware.getDeviceType()
                        )
                )

                .lifecycle(DeviceLifecycle.COMMISSIONING)

                .secretHash(hardware.getSecretHash())

                .legacyCompat(false)

                .configVersion(1)

                .build();

        device = deviceRepository.saveAndFlush(device);

        // Connect hardware inventory to application device.

        hardware.setDevice(device);

        hardware.setStatus(
                HardwareStatus.ASSIGNED
        );

        hardware.setAssignedAt(
                Instant.now()
        );

        hardwareRepository.saveAndFlush(hardware);

        // Record the commissioning event.

        auditRepository.save(
                DeviceAuditEvent.builder()

                        .deviceId(device.getId())

                        .deviceUid(device.getDeviceUid())

                        .tenantId(device.getTenantId())

                        .plantId(device.getPlantId())

                        .action("HARDWARE_ASSIGNED")

                        .actor(user.getEmail())

                        .detail(
                                "Hardware commissioned to tenant "
                                        + tenant.getId()
                                        + ", plant "
                                        + plant.getPlantId()
                        )

                        .build()
        );

        log.info(
                "Hardware assigned: {} | Tenant: {} | Plant: {}",
                device.getDeviceUid(),
                device.getTenantId(),
                device.getPlantId()
        );

        return HardwareInventoryResponse.from(hardware);
    }

    // ---------------------------------------------------------
    // Verify authenticated commissioning user
    // ---------------------------------------------------------

    private User requireAuthorizedUser(
            UserPrincipal principal
    ) {

        if (principal == null) {

            throw new AccessDeniedException(
                    "Authentication required"
            );
        }

        User user = userRepository

                .findById(principal.getId())

                .orElseThrow(
                        () -> new AccessDeniedException(
                                "User account not found"
                        )
                );

        if (user.getStatus() != UserStatus.ACTIVE) {

            throw new AccessDeniedException(
                    "User account is not active"
            );
        }

        if (user.getRole() != UserRole.TECHNICIAN
                && user.getRole() != UserRole.SUPER_ADMIN) {

            throw new AccessDeniedException(
                    "Hardware commissioning permission required"
            );
        }

        if (user.getCompany() == null) {

            throw new AccessDeniedException(
                    "User is not assigned to a company"
            );
        }

        return user;
    }

    // ---------------------------------------------------------
    // Verify tenant and plant authorization
    // ---------------------------------------------------------

    private Plant requireAuthorizedPlant(
            User user,
            UUID tenantId,
            Long plantId
    ) {

        if (!user.getCompany().getId().equals(tenantId)) {

            throw new AccessDeniedException(
                    "Tenant is outside your authorized company"
            );
        }

        boolean plantAllowed = user.getAssignedPlants()

                .stream()

                .anyMatch(
                        plant -> plantId.equals(
                                plant.getPlantId()
                        )
                );

        if (!plantAllowed) {

            throw new AccessDeniedException(
                    "Plant is outside your authorized scope"
            );
        }

        Plant plant = plantRepository.findById(plantId)

                .orElseThrow(
                        () -> new ResourceNotFoundException(
                                "Plant not found"
                        )
                );

        if (plant.getCompany() == null
                || !tenantId.equals(
                        plant.getCompany().getId()
                )) {

            throw new AccessDeniedException(
                    "Plant does not belong to selected tenant"
            );
        }

        return plant;
    }

    // ---------------------------------------------------------
    // Validate hardware availability
    // ---------------------------------------------------------

    private void validateAvailableHardware(
            HardwareInventory hardware
    ) {

        if (hardware.getStatus() != HardwareStatus.AVAILABLE
                || hardware.getDevice() != null) {

            throw new BadRequestException(
                    "Hardware is not available for commissioning"
            );
        }

        if (hardware.getSecretHash() == null
                || hardware.getSecretHash().isBlank()) {

            throw new BadRequestException(
                    "Hardware MQTT credentials are not provisioned"
            );
        }
    }

    // ---------------------------------------------------------
    // Normalize and validate scanned UID
    // ---------------------------------------------------------

    private String normalizeUid(String deviceUid) {

        if (deviceUid == null || deviceUid.isBlank()) {

            throw new BadRequestException(
                    "Device UID is required"
            );
        }

        String uid = deviceUid.trim()
                .toUpperCase(Locale.ROOT);

        if (!uid.matches("[A-Z0-9_-]{1,64}")) {

            throw new BadRequestException(
                    "Invalid hardware device UID"
            );
        }

        return uid;
    }

    // ---------------------------------------------------------
    // Resolve device display name
    // ---------------------------------------------------------

    private String resolveDeviceName(
            String requestedName,
            String deviceUid
    ) {

        if (requestedName == null
                || requestedName.isBlank()) {

            return deviceUid;
        }

        String name = requestedName.trim();

        if (name.length() > 128) {

            throw new BadRequestException(
                    "Device name is too long"
            );
        }

        return name;
    }

    // ---------------------------------------------------------
    // Authorized tenant and plant dropdown response
    // ---------------------------------------------------------

    public record CommissioningPlant(

            UUID tenantId,

            String tenantName,

            Long plantId,

            String plantName

    ) {
    }
}
