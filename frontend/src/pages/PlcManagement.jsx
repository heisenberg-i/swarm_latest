// PURPOSE: Super Admin PLC equipment list and schema-driven MQTT control.
import { useEffect, useMemo, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, MenuItem, Stack, Table, TableBody, TableCell,
  TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import { plantAPI, plcAPI } from '../services/api';
import PageHeader from '../components/common/PageHeader';
import LoadingSkeleton from '../components/common/LoadingSkeleton';
import ErrorState from '../components/common/ErrorState';
import EmptyState from '../components/common/EmptyState';
import StatusBadge from '../components/common/StatusBadge';

export default function PlcManagement() {
  const [plants, setPlants] = useState([]);
  const [rows, setRows] = useState([]);
  const [plantId, setPlantId] = useState('');
  const [error, setError] = useState('');
  const [info, setInfo] = useState('');
  const [loading, setLoading] = useState(true);
  const [pendingKey, setPendingKey] = useState('');

  const enabledPlants = useMemo(() => (plants || []).filter((p) => p.plcEnabled), [plants]);

  const load = () => {
    setLoading(true);
    Promise.all([plantAPI.getAll(), plcAPI.listEquipment(plantId || undefined)])
      .then(([plantsRes, eqRes]) => {
        setPlants(plantsRes.data.data || []);
        setRows(eqRes.data.data || []);
        setError('');
      })
      .catch((e) => setError(e.response?.data?.message || 'Failed to load PLC equipment'))
      .finally(() => setLoading(false));
  };

  useEffect(() => { load(); }, [plantId]);

  useEffect(() => {
    const timer = setInterval(() => {
      plcAPI.listEquipment(plantId || undefined)
        .then(({ data }) => setRows(data.data || []))
        .catch(() => {});
    }, 8000);
    return () => clearInterval(timer);
  }, [plantId]);

  const send = async (row, command) => {
    const key = `${row.deviceId}:${row.equipment}:${command.id}`;
    setPendingKey(key);
    setError('');
    setInfo('');
    try {
      const { data } = await plcAPI.sendCommand({
        plantId: row.plantId,
        deviceId: row.deviceId,
        equipment: row.equipment,
        commandId: command.id,
        status: command.payload?.status || command.id,
        payload: command.payload || {},
      });
      const result = data.data;
      setInfo(data.message || (result.published
        ? 'Command published. Reported status waits for device telemetry.'
        : 'Command stored. It was not published to MQTT.'));
      const refreshed = await plcAPI.listEquipment(plantId || undefined);
      setRows(refreshed.data.data || []);
    } catch (e) {
      setError(e.response?.data?.message || 'Failed to send PLC command');
    } finally {
      setPendingKey('');
    }
  };

  if (loading && rows.length === 0 && plants.length === 0) return <LoadingSkeleton />;
  if (error && rows.length === 0 && !loading) {
    return (
      <Box>
        <PageHeader title="PLC" subtitle="Monitor and control MQTT PLC equipment." />
        <ErrorState message={error} onRetry={load} />
      </Box>
    );
  }
  if (!loading && enabledPlants.length === 0) {
    return (
      <Box>
        <PageHeader title="PLC" subtitle="Enable PLC per plant in Main Control before managing equipment." />
        <EmptyState title="PLC is disabled" description="Super Admin can enable PLC on Main Control. Disabling PLC does not stop field equipment." />
      </Box>
    );
  }

  return (
    <Box>
      <PageHeader
        eyebrow="Control"
        title="PLC equipment"
        subtitle="Equipment and commands come from each device’s MQTT payload schema. Displayed status is the last reported telemetry, not the button click."
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError('')}>{error}</Alert>}
      {info && <Alert severity="info" sx={{ mb: 2 }} onClose={() => setInfo('')}>{info}</Alert>}

      <TextField
        select
        size="small"
        label="Plant"
        value={plantId}
        onChange={(e) => setPlantId(e.target.value)}
        sx={{ mb: 2, minWidth: 240 }}
      >
        <MenuItem value="">All enabled plants</MenuItem>
        {enabledPlants.map((p) => (
          <MenuItem key={p.plantId} value={p.plantId}>{p.plantName}</MenuItem>
        ))}
      </TextField>

      <Card>
        <CardContent>
          {rows.length === 0 ? (
            <Typography color="text.secondary">
              No PLC equipment yet. Register a PLC device in Control Center, save a telemetry schema, then publish MQTT telemetry.
            </Typography>
          ) : (
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Equipment</TableCell>
                  <TableCell>Reported status</TableCell>
                  <TableCell>Device</TableCell>
                  <TableCell>Plant</TableCell>
                  <TableCell>Pending</TableCell>
                  <TableCell>Last updated</TableCell>
                  <TableCell>Control</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {rows.map((row) => {
                  const commands = row.commands?.length
                    ? row.commands
                    : [{ id: row.reportedStatus === 'ON' ? 'OFF' : 'ON', label: row.reportedStatus === 'ON' ? 'Turn OFF' : 'Turn ON', payload: { status: row.reportedStatus === 'ON' ? 'OFF' : 'ON' } }];
                  const busy = pendingKey.startsWith(`${row.deviceId}:${row.equipment}`) || Boolean(row.pendingStatus);
                  return (
                    <TableRow key={row.id || `${row.deviceId}-${row.equipment}`} hover>
                      <TableCell>
                        <Typography variant="body2" fontWeight={600}>{row.equipment}</Typography>
                        {row.configVersion ? <Typography variant="caption" color="text.secondary">schema v{row.configVersion}</Typography> : null}
                      </TableCell>
                      <TableCell>
                        {row.reportedStatus
                          ? <StatusBadge status={row.reportedStatus} />
                          : <Typography variant="body2" color="text.secondary">Not reported</Typography>}
                      </TableCell>
                      <TableCell>
                        <Typography variant="body2">{row.deviceName || row.deviceUid}</Typography>
                        <Typography variant="caption" color="text.secondary">{row.deviceUid}</Typography>
                        {row.capability && <Chip size="small" sx={{ ml: 0.5 }} label={row.capability} />}
                      </TableCell>
                      <TableCell>{row.plantName}</TableCell>
                      <TableCell>
                        {row.pendingStatus ? (
                          <Box>
                            <StatusBadge status="PENDING" label={`Command ${row.pendingStatus}`} />
                            {row.lastCommandError && (
                              <Typography variant="caption" color="error" display="block">
                                {row.lastCommandError}
                              </Typography>
                            )}
                          </Box>
                        ) : '—'}
                      </TableCell>
                      <TableCell>{row.reportedAt || row.updatedAt || '—'}</TableCell>
                      <TableCell>
                        {row.capability === 'IOT' ? (
                          <Typography variant="caption" color="text.secondary">Monitoring only</Typography>
                        ) : (
                          <Stack direction="row" spacing={0.5} flexWrap="wrap" useFlexGap>
                            {commands.map((command) => (
                              <Button
                                key={command.id}
                                size="small"
                                variant="outlined"
                                disabled={busy}
                                onClick={() => send(row, command)}
                              >
                                {busy ? 'Pending…' : (command.label || command.id)}
                              </Button>
                            ))}
                          </Stack>
                        )}
                      </TableCell>
                    </TableRow>
                  );
                })}
              </TableBody>
            </Table>
          )}
        </CardContent>
      </Card>
    </Box>
  );
}
