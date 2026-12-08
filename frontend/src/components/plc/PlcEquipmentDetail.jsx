// PURPOSE: Detail panel for one discovered equipment item and its advertised operations.
import { useState } from 'react';
import {
  Alert, Box, Button, Chip, Divider, MenuItem, Stack, Table, TableBody, TableCell,
  TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import StatusBadge from '../common/StatusBadge';
import PlcCommandStateChip from './PlcCommandStateChip';
import PlcOperationForm from './PlcOperationForm';
import {
  flattenParameters, normalizeMode, normalizeStatus, supportedOperations,
} from '../../utils/plcEquipment';

export default function PlcEquipmentDetail({
  row, commands = [], onSendOperation, submitting, onRefreshHistory,
}) {
  const [selectedOpId, setSelectedOpId] = useState('');
  const ops = supportedOperations(row);
  const selectedOp = ops.find((o) => o.id === selectedOpId) || null;
  const params = flattenParameters(row?.parameters);
  const mode = normalizeMode(row?.controlMode);
  const status = normalizeStatus(row?.reportedStatus || row?.status);

  if (!row) {
    return (
      <Alert severity="info">Select an equipment card to view live state and PLC-advertised operations.</Alert>
    );
  }

  return (
    <Box>
      <Typography variant="h6" fontWeight={700}>
        {row.name || row.equipmentName || row.equipment}
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
        ID {row.equipment} · Type {row.type || row.equipmentType || '—'} · Device {row.deviceUid}
      </Typography>
      <Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap sx={{ mb: 2 }}>
        <Chip size="small" label={`Mode ${mode}`} />
        {status !== 'UNKNOWN' ? <StatusBadge status={status} /> : <Chip size="small" label="UNKNOWN" />}
        {row.capabilityVersion != null && (
          <Chip size="small" variant="outlined" label={`Capability v${row.capabilityVersion}`} />
        )}
        {row.inventoryVersion != null && (
          <Chip size="small" variant="outlined" label={`Inventory v${row.inventoryVersion}`} />
        )}
        {row.present === false && <Chip size="small" color="warning" label="Not in latest FULL inventory" />}
      </Stack>

      <Typography variant="subtitle2">Live parameters</Typography>
      {params.length === 0 ? (
        <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>No parameters in last telemetry.</Typography>
      ) : (
        <Table size="small" sx={{ mb: 2 }}>
          <TableHead>
            <TableRow>
              <TableCell>Key</TableCell>
              <TableCell>Value</TableCell>
              <TableCell>Unit</TableCell>
              <TableCell>Type</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {params.map((p) => (
              <TableRow key={p.key}>
                <TableCell>{p.key}</TableCell>
                <TableCell>{String(p.value)}</TableCell>
                <TableCell>{p.unit || '—'}</TableCell>
                <TableCell>{p.dataType || '—'}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}

      <Typography variant="caption" color="text.secondary" display="block" sx={{ mb: 2 }}>
        Last telemetry: {row.lastTelemetryAt || row.reportedAt || '—'}
      </Typography>

      <Divider sx={{ my: 2 }} />
      <Typography variant="subtitle2" sx={{ mb: 1 }}>Advertised operations</Typography>
      {ops.length === 0 ? (
        <Alert severity="warning" sx={{ mb: 2 }}>
          No supported operations discovered yet. Wait for a PLC DISCOVERY message for this equipment.
        </Alert>
      ) : (
        <>
          <TextField
            select
            fullWidth
            size="small"
            label="Operation"
            value={selectedOpId}
            onChange={(e) => setSelectedOpId(e.target.value)}
            sx={{ mb: 1 }}
          >
            <MenuItem value="">Select…</MenuItem>
            {ops.map((op) => (
              <MenuItem key={op.id} value={op.id}>{op.label || op.id}</MenuItem>
            ))}
          </TextField>
          {selectedOp && (
            <PlcOperationForm
              operation={selectedOp}
              equipmentName={row.name || row.equipment}
              submitting={submitting}
              onSubmit={onSendOperation}
            />
          )}
        </>
      )}

      <Divider sx={{ my: 2 }} />
      <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
        <Typography variant="subtitle2">Recent commands</Typography>
        {onRefreshHistory && (
          <Button size="small" onClick={onRefreshHistory}>Refresh</Button>
        )}
      </Stack>
      {commands.length === 0 ? (
        <Typography variant="body2" color="text.secondary">No commands recorded for this equipment yet.</Typography>
      ) : (
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>When</TableCell>
              <TableCell>Operation</TableCell>
              <TableCell>State</TableCell>
              <TableCell>Error</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {commands.map((c) => (
              <TableRow key={c.commandId || c.id || c.messageId}>
                <TableCell>{c.createdAt || '—'}</TableCell>
                <TableCell>{c.operationId || c.requestedStatus || c.commandId}</TableCell>
                <TableCell><PlcCommandStateChip state={c.commandState} /></TableCell>
                <TableCell>{c.publishError || c.errorMessage || '—'}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}
    </Box>
  );
}
