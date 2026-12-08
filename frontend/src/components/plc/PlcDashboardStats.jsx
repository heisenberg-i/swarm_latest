// PURPOSE: Aggregate PLC dashboard counters from discovered equipment (payload-driven).
import { Card, CardContent, Grid, Typography } from '@mui/material';
import { computePlcStats } from '../../utils/plcEquipment';

function Stat({ label, value }) {
  return (
    <Card variant="outlined" sx={{ height: '100%' }}>
      <CardContent sx={{ py: 1.5, '&:last-child': { pb: 1.5 } }}>
        <Typography variant="caption" color="text.secondary">{label}</Typography>
        <Typography variant="h5" fontWeight={700}>{value}</Typography>
      </CardContent>
    </Card>
  );
}

export default function PlcDashboardStats({ rows }) {
  const stats = computePlcStats(rows);
  return (
    <Grid container spacing={1.5} sx={{ mb: 2 }}>
      <Grid item xs={6} sm={4} md={2}><Stat label="Equipment" value={stats.total} /></Grid>
      <Grid item xs={6} sm={4} md={2}><Stat label="PLC devices" value={stats.deviceCount} /></Grid>
      <Grid item xs={6} sm={4} md={2}><Stat label="AUTO" value={stats.auto} /></Grid>
      <Grid item xs={6} sm={4} md={2}><Stat label="MANUAL" value={stats.manual} /></Grid>
      <Grid item xs={6} sm={4} md={2}><Stat label="Other / unknown mode" value={stats.otherMode + stats.unknownMode} /></Grid>
      <Grid item xs={6} sm={4} md={2}><Stat label="RUNNING" value={stats.running} /></Grid>
      <Grid item xs={6} sm={4} md={2}><Stat label="STOPPED / OFF" value={stats.stoppedOff} /></Grid>
      <Grid item xs={6} sm={4} md={2}><Stat label="FAULT" value={stats.fault} /></Grid>
      <Grid item xs={6} sm={4} md={2}><Stat label="Stale / offline" value={stats.stale} /></Grid>
    </Grid>
  );
}
