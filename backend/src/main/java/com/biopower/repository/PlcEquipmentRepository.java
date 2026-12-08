// PURPOSE: Spring Data access for SWARM PlcEquipment persistence.
package com.biopower.repository;

import com.biopower.model.entity.PlcEquipment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlcEquipmentRepository extends JpaRepository<PlcEquipment, Long> {
    Optional<PlcEquipment> findByDeviceIdAndEquipment(Long deviceId, String equipment);

    List<PlcEquipment> findByPlantIdOrderByEquipmentAsc(Long plantId);

    List<PlcEquipment> findByTenantIdAndPlantIdInOrderByPlantIdAscEquipmentAsc(UUID tenantId, List<Long> plantIds);

    List<PlcEquipment> findByPlantIdInOrderByPlantIdAscEquipmentAsc(List<Long> plantIds);
}
