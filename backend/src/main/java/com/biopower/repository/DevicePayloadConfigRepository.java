// PURPOSE: Spring Data access for versioned device payload schemas.
package com.biopower.repository;

import com.biopower.model.entity.DevicePayloadConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DevicePayloadConfigRepository extends JpaRepository<DevicePayloadConfig, Long> {
    Optional<DevicePayloadConfig> findFirstByDeviceIdAndActiveTrueOrderByVersionDesc(Long deviceId);

    List<DevicePayloadConfig> findByDeviceIdOrderByVersionDesc(Long deviceId);

    int countByDeviceId(Long deviceId);
}
