// PURPOSE: SWARM hardware commissioning dashboard.
// Accessible to authorized Technicians and Super Admins.

import {
  useState,
  useEffect,
  useMemo,
} from 'react';

import {
  Box,
  Container,
  Typography,
  Card,
  CardContent,
  Grid,
  Stack,
  TextField,
  Button,
  MenuItem,
  Chip,
  Alert,
  Divider,
  CircularProgress,
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
} from '@mui/material';

import {
  Search,
  QrCode2,
  Memory,
  PrecisionManufacturing,
  CheckCircle,
  Engineering,
  Business,
  Factory,
  Refresh,
  ArrowForward,
  VerifiedUser,
  Sensors,
} from '@mui/icons-material';

import { useAuth } from '../context/AuthContext';

import HardwareQrScanner from
  '../components/hardware/HardwareQrScanner';

import {
  technicianAPI,
} from '../services/api';

// =========================================================
// HELPERS
// =========================================================

const normalizeUid = (value) =>
  String(value || '').trim().toUpperCase();

const hardwareTypeLabel = (type) => {

  if (type === 'IOT') {
    return 'Data Logger';
  }

  if (type === 'PLC') {
    return 'PLC Controller';
  }

  return type || 'Unknown';
};

const formatDate = (value) => {

  if (!value) return 'Not recorded';

  const date = new Date(value);

  return Number.isNaN(date.getTime())
    ? 'Not recorded'
    : date.toLocaleString();
};

const errorMessage = (error, fallback) =>
  error.response?.data?.message || fallback;

// =========================================================
// TECHNICIAN DASHBOARD
// =========================================================

export default function TechnicianDashboard() {

  const { user } = useAuth();

  const [plants, setPlants] = useState([]);

  const [deviceUid, setDeviceUid] = useState('');

  const [scannerOpen, setScannerOpen] = useState(false);

  const [hardware, setHardware] = useState(null);

  const [tenantId, setTenantId] = useState('');

  const [plantId, setPlantId] = useState('');

  const [deviceName, setDeviceName] = useState('');

  const [loadingPlants, setLoadingPlants] = useState(true);

  const [lookingUp, setLookingUp] = useState(false);

  const [assigning, setAssigning] = useState(false);

  const [confirmOpen, setConfirmOpen] = useState(false);

  const [commissioned, setCommissioned] = useState(null);

  const [error, setError] = useState('');

  // =======================================================
  // AUTHORIZED TENANTS
  // =======================================================

  const tenants = useMemo(() => {

    const result = new Map();

    plants.forEach((plant) => {

      result.set(plant.tenantId, {

        tenantId: plant.tenantId,

        tenantName: plant.tenantName,

      });
    });

    return [...result.values()];

  }, [plants]);

  // =======================================================
  // FILTER AUTHORIZED PLANTS
  // =======================================================

  const availablePlants = useMemo(() => {

    return plants.filter(
      (plant) =>
        String(plant.tenantId) === String(tenantId)
    );

  }, [plants, tenantId]);

  const selectedTenant = tenants.find(
    (tenant) =>
      String(tenant.tenantId) === String(tenantId)
  );

  const selectedPlant = availablePlants.find(
    (plant) =>
      String(plant.plantId) === String(plantId)
  );

  // =======================================================
  // LOAD AUTHORIZED PLANTS
  // =======================================================

  const loadPlants = async () => {

    setLoadingPlants(true);
    setError('');

    try {

      const { data } = await technicianAPI.listPlants();

      const authorizedPlants = data.data || [];

      setPlants(authorizedPlants);

      const tenantIds = [
        ...new Set(
          authorizedPlants.map(
            (plant) => plant.tenantId
          )
        ),
      ];

      if (tenantIds.length === 1) {

        setTenantId(tenantIds[0]);

        const tenantPlants = authorizedPlants.filter(
          (plant) => plant.tenantId === tenantIds[0]
        );

        setPlantId(
          tenantPlants.length === 1
            ? String(tenantPlants[0].plantId)
            : ''
        );

      } else {

        setTenantId('');
        setPlantId('');
      }

    } catch (err) {

      setPlants([]);
      setTenantId('');
      setPlantId('');

      setError(
        errorMessage(
          err,
          'Unable to load authorized plants.'
        )
      );

    } finally {

      setLoadingPlants(false);
    }
  };

  useEffect(() => {

    loadPlants();

  }, []);

  // =======================================================
  // RESET COMMISSIONING FORM
  // =======================================================

  const resetCommissioning = () => {

    setDeviceUid('');
    setHardware(null);
    setDeviceName('');
    setCommissioned(null);
    setConfirmOpen(false);
    setError('');
  };

  // =======================================================
  // HARDWARE LOOKUP
  // =======================================================

  const lookupHardware = async (scannedUid) => {

    if (lookingUp || assigning) return;

    const uid = normalizeUid(
      typeof scannedUid === 'string'
        ? scannedUid
        : deviceUid
    );

    setDeviceUid(uid);

    setError('');
    setHardware(null);
    setCommissioned(null);
    setDeviceName('');

    if (!uid) {

      setError('Enter a SWARM hardware UID.');
      return;
    }

    if (!/^[A-Z0-9_-]{1,64}$/.test(uid)) {

      setError('Invalid hardware UID.');
      return;
    }

    setLookingUp(true);

    try {

      const { data } =
        await technicianAPI.lookupHardware(uid);

      const result = data.data;

      if (!result) {

        setError('Hardware details are unavailable.');
        return;
      }

      if (result.status !== 'AVAILABLE') {

        setError(
          'This hardware is not available for commissioning.'
        );

        return;
      }

      setDeviceUid(result.deviceUid);

      setHardware(result);

      setDeviceName(
        hardwareTypeLabel(result.deviceType)
        + ' - '
        + result.deviceUid.slice(-8)
      );

    } catch (err) {

      setError(
        errorMessage(
          err,
          'Unable to verify hardware UID.'
        )
      );

    } finally {

      setLookingUp(false);
    }
  };

  // =======================================================
  // TENANT SELECTION
  // =======================================================

  const handleTenantChange = (event) => {

    const value = event.target.value;

    setTenantId(value);

    const matchingPlants = plants.filter(
      (plant) =>
        String(plant.tenantId) === String(value)
    );

    setPlantId(
      matchingPlants.length === 1
        ? String(matchingPlants[0].plantId)
        : ''
    );
  };

  // =======================================================
  // VALIDATE COMMISSIONING
  // =======================================================

  const openConfirmation = () => {

    setError('');

    if (!hardware) {

      setError('Verify hardware before commissioning.');
      return;
    }

    if (hardware.status !== 'AVAILABLE') {

      setError('Hardware is not available.');
      return;
    }

    if (!selectedTenant || !selectedPlant) {

      setError('Select an authorized tenant and plant.');
      return;
    }

    if (!deviceName.trim()) {

      setError('Enter a device display name.');
      return;
    }

    if (deviceName.trim().length > 128) {

      setError('Device name is too long.');
      return;
    }

    setConfirmOpen(true);
  };

  // =======================================================
  // COMMISSION HARDWARE
  // =======================================================

  const commissionHardware = async () => {

    if (assigning) return;

    if (!hardware || !selectedTenant || !selectedPlant) {

      setConfirmOpen(false);

      setError(
        'Hardware and authorized plant are required.'
      );

      return;
    }

    setAssigning(true);
    setError('');

    try {

      const payload = {

        deviceUid: hardware.deviceUid,

        tenantId: selectedTenant.tenantId,

        plantId: Number(selectedPlant.plantId),

        deviceName: deviceName.trim(),

      };

      const { data } =
        await technicianAPI.assignHardware(payload);

      const result = data.data;

      if (result?.status !== 'ASSIGNED') {

        throw new Error(
          'Commissioning result could not be verified.'
        );
      }

      setCommissioned({

        ...result,

        tenantName: selectedTenant.tenantName,

        plantName: selectedPlant.plantName,

      });

      setHardware(null);
      setConfirmOpen(false);

    } catch (err) {

      setConfirmOpen(false);

      setError(
        errorMessage(
          err,
          'Commissioning could not be confirmed. '
          + 'Verify the hardware status before retrying.'
        )
      );

      setHardware(null);

    } finally {

      setAssigning(false);
    }
  };

  // =======================================================
  // RENDER
  // =======================================================

  return (

    <Container
      maxWidth="lg"
      sx={{ py: { xs: 2, md: 4 } }}
    >

      {/* PAGE HEADER */}

      <Stack
        direction={{ xs: 'column', sm: 'row' }}
        justifyContent="space-between"
        alignItems={{ xs: 'flex-start', sm: 'center' }}
        spacing={2}
        sx={{ mb: 3 }}
      >

        <Box>

          <Typography variant="h4" fontWeight={700}>

            Hardware Commissioning

          </Typography>

          <Typography color="text.secondary">

            Welcome, {user?.name || 'Technician'}

          </Typography>

          <Typography
            variant="body2"
            color="text.secondary"
          >

            Identify and commission SWARM hardware
            to your authorized plants.

          </Typography>

        </Box>

        <Chip

          icon={<VerifiedUser />}

          label={
            user?.role === 'SUPER_ADMIN'
              ? 'Super Admin'
              : 'Technician'
          }

          color="primary"

          variant="outlined"

        />

      </Stack>

      {/* SUMMARY CARDS */}

      <Grid container spacing={2} sx={{ mb: 3 }}>

        <Grid item xs={12} sm={4}>

          <Card variant="outlined">

            <CardContent>

              <Stack direction="row" spacing={2}>

                <Business color="primary" />

                <Box>

                  <Typography
                    variant="body2"
                    color="text.secondary"
                  >
                    Authorized Tenants
                  </Typography>

                  <Typography variant="h5" fontWeight={700}>
                    {tenants.length}
                  </Typography>

                </Box>

              </Stack>

            </CardContent>

          </Card>

        </Grid>

        <Grid item xs={12} sm={4}>

          <Card variant="outlined">

            <CardContent>

              <Stack direction="row" spacing={2}>

                <Factory color="primary" />

                <Box>

                  <Typography
                    variant="body2"
                    color="text.secondary"
                  >
                    Authorized Plants
                  </Typography>

                  <Typography variant="h5" fontWeight={700}>
                    {plants.length}
                  </Typography>

                </Box>

              </Stack>

            </CardContent>

          </Card>

        </Grid>

        <Grid item xs={12} sm={4}>

          <Card variant="outlined">

            <CardContent>

              <Stack direction="row" spacing={2}>

                <Engineering color="primary" />

                <Box>

                  <Typography
                    variant="body2"
                    color="text.secondary"
                  >
                    Access Mode
                  </Typography>

                  <Typography variant="h6" fontWeight={700}>
                    Commissioning
                  </Typography>

                </Box>

              </Stack>

            </CardContent>

          </Card>

        </Grid>

      </Grid>

      {/* ERRORS */}

      {error && (

        <Alert
          severity="error"
          sx={{ mb: 2 }}
          onClose={() => setError('')}
        >

          {error}

        </Alert>

      )}

      {/* NO AUTHORIZED PLANTS */}

      {!loadingPlants && plants.length === 0 && (

        <Alert
          severity="warning"
          sx={{ mb: 3 }}
          action={

            <Button
              size="small"
              onClick={loadPlants}
              startIcon={<Refresh />}
            >

              Refresh

            </Button>

          }
        >

          No authorized plants are available.
          Contact your Super Admin to verify your
          plant assignments.

        </Alert>

      )}

      {/* COMMISSIONING SUCCESS */}

      {commissioned && (

        <Card
          variant="outlined"
          sx={{ mb: 3, borderColor: 'success.main' }}
        >

          <CardContent>

            <Stack spacing={2}>

              <Stack
                direction="row"
                alignItems="center"
                spacing={1}
              >

                <CheckCircle
                  color="success"
                  sx={{ fontSize: 36 }}
                />

                <Typography
                  variant="h5"
                  color="success.main"
                  fontWeight={700}
                >

                  Hardware Commissioned Successfully

                </Typography>

              </Stack>

              <Divider />

              <Grid container spacing={2}>

                {[
                  ['Device Name', commissioned.deviceName],
                  ['Device UID', commissioned.deviceUid],
                  ['Hardware Type', hardwareTypeLabel(
                    commissioned.deviceType
                  )],
                  ['Tenant', commissioned.tenantName],
                  ['Plant', commissioned.plantName],
                  ['Assigned At', formatDate(
                    commissioned.assignedAt
                  )],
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

              <Alert severity="success">

                Hardware ownership has been assigned.
                The permanent device UID and MQTT
                credentials have not changed.

              </Alert>

              <Alert severity="info">

                Assignment is complete. Verify live
                telemetry before handing the device
                over for operation.

              </Alert>

              <Button
                variant="contained"
                startIcon={<QrCode2 />}
                onClick={resetCommissioning}
              >

                Commission Another Device

              </Button>

            </Stack>

          </CardContent>

        </Card>

      )}

      {!commissioned && (

        <Stack spacing={3}>

          {/* STEP 1: IDENTIFY HARDWARE */}

          <Card variant="outlined">

            <CardContent>

              <Stack spacing={2}>

                <Stack
                  direction="row"
                  alignItems="center"
                  spacing={1}
                >

                  <QrCode2 color="primary" />

                  <Typography
                    variant="h6"
                    fontWeight={700}
                  >

                    Step 1 — Identify Hardware

                  </Typography>

                </Stack>

                <Typography
                  variant="body2"
                  color="text.secondary"
                >

                  Scan the permanent QR label attached to
                  the SWARM hardware, or enter its UID manually.

                </Typography>

                <Button
                  fullWidth
                  size="large"
                  variant="outlined"
                  startIcon={<QrCode2 />}
                  disabled={lookingUp || assigning}
                  onClick={() => setScannerOpen(true)}
                >
                  Scan Hardware QR Code
                </Button>

                <Divider>OR ENTER UID MANUALLY</Divider>

                <Stack
                  direction={{ xs: 'column', sm: 'row' }}
                  spacing={2}
                >

                  <TextField

                    fullWidth

                    label="Hardware Device UID"

                    placeholder="SWARM-DL-..."

                    value={deviceUid}

                    disabled={lookingUp || assigning}

                    inputProps={{ maxLength: 64 }}

                    onChange={(event) => {

                      setDeviceUid(
                        event.target.value.toUpperCase()
                      );

                      setHardware(null);
                      setDeviceName('');
                      setError('');
                    }}

                    onKeyDown={(event) => {

                      if (event.key === 'Enter') {

                        lookupHardware();
                      }
                    }}

                  />

                  <Button

                    variant="contained"

                    disabled={
                      lookingUp ||
                      assigning ||
                      !deviceUid.trim()
                    }

                    onClick={lookupHardware}

                    startIcon={
                      lookingUp
                        ? <CircularProgress size={18} />
                        : <Search />
                    }

                    sx={{ minWidth: 160 }}

                  >

                    {lookingUp
                      ? 'Verifying...'
                      : 'Verify Hardware'}

                  </Button>

                </Stack>

                <Typography
                  variant="caption"
                  color="text.secondary"
                >

                  Data Logger: SWARM-DL-...
                  {' · '}
                  PLC Controller: SWARM-PLC-...

                </Typography>

              </Stack>

            </CardContent>

          </Card>

          {/* STEP 2: HARDWARE DETAILS */}

          {hardware && (

            <Card
              variant="outlined"
              sx={{ borderColor: 'success.main' }}
            >

              <CardContent>

                <Stack spacing={2}>

                  <Stack
                    direction="row"
                    alignItems="center"
                    spacing={1}
                  >

                    <CheckCircle color="success" />

                    <Typography
                      variant="h6"
                      fontWeight={700}
                    >

                      Step 2 — Hardware Verified

                    </Typography>

                  </Stack>

                  <Stack
                    direction="row"
                    alignItems="center"
                    spacing={2}
                  >

                    <Box
                      sx={{
                        p: 2,
                        bgcolor: 'action.hover',
                        borderRadius: 2,
                      }}
                    >

                      {hardware.deviceType === 'PLC' ? (

                        <PrecisionManufacturing
                          color="primary"
                          sx={{ fontSize: 42 }}
                        />

                      ) : (

                        <Memory
                          color="primary"
                          sx={{ fontSize: 42 }}
                        />

                      )}

                    </Box>

                    <Box>

                      <Typography
                        variant="h6"
                        fontWeight={700}
                      >

                        {hardwareTypeLabel(
                          hardware.deviceType
                        )}

                      </Typography>

                      <Chip
                        size="small"
                        color="success"
                        label={hardware.status}
                      />

                    </Box>

                  </Stack>

                  <Divider />

                  <Grid container spacing={2}>

                    {[
                      ['Device UID', hardware.deviceUid],
                      ['Hardware Model', hardware.hardwareModel],
                      ['Chip ID', hardware.chipId],
                      ['Manufactured', formatDate(hardware.createdAt)],
                      ['Last Seen', formatDate(hardware.lastSeenAt)],
                    ].map(([label, value]) => (

                      <Grid
                        item
                        xs={12}
                        sm={6}
                        key={label}
                      >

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

                          {value || 'Not specified'}

                        </Typography>

                      </Grid>

                    ))}

                  </Grid>

                  <Alert severity="success">

                    Hardware is available for commissioning.

                  </Alert>

                </Stack>

              </CardContent>

            </Card>

          )}

          {/* STEP 3: TENANT AND PLANT */}

          {hardware && (

            <Card variant="outlined">

              <CardContent>

                <Stack spacing={2}>

                  <Stack
                    direction="row"
                    alignItems="center"
                    spacing={1}
                  >

                    <Factory color="primary" />

                    <Typography
                      variant="h6"
                      fontWeight={700}
                    >

                      Step 3 — Installation Details

                    </Typography>

                  </Stack>

                  {loadingPlants ? (

                    <Box
                      sx={{
                        display: 'flex',
                        justifyContent: 'center',
                        py: 3,
                      }}
                    >

                      <CircularProgress />

                    </Box>

                  ) : (

                    <Grid container spacing={2}>

                      <Grid item xs={12} md={6}>

                        <TextField

                          fullWidth

                          select

                          required

                          label="Authorized Tenant"

                          value={tenantId}

                          onChange={handleTenantChange}

                          disabled={assigning}

                        >

                          {tenants.map((tenant) => (

                            <MenuItem
                              key={tenant.tenantId}
                              value={tenant.tenantId}
                            >

                              {tenant.tenantName}

                            </MenuItem>

                          ))}

                        </TextField>

                      </Grid>

                      <Grid item xs={12} md={6}>

                        <TextField

                          fullWidth

                          select

                          required

                          label="Authorized Plant"

                          value={plantId}

                          disabled={!tenantId || assigning}

                          onChange={(event) =>
                            setPlantId(event.target.value)
                          }

                        >

                          {availablePlants.map((plant) => (

                            <MenuItem
                              key={plant.plantId}
                              value={String(plant.plantId)}
                            >

                              {plant.plantName}

                            </MenuItem>

                          ))}

                        </TextField>

                      </Grid>

                      <Grid item xs={12}>

                        <TextField

                          fullWidth

                          required

                          label="Device Display Name"

                          value={deviceName}

                          disabled={assigning}

                          inputProps={{ maxLength: 128 }}

                          onChange={(event) =>
                            setDeviceName(event.target.value)
                          }

                          helperText={
                            'Example: Digester 01 Data Logger'
                          }

                        />

                      </Grid>

                    </Grid>

                  )}

                  <Alert severity="info">

                    The hardware will be assigned to the
                    selected plant without changing its
                    permanent UID or MQTT credentials.

                  </Alert>

                </Stack>

              </CardContent>

            </Card>

          )}

          {/* STEP 4: COMMISSION */}

          {hardware && (

            <Card variant="outlined">

              <CardContent>

                <Stack spacing={2}>

                  <Stack
                    direction="row"
                    alignItems="center"
                    spacing={1}
                  >

                    <Sensors color="primary" />

                    <Typography
                      variant="h6"
                      fontWeight={700}
                    >

                      Step 4 — Commission Hardware

                    </Typography>

                  </Stack>

                  <Typography
                    variant="body2"
                    color="text.secondary"
                  >

                    Confirm the installation details
                    before assigning this hardware.

                  </Typography>

                  <Button

                    fullWidth

                    size="large"

                    variant="contained"

                    endIcon={<ArrowForward />}

                    disabled={
                      loadingPlants ||
                      assigning ||
                      !selectedPlant ||
                      !deviceName.trim()
                    }

                    onClick={openConfirmation}

                  >

                    Review and Commission

                  </Button>

                </Stack>

              </CardContent>

            </Card>

          )}

        </Stack>

      )}

      {/* HARDWARE QR SCANNER */}

      <HardwareQrScanner
        open={scannerOpen}
        onClose={() => setScannerOpen(false)}
        onScan={(uid) => {
          setScannerOpen(false);
          lookupHardware(uid);
        }}
      />

      {/* CONFIRMATION DIALOG */}

      <Dialog

        open={confirmOpen}

        fullWidth

        maxWidth="sm"

        onClose={() => {
          if (!assigning) setConfirmOpen(false);
        }}

      >

        <DialogTitle>

          Confirm Hardware Commissioning

        </DialogTitle>

        <DialogContent>

          <Stack spacing={2} sx={{ mt: 1 }}>

            <Alert severity="warning">

              Confirm that this hardware is being
              installed at the correct plant.
              Technicians cannot transfer assigned
              hardware to another plant.

            </Alert>

            {[
              ['Device UID', hardware?.deviceUid],
              ['Hardware Type', hardwareTypeLabel(
                hardware?.deviceType
              )],
              ['Device Name', deviceName],
              ['Tenant', selectedTenant?.tenantName],
              ['Plant', selectedPlant?.plantName],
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

                  {value || '—'}

                </Typography>

              </Box>

            ))}

          </Stack>

        </DialogContent>

        <DialogActions>

          <Button
            disabled={assigning}
            onClick={() => setConfirmOpen(false)}
          >

            Cancel

          </Button>

          <Button

            variant="contained"

            color="success"

            disabled={assigning}

            onClick={commissionHardware}

            startIcon={
              assigning
                ? <CircularProgress size={18} />
                : <CheckCircle />
            }

          >

            {assigning
              ? 'Commissioning...'
              : 'Confirm Commissioning'}

          </Button>

        </DialogActions>

      </Dialog>

    </Container>
  );
}
