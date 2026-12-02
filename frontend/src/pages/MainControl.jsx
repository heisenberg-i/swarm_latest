// PURPOSE: Super Admin Main Control — PLC enablement and read-only IoT MQTT status.
import { useEffect, useState } from 'react';
import {
  Alert, Box, Card, CardContent, Chip, FormControlLabel, Switch, Table, TableBody,
  TableCell, TableHead, TableRow, Typography,
} from '@mui/material';
import { mainControlAPI } from '../services/api';
import PageHeader from '../components/common/PageHeader';
import LoadingSkeleton from '../components/common/LoadingSkeleton';
import ErrorState from '../components/common/ErrorState';
import CopyableId from '../components/common/CopyableId';
import StatusBadge from '../components/common/StatusBadge';

export default function MainControl() {
  const [data, setData] = useState(null);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');
  const [loading, setLoading] = useState(true);
  const [savingId, setSavingId] = useState(null);

  const load = () => {
    mainControlAPI.get()
      .then(({ data: res }) => {
        setData(res.data);
        setError('');
      })
      .catch((e) => setError(e.response?.data?.message || 'Failed to load Main Control'))
      .finally(() => setLoading(false));
  };

  useEffect(() => { load(); }, []);

  const togglePlc = async (plant, enabled) => {
    setSavingId(plant.plantId);
    setError('');
    setSuccess('');
    try {
      await mainControlAPI.setPlantPlc(plant.plantId, enabled);
      setData((prev) => ({
        ...prev,
        plants: (prev.plants || []).map((p) => (
          p.plantId === plant.plantId ? { ...p, plcEnabled: enabled } : p
        )),
      }));
      setSuccess(enabled
        ? `PLC enabled for ${plant.plantName}. Super Admin can open PLC management.`
        : `PLC disabled for ${plant.plantName}. No shutdown command was sent to equipment.`);
    } catch (e) {
      setError(e.response?.data?.message || 'Failed to update PLC');
    } finally {
      setSavingId(null);
    }
  };

  if (loading && !data) return <LoadingSkeleton />;
  if (error && !data) return <ErrorState message={error} onRetry={load} />;

  const iot = data?.iot || {};
  const placeholders = data?.mqttPlaceholders || {};

  return (
    <Box>
      <PageHeader
        title="Main Control"
        subtitle="Enable PLC independently of existing IoT MQTT ingest. Disabling PLC hides management in SWARM and does not command physical equipment."
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError('')}>{error}</Alert>}
      {success && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setSuccess('')}>{success}</Alert>}

      <Card sx={{ mb: 2 }}>
        <CardContent>
          <Typography variant="h6" sx={{ mb: 1 }}>IoT</Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1, maxWidth: 760 }}>
            IoT ingest is controlled by existing MQTT configuration (MQTT_ENABLED and the telemetry
            subscribe topic). SWARM has no separate plant-level IoT kill switch; this panel does not
            change that behaviour.
          </Typography>
          <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap', mb: 2 }}>
            <Chip size="small" color={iot.mqttEnabled ? 'success' : 'default'} label={iot.mqttEnabled ? 'MQTT ENABLED' : 'MQTT DISABLED'} />
            <Chip size="small" color={iot.mqttConfigured ? 'success' : 'default'} label={iot.mqttConfigured ? 'Configured' : 'Not configured'} />
            <Chip size="small" color={iot.mqttConnected ? 'success' : 'warning'} label={iot.mqttConnected ? 'Connected' : 'Disconnected'} />
          </Box>
          <CopyableId label="Broker URL" value={iot.brokerUrl} />
          <CopyableId label="IoT read topic (unchanged)" value={iot.swarmTopicPattern} />
          <CopyableId label="Legacy IoT topic (unchanged)" value={iot.legacyTopicPattern} />
          {iot.lastError && <Alert severity="warning" sx={{ mt: 2 }}>{iot.lastError}</Alert>}
        </CardContent>
      </Card>

      <Card sx={{ mb: 2 }}>
        <CardContent>
          <Typography variant="h6" sx={{ mb: 1 }}>PLC MQTT placeholders</Typography>
          {placeholders.placeholder && (
            <Alert severity="info" sx={{ mb: 2 }}>{placeholders.note}</Alert>
          )}
          <CopyableId label="PLC read topic" value={placeholders.plcReadTopic} />
          <CopyableId label="PLC write topic template" value={placeholders.plcWriteTopicTemplate} />
        </CardContent>
      </Card>

      <Card>
        <CardContent>
          <Typography variant="h6" sx={{ mb: 1 }}>PLC enablement</Typography>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Plant</TableCell>
                <TableCell>PLC</TableCell>
                <TableCell>Equipment records</TableCell>
                <TableCell align="right">Enable / Disable</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {(data?.plants || []).length === 0 && (
                <TableRow><TableCell colSpan={4}>No plants assigned to this Super Admin.</TableCell></TableRow>
              )}
              {(data?.plants || []).map((p) => (
                <TableRow key={p.plantId} hover>
                  <TableCell>{p.plantName}</TableCell>
                  <TableCell>
                    <StatusBadge status={p.plcEnabled ? 'ENABLED' : 'DISABLED'} />
                  </TableCell>
                  <TableCell>{p.plcEquipmentCount}</TableCell>
                  <TableCell align="right">
                    <FormControlLabel
                      control={(
                        <Switch
                          checked={Boolean(p.plcEnabled)}
                          disabled={savingId === p.plantId}
                          onChange={(e) => togglePlc(p, e.target.checked)}
                        />
                      )}
                      label={p.plcEnabled ? 'ENABLED' : 'DISABLED'}
                    />
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </CardContent>
      </Card>
    </Box>
  );
}
