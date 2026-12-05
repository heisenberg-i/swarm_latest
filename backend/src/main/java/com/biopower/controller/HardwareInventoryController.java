package com.biopower.controller;

import com.biopower.dto.request.HardwareRegisterRequest;
import com.biopower.dto.response.ApiResponse;
import com.biopower.dto.response.HardwareInventoryResponse;
import com.biopower.exception.ResourceNotFoundException;
import com.biopower.model.enums.DeviceCapability;
import com.biopower.model.enums.HardwareStatus;
import com.biopower.repository.HardwareInventoryRepository;
import com.biopower.service.HardwareInventoryService;
import com.biopower.service.HardwareInventoryService.HardwareRegistrationResult;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/admin/hardware")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CONTROL_CENTER_ADMIN')")
public class HardwareInventoryController {

    private final HardwareInventoryService hardwareInventoryService;

    private final HardwareInventoryRepository hardwareRepository;

    /**
     * Register new physical hardware.
     *
     * Generates permanent device UID and MQTT credentials.
     * Does not require tenant or plant assignment.
     *
     * Restricted to platform-level Control Center administrators.
     */
    @PostMapping
    public ResponseEntity<ApiResponse<HardwareRegistrationResult>>
            registerHardware(
                    @Valid @RequestBody HardwareRegisterRequest request
            ) {

        HardwareRegistrationResult result =
                hardwareInventoryService.registerHardware(

                        request.getDeviceType(),
                        request.getChipId(),
                        request.getHardwareModel()
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(
                        ApiResponse.success(
                                "Hardware registered successfully",
                                result
                        )
                );
    }

    /**
     * List global hardware inventory.
     *
     * Optional filters:
     * deviceType = IOT / PLC
     * status = AVAILABLE / ASSIGNED / SUSPENDED / RETIRED
     */
    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<HardwareInventoryResponse>>>
            listHardware(

                    @RequestParam(required = false)
                    DeviceCapability deviceType,

                    @RequestParam(required = false)
                    HardwareStatus status
            ) {

        var hardwareList =
                deviceType != null && status != null

                        ? hardwareRepository
                                .findByDeviceTypeAndStatus(
                                        deviceType,
                                        status
                                )

                        : deviceType != null

                        ? hardwareRepository
                                .findByDeviceType(deviceType)

                        : status != null

                        ? hardwareRepository
                                .findByStatus(status)

                        : hardwareRepository.findAll();

        List<HardwareInventoryResponse> response =
                hardwareList.stream()
                        .map(HardwareInventoryResponse::from)
                        .toList();

        return ResponseEntity.ok(
                ApiResponse.success(response)
        );
    }

    /**
     * List hardware that has not been assigned.
     */
    @GetMapping("/available")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<HardwareInventoryResponse>>>
            listAvailableHardware() {

        List<HardwareInventoryResponse> response =
                hardwareRepository
                        .findByStatus(HardwareStatus.AVAILABLE)
                        .stream()
                        .map(HardwareInventoryResponse::from)
                        .toList();

        return ResponseEntity.ok(
                ApiResponse.success(response)
        );
    }

    /**
     * Retrieve hardware using its permanent device UID.
     */
    @GetMapping("/{deviceUid}")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<HardwareInventoryResponse>>
            getHardware(
                    @PathVariable String deviceUid
            ) {

        var hardware =
                hardwareRepository
                        .findByDeviceUid(deviceUid)
                        .orElseThrow(
                                () -> new ResourceNotFoundException(
                                        "Hardware not found: " + deviceUid
                                )
                        );

        return ResponseEntity.ok(
                ApiResponse.success(
                        HardwareInventoryResponse.from(hardware)
                )
        );
    }
}
