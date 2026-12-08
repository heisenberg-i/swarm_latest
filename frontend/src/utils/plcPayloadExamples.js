// PURPOSE: Dedicated PLC protocol examples — never reuse IoT readings payloads.

export const PLC_PROTOCOL_VERSION = '2.0';

/**
 * Build illustrative PLC message examples for a registered device.
 * Equipment arrays are empty/templates — real inventory comes from DISCOVERY.
 */
export function buildPlcPayloadExamples({
  deviceUid = 'PLC-DEVICE',
  plantId = 0,
  readTopic = null,
  writeTopic = null,
} = {}) {
  const deviceId = deviceUid || 'PLC-DEVICE';
  const plant = plantId == null || plantId === '' ? 0 : Number(plantId);
  const ts = '2026-12-08T10:00:00Z';

  const discovery = {
    schemaVersion: PLC_PROTOCOL_VERSION,
    messageType: 'DISCOVERY',
    deviceId,
    plantId: plant,
    messageId: 'discovery-001',
    timestamp: ts,
    inventoryMode: 'FULL',
    inventoryVersion: 1,
    equipment: [
      {
        id: 'equipment-01',
        name: 'Example Equipment',
        type: 'generic',
        capabilityVersion: 1,
        supportedOperations: [
          {
            id: 'SET_MODE',
            label: 'Change Mode',
            description: 'Advertised by the PLC — not configured in SWARM',
            parameters: [
              {
                key: 'controlMode',
                label: 'Control Mode',
                type: 'enum',
                required: true,
                values: ['AUTO', 'MANUAL'],
              },
            ],
          },
        ],
      },
    ],
  };

  const telemetry = {
    schemaVersion: PLC_PROTOCOL_VERSION,
    messageType: 'TELEMETRY',
    deviceId,
    plantId: plant,
    messageId: 'telemetry-001',
    timestamp: '2026-12-08T10:00:05Z',
    equipment: [
      {
        id: 'equipment-01',
        controlMode: 'AUTO',
        status: 'RUNNING',
        parameters: {
          exampleParam: {
            value: 0,
            unit: '',
            dataType: 'number',
          },
        },
      },
    ],
  };

  const command = {
    schemaVersion: PLC_PROTOCOL_VERSION,
    messageType: 'COMMAND',
    deviceId,
    plantId: plant,
    messageId: 'cmd-001',
    timestamp: ts,
    expiresAt: '2026-12-08T10:00:30Z',
    equipmentId: 'equipment-01',
    equipment: 'equipment-01',
    commandId: 'SET_MODE',
    status: 'SET_MODE',
    operation: {
      id: 'SET_MODE',
      parameters: {
        controlMode: 'MANUAL',
      },
    },
  };

  const commandResult = {
    schemaVersion: PLC_PROTOCOL_VERSION,
    messageType: 'COMMAND_RESULT',
    deviceId,
    plantId: plant,
    messageId: 'result-001',
    inReplyTo: 'cmd-001',
    timestamp: '2026-12-08T10:00:06Z',
    equipmentId: 'equipment-01',
    operationId: 'SET_MODE',
    result: 'EXECUTED',
    actualState: {
      controlMode: 'MANUAL',
      status: 'RUNNING',
    },
    error: null,
  };

  return {
    schemaVersion: PLC_PROTOCOL_VERSION,
    protocol: 'PLC',
    note: 'These are PLC protocol examples only. They are not IoT sensor readings payloads. Equipment and operations are discovered dynamically from the PLC.',
    topics: {
      inbound: readTopic || `swarm/v1/{tenantId}/${plant || '{plantId}'}/${deviceId}/plc`,
      outboundCommand: writeTopic || `swarm/v1/{tenantId}/${plant || '{plantId}'}/${deviceId}/plc/command`,
    },
    discovery,
    telemetry,
    command,
    commandResult,
  };
}

/** True if a JSON value looks like an IoT readings payload (must not appear as PLC config). */
export function looksLikeIotReadingsPayload(value) {
  if (!value || typeof value !== 'object') return false;
  if (Array.isArray(value.readings)) return true;
  if (value.messageType && ['DISCOVERY', 'TELEMETRY', 'COMMAND', 'COMMAND_RESULT']
    .includes(String(value.messageType).toUpperCase())) {
    return false;
  }
  return false;
}
