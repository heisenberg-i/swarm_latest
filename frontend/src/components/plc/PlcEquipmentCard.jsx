// PURPOSE: Dynamic card for one discovered PLC equipment item.
import {
  Card, CardActionArea, CardContent, Chip, Stack, Typography, Box,
} from '@mui/material';
import StatusBadge from '../common/StatusBadge';
import {
  flattenParameters, isStale, normalizeMode, normalizeStatus,
} from '../../utils/plcEquipment';

export default function PlcEquipmentCard({ row, selected, onSelect }) {
  const name = row.name || row.equipmentName || row.equipment;
  const type = row.type || row.equipmentType || '—';
  const mode = normalizeMode(row.controlMode);
  const status = normalizeStatus(row.reportedStatus || row.status);
  const stale = isStale(row);
  const params = flattenParameters(row.parameters).slice(0, 4);
  const updated = row.lastTelemetryAt || row.reportedAt || row.updatedAt || '—';

  return (
    <Card
      variant="outlined"
      sx={{
        height: '100%',
        borderColor: selected ? 'primary.main' : 'divider',
        borderWidth: selected ? 2 : 1,
        opacity: row.present === false ? 0.55 : 1,
      }}
    >
      <CardActionArea onClick={() => onSelect?.(row)} sx={{ height: '100%', alignItems: 'stretch' }}>
        <CardContent>
          <Stack direction="row" justifyContent="space-between" spacing={1} alignItems="flex-start">
            <Box>
              <Typography variant="subtitle1" fontWeight={700} noWrap>{name}</Typography>
              <Typography variant="caption" color="text.secondary" display="block">
                {row.equipment} · {type}
              </Typography>
            </Box>
            <Stack direction="row" spacing={0.5} flexWrap="wrap" useFlexGap justifyContent="flex-end">
              {stale && <Chip size="small" color="warning" label="Stale" />}
              {row.present === false && <Chip size="small" label="Not present" />}
            </Stack>
          </Stack>
          <Stack direction="row" spacing={0.75} sx={{ mt: 1.5 }} flexWrap="wrap" useFlexGap>
            <Chip size="small" variant="outlined" label={`Mode ${mode}`} />
            {status !== 'UNKNOWN'
              ? <StatusBadge status={status} />
              : <Chip size="small" label="UNKNOWN" />}
          </Stack>
          <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 1 }}>
            {row.deviceName || row.deviceUid} · {row.plantName || `Plant ${row.plantId}`}
          </Typography>
          {params.length > 0 && (
            <Stack spacing={0.25} sx={{ mt: 1 }}>
              {params.map((p) => (
                <Typography key={p.key} variant="caption" sx={{ fontFamily: 'IBM Plex Mono, monospace' }}>
                  {p.key}: {String(p.value)}{p.unit ? ` ${p.unit}` : ''}
                </Typography>
              ))}
            </Stack>
          )}
          <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 1 }}>
            Updated {updated}
          </Typography>
          {row.pendingStatus && (
            <Typography variant="caption" color="warning.main" display="block" sx={{ mt: 0.5 }}>
              Pending command → {row.pendingStatus}
            </Typography>
          )}
          {row.lastCommandError && (
            <Typography variant="caption" color="error" display="block">
              {row.lastCommandError}
            </Typography>
          )}
        </CardContent>
      </CardActionArea>
    </Card>
  );
}
