// PURPOSE: Helpers for discovery-driven PLC equipment display (no hardcoded inventory).

export const PLC_STALE_MS = 60_000;

export function normalizeMode(mode) {
  if (mode == null || String(mode).trim() === '') return 'UNKNOWN';
  return String(mode).trim().toUpperCase();
}

export function normalizeStatus(status) {
  if (status == null || String(status).trim() === '') return 'UNKNOWN';
  return String(status).trim().toUpperCase();
}

export function isStale(row, now = Date.now(), staleMs = PLC_STALE_MS) {
  const ts = row?.lastTelemetryAt || row?.reportedAt || row?.updatedAt;
  if (!ts) return true;
  const t = new Date(ts).getTime();
  if (Number.isNaN(t)) return true;
  return now - t > staleMs;
}

/** Flatten discovery/telemetry parameter shapes into { key, value, unit, dataType }. */
export function flattenParameters(parameters) {
  if (!parameters || typeof parameters !== 'object' || Array.isArray(parameters)) {
    return [];
  }
  return Object.entries(parameters)
    .filter(([key]) => !['id', 'equipment', 'controlMode', 'status', 'name', 'type',
      'supportedOperations', 'capabilityVersion', 'faults', 'interlocks'].includes(key))
    .map(([key, raw]) => {
      if (raw != null && typeof raw === 'object' && !Array.isArray(raw) && 'value' in raw) {
        return {
          key,
          value: raw.value,
          unit: raw.unit || '',
          dataType: raw.dataType || typeof raw.value,
        };
      }
      return { key, value: raw, unit: '', dataType: typeof raw };
    });
}

export function supportedOperations(row) {
  const ops = row?.supportedOperations || row?.capabilities?.supportedOperations || row?.commands;
  if (!Array.isArray(ops)) return [];
  return ops.map((op) => {
    if (op.payload != null && op.parameters == null && op.id) {
      // Legacy schema command shape → operation-like
      return {
        id: op.id,
        label: op.label || op.id,
        description: op.description || '',
        parameters: Object.entries(op.payload || {}).map(([key, value]) => ({
          key,
          label: key,
          type: typeof value === 'number' ? 'number' : typeof value === 'boolean' ? 'boolean' : 'string',
          required: false,
          default: value,
        })),
      };
    }
    return {
      id: op.id,
      label: op.label || op.id,
      description: op.description || '',
      parameters: Array.isArray(op.parameters) ? op.parameters : [],
    };
  });
}

export function computePlcStats(rows = []) {
  const now = Date.now();
  const present = rows.filter((r) => r.present !== false);
  let auto = 0;
  let manual = 0;
  let otherMode = 0;
  let unknownMode = 0;
  let running = 0;
  let stoppedOff = 0;
  let fault = 0;
  let stale = 0;
  for (const row of present) {
    const mode = normalizeMode(row.controlMode);
    if (mode === 'AUTO') auto += 1;
    else if (mode === 'MANUAL') manual += 1;
    else if (mode === 'UNKNOWN') unknownMode += 1;
    else otherMode += 1;

    const status = normalizeStatus(row.reportedStatus || row.status);
    if (status === 'RUNNING' || status === 'ON' || status === 'OPEN') running += 1;
    else if (status === 'STOPPED' || status === 'OFF' || status === 'CLOSED' || status === 'IDLE') stoppedOff += 1;
    else if (status === 'FAULT' || status === 'FAULTY' || status === 'ERROR') fault += 1;

    if (isStale(row, now)) stale += 1;
  }
  const deviceIds = new Set(present.map((r) => r.deviceId).filter(Boolean));
  return {
    total: present.length,
    auto,
    manual,
    otherMode,
    unknownMode,
    running,
    stoppedOff,
    fault,
    stale,
    deviceCount: deviceIds.size,
  };
}

export function filterEquipment(rows, { query = '', mode = '', status = '', presentOnly = true } = {}) {
  const q = query.trim().toLowerCase();
  return (rows || []).filter((row) => {
    if (presentOnly && row.present === false) return false;
    if (mode && normalizeMode(row.controlMode) !== mode.toUpperCase()) return false;
    if (status && normalizeStatus(row.reportedStatus || row.status) !== status.toUpperCase()) return false;
    if (!q) return true;
    const hay = [
      row.equipment,
      row.equipmentId,
      row.name,
      row.equipmentName,
      row.type,
      row.equipmentType,
      row.deviceUid,
      row.deviceName,
      row.controlMode,
      row.reportedStatus,
    ].filter(Boolean).join(' ').toLowerCase();
    return hay.includes(q);
  });
}

export function commandStateLabel(state) {
  const s = String(state || '').toUpperCase();
  const map = {
    SUBMITTED: 'Submitted',
    PUBLISHED: 'Publishing',
    PUBLISH_FAILED: 'Publish failed',
    ACCEPTED: 'Accepted',
    EXECUTED: 'Executed',
    ACKNOWLEDGED: 'Executed',
    REJECTED: 'Rejected',
    FAILED: 'Failed',
    TIMED_OUT: 'Timed out',
  };
  return map[s] || (s || 'Unknown');
}

export function isCommandBusy(state) {
  const s = String(state || '').toUpperCase();
  return ['SUBMITTED', 'PUBLISHED', 'ACCEPTED'].includes(s);
}
