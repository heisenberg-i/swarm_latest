// PURPOSE: Spring Data access for MQTT message diagnostics.
package com.biopower.repository;

import com.biopower.model.entity.MqttMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MqttMessageRepository extends JpaRepository<MqttMessage, Long> {
    List<MqttMessage> findTop20ByDeviceIdOrderByReceivedAtDesc(Long deviceId);
}
