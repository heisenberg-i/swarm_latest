// PURPOSE: Configure dynamic PLC equipment, fields, commands, and preview MQTT JSON.
import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Grid, IconButton, MenuItem, Stack,
  Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import { Add, Delete } from '@mui/icons-material';
import { plcAPI } from '../../services/api';
import JsonPreview from '../common/JsonPreview';

const FIELD_TYPES = ['string', 'enum', 'number', 'integer', 'boolean'];

const emptyEquipment = () => ({
  id: 'equipment-1',
  name: 'Equipment 1',
  type: 'generic',
  fields: [
    { key: 'status', type: 'enum', required: true, values: 'ON,OFF', unit: '', example: 'ON' },
  ],
  commands: [
    { id: 'on', label: 'Turn ON', payload: '{"status":"ON"}' },
    { id: 'off', label: 'Turn OFF', payload: '{"status":"OFF"}' },
  ],
});

function toSchema(equipment) {
  return {
    schemaVersion: 1,
    equipment: equipment.map((eq) => ({
      id: eq.id,
      name: eq.name,
      type: eq.type,
      fields: (eq.fields || []).map((f) => ({
        key: f.key,
        type: f.type,
        required: Boolean(f.required),
        unit: f.unit || undefined,
        values: f.type === 'enum'
          ? String(f.values || '').split(',').map((v) => v.trim()).filter(Boolean)
          : [],
        example: f.example || undefined,
      })),
      commands: (eq.commands || []).map((c) => {
        let payload = {};
        try { payload = c.payload ? JSON.parse(c.payload) : {}; } catch { payload = {}; }
        return { id: c.id, label: c.label, payload };
      }),
    })),
  };
}

function fromSchema(schema) {
  if (!schema?.equipment?.length) return [emptyEquipment()];
  return schema.equipment.map((eq, i) => ({
    id: eq.id || `equipment-${i + 1}`,
    name: eq.name || eq.id,
    type: eq.type || 'generic',
    fields: (eq.fields || []).map((f) => ({
      key: f.key,
      type: f.type || 'string',
      required: Boolean(f.required),
      unit: f.unit || '',
      values: (f.values || []).join(','),
      example: f.example == null ? '' : String(f.example),
    })),
    commands: (eq.commands || []).map((c) => ({
      id: c.id,
      label: c.label || c.id,
      payload: JSON.stringify(c.payload || {}, null, 0),
    })),
  }));
}

export default function PlcPayloadConfigPanel({ deviceId }) {
  const [equipment, setEquipment] = useState([emptyEquipment()]);
  const [preview, setPreview] = useState(null);
  const [messages, setMessages] = useState([]);
  const [error, setError] = useState('');
  const [info, setInfo] = useState('');
  const [saving, setSaving] = useState(false);

  const load = () => {
    plcAPI.getPayloadConfig(deviceId)
      .then(({ data }) => {
        const cfg = data.data;
        setEquipment(fromSchema(cfg.schemaJson));
        setPreview(cfg);
      })
      .catch((e) => setError(e.response?.data?.message || 'Failed to load PLC schema'));
    plcAPI.mqttMessages(deviceId)
      .then(({ data }) => setMessages(data.data || []))
      .catch(() => {});
  };

  useEffect(() => { load(); }, [deviceId]);

  useEffect(() => {
    const timer = setTimeout(() => {
      plcAPI.previewPayload(deviceId, toSchema(equipment))
        .then(({ data }) => setPreview(data.data))
        .catch(() => {});
    }, 400);
    return () => clearTimeout(timer);
  }, [deviceId, equipment]);

  const save = async () => {
    setSaving(true);
    setError('');
    try {
      const { data } = await plcAPI.savePayloadConfig(deviceId, { schemaJson: toSchema(equipment) });
      setPreview(data.data);
      setInfo(`Saved schema version ${data.data.version}`);
      load();
    } catch (e) {
      setError(e.response?.data?.message || 'Failed to save schema');
    } finally {
      setSaving(false);
    }
  };

  const updateEq = (index, patch) => {
    setEquipment((prev) => prev.map((eq, i) => (i === index ? { ...eq, ...patch } : eq)));
  };

  return (
    <Card>
      <CardContent>
        <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 2 }} flexWrap="wrap" gap={1}>
          <Box>
            <Typography variant="h6">PLC telemetry schema</Typography>
            <Typography variant="body2" color="text.secondary">
              Define equipment, fields, and commands. Expected MQTT JSON updates as you edit. Saving creates a new version.
            </Typography>
          </Box>
          <Button variant="contained" onClick={save} disabled={saving}>
            {saving ? 'Saving…' : 'Save schema version'}
          </Button>
        </Stack>
        {preview?.version > 0 && (
          <Chip size="small" label={`Active version ${preview.version}`} sx={{ mb: 2 }} />
        )}
        {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError('')}>{error}</Alert>}
        {info && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setInfo('')}>{info}</Alert>}

        {equipment.map((eq, eqIndex) => (
          <Box key={eqIndex} sx={{ mb: 3, p: 2, border: '1px solid', borderColor: 'divider', borderRadius: 2 }}>
            <Stack direction="row" spacing={1} sx={{ mb: 2 }} flexWrap="wrap">
              <TextField size="small" label="Equipment id" value={eq.id} onChange={(e) => updateEq(eqIndex, { id: e.target.value })} />
              <TextField size="small" label="Name" value={eq.name} onChange={(e) => updateEq(eqIndex, { name: e.target.value })} />
              <TextField size="small" label="Type" value={eq.type} onChange={(e) => updateEq(eqIndex, { type: e.target.value })} />
              <IconButton color="error" onClick={() => setEquipment((prev) => prev.filter((_, i) => i !== eqIndex))} disabled={equipment.length === 1}>
                <Delete />
              </IconButton>
            </Stack>
            <Typography variant="subtitle2" sx={{ mb: 1 }}>Fields</Typography>
            {(eq.fields || []).map((field, fi) => (
              <Grid container spacing={1} key={fi} sx={{ mb: 1 }}>
                <Grid item xs={12} sm={3}>
                  <TextField fullWidth size="small" label="Key" value={field.key} onChange={(e) => {
                    const fields = [...eq.fields];
                    fields[fi] = { ...field, key: e.target.value };
                    updateEq(eqIndex, { fields });
                  }} />
                </Grid>
                <Grid item xs={6} sm={2}>
                  <TextField select fullWidth size="small" label="Type" value={field.type} onChange={(e) => {
                    const fields = [...eq.fields];
                    fields[fi] = { ...field, type: e.target.value };
                    updateEq(eqIndex, { fields });
                  }}>
                    {FIELD_TYPES.map((t) => <MenuItem key={t} value={t}>{t}</MenuItem>)}
                  </TextField>
                </Grid>
                <Grid item xs={6} sm={2}>
                  <TextField fullWidth size="small" label="Unit" value={field.unit} onChange={(e) => {
                    const fields = [...eq.fields];
                    fields[fi] = { ...field, unit: e.target.value };
                    updateEq(eqIndex, { fields });
                  }} />
                </Grid>
                <Grid item xs={12} sm={3}>
                  <TextField fullWidth size="small" label={field.type === 'enum' ? 'Values (comma)' : 'Example'} value={field.type === 'enum' ? field.values : field.example} onChange={(e) => {
                    const fields = [...eq.fields];
                    fields[fi] = field.type === 'enum'
                      ? { ...field, values: e.target.value }
                      : { ...field, example: e.target.value };
                    updateEq(eqIndex, { fields });
                  }} />
                </Grid>
                <Grid item xs={8} sm={1}>
                  <Button size="small" onClick={() => {
                    const fields = [...eq.fields];
                    fields[fi] = { ...field, required: !field.required };
                    updateEq(eqIndex, { fields });
                  }}>{field.required ? 'Required' : 'Optional'}</Button>
                </Grid>
                <Grid item xs={4} sm={1}>
                  <IconButton size="small" onClick={() => updateEq(eqIndex, { fields: eq.fields.filter((_, i) => i !== fi) })}><Delete fontSize="small" /></IconButton>
                </Grid>
              </Grid>
            ))}
            <Button size="small" startIcon={<Add />} onClick={() => updateEq(eqIndex, {
              fields: [...eq.fields, { key: 'field', type: 'string', required: false, values: '', unit: '', example: '' }],
            })}>Add field</Button>

            <Typography variant="subtitle2" sx={{ mt: 2, mb: 1 }}>Commands</Typography>
            {(eq.commands || []).map((cmd, ci) => (
              <Grid container spacing={1} key={ci} sx={{ mb: 1 }}>
                <Grid item xs={12} sm={3}>
                  <TextField fullWidth size="small" label="Command id" value={cmd.id} onChange={(e) => {
                    const commands = [...eq.commands];
                    commands[ci] = { ...cmd, id: e.target.value };
                    updateEq(eqIndex, { commands });
                  }} />
                </Grid>
                <Grid item xs={12} sm={3}>
                  <TextField fullWidth size="small" label="Label" value={cmd.label} onChange={(e) => {
                    const commands = [...eq.commands];
                    commands[ci] = { ...cmd, label: e.target.value };
                    updateEq(eqIndex, { commands });
                  }} />
                </Grid>
                <Grid item xs={12} sm={5}>
                  <TextField fullWidth size="small" label="Payload JSON" value={cmd.payload} onChange={(e) => {
                    const commands = [...eq.commands];
                    commands[ci] = { ...cmd, payload: e.target.value };
                    updateEq(eqIndex, { commands });
                  }} />
                </Grid>
                <Grid item xs={12} sm={1}>
                  <IconButton size="small" onClick={() => updateEq(eqIndex, { commands: eq.commands.filter((_, i) => i !== ci) })}><Delete fontSize="small" /></IconButton>
                </Grid>
              </Grid>
            ))}
            <Button size="small" startIcon={<Add />} onClick={() => updateEq(eqIndex, {
              commands: [...eq.commands, { id: 'command', label: 'Command', payload: '{}' }],
            })}>Add command</Button>
          </Box>
        ))}
        <Button startIcon={<Add />} onClick={() => setEquipment((prev) => [...prev, emptyEquipment()])}>Add equipment</Button>

        <Grid container spacing={2} sx={{ mt: 1 }}>
          <Grid item xs={12} md={6}>
            <JsonPreview title="Expected inbound telemetry" value={preview?.inboundExample} />
          </Grid>
          <Grid item xs={12} md={6}>
            <JsonPreview title="Expected outbound command" value={preview?.outboundExample} />
          </Grid>
        </Grid>

        <Typography variant="subtitle2" sx={{ mt: 3, mb: 1 }}>Recent MQTT messages</Typography>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>When</TableCell>
              <TableCell>Dir</TableCell>
              <TableCell>Valid</TableCell>
              <TableCell>Topic</TableCell>
              <TableCell>Error</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {messages.length === 0 && (
              <TableRow><TableCell colSpan={5}>No MQTT messages logged yet. Requires a live broker and a publishing device.</TableCell></TableRow>
            )}
            {messages.map((row) => (
              <TableRow key={row.id}>
                <TableCell>{row.receivedAt || '—'}</TableCell>
                <TableCell>{row.direction}</TableCell>
                <TableCell>{row.valid ? 'Yes' : 'No'}</TableCell>
                <TableCell sx={{ fontFamily: 'IBM Plex Mono, monospace', fontSize: 12 }}>{row.topic}</TableCell>
                <TableCell>{row.errorDetail || '—'}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </CardContent>
    </Card>
  );
}
