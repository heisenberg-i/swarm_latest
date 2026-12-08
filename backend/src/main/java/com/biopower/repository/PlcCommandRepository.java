// PURPOSE: Spring Data access for SWARM PlcCommand persistence.
package com.biopower.repository;

import com.biopower.model.entity.PlcCommand;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PlcCommandRepository extends JpaRepository<PlcCommand, Long> {
    List<PlcCommand> findByPlantIdOrderByCreatedAtDesc(Long plantId);

    List<PlcCommand> findTop20ByDeviceIdAndEquipmentOrderByCreatedAtDesc(Long deviceId, String equipment);

    Optional<PlcCommand> findByMessageId(String messageId);
}
