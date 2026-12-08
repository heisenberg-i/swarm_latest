// PURPOSE: Dedicated PLC payload reference — never renders IoT readings examples.
import { useEffect, useMemo, useState } from 'react';
import {
  Alert, Box, Card, CardContent, Chip, Divider, Grid, Stack, Tab, Tabs, Typography,
} from '@mui/material';
import JsonPreview from '../common/JsonPreview';
import { plcAPI } from '../../services/api';
import { buildPlcPayloadExamples, looksLikeIotReadingsPayload, PLC_PROTOCOL_VERSION } from '../../utils/plcPayloadExamples';

function TabPanel({ value, index, children }) {
  if (value !== index) return null;
  return <Box sx={{ pt: 2 }}>{children}</Box>;
}

/**
 * @param {object} props
 * @param {string|number} [props.deviceId] - optional backend device id for topics/API
 * @param {string} [props.deviceUid]
 * @param {string|number} [props.plantId]
 * @param {string} [props.readTopic]
 * @param {string} [props.writeTopic]
 * @param {boolean} [props.compact] - denser layout for embedding in /plc page
 */
export default function PlcPayloadConfigPanel({
  deviceId,
  deviceUid,
  plantId,
  readTopic,
  writeTopic,
  compact = false,
}) {
  const [tab, setTab] = useState(0);
  const [remote, setRemote] = useState(null);
  const [error, setError] = useState('');

  const localExamples = useMemo(
    () => buildPlcPayloadExamples({
      deviceUid,
      plantId,
      readTopic,
      writeTopic,
    }),
    [deviceUid, plantId, readTopic, writeTopic],
  );

  useEffect(() => {
    if (!deviceId) return undefined;
    let cancelled = false;
    plcAPI.getPayloadExamples(deviceId)
      .then(({ data }) => {
        if (cancelled) return;
        const body = data?.data;
        if (!body) return;
        if (looksLikeIotReadingsPayload(body)
          || looksLikeIotReadingsPayload(body.discovery)
          || looksLikeIotReadingsPayload(body.inboundExample)
          || looksLikeIotReadingsPayload(body.telemetry)) {
          setError('Rejected IoT payload shape from API; showing local PLC examples.');
          return;
        }
        setRemote(body);
        setError('');
      })
      .catch(() => {
        if (!cancelled) {
          // Local examples remain authoritative if API unavailable.
        }
      });
    return () => { cancelled = true; };
  }, [deviceId]);

  const examples = remote && remote.discovery ? {
    ...localExamples,
    ...remote,
    discovery: remote.discovery || localExamples.discovery,
    telemetry: remote.telemetry || localExamples.telemetry,
    command: remote.command || localExamples.command,
    commandResult: remote.commandResult || localExamples.commandResult,
    topics: remote.topics || localExamples.topics,
    schemaVersion: remote.schemaVersion || PLC_PROTOCOL_VERSION,
  } : localExamples;

  return (
    <Card variant={compact ? 'outlined' : 'elevation'}>
      <CardContent>
        <Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap" useFlexGap sx={{ mb: 1 }}>
          <Typography variant="h6">PLC payload protocol</Typography>
          <Chip size="small" color="secondary" label={`schemaVersion ${examples.schemaVersion || PLC_PROTOCOL_VERSION}`} />
          <Chip size="small" variant="outlined" label="Not IoT" />
        </Stack>
        <Alert severity="info" sx={{ mb: 2 }}>
          This section documents <strong>PLC-only</strong> MQTT JSON (<code>DISCOVERY</code>,{' '}
          <code>TELEMETRY</code>, <code>COMMAND</code>, <code>COMMAND_RESULT</code>).
          It does not use the IoT <code>readings[]</code> payload. Equipment and operations are
          discovered from the PLC — SWARM does not configure physical inventory.
        </Alert>
        {error && <Alert severity="warning" sx={{ mb: 2 }}>{error}</Alert>}

        <Typography variant="subtitle2" gutterBottom>MQTT topics (PLC)</Typography>
        <Typography variant="body2" sx={{ fontFamily: 'IBM Plex Mono, monospace', mb: 0.5 }}>
          Inbound (PLC → SWARM): {examples.topics?.inbound || '—'}
        </Typography>
        <Typography variant="body2" sx={{ fontFamily: 'IBM Plex Mono, monospace', mb: 2 }}>
          Outbound command (SWARM → PLC): {examples.topics?.outboundCommand || '—'}
        </Typography>

        <Divider sx={{ mb: 1 }} />
        <Tabs
          value={tab}
          onChange={(_, v) => setTab(v)}
          variant="scrollable"
          scrollButtons="auto"
          sx={{ borderBottom: 1, borderColor: 'divider' }}
        >
          <Tab label="DISCOVERY (in)" />
          <Tab label="TELEMETRY (in)" />
          <Tab label="COMMAND (out)" />
          <Tab label="COMMAND_RESULT (in)" />
        </Tabs>

        <TabPanel value={tab} index={0}>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
            PLC → SWARM. Authoritative inventory and <code>supportedOperations</code>. Use{' '}
            <code>inventoryMode: FULL</code> or <code>PARTIAL</code>.
          </Typography>
          <JsonPreview title="PLC DISCOVERY example" value={examples.discovery} />
        </TabPanel>
        <TabPanel value={tab} index={1}>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
            PLC → SWARM. Live <code>controlMode</code>, <code>status</code>, and parameters.
            Partial equipment lists are allowed. Actual UI state updates only from this (or COMMAND_RESULT actualState).
          </Typography>
          <JsonPreview title="PLC TELEMETRY example" value={examples.telemetry} />
        </TabPanel>
        <TabPanel value={tab} index={2}>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
            SWARM → PLC. Published after Super Admin selects an advertised operation. MQTT publish ≠ physical execution.
          </Typography>
          <JsonPreview title="PLC COMMAND example" value={examples.command} />
        </TabPanel>
        <TabPanel value={tab} index={3}>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
            PLC → SWARM. Correlate with <code>inReplyTo</code> = command <code>messageId</code>.
            Results: ACCEPTED, EXECUTED, REJECTED, FAILED.
          </Typography>
          <JsonPreview title="PLC COMMAND_RESULT example" value={examples.commandResult} />
        </TabPanel>

        <Grid container spacing={2} sx={{ mt: 1 }}>
          <Grid item xs={12} md={6}>
            <Typography variant="caption" color="text.secondary">
              Incoming: DISCOVERY, TELEMETRY, COMMAND_RESULT on the PLC read topic (or telemetry topic when messageType is set).
            </Typography>
          </Grid>
          <Grid item xs={12} md={6}>
            <Typography variant="caption" color="text.secondary">
              Outgoing: COMMAND on the PLC write topic (<code>.../plc/command</code>), QoS 1, not retained.
            </Typography>
          </Grid>
        </Grid>
      </CardContent>
    </Card>
  );
}
