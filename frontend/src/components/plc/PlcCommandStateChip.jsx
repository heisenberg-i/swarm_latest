// PURPOSE: Display PLC command lifecycle without implying physical state change.
import { Chip } from '@mui/material';
import { commandStateLabel } from '../../utils/plcEquipment';

const TONE = {
  SUBMITTED: 'info',
  PUBLISHED: 'info',
  ACCEPTED: 'info',
  EXECUTED: 'success',
  ACKNOWLEDGED: 'success',
  REJECTED: 'error',
  FAILED: 'error',
  PUBLISH_FAILED: 'error',
  TIMED_OUT: 'warning',
};

export default function PlcCommandStateChip({ state, size = 'small' }) {
  const key = String(state || '').toUpperCase();
  return (
    <Chip
      size={size}
      color={TONE[key] || 'default'}
      label={commandStateLabel(state)}
      variant={key ? 'filled' : 'outlined'}
    />
  );
}
