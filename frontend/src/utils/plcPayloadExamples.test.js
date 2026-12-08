// PURPOSE: Ensure PLC example builders never emit IoT readings payloads.
import { buildPlcPayloadExamples, looksLikeIotReadingsPayload, PLC_PROTOCOL_VERSION } from './plcPayloadExamples.js';

function assert(cond, msg) {
  if (!cond) throw new Error(msg || 'assertion failed');
}

const examples = buildPlcPayloadExamples({ deviceUid: 'PLC-001', plantId: 7 });

assert(examples.schemaVersion === PLC_PROTOCOL_VERSION, 'schema version');
assert(examples.discovery.messageType === 'DISCOVERY', 'discovery type');
assert(examples.telemetry.messageType === 'TELEMETRY', 'telemetry type');
assert(examples.command.messageType === 'COMMAND', 'command type');
assert(examples.commandResult.messageType === 'COMMAND_RESULT', 'result type');
assert(!examples.discovery.readings, 'discovery must not have readings');
assert(!examples.telemetry.readings, 'telemetry must not have readings');
assert(!examples.command.readings, 'command must not have readings');
assert(!looksLikeIotReadingsPayload(examples.discovery), 'discovery not IoT');
assert(looksLikeIotReadingsPayload({ schemaVersion: '1.0', readings: [{ channelId: '1', value: 1 }] }), 'iot detected');

console.log('plcPayloadExamples.test.js OK');
