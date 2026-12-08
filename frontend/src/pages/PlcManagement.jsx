// PURPOSE: Discovery-driven PLC dashboard — equipment and operations come from the PLC, not SWARM CRUD.
import { useEffect, useMemo, useState } from 'react';
import {
  Alert, Box, Card, CardContent, Grid, MenuItem, Pagination, Stack, TextField, Typography,
} from '@mui/material';
import { plantAPI, plcAPI } from '../services/api';
import PageHeader from '../components/common/PageHeader';
import LoadingSkeleton from '../components/common/LoadingSkeleton';
import ErrorState from '../components/common/ErrorState';
import EmptyState from '../components/common/EmptyState';
import PlcDashboardStats from '../components/plc/PlcDashboardStats';
import PlcEquipmentCard from '../components/plc/PlcEquipmentCard';
import PlcEquipmentDetail from '../components/plc/PlcEquipmentDetail';
import PlcCommandStateChip from '../components/plc/PlcCommandStateChip';
import PlcPayloadConfigPanel from '../components/plc/PlcPayloadConfigPanel';
import { filterEquipment } from '../utils/plcEquipment';

const PAGE_SIZE = 24;

export default function PlcManagement() {
  const [plants, setPlants] = useState([]);
  const [rows, setRows] = useState([]);
  const [plantId, setPlantId] = useState('');
  const [query, setQuery] = useState('');
  const [modeFilter, setModeFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [page, setPage] = useState(1);
  const [selectedKey, setSelectedKey] = useState('');
  const [history, setHistory] = useState([]);
  const [error, setError] = useState('');
  const [info, setInfo] = useState('');
  const [lastCommand, setLastCommand] = useState(null);
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);

  const enabledPlants = useMemo(() => (plants || []).filter((p) => p.plcEnabled), [plants]);

  const filtered = useMemo(
    () => filterEquipment(rows, { query, mode: modeFilter, status: statusFilter, presentOnly: false }),
    [rows, query, modeFilter, statusFilter],
  );

  const pageCount = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE));
  const pageRows = filtered.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE);

  const selected = useMemo(
    () => rows.find((r) => `${r.deviceId}:${r.equipment}` === selectedKey) || null,
    [rows, selectedKey],
  );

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

  const loadHistory = (row) => {
    if (!row?.deviceId || !row?.equipment) {
      setHistory([]);
      return;
    }
    plcAPI.listCommands({
      plantId: row.plantId,
      deviceId: row.deviceId,
      equipment: row.equipment,
      limit: 20,
    })
      .then(({ data }) => setHistory(data.data || []))
      .catch(() => setHistory([]));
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

  useEffect(() => {
    setPage(1);
  }, [query, modeFilter, statusFilter, plantId]);

  useEffect(() => {
    if (selected) loadHistory(selected);
  }, [selectedKey]);

  const sendOperation = async (operation, parameters) => {
    if (!selected) return;
    setSubmitting(true);
    setError('');
    setInfo('');
    try {
      const { data } = await plcAPI.sendCommand({
        plantId: selected.plantId,
        deviceId: selected.deviceId,
        equipment: selected.equipment,
        operationId: operation.id,
        commandId: operation.id,
        parameters,
        payload: parameters,
      });
      const result = data.data;
      setLastCommand(result);
      setInfo(data.message || 'Command submitted. Actual equipment state updates only from PLC confirmation.');
      const refreshed = await plcAPI.listEquipment(plantId || undefined);
      setRows(refreshed.data.data || []);
      loadHistory(selected);
    } catch (e) {
      setError(e.response?.data?.message || 'Failed to send PLC command');
    } finally {
      setSubmitting(false);
    }
  };

  if (loading && rows.length === 0 && plants.length === 0) return <LoadingSkeleton />;
  if (error && rows.length === 0 && !loading) {
    return (
      <Box>
        <PageHeader title="PLC" subtitle="Discover and control equipment advertised by the PLC." />
        <ErrorState message={error} onRetry={load} />
      </Box>
    );
  }
  if (!loading && enabledPlants.length === 0) {
    return (
      <Box>
        <PageHeader title="PLC" subtitle="Enable PLC per plant in Main Control before managing equipment." />
        <EmptyState
          title="PLC is disabled"
          description="Super Admin can enable PLC on Main Control. Disabling PLC does not stop field equipment."
        />
      </Box>
    );
  }

  return (
    <Box>
      <PageHeader
        eyebrow="Control"
        title="PLC equipment"
        subtitle="Equipment identity, modes, parameters, and operations are discovered from the PLC. Displayed state is confirmed PLC data only — never the button click."
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError('')}>{error}</Alert>}
      {info && <Alert severity="info" sx={{ mb: 2 }} onClose={() => setInfo('')}>{info}</Alert>}
      {lastCommand && (
        <Alert severity="success" sx={{ mb: 2 }} onClose={() => setLastCommand(null)} icon={false}>
          <Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap" useFlexGap>
            <Typography variant="body2">Last command:</Typography>
            <PlcCommandStateChip state={lastCommand.commandState} />
            <Typography variant="body2" color="text.secondary">
              {lastCommand.operationId || lastCommand.requestedStatus} · message {lastCommand.messageId}
              {lastCommand.publishError ? ` · ${lastCommand.publishError}` : ''}
            </Typography>
          </Stack>
        </Alert>
      )}

      <PlcDashboardStats rows={rows} />

      <Box sx={{ mb: 2 }}>
        <PlcPayloadConfigPanel
          compact
          deviceId={selected?.deviceId}
          deviceUid={selected?.deviceUid || 'PLC-DEVICE'}
          plantId={selected?.plantId || plantId || undefined}
        />
      </Box>

      <Stack direction={{ xs: 'column', md: 'row' }} spacing={1.5} sx={{ mb: 2 }} flexWrap="wrap" useFlexGap>
        <TextField
          select size="small" label="Plant" value={plantId}
          onChange={(e) => setPlantId(e.target.value)}
          sx={{ minWidth: 220 }}
        >
          <MenuItem value="">All enabled plants</MenuItem>
          {enabledPlants.map((p) => (
            <MenuItem key={p.plantId} value={p.plantId}>{p.plantName}</MenuItem>
          ))}
        </TextField>
        <TextField
          size="small" label="Search" value={query}
          onChange={(e) => setQuery(e.target.value)}
          sx={{ minWidth: 220 }}
        />
        <TextField
          select size="small" label="Mode" value={modeFilter}
          onChange={(e) => setModeFilter(e.target.value)}
          sx={{ minWidth: 140 }}
        >
          <MenuItem value="">All modes</MenuItem>
          <MenuItem value="AUTO">AUTO</MenuItem>
          <MenuItem value="MANUAL">MANUAL</MenuItem>
          <MenuItem value="UNKNOWN">UNKNOWN</MenuItem>
        </TextField>
        <TextField
          select size="small" label="Status" value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
          sx={{ minWidth: 140 }}
        >
          <MenuItem value="">All statuses</MenuItem>
          <MenuItem value="RUNNING">RUNNING</MenuItem>
          <MenuItem value="STOPPED">STOPPED</MenuItem>
          <MenuItem value="OFF">OFF</MenuItem>
          <MenuItem value="FAULT">FAULT</MenuItem>
          <MenuItem value="IDLE">IDLE</MenuItem>
          <MenuItem value="UNKNOWN">UNKNOWN</MenuItem>
        </TextField>
      </Stack>

      <Grid container spacing={2}>
        <Grid item xs={12} lg={7}>
          {pageRows.length === 0 ? (
            <Card>
              <CardContent>
                <Typography color="text.secondary">
                  No PLC equipment discovered yet. Register a PLC device, enable the plant, and publish a DISCOVERY (or legacy status) message from the gateway.
                </Typography>
              </CardContent>
            </Card>
          ) : (
            <>
              <Grid container spacing={1.5}>
                {pageRows.map((row) => {
                  const key = `${row.deviceId}:${row.equipment}`;
                  return (
                    <Grid item xs={12} sm={6} key={key}>
                      <PlcEquipmentCard
                        row={row}
                        selected={selectedKey === key}
                        onSelect={(r) => setSelectedKey(`${r.deviceId}:${r.equipment}`)}
                      />
                    </Grid>
                  );
                })}
              </Grid>
              {pageCount > 1 && (
                <Stack alignItems="center" sx={{ mt: 2 }}>
                  <Pagination
                    count={pageCount}
                    page={page}
                    onChange={(_, p) => setPage(p)}
                    color="primary"
                  />
                </Stack>
              )}
            </>
          )}
        </Grid>
        <Grid item xs={12} lg={5}>
          <Card>
            <CardContent>
              <PlcEquipmentDetail
                row={selected}
                commands={history}
                submitting={submitting}
                onSendOperation={sendOperation}
                onRefreshHistory={() => loadHistory(selected)}
              />
            </CardContent>
          </Card>
        </Grid>
      </Grid>
    </Box>
  );
}
