// PURPOSE: Application service implementing SWARM plant business rules.
package com.biopower.service;

import com.biopower.dto.request.PlantRequest;
import com.biopower.dto.response.PlantResponse;
import com.biopower.exception.ResourceNotFoundException;
import com.biopower.model.entity.AiRecommendation;
import com.biopower.model.entity.Company;
import com.biopower.model.entity.Plant;
import com.biopower.model.enums.AlertStatus;
import com.biopower.model.enums.HealthStatus;
import com.biopower.model.enums.NodeStatus;
import com.biopower.model.enums.PlantStatus;
import com.biopower.model.enums.SensorType;
import com.biopower.repository.AiRecommendationRepository;
import com.biopower.repository.AlertRepository;
import com.biopower.repository.CompanyRepository;
import com.biopower.repository.PlantRepository;
import com.biopower.repository.SensorNodeRepository;
import com.biopower.repository.UserRepository;
import com.biopower.security.UserPrincipal;
import com.biopower.util.PlantSensorTypes;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PlantService {

    private final PlantRepository plantRepository;
    private final SensorNodeRepository sensorNodeRepository;
    private final AlertRepository alertRepository;
    private final AiRecommendationRepository aiRecommendationRepository;
    private final UserRepository userRepository;
    private final CompanyRepository companyRepository;
    private final PlantAccessService plantAccessService;

    @Transactional(readOnly = true)
    public List<PlantResponse> getAllPlants() {
        return plantRepository.findAll().stream().map(this::toResponse).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<PlantResponse> getPlantsForUser(List<Long> plantIds, boolean isSuperAdmin) {
        if (isSuperAdmin) return getAllPlants();
        return plantRepository.findByPlantIdIn(plantIds).stream()
                .map(this::toResponse).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public PlantResponse getPlantById(Long id) {
        return toResponse(findPlant(id));
    }

    @Transactional
    public PlantResponse createPlant(PlantRequest request, UserPrincipal principal) {
        Plant plant = Plant.builder()
                .plantName(request.getPlantName())
                .plantType(request.getPlantType())
                .location(request.getLocation())
                .capacity(request.getCapacity())
                .feedstockType(request.getFeedstockType())
                .installationDate(request.getInstallationDate())
                .status(request.getStatus() != null ? request.getStatus() : PlantStatus.ACTIVE)
                .company(resolveCreatorCompany(principal))
                .enabledSensorTypes(plantAccessService.isSuperAdmin(principal)
                        ? PlantSensorTypes.serialize(Set.copyOf(PlantSensorTypes.parseList(request.getEnabledSensorTypes())))
                        : null)
                .build();
        plant = plantRepository.save(plant);
        assignPlantToCreator(plant, principal);
        return toResponse(plant);
    }

    private Company resolveCreatorCompany(UserPrincipal principal) {
        if (principal == null || principal.getCompanyId() == null) {
            return null;
        }
        return companyRepository.findById(principal.getCompanyId()).orElse(null);
    }

    private void assignPlantToCreator(Plant plant, UserPrincipal principal) {
        if (principal == null || plantAccessService.isControlCenterAdmin(principal)) {
            return;
        }
        if (!plantAccessService.isSuperAdmin(principal) && !plantAccessService.isPlantAdmin(principal)) {
            return;
        }
        userRepository.findById(principal.getId()).ifPresent(user -> {
            if (!user.getAssignedPlants().contains(plant)) {
                user.getAssignedPlants().add(plant);
                userRepository.save(user);
            }
        });
    }

    @Transactional
    public PlantResponse updatePlant(Long id, PlantRequest request, UserPrincipal principal) {
        Plant plant = findPlant(id);
        assertCanManagePlant(principal, plant.getPlantId());
        plant.setPlantName(request.getPlantName());
        plant.setPlantType(request.getPlantType());
        plant.setLocation(request.getLocation());
        plant.setCapacity(request.getCapacity());
        plant.setFeedstockType(request.getFeedstockType());
        plant.setInstallationDate(request.getInstallationDate());
        if (request.getStatus() != null) plant.setStatus(request.getStatus());
        if (request.getEnabledSensorTypes() != null) {
            if (!plantAccessService.isSuperAdmin(principal)) {
                throw new AccessDeniedException("Only super admin can configure project hardware");
            }
            plant.setEnabledSensorTypes(PlantSensorTypes.serialize(
                    Set.copyOf(PlantSensorTypes.parseList(request.getEnabledSensorTypes()))));
        }
        return toResponse(plantRepository.save(plant));
    }

    @Transactional
    public void deletePlant(Long id) {
        plantRepository.delete(findPlant(id));
    }

    public Plant findPlant(Long id) {
        return plantRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plant not found: " + id));
    }

    private PlantResponse toResponse(Plant plant) {
        int activeNodes = (int) sensorNodeRepository.countByPlantPlantIdAndStatus(plant.getPlantId(), NodeStatus.ACTIVE);
        int activeAlerts = (int) alertRepository.countByPlantIdAndStatus(plant.getPlantId(), AlertStatus.ACTIVE);
        Integer healthScore = aiRecommendationRepository.findFirstByPlantIdOrderByCreatedAtDesc(plant.getPlantId())
                .map(AiRecommendation::getHealthScore).orElse(null);
        HealthStatus healthStatus = healthScore != null ? resolveHealthStatus(healthScore) : null;

        return PlantResponse.builder()
                .plantId(plant.getPlantId())
                .plantName(plant.getPlantName())
                .plantType(plant.getPlantType())
                .location(plant.getLocation())
                .capacity(plant.getCapacity())
                .feedstockType(plant.getFeedstockType())
                .installationDate(plant.getInstallationDate())
                .status(plant.getStatus())
                .activeNodes(activeNodes)
                .activeAlerts(activeAlerts)
                .healthScore(healthScore)
                .healthStatus(healthStatus)
                .enabledSensorTypes(PlantSensorTypes.parse(plant.getEnabledSensorTypes()).stream()
                        .map(SensorType::name).collect(Collectors.toList()))
                .hmiEnabled(plant.isHmiEnabled())
                .plcEnabled(plant.isPlcEnabled())
                .companyId(plant.getCompany() != null ? plant.getCompany().getId() : null)
                .companyName(plant.getCompany() != null ? plant.getCompany().getName() : null)
                .createdAt(plant.getCreatedAt())
                .build();
    }

    private HealthStatus resolveHealthStatus(int score) {
        if (score >= 90) return HealthStatus.EXCELLENT;
        if (score >= 75) return HealthStatus.GOOD;
        if (score >= 60) return HealthStatus.AVERAGE;
        if (score >= 40) return HealthStatus.POOR;
        return HealthStatus.CRITICAL;
    }

    private void assertCanManagePlant(UserPrincipal principal, Long plantId) {
        plantAccessService.assertCanAccessPlant(principal, plantId);
    }
}
