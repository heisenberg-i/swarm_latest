package com.biopower.controller;

import com.biopower.dto.request.HardwareAssignmentRequest;
import com.biopower.dto.response.ApiResponse;
import com.biopower.dto.response.HardwareInventoryResponse;

import com.biopower.security.UserPrincipal;

import com.biopower.service.HardwareAssignmentService;
import com.biopower.service.HardwareAssignmentService.CommissioningPlant;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/technician")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('TECHNICIAN', 'SUPER_ADMIN')")
public class TechnicianController {

    private final HardwareAssignmentService assignmentService;

    // ---------------------------------------------------------
    // Get authorized tenants and plants
    // ---------------------------------------------------------

    @GetMapping("/plants")
    public ResponseEntity<ApiResponse<List<CommissioningPlant>>>
            listPlants(
                    @AuthenticationPrincipal UserPrincipal principal
            ) {

        return ResponseEntity.ok(
                ApiResponse.success(
                        assignmentService.listAuthorizedPlants(
                                principal
                        )
                )
        );
    }

    // ---------------------------------------------------------
    // Lookup hardware from QR code
    // ---------------------------------------------------------

    @GetMapping("/hardware/{deviceUid}")
    public ResponseEntity<ApiResponse<HardwareInventoryResponse>>
            lookupHardware(

                    @PathVariable String deviceUid,

                    @AuthenticationPrincipal UserPrincipal principal
            ) {

        HardwareInventoryResponse response =
                assignmentService.lookupHardware(
                        deviceUid,
                        principal
                );

        return ResponseEntity.ok(
                ApiResponse.success(response)
        );
    }

    // ---------------------------------------------------------
    // Assign hardware to selected tenant and plant
    // ---------------------------------------------------------

    @PostMapping("/hardware/assign")
    public ResponseEntity<ApiResponse<HardwareInventoryResponse>>
            assignHardware(

                    @Valid @RequestBody
                    HardwareAssignmentRequest request,

                    @AuthenticationPrincipal UserPrincipal principal
            ) {

        HardwareInventoryResponse response =
                assignmentService.assignHardware(
                        request,
                        principal
                );

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Hardware commissioned successfully",
                        response
                )
        );
    }
}
