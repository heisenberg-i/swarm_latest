// PURPOSE: Build command parameter forms from PLC-advertised operation definitions.
import { useEffect, useMemo, useState } from 'react';
import {
  Alert, Box, Button, Dialog, DialogActions, DialogContent, DialogTitle,
  MenuItem, Stack, TextField, Typography,
} from '@mui/material';

function defaultValue(param) {
  if (param.default !== undefined) return param.default;
  if (param.type === 'boolean') return false;
  if (param.type === 'number' || param.type === 'integer') return '';
  if (param.type === 'enum' && param.values?.length) return param.values[0];
  return '';
}

function validate(params, values) {
  const errors = {};
  for (const p of params || []) {
    const v = values[p.key];
    const empty = v === '' || v === null || v === undefined;
    if (p.required && empty) {
      errors[p.key] = 'Required';
      continue;
    }
    if (empty) continue;
    if (p.type === 'number' || p.type === 'integer') {
      const n = Number(v);
      if (Number.isNaN(n)) errors[p.key] = 'Must be a number';
      else if (p.type === 'integer' && !Number.isInteger(n)) errors[p.key] = 'Must be an integer';
      else if (p.min != null && n < Number(p.min)) errors[p.key] = `Min ${p.min}`;
      else if (p.max != null && n > Number(p.max)) errors[p.key] = `Max ${p.max}`;
    }
    if (p.type === 'enum' && p.values?.length && !p.values.map(String).includes(String(v))) {
      errors[p.key] = 'Invalid value';
    }
    if (p.type === 'string' && p.maxLength != null && String(v).length > p.maxLength) {
      errors[p.key] = `Max length ${p.maxLength}`;
    }
  }
  return errors;
}

export default function PlcOperationForm({
  operation, open, onClose, onSubmit, submitting, equipmentName,
}) {
  const params = useMemo(() => operation?.parameters || [], [operation]);
  const [values, setValues] = useState({});
  const [errors, setErrors] = useState({});
  const [confirmOpen, setConfirmOpen] = useState(false);

  useEffect(() => {
    if (!operation) return;
    const next = {};
    for (const p of operation.parameters || []) {
      next[p.key] = defaultValue(p);
    }
    setValues(next);
    setErrors({});
    setConfirmOpen(false);
  }, [operation]);

  if (!operation) return null;

  const trySubmit = () => {
    const errs = validate(params, values);
    setErrors(errs);
    if (Object.keys(errs).length) return;
    setConfirmOpen(true);
  };

  const confirm = async () => {
    const payload = {};
    for (const p of params) {
      let v = values[p.key];
      if (v === '' || v === undefined) continue;
      if (p.type === 'number') v = Number(v);
      if (p.type === 'integer') v = parseInt(v, 10);
      if (p.type === 'boolean') v = Boolean(v);
      payload[p.key] = v;
    }
    await onSubmit?.(operation, payload);
    setConfirmOpen(false);
  };

  return (
    <>
      <Box sx={{ mt: 2 }}>
        <Typography variant="subtitle1" fontWeight={700}>{operation.label || operation.id}</Typography>
        {operation.description && (
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
            {operation.description}
          </Typography>
        )}
        <Stack spacing={1.5}>
          {params.length === 0 && (
            <Alert severity="info">This operation has no parameters.</Alert>
          )}
          {params.map((p) => {
            if (p.type === 'enum') {
              return (
                <TextField
                  key={p.key}
                  select
                  size="small"
                  fullWidth
                  required={Boolean(p.required)}
                  label={p.label || p.key}
                  value={values[p.key] ?? ''}
                  error={Boolean(errors[p.key])}
                  helperText={errors[p.key] || p.unit || ''}
                  onChange={(e) => setValues((prev) => ({ ...prev, [p.key]: e.target.value }))}
                >
                  {(p.values || []).map((v) => (
                    <MenuItem key={v} value={v}>{v}</MenuItem>
                  ))}
                </TextField>
              );
            }
            if (p.type === 'boolean') {
              return (
                <TextField
                  key={p.key}
                  select
                  size="small"
                  fullWidth
                  required={Boolean(p.required)}
                  label={p.label || p.key}
                  value={String(Boolean(values[p.key]))}
                  error={Boolean(errors[p.key])}
                  helperText={errors[p.key]}
                  onChange={(e) => setValues((prev) => ({ ...prev, [p.key]: e.target.value === 'true' }))}
                >
                  <MenuItem value="true">true</MenuItem>
                  <MenuItem value="false">false</MenuItem>
                </TextField>
              );
            }
            return (
              <TextField
                key={p.key}
                size="small"
                fullWidth
                required={Boolean(p.required)}
                type={p.type === 'number' || p.type === 'integer' ? 'number' : 'text'}
                label={p.label || p.key}
                value={values[p.key] ?? ''}
                error={Boolean(errors[p.key])}
                helperText={errors[p.key] || [p.unit, p.min != null ? `min ${p.min}` : null, p.max != null ? `max ${p.max}` : null].filter(Boolean).join(' · ')}
                onChange={(e) => setValues((prev) => ({ ...prev, [p.key]: e.target.value }))}
              />
            );
          })}
          <Button variant="contained" disabled={submitting} onClick={trySubmit}>
            {submitting ? 'Submitting…' : 'Submit operation'}
          </Button>
        </Stack>
      </Box>

      <Dialog open={confirmOpen} onClose={() => setConfirmOpen(false)}>
        <DialogTitle>Confirm operation</DialogTitle>
        <DialogContent>
          <Typography variant="body2">
            Send <strong>{operation.label || operation.id}</strong> to{' '}
            <strong>{equipmentName}</strong>? The displayed equipment state will change only after
            the PLC confirms the result or sends telemetry.
          </Typography>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setConfirmOpen(false)}>Cancel</Button>
          <Button variant="contained" disabled={submitting} onClick={confirm}>Confirm</Button>
        </DialogActions>
      </Dialog>
    </>
  );
}
