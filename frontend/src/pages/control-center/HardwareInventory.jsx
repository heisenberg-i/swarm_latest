// PURPOSE: SWARM global hardware inventory and manufacturing.
// Restricted to Control Center administrators.

import { useEffect, useMemo, useRef, useState } from 'react';

import {
  Alert,
  Box,
  Button,
  Card,
  CardContent,
  Chip,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  Divider,
  Grid,
  IconButton,
  InputAdornment,
  MenuItem,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  TextField,
  Tooltip,
  Typography,
} from '@mui/material';

import {
  Add,
  Refresh,
  Search,
  Memory,
  PrecisionManufacturing,
  Inventory2,
  CheckCircle,
  AssignmentTurnedIn,
  Block,
  Archive,
  Download,
  Visibility,
  VisibilityOff,
  ContentCopy,
  InfoOutlined,
} from '@mui/icons-material';

import { hardwareAPI } from '../../services/api';
import HardwareQrLabel from '../../components/hardware/HardwareQrLabel';

// =========================================================
// CONSTANTS
// =========================================================

const EMPTY_FORM = {
  deviceType: 'IOT',
  hardwareModel: '',
  chipId: '',
};

const HARDWARE_TYPES = [
  { value: 'IOT', label: 'Data Logger' },
  { value: 'PLC', label: 'PLC Controller' },
];

const HARDWARE_STATUSES = [
  'AVAILABLE',
  'ASSIGNED',
  'SUSPENDED',
  'RETIRED',
];

// =========================================================
// HELPERS
// =========================================================

function typeLabel(type) {
  return HARDWARE_TYPES.find(
    (item) => item.value === type
  )?.label || type || 'Unknown';
}

function statusColor(status) {
  switch (status) {
    case 'AVAILABLE':
      return 'success';

    case 'ASSIGNED':
      return 'primary';

    case 'SUSPENDED':
      return 'warning';

    case 'RETIRED':
      return 'default';

    default:
      return 'default';
  }
}

function formatDate(value) {
  if (!value) return '—';

  const date = new Date(value);

  return Number.isNaN(date.getTime())
    ? '—'
    : date.toLocaleString();
}

function errorMessage(error, fallback) {
  return error.response?.data?.message || fallback;
}

// =========================================================
// SUMMARY CARD
// =========================================================

function SummaryCard({
  title,
  count,
  icon,
  color,
  selected,
  onClick,
}) {
  return (
    <Card
      variant="outlined"
      onClick={onClick}
      sx={{
        height: '100%',
        cursor: 'pointer',
        borderColor: selected
          ? 'primary.main'
          : 'divider',
        bgcolor: selected
          ? 'action.selected'
          : 'background.paper',
        transition: 'background-color 0.15s',
        '&:hover': {
          bgcolor: 'action.hover',
        },
      }}
    >
      <CardContent>
        <Stack
          direction="row"
          alignItems="center"
          spacing={1.5}
        >
          <Box
            sx={{
              color,
              display: 'flex',
              alignItems: 'center',
            }}
          >
            {icon}
          </Box>

          <Box>
            <Typography
              variant="caption"
              color="text.secondary"
            >
              {title}
            </Typography>

            <Typography
              variant="h5"
              fontWeight={700}
            >
              {count}
            </Typography>
          </Box>
        </Stack>
      </CardContent>
    </Card>
  );
}

// =========================================================
// HARDWARE INVENTORY PAGE
// =========================================================

export default function HardwareInventory() {

  const [hardware, setHardware] = useState([]);

  const [loading, setLoading] = useState(true);
  const [registering, setRegistering] = useState(false);

  const [error, setError] = useState('');
  const [formError, setFormError] = useState('');

  const [search, setSearch] = useState('');
  const [typeFilter, setTypeFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');

  const [registerOpen, setRegisterOpen] = useState(false);

  const [form, setForm] = useState({
    ...EMPTY_FORM,
  });

  const [selectedHardware, setSelectedHardware] =
    useState(null);

  const [provisioning, setProvisioning] = useState(null);

  const [showSecret, setShowSecret] = useState(false);

  const [savedCredentials, setSavedCredentials] =
    useState(false);

  const [copied, setCopied] = useState('');

  const registrationLock = useRef(false);

  const loadSequence = useRef(0);

  // =======================================================
  // LOAD HARDWARE
  // =======================================================

  const loadHardware = async () => {

    const requestId = ++loadSequence.current;

    setLoading(true);
    setError('');

    try {

      const { data } = await hardwareAPI.list();

      if (requestId !== loadSequence.current) {
        return;
      }

      setHardware(
        Array.isArray(data.data) ? data.data : []
      );

    } catch (err) {

      if (requestId !== loadSequence.current) {
        return;
      }

      setError(
        errorMessage(
          err,
          'Unable to load hardware inventory.'
        )
      );

    } finally {

      if (requestId === loadSequence.current) {
        setLoading(false);
      }
    }
  };

  useEffect(() => {
    loadHardware();

    return () => {
      loadSequence.current += 1;
    };
  }, []);

  // =======================================================
  // INVENTORY STATISTICS
  // =======================================================

  const statistics = useMemo(() => ({
    total: hardware.length,

    available: hardware.filter(
      (item) => item.status === 'AVAILABLE'
    ).length,

    assigned: hardware.filter(
      (item) => item.status === 'ASSIGNED'
    ).length,

    suspended: hardware.filter(
      (item) => item.status === 'SUSPENDED'
    ).length,

    retired: hardware.filter(
      (item) => item.status === 'RETIRED'
    ).length,

  }), [hardware]);

  // =======================================================
  // SEARCH AND FILTER
  // =======================================================

  const filteredHardware = useMemo(() => {

    const query = search.trim().toLowerCase();

    return hardware.filter((item) => {

      if (
        typeFilter &&
        item.deviceType !== typeFilter
      ) {
        return false;
      }

      if (
        statusFilter &&
        item.status !== statusFilter
      ) {
        return false;
      }

      if (!query) return true;

      return [
        item.deviceUid,
        item.hardwareModel,
        item.chipId,
        item.deviceName,
        item.deviceType,
        item.tenantId,
        item.plantId,
      ].some((value) =>
        String(value || '')
          .toLowerCase()
          .includes(query)
      );

    }).sort((a, b) =>
      String(b.createdAt || '')
        .localeCompare(String(a.createdAt || ''))
    );

  }, [
    hardware,
    search,
    typeFilter,
    statusFilter,
  ]);

  // =======================================================
  // MANUFACTURING DIALOG
  // =======================================================

  const openRegister = () => {

    if (provisioning || registering) return;

    setForm({ ...EMPTY_FORM });
    setFormError('');
    setRegisterOpen(true);
  };

  const closeRegister = () => {

    if (registrationLock.current) return;

    setRegisterOpen(false);
    setFormError('');
  };

  // =======================================================
  // REGISTER NEW PHYSICAL HARDWARE
  // =======================================================

  const registerHardware = async () => {

    if (registrationLock.current) return;

    setFormError('');

    if (
      !HARDWARE_TYPES.some(
        (item) => item.value === form.deviceType
      )
    ) {
      setFormError('Select a valid hardware type.');
      return;
    }

    const chipId = form.chipId.trim();

    const hardwareModel = form.hardwareModel.trim();

    if (chipId.length > 32) {
      setFormError(
        'Chip ID must not exceed 32 characters.'
      );
      return;
    }

    if (hardwareModel.length > 100) {
      setFormError(
        'Hardware model must not exceed 100 characters.'
      );
      return;
    }

    registrationLock.current = true;

    setRegistering(true);

    try {

      const payload = {
        deviceType: form.deviceType,

        hardwareModel: hardwareModel || null,

        chipId: chipId || null,
      };

      const { data } =
        await hardwareAPI.register(payload);

      const result = data.data;

      if (
        !result?.deviceUid ||
        !result?.deviceSecret
      ) {

        setRegisterOpen(false);

        setError(
          'Registration result could not be fully '
          + 'verified. Check the hardware inventory '
          + 'before attempting another registration.'
        );

        return;
      }

      setRegisterOpen(false);

      setProvisioning(result);

      setShowSecret(false);

      setSavedCredentials(false);

      setForm({ ...EMPTY_FORM });

      setFormError('');

      await loadHardware();

    } catch (err) {

      const status = err.response?.status;

      if (!status || status >= 500) {

        setRegisterOpen(false);

        setError(
          'Hardware registration could not be confirmed. '
          + 'Refresh the inventory before retrying. '
          + 'The MQTT client may already have been created.'
        );

      } else {

        setFormError(
          errorMessage(
            err,
            'Hardware registration failed.'
          )
        );
      }

    } finally {

      registrationLock.current = false;

      setRegistering(false);
    }
  };

  // =======================================================
  // COPY TEXT
  // =======================================================

  const copyText = async (value, label) => {

    if (!value) return;

    try {

      await navigator.clipboard.writeText(value);

      setCopied(label);

    } catch {

      setCopied(
        'Clipboard unavailable. Copy the value manually.'
      );
    }
  };

  // =======================================================
  // DOWNLOAD PROVISIONING FILE
  // =======================================================

  const downloadProvisioning = () => {

    if (!provisioning) return;

    const fileData = {

      deviceUid: provisioning.deviceUid,

      deviceType: provisioning.deviceType,

      chipId: provisioning.chipId,

      hardwareModel: provisioning.hardwareModel,

      mqttBrokerHost: provisioning.mqttBrokerHost,

      mqttBrokerPort: provisioning.mqttBrokerPort,

      mqttTls: provisioning.mqttTls,

      mqttAuthUsername: provisioning.mqttAuthUsername,

      deviceSecret: provisioning.deviceSecret,

      mqttTelemetryTopic: provisioning.mqttTelemetryTopic,

      mqttStatusTopic: provisioning.mqttStatusTopic,

      mqttPlcReadTopic: provisioning.mqttPlcReadTopic,

      mqttPlcWriteTopic: provisioning.mqttPlcWriteTopic,

      mqttResponseTopic: provisioning.mqttResponseTopic,

      qrContent: provisioning.deviceUid,
    };

    const blob = new Blob(
      [JSON.stringify(fileData, null, 2)],
      { type: 'application/json' }
    );

    const url = URL.createObjectURL(blob);

    const link = document.createElement('a');

    link.href = url;

    link.download =
      `${provisioning.deviceUid}-provisioning.json`;

    document.body.appendChild(link);

    link.click();

    link.remove();

    window.setTimeout(
      () => URL.revokeObjectURL(url),
      1000
    );
  };

  // =======================================================
  // CLOSE ONE-TIME CREDENTIALS
  // =======================================================

  const closeProvisioning = () => {

    if (!savedCredentials) return;

    setProvisioning(null);

    setShowSecret(false);

    setSavedCredentials(false);

    setCopied('');
  };

  // =======================================================
  // RENDER
  // =======================================================

  return (

    <Box>

      {/* PAGE HEADER */}

      <Stack
        direction={{ xs: 'column', sm: 'row' }}
        alignItems={{ xs: 'stretch', sm: 'center' }}
        justifyContent="space-between"
        spacing={2}
        sx={{ mb: 3 }}
      >

        <Box>

          <Typography
            variant="h5"
            fontWeight={700}
          >
            Hardware Inventory
          </Typography>

          <Typography
            variant="body2"
            color="text.secondary"
          >
            Manufacture, provision and track permanent
            SWARM hardware independently of customer
            installations.
          </Typography>

        </Box>

        <Stack direction="row" spacing={1}>

          <Button
            variant="outlined"
            startIcon={<Refresh />}
            onClick={loadHardware}
            disabled={loading || registering}
          >
            Refresh
          </Button>

          <Button
            variant="contained"
            startIcon={<Add />}
            onClick={openRegister}
            disabled={registering || Boolean(provisioning)}
          >
            Manufacture Hardware
          </Button>

        </Stack>

      </Stack>

      {/* INVENTORY STATISTICS */}

      <Grid container spacing={2} sx={{ mb: 3 }}>

        {[
          {
            title: 'Total Hardware',
            count: statistics.total,
            icon: <Inventory2 fontSize="large" />,
            color: 'primary.main',
            status: '',
          },
          {
            title: 'Available',
            count: statistics.available,
            icon: <CheckCircle fontSize="large" />,
            color: 'success.main',
            status: 'AVAILABLE',
          },
          {
            title: 'Assigned',
            count: statistics.assigned,
            icon: <AssignmentTurnedIn fontSize="large" />,
            color: 'primary.main',
            status: 'ASSIGNED',
          },
          {
            title: 'Suspended',
            count: statistics.suspended,
            icon: <Block fontSize="large" />,
            color: 'warning.main',
            status: 'SUSPENDED',
          },
          {
            title: 'Retired',
            count: statistics.retired,
            icon: <Archive fontSize="large" />,
            color: 'text.secondary',
            status: 'RETIRED',
          },
        ].map((item) => (

          <Grid
            item
            xs={6}
            sm={4}
            md
            key={item.title}
          >

            <SummaryCard

              title={item.title}

              count={item.count}

              icon={item.icon}

              color={item.color}

              selected={statusFilter === item.status}

              onClick={() =>
                setStatusFilter(item.status)
              }

            />

          </Grid>

        ))}

      </Grid>

      {/* SEARCH AND FILTERS */}

      <Card variant="outlined" sx={{ mb: 2 }}>

        <CardContent>

          <Grid container spacing={2}>

            <Grid item xs={12} md={6}>

              <TextField
                fullWidth
                size="small"
                label="Search Hardware"
                placeholder="Device UID, model or name"
                value={search}
                onChange={(e) =>
                  setSearch(e.target.value)
                }
                InputProps={{
                  startAdornment: (
                    <InputAdornment position="start">
                      <Search />
                    </InputAdornment>
                  ),
                }}
              />

            </Grid>

            <Grid item xs={6} md={3}>

              <TextField
                fullWidth
                select
                size="small"
                label="Hardware Type"
                value={typeFilter}
                onChange={(e) =>
                  setTypeFilter(e.target.value)
                }
              >

                <MenuItem value="">
                  All Hardware
                </MenuItem>

                {HARDWARE_TYPES.map((item) => (

                  <MenuItem
                    key={item.value}
                    value={item.value}
                  >
                    {item.label}
                  </MenuItem>

                ))}

              </TextField>

            </Grid>

            <Grid item xs={6} md={3}>

              <TextField
                fullWidth
                select
                size="small"
                label="Inventory Status"
                value={statusFilter}
                onChange={(e) =>
                  setStatusFilter(e.target.value)
                }
              >

                <MenuItem value="">
                  All Statuses
                </MenuItem>

                {HARDWARE_STATUSES.map((status) => (

                  <MenuItem
                    key={status}
                    value={status}
                  >
                    {status}
                  </MenuItem>

                ))}

              </TextField>

            </Grid>

          </Grid>

        </CardContent>

      </Card>

      {/* ERROR MESSAGE */}

      {error && (

        <Alert
          severity="error"
          sx={{ mb: 2 }}
          onClose={() => setError('')}
        >
          {error}
        </Alert>

      )}

      {/* INVENTORY TABLE */}

      <Card variant="outlined">

        <CardContent>

          <Stack
            direction="row"
            justifyContent="space-between"
            alignItems="center"
            sx={{ mb: 2 }}
          >

            <Typography
              variant="subtitle1"
              fontWeight={700}
            >
              Registered Hardware
            </Typography>

            <Typography
              variant="caption"
              color="text.secondary"
            >
              {filteredHardware.length} of
              {' '}
              {hardware.length} devices
            </Typography>

          </Stack>

          {loading && hardware.length === 0 ? (

            <Box sx={{ py: 5, textAlign: 'center' }}>
              <CircularProgress />
            </Box>

          ) : (

            <TableContainer>

              <Table size="small">

                <TableHead>

                  <TableRow>

                    <TableCell>Device UID</TableCell>

                    <TableCell>Hardware Type</TableCell>

                    <TableCell>Model</TableCell>

                    <TableCell>Status</TableCell>

                    <TableCell>Assignment</TableCell>

                    <TableCell>Manufactured</TableCell>

                    <TableCell>Last Seen</TableCell>

                    <TableCell align="right">
                      Actions
                    </TableCell>

                  </TableRow>

                </TableHead>

                <TableBody>

                  {filteredHardware.length === 0 && (

                    <TableRow>

                      <TableCell
                        colSpan={8}
                        align="center"
                        sx={{ py: 4 }}
                      >

                        <Typography color="text.secondary">
                          {error
                            ? 'Inventory could not be loaded.'
                            : 'No matching hardware found.'}
                        </Typography>

                      </TableCell>

                    </TableRow>

                  )}

                  {filteredHardware.map((item) => (

                    <TableRow key={item.id} hover>

                      <TableCell
                        sx={{
                          fontFamily: 'monospace',
                          overflowWrap: 'anywhere',
                          minWidth: 200,
                        }}
                      >

                        {item.deviceUid}

                      </TableCell>

                      <TableCell>

                        <Chip
                          size="small"
                          icon={
                            item.deviceType === 'PLC'
                              ? <PrecisionManufacturing />
                              : <Memory />
                          }
                          label={typeLabel(item.deviceType)}
                          variant="outlined"
                        />

                      </TableCell>

                      <TableCell>
                        {item.hardwareModel || '—'}
                      </TableCell>

                      <TableCell>

                        <Chip
                          size="small"
                          label={item.status}
                          color={statusColor(item.status)}
                        />

                      </TableCell>

                      <TableCell>

                        {item.devicePk ? (

                          <Box>

                            <Typography variant="body2">
                              {item.deviceName || 'Assigned'}
                            </Typography>

                            <Typography
                              variant="caption"
                              color="text.secondary"
                            >
                              Plant ID: {item.plantId ?? '—'}
                            </Typography>

                          </Box>

                        ) : (

                          <Typography
                            variant="caption"
                            color="text.secondary"
                          >
                            Unassigned
                          </Typography>

                        )}

                      </TableCell>

                      <TableCell>
                        {formatDate(item.createdAt)}
                      </TableCell>

                      <TableCell>
                        {formatDate(item.lastSeenAt)}
                      </TableCell>

                      <TableCell align="right">

                        <Tooltip title="Hardware details">

                          <IconButton
                            size="small"
                            onClick={() => {
                              setCopied('');
                              setSelectedHardware(item);
                            }}
                          >
                            <InfoOutlined />
                          </IconButton>

                        </Tooltip>

                      </TableCell>

                    </TableRow>

                  ))}

                </TableBody>

              </Table>

            </TableContainer>

          )}

        </CardContent>

      </Card>

      {/* MANUFACTURE HARDWARE DIALOG */}

      <Dialog

        open={registerOpen}

        onClose={closeRegister}

        disableEscapeKeyDown={registering}

        fullWidth

        maxWidth="sm"

      >

        <DialogTitle>

          Manufacture SWARM Hardware

        </DialogTitle>

        <DialogContent>

          <Stack spacing={2.5} sx={{ mt: 1 }}>

            <Alert severity="info">

              A permanent device UID and unique MQTT
              credentials will be generated automatically.
              No tenant or plant assignment is required.

            </Alert>

            {formError && (

              <Alert severity="error">
                {formError}
              </Alert>

            )}

            <TextField

              fullWidth

              select

              label="Hardware Type"

              value={form.deviceType}

              disabled={registering}

              onChange={(e) =>
                setForm({
                  ...form,
                  deviceType: e.target.value,
                })
              }

            >

              <MenuItem value="IOT">
                Data Logger — IoT Monitoring
              </MenuItem>

              <MenuItem value="PLC">
                PLC Controller — Monitoring and Control
              </MenuItem>

            </TextField>

            <Alert severity="info">

              {form.deviceType === 'IOT'
                ? 'Data Loggers publish sensor telemetry '
                  + 'and hardware status.'
                : 'PLC Controllers are provisioned for '
                  + 'PLC telemetry and command topics. '
                  + 'End-to-end PLC command integration '
                  + 'is still pending.'}

            </Alert>

            <TextField

              fullWidth

              label="Hardware Model"

              placeholder={
                form.deviceType === 'IOT'
                  ? 'ESP32-WROOM-32'
                  : 'SWARM PLC Gateway'
              }

              value={form.hardwareModel}

              disabled={registering}

              inputProps={{ maxLength: 100 }}

              onChange={(e) =>
                setForm({
                  ...form,
                  hardwareModel: e.target.value,
                })
              }

              helperText="Optional manufacturing information"

            />

            <TextField

              fullWidth

              label="Hardware Chip ID"

              value={form.chipId}

              disabled={registering}

              inputProps={{ maxLength: 32 }}

              onChange={(e) =>
                setForm({
                  ...form,
                  chipId: e.target.value,
                })
              }

              helperText={
                'Optional physical chip identifier. '
                + 'Must be unique if provided.'
              }

            />

            <Divider />

            <Typography
              variant="subtitle2"
              fontWeight={700}
            >
              Automatically Generated
            </Typography>

            <Stack
              direction="row"
              flexWrap="wrap"
              gap={1}
            >

              {[
                'Permanent UID',
                'MQTT Username',
                'MQTT Password',
                'Broker ACL',
                'MQTT Topics',
                'QR Content',
              ].map((label) => (

                <Chip
                  key={label}
                  label={label}
                  size="small"
                  color="success"
                  variant="outlined"
                />

              ))}

            </Stack>

          </Stack>

        </DialogContent>

        <DialogActions>

          <Button
            disabled={registering}
            onClick={closeRegister}
          >
            Cancel
          </Button>

          <Button

            variant="contained"

            onClick={registerHardware}

            disabled={registering}

            startIcon={
              registering
                ? <CircularProgress size={18} />
                : <Add />
            }

          >

            {registering
              ? 'Manufacturing...'
              : 'Manufacture Hardware'}

          </Button>

        </DialogActions>

      </Dialog>

      {/* ONE-TIME PROVISIONING CREDENTIALS */}

      <Dialog

        open={Boolean(provisioning)}

        fullWidth

        maxWidth="md"

        disableEscapeKeyDown

      >

        <DialogTitle>

          <Stack
            direction="row"
            alignItems="center"
            spacing={1}
          >

            <CheckCircle color="success" />

            <Box>
              Hardware Manufactured Successfully
            </Box>

          </Stack>

        </DialogTitle>

        <DialogContent>

          {provisioning && (

            <Stack spacing={2} sx={{ mt: 1 }}>

              <Alert severity="warning">

                The MQTT password is displayed only once.
                Download and securely store the provisioning
                file before closing this window.

                Do not share it publicly or commit it to
                GitHub.

              </Alert>

              <Grid container spacing={2}>

                {[
                  ['Device UID', provisioning.deviceUid],

                  ['Hardware Type',
                    typeLabel(provisioning.deviceType)],

                  ['Hardware Model',
                    provisioning.hardwareModel],

                  ['Inventory Status', provisioning.status],

                  ['MQTT Broker',
                    provisioning.mqttBrokerHost],

                  ['MQTT Port',
                    provisioning.mqttBrokerPort],

                  ['TLS',
                    provisioning.mqttTls
                      ? 'Enabled'
                      : 'Disabled'],

                ].map(([label, value]) => (

                  <Grid item xs={12} sm={6} key={label}>

                    <Typography
                      variant="caption"
                      color="text.secondary"
                    >
                      {label}
                    </Typography>

                    <Typography
                      fontWeight={600}
                      sx={{ overflowWrap: 'anywhere' }}
                    >
                      {value || '—'}
                    </Typography>

                  </Grid>

                ))}

              </Grid>

              <Divider />

              <TextField

                fullWidth

                label="MQTT Username"

                value={
                  provisioning.mqttAuthUsername || ''
                }

                InputProps={{

                  readOnly: true,

                  endAdornment: (

                    <InputAdornment position="end">

                      <IconButton
                        title="Copy MQTT username"
                        onClick={() =>
                          copyText(
                            provisioning.mqttAuthUsername,
                            'MQTT username copied'
                          )
                        }
                      >
                        <ContentCopy />
                      </IconButton>

                    </InputAdornment>

                  ),

                }}

              />

              <TextField

                fullWidth

                label="MQTT Password"

                type={showSecret ? 'text' : 'password'}

                value={provisioning.deviceSecret || ''}

                InputProps={{

                  readOnly: true,

                  endAdornment: (

                    <InputAdornment position="end">

                      <IconButton
                        title="Show or hide password"
                        onClick={() =>
                          setShowSecret(!showSecret)
                        }
                      >

                        {showSecret
                          ? <VisibilityOff />
                          : <Visibility />}

                      </IconButton>

                      <IconButton
                        title="Copy MQTT password"
                        onClick={() =>
                          copyText(
                            provisioning.deviceSecret,
                            'MQTT password copied'
                          )
                        }
                      >
                        <ContentCopy />
                      </IconButton>

                    </InputAdornment>

                  ),

                }}

              />

              <Divider />

              <Typography
                variant="subtitle2"
                fontWeight={700}
              >
                MQTT Topics
              </Typography>

              {[
                ['Telemetry',
                  provisioning.mqttTelemetryTopic],

                ['Status',
                  provisioning.mqttStatusTopic],

                ['PLC Read',
                  provisioning.mqttPlcReadTopic],

                ['PLC Command',
                  provisioning.mqttPlcWriteTopic],

                ['PLC Response',
                  provisioning.mqttResponseTopic],

              ].filter(([, value]) => Boolean(value))
                .map(([label, value]) => (

                  <TextField
                    key={label}
                    fullWidth
                    multiline
                    label={label}
                    value={value}
                    InputProps={{ readOnly: true }}
                  />

                ))}

              <Divider />

              <HardwareQrLabel
                deviceUid={provisioning.deviceUid}
                deviceType={provisioning.deviceType}
              />

              <TextField

                fullWidth

                label="Permanent QR Content"

                value={provisioning.deviceUid}

                InputProps={{

                  readOnly: true,

                  endAdornment: (

                    <InputAdornment position="end">

                      <IconButton
                        title="Copy permanent UID"
                        onClick={() =>
                          copyText(
                            provisioning.deviceUid,
                            'Device UID copied'
                          )
                        }
                      >
                        <ContentCopy />
                      </IconButton>

                    </InputAdornment>

                  ),

                }}

                helperText={
                  'QR labels contain only the permanent UID, '
                  + 'never the MQTT password.'
                }

              />

              {copied && (

                <Alert
                  severity="info"
                  onClose={() => setCopied('')}
                >
                  {copied}
                </Alert>

              )}

              <Button

                fullWidth

                variant="contained"

                startIcon={<Download />}

                onClick={downloadProvisioning}

              >
                Download Provisioning JSON
              </Button>

              <Alert severity="info">

                The provisioning file contains sensitive
                credentials. Store it securely and use it
                only to configure the intended hardware.

              </Alert>

              <Button

                variant={
                  savedCredentials ? 'contained' : 'outlined'
                }

                color="success"

                startIcon={<CheckCircle />}

                onClick={() =>
                  setSavedCredentials(!savedCredentials)
                }

              >

                {savedCredentials
                  ? 'Credentials Saved — Confirmed'
                  : 'I Have Securely Saved the Credentials'}

              </Button>

            </Stack>

          )}

        </DialogContent>

        <DialogActions>

          <Button

            variant="contained"

            disabled={!savedCredentials}

            onClick={closeProvisioning}

          >
            Finish
          </Button>

        </DialogActions>

      </Dialog>

      {/* HARDWARE DETAILS DIALOG */}

      <Dialog

        open={Boolean(selectedHardware)}

        fullWidth

        maxWidth="sm"

        onClose={() => {
          setSelectedHardware(null);
          setCopied('');
        }}

      >

        <DialogTitle>

          Hardware Details

        </DialogTitle>

        <DialogContent>

          {selectedHardware && (

            <Stack spacing={2} sx={{ mt: 1 }}>

              <Chip
                label={selectedHardware.status}
                color={statusColor(selectedHardware.status)}
                sx={{ alignSelf: 'flex-start' }}
              />

              {[
                ['Device UID',
                  selectedHardware.deviceUid],

                ['Hardware Type',
                  typeLabel(selectedHardware.deviceType)],

                ['Hardware Model',
                  selectedHardware.hardwareModel],

                ['Chip ID',
                  selectedHardware.chipId],

                ['Device Name',
                  selectedHardware.deviceName],

                ['Tenant ID',
                  selectedHardware.tenantId],

                ['Plant ID',
                  selectedHardware.plantId],

                ['Manufactured',
                  formatDate(selectedHardware.createdAt)],

                ['Assigned At',
                  formatDate(selectedHardware.assignedAt)],

                ['Last Seen',
                  formatDate(selectedHardware.lastSeenAt)],

              ].map(([label, value]) => (

                <Box key={label}>

                  <Typography
                    variant="caption"
                    color="text.secondary"
                  >
                    {label}
                  </Typography>

                  <Typography
                    fontWeight={600}
                    sx={{ overflowWrap: 'anywhere' }}
                  >
                    {value ?? '—'}
                  </Typography>

                </Box>

              ))}

              <Divider />

              <Button

                variant="outlined"

                startIcon={<ContentCopy />}

                onClick={() =>
                  copyText(
                    selectedHardware.deviceUid,
                    'Device UID copied'
                  )
                }

              >
                Copy Permanent UID
              </Button>

              {copied && (

                <Alert severity="info">
                  {copied}
                </Alert>

              )}

              <HardwareQrLabel
                deviceUid={selectedHardware.deviceUid}
                deviceType={selectedHardware.deviceType}
              />

              <Alert severity="info">

                Hardware inventory does not expose
                previously generated MQTT passwords.

              </Alert>

            </Stack>

          )}

        </DialogContent>

        <DialogActions>

          <Button onClick={() => {
            setSelectedHardware(null);
            setCopied('');
          }}>
            Close
          </Button>

        </DialogActions>

      </Dialog>

    </Box>
  );
}
