// PURPOSE: Manages device credentials and ACLs through
// Mosquitto Dynamic Security.

package com.biopower.mqtt;

import com.biopower.model.enums.DeviceCapability;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.annotation.PreDestroy;

import lombok.extern.slf4j.Slf4j;

import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * MQTT control-plane client.
 *
 * Supports:
 * 1. Legacy tenant/plant-based device provisioning.
 * 2. Device-centric hardware provisioning using shared roles.
 *
 * Requests are serialized because the Mosquitto Dynamic Security
 * JSON response topic does not include a request identifier
 * when using MQTT 3.1.1.
 */
@Service
@ConditionalOnProperty(
        name = "mqtt.dynamic-security.enabled",
        havingValue = "true"
)
@Slf4j
public class MosquittoDynamicSecurityService {

    // ---------------------------------------------------------
    // Dynamic Security control topics
    // ---------------------------------------------------------

    private static final String REQUEST_TOPIC =
            "$CONTROL/dynamic-security/v1";

    private static final String RESPONSE_TOPIC =
            "$CONTROL/dynamic-security/v1/response";

    // ---------------------------------------------------------
    // Shared device roles
    // ---------------------------------------------------------

    private static final String DATA_LOGGER_ROLE =
            "swarm-data-logger";

    private static final String PLC_CONTROLLER_ROLE =
            "swarm-plc-controller";

    // ---------------------------------------------------------
    // Connection configuration
    // ---------------------------------------------------------

    private final ObjectMapper mapper;

    private final String brokerUrl;
    private final String username;
    private final String password;
    private final String clientId;

    private final int timeoutSeconds;

    private final Object requestLock = new Object();

    private MqttClient client;

    private volatile CompletableFuture<JsonNode> pendingResponse;

    // ---------------------------------------------------------
    // Constructor
    // ---------------------------------------------------------

    public MosquittoDynamicSecurityService(
            ObjectMapper mapper,

            @Value("${mqtt.dynamic-security.broker-url:}")
            String brokerUrl,

            @Value("${mqtt.dynamic-security.username:}")
            String username,

            @Value("${mqtt.dynamic-security.password:}")
            String password,

            @Value("${mqtt.dynamic-security.client-id:swarm-dynsec-manager}")
            String clientId,

            @Value("${mqtt.dynamic-security.timeout-seconds:10}")
            int timeoutSeconds
    ) {
        this.mapper = mapper;
        this.brokerUrl = brokerUrl;
        this.username = username;
        this.password = password;
        this.clientId = clientId;
        this.timeoutSeconds = timeoutSeconds;
    }

    // ---------------------------------------------------------
    // NEW: Device-centric hardware provisioning
    // ---------------------------------------------------------

    /**
     * Creates a permanent hardware MQTT account.
     *
     * Hardware can be registered before being assigned
     * to a tenant or plant.
     *
     * IOT -> swarm-data-logger
     * PLC -> swarm-plc-controller
     *
     * Each device receives its own username and password,
     * while sharing the appropriate Dynamic Security role.
     */
    public void provisionHardware(
            String deviceUid,
            String rawSecret,
            DeviceCapability deviceType
    ) {

        deviceUid = validateHardwareUid(deviceUid);
        rawSecret = requireText(rawSecret, "rawSecret");

        if (deviceType == null) {
            throw new IllegalArgumentException(
                    "Device type is required"
            );
        }

        String role = switch (deviceType) {
            case IOT -> DATA_LOGGER_ROLE;
            case PLC -> PLC_CONTROLLER_ROLE;
        };

        ObjectNode createClient = command("createClient")
                .put("username", deviceUid)
                .put("password", rawSecret);

        createClient.putArray("roles")
                .addObject()
                .put("rolename", role)
                .put("priority", -1);

        execute(createClient, "createClient");

        log.info(
                "Hardware MQTT client provisioned: {} | Role: {}",
                deviceUid,
                role
        );
    }

    // ---------------------------------------------------------
    // EXISTING: Legacy tenant-based device provisioning
    // ---------------------------------------------------------

    /**
     * Preserved for backward compatibility with existing devices
     * using tenant/plant-based MQTT topics.
     */
    public void provisionDevice(
            String deviceUid,
            String rawSecret,
            UUID tenantId,
            Long plantId
    ) {

        requireText(deviceUid, "deviceUid");
        requireText(rawSecret, "rawSecret");

        String role = roleName(deviceUid);

        String base = topicBase(
                tenantId,
                plantId,
                deviceUid
        );

        synchronized (requestLock) {

            // Create device-specific legacy role.

            ObjectNode createRole = command("createRole")
                    .put("rolename", role);

            ArrayNode acls = createRole.putArray("acls");

            for (String suffix : List.of(
                    "telemetry",
                    "status",
                    "plc",
                    "response"
            )) {

                acl(
                        acls,
                        "publishClientSend",
                        base + "/" + suffix
                );
            }

            acl(
                    acls,
                    "subscribePattern",
                    base + "/plc/command"
            );

            executeLocked(
                    createRole,
                    "createRole"
            );

            // Create MQTT client.

            ObjectNode createClient = command("createClient")
                    .put("username", deviceUid)
                    .put("password", rawSecret);

            createClient.putArray("roles")
                    .addObject()
                    .put("rolename", role)
                    .put("priority", -1);

            try {

                executeLocked(
                        createClient,
                        "createClient"
                );

            } catch (RuntimeException ex) {

                // Compensate role creation if client creation fails.

                try {

                    executeLocked(
                            command("deleteRole")
                                    .put("rolename", role),
                            "deleteRole"
                    );

                } catch (RuntimeException cleanupFailure) {

                    log.error(
                            "Dynamic Security compensation failed for device {}",
                            deviceUid
                    );
                }

                throw ex;
            }
        }
    }

    // ---------------------------------------------------------
    // EXISTING: Update legacy device topic permissions
    // ---------------------------------------------------------

    /**
     * Updates tenant/plant-based ACLs for legacy devices.
     *
     * Device-centric hardware accounts do not require ACL changes
     * when their tenant or plant assignment changes.
     */
    public void updateDeviceTopics(
            String deviceUid,
            UUID tenantId,
            Long plantId
    ) {

        String role = roleName(deviceUid);

        String base = topicBase(
                tenantId,
                plantId,
                deviceUid
        );

        ObjectNode updateRole = command("modifyRole")
                .put("rolename", role);

        ArrayNode acls = updateRole.putArray("acls");

        for (String suffix : List.of(
                "telemetry",
                "status",
                "plc",
                "response"
        )) {

            acl(
                    acls,
                    "publishClientSend",
                    base + "/" + suffix
            );
        }

        acl(
                acls,
                "subscribePattern",
                base + "/plc/command"
        );

        execute(
                updateRole,
                "modifyRole"
        );
    }

    // ---------------------------------------------------------
    // MQTT credential management
    // ---------------------------------------------------------

    public void rotatePassword(
            String deviceUid,
            String newSecret
    ) {

        execute(
                command("setClientPassword")
                        .put(
                                "username",
                                requireText(deviceUid, "deviceUid")
                        )
                        .put(
                                "password",
                                requireText(newSecret, "newSecret")
                        ),
                "setClientPassword"
        );
    }

    public void disableClient(String deviceUid) {

        execute(
                command("disableClient")
                        .put(
                                "username",
                                requireText(deviceUid, "deviceUid")
                        ),
                "disableClient"
        );
    }

    public void enableClient(String deviceUid) {

        execute(
                command("enableClient")
                        .put(
                                "username",
                                requireText(deviceUid, "deviceUid")
                        ),
                "enableClient"
        );
    }

    public void deleteClient(String deviceUid) {

        execute(
                command("deleteClient")
                        .put(
                                "username",
                                requireText(deviceUid, "deviceUid")
                        ),
                "deleteClient"
        );
    }

    // ---------------------------------------------------------
    // Dynamic Security command execution
    // ---------------------------------------------------------

    private void execute(
            ObjectNode command,
            String expectedCommand
    ) {

        synchronized (requestLock) {

            executeLocked(
                    command,
                    expectedCommand
            );
        }
    }

    private void executeLocked(
            ObjectNode command,
            String expectedCommand
    ) {

        ensureConnected();

        CompletableFuture<JsonNode> response =
                new CompletableFuture<>();

        pendingResponse = response;

        try {

            ObjectNode request = mapper.createObjectNode();

            request.putArray("commands")
                    .add(command);

            byte[] payload =
                    mapper.writeValueAsBytes(request);

            client.publish(
                    REQUEST_TOPIC,
                    payload,
                    1,
                    false
            );

            JsonNode body = response.get(
                    timeoutSeconds,
                    TimeUnit.SECONDS
            );

            JsonNode responses = body.path("responses");

            if (!responses.isArray() || responses.isEmpty()) {

                throw new IllegalStateException(
                        "Mosquitto Dynamic Security returned an invalid response"
                );
            }

            JsonNode result = responses.get(0);

            if (!expectedCommand.equals(
                    result.path("command").asText()
            )) {

                throw new IllegalStateException(
                        "Unexpected Mosquitto Dynamic Security response"
                );
            }

            if (result.hasNonNull("error")) {

                throw new IllegalStateException(
                        "Mosquitto Dynamic Security rejected "
                                + expectedCommand
                                + ": "
                                + result.path("error").asText()
                );
            }

        } catch (Exception ex) {

            if (ex instanceof RuntimeException runtime) {
                throw runtime;
            }

            throw new IllegalStateException(
                    "Mosquitto Dynamic Security operation failed: "
                            + expectedCommand,
                    ex
            );

        } finally {

            pendingResponse = null;
        }
    }

    // ---------------------------------------------------------
    // MQTT connection management
    // Previous reconnection fix preserved
    // ---------------------------------------------------------

    private void ensureConnected() {

        try {

            if (
                    brokerUrl.isBlank()
                    || username.isBlank()
                    || password.isBlank()
            ) {

                throw new IllegalStateException(
                        "Dynamic Security connection is enabled "
                                + "but credentials are incomplete"
                );
            }

            if (client == null) {

                client = new MqttClient(
                        brokerUrl,
                        clientId,
                        new MemoryPersistence()
                );

                client.setCallback(new MqttCallback() {

                    @Override
                    public void connectionLost(Throwable cause) {

                        log.warn(
                                "Dynamic Security MQTT connection lost"
                        );

                        CompletableFuture<JsonNode> waiter =
                                pendingResponse;

                        if (waiter != null) {

                            waiter.completeExceptionally(cause);
                        }
                    }

                    @Override
                    public void messageArrived(
                            String topic,
                            MqttMessage message
                    ) {

                        if (!RESPONSE_TOPIC.equals(topic)) {
                            return;
                        }

                        CompletableFuture<JsonNode> waiter =
                                pendingResponse;

                        if (waiter == null || waiter.isDone()) {
                            return;
                        }

                        try {

                            waiter.complete(
                                    mapper.readTree(
                                            message.getPayload()
                                    )
                            );

                        } catch (Exception ex) {

                            waiter.completeExceptionally(ex);
                        }
                    }

                    @Override
                    public void deliveryComplete(
                            IMqttDeliveryToken token
                    ) {
                        // No additional action required.
                    }
                });
            }

            if (!client.isConnected()) {

                MqttConnectOptions options =
                        new MqttConnectOptions();

                options.setUserName(username);

                options.setPassword(
                        password.toCharArray()
                );

                // Explicit reconnection preserves response subscription.
                options.setAutomaticReconnect(false);

                options.setCleanSession(true);

                options.setConnectionTimeout(timeoutSeconds);

                options.setKeepAliveInterval(30);

                client.connect(options);

                client.subscribe(
                        RESPONSE_TOPIC,
                        1
                );
            }

        } catch (MqttException ex) {

            throw new IllegalStateException(
                    "Cannot connect to Mosquitto Dynamic Security endpoint",
                    ex
            );
        }
    }

    // ---------------------------------------------------------
    // Dynamic Security command helpers
    // ---------------------------------------------------------

    private ObjectNode command(String name) {

        return mapper.createObjectNode()
                .put("command", name);
    }

    private static void acl(
            ArrayNode acls,
            String type,
            String topic
    ) {

        acls.addObject()
                .put("acltype", type)
                .put("topic", topic)
                .put("priority", -1)
                .put("allow", true);
    }

    // ---------------------------------------------------------
    // NEW: Permanent device-centric MQTT topic
    // ---------------------------------------------------------

    /**
     * Generates a permanent MQTT topic base for physical hardware.
     *
     * Example:
     * swarm/v1/devices/SWARM-DL-A001
     *
     * The topic does not depend on tenant or plant assignment.
     */
    public static String hardwareTopicBase(String deviceUid) {

        return "swarm/v1/devices/"
                + validateHardwareUid(deviceUid);
    }

    // ---------------------------------------------------------
    // EXISTING: Legacy MQTT topic generation
    // ---------------------------------------------------------

    public static String topicBase(
            UUID tenantId,
            Long plantId,
            String deviceUid
    ) {

        if (tenantId == null || plantId == null) {

            throw new IllegalArgumentException(
                    "Tenant and plant IDs are required "
                            + "for MQTT ACL provisioning"
            );
        }

        return "swarm/v1/"
                + tenantId
                + "/"
                + plantId
                + "/"
                + requireText(deviceUid, "deviceUid");
    }

    // ---------------------------------------------------------
    // EXISTING: Legacy role generation
    // ---------------------------------------------------------

    public static String roleName(String deviceUid) {

        String normalized = requireText(
                deviceUid,
                "deviceUid"
        )
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_-]", "-");

        return "swarm-device-" + normalized;
    }

    // ---------------------------------------------------------
    // Input validation
    // ---------------------------------------------------------

    private static String validateHardwareUid(String deviceUid) {

        String uid = requireText(
                deviceUid,
                "deviceUid"
        );

        if (!uid.matches("[A-Z0-9_-]{1,64}")) {

            throw new IllegalArgumentException(
                    "Invalid hardware device UID"
            );
        }

        return uid;
    }

    private static String requireText(
            String value,
            String name
    ) {

        if (value == null || value.isBlank()) {

            throw new IllegalArgumentException(
                    name + " is required"
            );
        }

        return value.trim();
    }

    // ---------------------------------------------------------
    // Application shutdown
    // ---------------------------------------------------------

    @PreDestroy
    public void close() {

        try {

            if (client != null && client.isConnected()) {

                client.disconnect();
            }

            if (client != null) {

                client.close();
            }

        } catch (MqttException ex) {

            log.warn(
                    "Error closing Dynamic Security MQTT client"
            );
        }
    }
}
