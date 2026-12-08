// PURPOSE: Short notice that PLC inventory is discovery-driven (no equipment CRUD).
import { Alert, Typography } from '@mui/material';

export default function PlcDiscoveryNotice() {
  return (
    <Alert severity="info">
      <Typography variant="subtitle2" gutterBottom>PLC equipment discovery</Typography>
      <Typography variant="body2">
        Physical equipment is not configured in SWARM. The PLC publishes DISCOVERY and TELEMETRY
        messages using the dedicated PLC payload protocol (not the IoT readings format). Open the
        PLC payload protocol panel or the plant <strong>PLC</strong> page for examples and live equipment.
      </Typography>
    </Alert>
  );
}
