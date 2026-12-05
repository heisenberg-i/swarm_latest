package com.biopower.repository;

import com.biopower.model.entity.HardwareInventory;
import com.biopower.model.enums.DeviceCapability;
import com.biopower.model.enums.HardwareStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface HardwareInventoryRepository
        extends JpaRepository<HardwareInventory, Long> {

    Optional<HardwareInventory> findByDeviceUid(String deviceUid);

    Optional<HardwareInventory> findByChipId(String chipId);

    boolean existsByDeviceUid(String deviceUid);

    boolean existsByChipId(String chipId);

    List<HardwareInventory> findByStatus(HardwareStatus status);

    List<HardwareInventory> findByDeviceType(
            DeviceCapability deviceType);

    List<HardwareInventory> findByDeviceTypeAndStatus(
            DeviceCapability deviceType,
            HardwareStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT h FROM HardwareInventory h
        WHERE h.deviceUid = :deviceUid
    """)
    Optional<HardwareInventory> findByDeviceUidForUpdate(
            @Param("deviceUid") String deviceUid);
}
