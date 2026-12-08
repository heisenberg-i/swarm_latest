// PURPOSE: SWARM plant-app page: Users.

import { useState, useEffect, useMemo } from 'react';
import { useNavigate } from 'react-router-dom';

import {
  Box,
  Typography,
  Card,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Button,
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  TextField,
  MenuItem,
  Grid,
  Chip,
  IconButton,
  CircularProgress,
  FormControl,
  InputLabel,
  Select,
  Checkbox,
  ListItemText,
  OutlinedInput,
  Alert,
  Divider,
} from '@mui/material';

import {
  Add,
  Block,
  CheckCircle,
  Delete,
  Edit,
} from '@mui/icons-material';

import {
  userAPI,
  plantAPI,
  sensorAPI,
} from '../services/api';

import { useAuth } from '../context/AuthContext';
import { SENSOR_LABELS } from '../utils/constants';

const ROLES = [
  'PLANT_ADMIN',
  'OPERATOR',
  'TECHNICIAN',
];

const emptyForm = {
  name: '',
  email: '',
  mobile: '',
  password: '',
  role: 'OPERATOR',
  plantIds: [],
  nodeIds: [],
};

const normalizeIds = (ids) =>
  (ids || [])
    .map((id) => Number(id))
    .filter((id) => !Number.isNaN(id));

export default function Users({
  embedded = false,
  filterPlantId,
}) {

  const navigate = useNavigate();

  const {
    isSuperAdmin,
    canManagePlants,
    user: currentUser,
  } = useAuth();

  const [users, setUsers] = useState([]);
  const [plants, setPlants] = useState([]);
  const [sensorNodes, setSensorNodes] = useState([]);
  const [dialogSensors, setDialogSensors] = useState([]);

  const [loadingSensors, setLoadingSensors] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  const [dialogOpen, setDialogOpen] = useState(false);
  const [editId, setEditId] = useState(null);
  const [form, setForm] = useState(emptyForm);
  const [error, setError] = useState('');

  const [newPlantName, setNewPlantName] = useState('');
  const [addingPlant, setAddingPlant] = useState(false);

  const isTechnician = form.role === 'TECHNICIAN';

  // ---------------------------------------------------------
  // Authorized plants
  // ---------------------------------------------------------

  const manageablePlants = useMemo(() => {

    if (isSuperAdmin) return plants;

    const myPlantIds = normalizeIds(
      currentUser?.plantIds
    );

    return plants.filter((p) =>
      myPlantIds.includes(Number(p.plantId))
    );

  }, [plants, isSuperAdmin, currentUser]);

  // ---------------------------------------------------------
  // Sensor assignment
  // ---------------------------------------------------------

  const toggleDeviceNodes = (nodes) => {

    if (isTechnician) return;

    const ids = nodes.map((n) => Number(n.nodeId));

    const current = new Set(
      normalizeIds(form.nodeIds)
    );

    const allSelected = ids.every(
      (id) => current.has(id)
    );

    if (allSelected) {

      ids.forEach((id) => current.delete(id));

    } else {

      ids.forEach((id) => current.add(id));
    }

    setForm((prev) => ({
      ...prev,
      nodeIds: [...current],
    }));
  };

  const availableSensors = useMemo(() => {

    if (isTechnician) return [];

    const plantIds = normalizeIds(form.plantIds);

    if (!plantIds.length) return [];

    const source =
      dialogSensors.length > 0
        ? dialogSensors
        : sensorNodes;

    return source.filter((n) =>
      plantIds.includes(Number(n.plantId))
    );

  }, [
    sensorNodes,
    dialogSensors,
    form.plantIds,
    isTechnician,
  ]);

  const sensorDevices = useMemo(() => {

    const groups = new Map();

    availableSensors.forEach((n) => {

      const chip =
        n.deviceChipId || `manual-${n.nodeId}`;

      if (!groups.has(chip)) {

        const baseName = (n.nodeName || '')
          .replace(
            / (Temperature|Humidity|Gas|Methane)$/,
            ''
          )
          .trim();

        groups.set(chip, {
          chipId: chip,
          label: n.deviceChipId
            ? (baseName || `ESP-${chip.slice(-4)}`)
            : n.nodeName,
          nodes: [],
        });
      }

      groups.get(chip).nodes.push(n);
    });

    return [...groups.values()];

  }, [availableSensors]);

  const loadSensorsForPlants = async (plantIds) => {

    const ids = normalizeIds(plantIds);

    if (!ids.length) {

      setDialogSensors([]);
      return;
    }

    setLoadingSensors(true);

    try {

      const results = await Promise.all(
        ids.map((id) => sensorAPI.getByPlant(id))
      );

      const merged = results.flatMap(
        (r) => r.data.data || []
      );

      const unique = [
        ...new Map(
          merged.map((n) => [n.nodeId, n])
        ).values(),
      ];

      setDialogSensors(unique);

    } catch {

      setDialogSensors([]);

    } finally {

      setLoadingSensors(false);
    }
  };

  // ---------------------------------------------------------
  // Load users
  // ---------------------------------------------------------

  const loadUsers = () => {

    setLoading(true);

    userAPI.getAll()
      .then(({ data }) => {

        let list = data.data || [];

        if (filterPlantId) {

          list = list.filter((u) =>
            (u.plantIds || [])
              .map(Number)
              .includes(Number(filterPlantId))
          );
        }

        setUsers(list);
        setError('');

      })
      .catch(() =>
        setError('Unable to load users.')
      )
      .finally(() => setLoading(false));
  };

  useEffect(() => {

    loadUsers();

    plantAPI.getAll().then(({ data }) =>
      setPlants(data.data || [])
    );

    sensorAPI.getAll().then(({ data }) =>
      setSensorNodes(data.data || [])
    );

  }, []);

  // ---------------------------------------------------------
  // Create and edit user
  // ---------------------------------------------------------

  const openCreate = () => {

    setEditId(null);
    setForm({ ...emptyForm });
    setDialogSensors([]);
    setNewPlantName('');
    setError('');
    setDialogOpen(true);
  };

  const openEdit = (u) => {

    if (u.role === 'TECHNICIAN' && !isSuperAdmin) {
      return;
    }

    const plantIds = normalizeIds(u.plantIds);

    const nodeIds =
      u.role === 'TECHNICIAN'
        ? []
        : normalizeIds(u.nodeIds);

    setEditId(u.id);

    setForm({
      name: u.name || '',
      email: u.email || '',
      mobile: u.mobile || '',
      password: '',
      role: u.role || 'OPERATOR',
      plantIds,
      nodeIds,
    });

    setError('');
    setDialogOpen(true);

    if (u.role === 'TECHNICIAN') {

      setDialogSensors([]);

    } else {

      loadSensorsForPlants(plantIds);
    }
  };

  // ---------------------------------------------------------
  // Role selection
  // ---------------------------------------------------------

  const handleRoleChange = (event) => {

    const role = event.target.value;

    setForm((prev) => ({
      ...prev,
      role,
      nodeIds:
        role === 'TECHNICIAN'
          ? []
          : prev.nodeIds,
    }));

    if (role === 'TECHNICIAN') {

      setDialogSensors([]);
      setError('');

    } else {

      loadSensorsForPlants(form.plantIds);
    }
  };

  // ---------------------------------------------------------
  // Plant selection
  // ---------------------------------------------------------

  const handlePlantChange = async (event) => {

    const plantIds = normalizeIds(
      event.target.value
    );

    if (isTechnician) {

      setForm((prev) => ({
        ...prev,
        plantIds,
        nodeIds: [],
      }));

      setDialogSensors([]);

      return;
    }

    const nodeIds = normalizeIds(
      form.nodeIds
    ).filter((id) => {

      const node = [
        ...dialogSensors,
        ...sensorNodes,
      ].find((n) => Number(n.nodeId) === id);

      return (
        node &&
        plantIds.includes(Number(node.plantId))
      );
    });

    setForm((prev) => ({
      ...prev,
      plantIds,
      nodeIds,
    }));

    await loadSensorsForPlants(plantIds);
  };

  // ---------------------------------------------------------
  // Existing plant creation functionality
  // ---------------------------------------------------------

  const handleAddPlant = async () => {

    if (!newPlantName.trim()) return;

    setAddingPlant(true);
    setError('');

    try {

      const { data } = await plantAPI.create({
        plantName: newPlantName.trim(),
        plantType: 'BIOGAS',
        status: 'ACTIVE',
      });

      const created = data.data;

      const newPlantIds = [
        ...normalizeIds(form.plantIds),
        Number(created.plantId),
      ];

      setPlants((prev) => [
        ...prev,
        created,
      ]);

      setForm((prev) => ({
        ...prev,
        plantIds: newPlantIds,
      }));

      setNewPlantName('');

      if (!isTechnician) {

        await loadSensorsForPlants(newPlantIds);
      }

    } catch (err) {

      setError(
        err.response?.data?.message ||
        'Failed to create plant'
      );

    } finally {

      setAddingPlant(false);
    }
  };

  // ---------------------------------------------------------
  // Save user
  // ---------------------------------------------------------

  const handleSave = async () => {

    if (saving) return;

    setError('');

    if (!form.name.trim()) {

      setError('Name is required.');
      return;
    }

    if (!form.email.trim()) {

      setError('Email is required.');
      return;
    }

    if (!editId && form.password.length < 6) {

      setError(
        'Password must contain at least 6 characters.'
      );

      return;
    }

    if (
      editId &&
      form.password &&
      form.password.length < 6
    ) {

      setError(
        'Password must contain at least 6 characters.'
      );

      return;
    }

    if (isTechnician && !isSuperAdmin) {

      setError(
        'Only Super Admin can manage Technician accounts.'
      );

      return;
    }

    if (
      isTechnician &&
      !normalizeIds(form.plantIds).length
    ) {

      setError(
        'Assign at least one authorized plant to the Technician.'
      );

      return;
    }

    setSaving(true);

    try {

      const payload = {
        ...form,

        name: form.name.trim(),

        email: form.email.trim(),

        plantIds: normalizeIds(form.plantIds),

        nodeIds: isTechnician
          ? []
          : normalizeIds(form.nodeIds),

        role: isSuperAdmin
          ? form.role
          : 'OPERATOR',
      };

      if (editId) {

        if (!payload.password) {
          delete payload.password;
        }

        await userAPI.update(editId, payload);

      } else {

        await userAPI.create(payload);
      }

      setDialogOpen(false);

      setForm({ ...emptyForm });

      loadUsers();

      sensorAPI.getAll().then(({ data }) =>
        setSensorNodes(data.data || [])
      );

    } catch (err) {

      setError(
        err.response?.data?.message ||
        'Failed to save user'
      );

    } finally {

      setSaving(false);
    }
  };

  const plantName = (id) =>

    plants.find(
      (p) => Number(p.plantId) === Number(id)
    )?.plantName || id;

  // ---------------------------------------------------------
  // Loading
  // ---------------------------------------------------------

  if (loading) return <CircularProgress />;

  // ---------------------------------------------------------
  // User interface
  // ---------------------------------------------------------

  return (

    <Box>

      <Box
        sx={{
          display: 'flex',
          justifyContent: 'space-between',
          mb: 3,
          flexWrap: 'wrap',
          gap: 2,
        }}
      >

        <Box>

          <Typography
            variant="h5"
            fontWeight={700}
          >
            User Management
          </Typography>

          <Typography
            variant="body2"
            color="text.secondary"
          >
            Manage users, authorized plants, field
            devices and commissioning Technicians.
          </Typography>

        </Box>

        <Button
          variant="contained"
          startIcon={<Add />}
          onClick={openCreate}
        >
          Add User
        </Button>

      </Box>

      {error && !dialogOpen && (

        <Alert severity="error" sx={{ mb: 2 }}>
          {error}
        </Alert>

      )}

      <Card>

        <TableContainer>

          <Table>

            <TableHead>

              <TableRow>

                <TableCell>Name</TableCell>

                <TableCell>Email</TableCell>

                <TableCell>Role</TableCell>

                <TableCell>Plants</TableCell>

                <TableCell>Sensors</TableCell>

                <TableCell>Status</TableCell>

                <TableCell>Actions</TableCell>

              </TableRow>

            </TableHead>

            <TableBody>

              {users.length === 0 ? (

                <TableRow>

                  <TableCell colSpan={7} align="center">

                    No plant users yet. Super Admin
                    can add Plant Admins, Operators
                    and Technicians here.

                  </TableCell>

                </TableRow>

              ) : users.map((u) => (

                <TableRow key={u.id}>

                  <TableCell>
                    {u.name}
                  </TableCell>

                  <TableCell>
                    {u.email}
                  </TableCell>

                  <TableCell>

                    <Chip

                      label={
                        u.role?.replace('_', ' ')
                      }

                      size="small"

                      color={
                        u.role === 'TECHNICIAN'
                          ? 'info'
                          : 'default'
                      }

                    />

                  </TableCell>

                  <TableCell>

                    {(u.plantIds || []).length === 0 ? (

                      <Typography
                        variant="caption"
                        color="text.secondary"
                      >
                        None
                      </Typography>

                    ) : (

                      (u.plantIds || []).map((id) => (

                        <Chip
                          key={id}
                          label={plantName(id)}
                          size="small"
                          sx={{ mr: 0.5, mb: 0.5 }}
                        />

                      ))

                    )}

                  </TableCell>

                  <TableCell>

                    {u.role === 'TECHNICIAN' ? (

                      <Typography
                        variant="caption"
                        color="text.secondary"
                      >
                        Commissioning only
                      </Typography>

                    ) : (

                      <Chip
                        label={`${(u.nodeIds || []).length} assigned`}
                        size="small"
                        variant="outlined"
                      />

                    )}

                  </TableCell>

                  <TableCell>

                    <Chip

                      label={u.status}

                      size="small"

                      color={
                        u.status === 'ACTIVE'
                          ? 'success'
                          : 'default'
                      }

                    />

                  </TableCell>

                  <TableCell>

                    {(u.role !== 'TECHNICIAN' ||
                      isSuperAdmin) && (

                      <>

                        <IconButton
                          size="small"
                          onClick={() => openEdit(u)}
                          title="Edit user"
                        >
                          <Edit />
                        </IconButton>

                        {u.status === 'ACTIVE' ? (

                          <IconButton

                            size="small"

                            color="warning"

                            onClick={() =>
                              userAPI.disable(u.id)
                                .then(loadUsers)
                                .catch((err) =>
                                  setError(
                                    err.response?.data?.message ||
                                    'Failed to disable user'
                                  )
                                )
                            }

                            title="Disable"

                          >
                            <Block />
                          </IconButton>

                        ) : (

                          <IconButton

                            size="small"

                            color="success"

                            onClick={() =>
                              userAPI.enable(u.id)
                                .then(loadUsers)
                                .catch((err) =>
                                  setError(
                                    err.response?.data?.message ||
                                    'Failed to enable user'
                                  )
                                )
                            }

                            title="Enable"

                          >
                            <CheckCircle />
                          </IconButton>

                        )}

                        {isSuperAdmin &&
                          u.role !== 'SUPER_ADMIN' && (

                          <IconButton

                            size="small"

                            color="error"

                            onClick={() =>
                              userAPI.delete(u.id)
                                .then(loadUsers)
                                .catch((err) =>
                                  setError(
                                    err.response?.data?.message ||
                                    'Failed to delete user'
                                  )
                                )
                            }

                            title="Delete"

                          >
                            <Delete />
                          </IconButton>

                        )}

                      </>

                    )}

                  </TableCell>

                </TableRow>

              ))}

            </TableBody>

          </Table>

        </TableContainer>

      </Card>

      {/* Create / Edit User Dialog */}

      <Dialog

        open={dialogOpen}

        onClose={() => {
          if (!saving) setDialogOpen(false);
        }}

        maxWidth="md"

        fullWidth

      >

        <DialogTitle>

          {editId ? 'Edit User' : 'Add User'}

        </DialogTitle>

        <DialogContent>

          {error && (

            <Alert severity="error" sx={{ mt: 2 }}>
              {error}
            </Alert>

          )}

          <Grid container spacing={2} sx={{ mt: 1 }}>

            <Grid item xs={12} sm={6}>

              <TextField

                fullWidth

                label="Name"

                value={form.name}

                onChange={(e) =>
                  setForm({
                    ...form,
                    name: e.target.value,
                  })
                }

                required

              />

            </Grid>

            <Grid item xs={12} sm={6}>

              <TextField

                fullWidth

                label="Email"

                type="email"

                value={form.email}

                onChange={(e) =>
                  setForm({
                    ...form,
                    email: e.target.value,
                  })
                }

                required

              />

            </Grid>

            <Grid item xs={12} sm={6}>

              <TextField

                fullWidth

                label="Mobile"

                value={form.mobile}

                onChange={(e) =>
                  setForm({
                    ...form,
                    mobile: e.target.value,
                  })
                }

              />

            </Grid>

            <Grid item xs={12} sm={6}>

              <TextField

                fullWidth

                label="Password"

                type="password"

                value={form.password}

                onChange={(e) =>
                  setForm({
                    ...form,
                    password: e.target.value,
                  })
                }

                required={!editId}

                helperText={
                  editId
                    ? 'Leave blank to keep current password'
                    : 'Minimum 6 characters'
                }

              />

            </Grid>

            {isSuperAdmin && (

              <Grid item xs={12} sm={6}>

                <TextField

                  fullWidth

                  select

                  label="Role"

                  value={form.role}

                  onChange={handleRoleChange}

                >

                  {ROLES.map((r) => (

                    <MenuItem key={r} value={r}>

                      {r.replace('_', ' ')}

                    </MenuItem>

                  ))}

                </TextField>

              </Grid>

            )}

            {/* Technician role description */}

            {isTechnician && (

              <Grid item xs={12}>

                <Alert severity="info">

                  <Typography
                    variant="subtitle2"
                    fontWeight={700}
                  >
                    Technician — Hardware Commissioning
                  </Typography>

                  <Typography variant="body2">

                    Technicians can scan hardware QR
                    codes and commission available SWARM
                    devices to their authorized plants.

                    They cannot manufacture hardware,
                    manage users or access regular
                    monitoring and PLC operation pages.

                  </Typography>

                </Alert>

              </Grid>

            )}

            {/* Authorized plants */}

            <Grid item xs={12}>

              <FormControl
                fullWidth
                required={isTechnician}
              >

                <InputLabel>

                  {isTechnician
                    ? 'Authorized Plants'
                    : 'Assigned Plants'}

                </InputLabel>

                <Select

                  multiple

                  value={normalizeIds(form.plantIds)}

                  onChange={handlePlantChange}

                  input={

                    <OutlinedInput

                      label={
                        isTechnician
                          ? 'Authorized Plants'
                          : 'Assigned Plants'
                      }

                    />

                  }

                  renderValue={(selected) =>
                    selected
                      .map((id) => plantName(id))
                      .join(', ')
                  }

                >

                  {manageablePlants.map((p) => (

                    <MenuItem

                      key={p.plantId}

                      value={Number(p.plantId)}

                    >

                      <Checkbox

                        checked={
                          normalizeIds(form.plantIds)
                            .includes(Number(p.plantId))
                        }

                      />

                      <ListItemText

                        primary={p.plantName}

                        secondary={p.location}

                      />

                    </MenuItem>

                  ))}

                </Select>

              </FormControl>

              {isTechnician && (

                <Typography

                  variant="caption"

                  color="text.secondary"

                  sx={{
                    mt: 0.5,
                    display: 'block',
                  }}

                >

                  Select at least one plant.
                  The Technician can commission hardware
                  only within the assigned plants.

                </Typography>

              )}

            </Grid>

            {/* Existing add-plant functionality */}

            {(isSuperAdmin || canManagePlants) && (

              <Grid item xs={12}>

                <Box

                  sx={{
                    display: 'flex',
                    gap: 1,
                    alignItems: 'flex-start',
                  }}

                >

                  <TextField

                    fullWidth

                    label="Add new plant name"

                    value={newPlantName}

                    onChange={(e) =>
                      setNewPlantName(e.target.value)
                    }

                    placeholder="e.g. Chennai Biogas Site"

                    helperText="Create a plant and assign it to this user"

                  />

                  <Button

                    variant="outlined"

                    onClick={handleAddPlant}

                    disabled={
                      addingPlant ||
                      !newPlantName.trim()
                    }

                    sx={{
                      mt: 1,
                      minWidth: 110,
                    }}

                  >

                    {addingPlant
                      ? <CircularProgress size={20} />
                      : 'Add Plant'}

                  </Button>

                </Box>

              </Grid>

            )}

            {/* Existing field device navigation */}

            {isSuperAdmin && !isTechnician && (

              <Grid item xs={12}>

                <Divider sx={{ mb: 1 }} />

                <Typography

                  variant="caption"

                  color="text.secondary"

                  sx={{
                    display: 'block',
                    mb: 1,
                  }}

                >

                  Pair SWARM hubs and add P&amp;ID
                  instruments under Field Devices.
                  Then assign those tags here.

                </Typography>

                <Button

                  size="small"

                  variant="outlined"

                  onClick={() => {

                    setDialogOpen(false);

                    navigate('/sensors');
                  }}

                >

                  Open Field Devices

                </Button>

              </Grid>

            )}

            {/* Technician does not receive sensor assignments */}

            {!isTechnician && (

              <Grid item xs={12}>

                {sensorDevices.length > 0 && (

                  <Box

                    sx={{
                      display: 'flex',
                      flexWrap: 'wrap',
                      gap: 1,
                      mb: 1,
                    }}

                  >

                    {sensorDevices.map((device) => {

                      const nodeIds = device.nodes.map(
                        (n) => Number(n.nodeId)
                      );

                      const selected = nodeIds.every(
                        (id) =>
                          normalizeIds(form.nodeIds)
                            .includes(id)
                      );

                      return (

                        <Chip

                          key={device.chipId}

                          label={`${device.label} (${device.nodes.length} sensors)`}

                          color={
                            selected
                              ? 'primary'
                              : 'default'
                          }

                          variant={
                            selected
                              ? 'filled'
                              : 'outlined'
                          }

                          onClick={() =>
                            toggleDeviceNodes(device.nodes)
                          }

                          sx={{ cursor: 'pointer' }}

                        />

                      );
                    })}

                  </Box>

                )}

                <FormControl

                  fullWidth

                  disabled={
                    !normalizeIds(form.plantIds).length ||
                    loadingSensors
                  }

                >

                  <InputLabel>

                    Assigned Sensors

                  </InputLabel>

                  <Select

                    multiple

                    value={normalizeIds(form.nodeIds)}

                    onChange={(e) =>

                      setForm({

                        ...form,

                        nodeIds: normalizeIds(
                          e.target.value
                        ),
                      })

                    }

                    input={
                      <OutlinedInput label="Assigned Sensors" />
                    }

                    renderValue={(selected) =>
                      `${selected.length} sensor(s) selected`
                    }

                  >

                    {loadingSensors ? (

                      <MenuItem disabled>

                        <CircularProgress
                          size={20}
                          sx={{ mr: 1 }}
                        />

                        Loading sensors...

                      </MenuItem>

                    ) : availableSensors.length === 0 ? (

                      <MenuItem disabled>

                        No sensors for selected plants

                      </MenuItem>

                    ) : (

                      sensorDevices.map((device) => [

                        <MenuItem

                          key={`header-${device.chipId}`}

                          disabled

                          sx={{
                            opacity: 1,
                            fontWeight: 600,
                          }}

                        >

                          {device.label}

                          {device.chipId &&
                            !device.chipId.startsWith('manual-')
                              ? ` · ${device.chipId}`
                              : ''}

                        </MenuItem>,

                        ...device.nodes.map((n) => (

                          <MenuItem

                            key={n.nodeId}

                            value={Number(n.nodeId)}

                            sx={{ pl: 4 }}

                          >

                            <Checkbox

                              checked={
                                normalizeIds(form.nodeIds)
                                  .includes(Number(n.nodeId))
                              }

                            />

                            <ListItemText

                              primary={n.nodeName}

                              secondary={
                                `${plantName(n.plantId)} · ${
                                  SENSOR_LABELS[n.sensorType] ||
                                  n.sensorType
                                }`
                              }

                            />

                          </MenuItem>

                        )),

                      ])

                    )}

                  </Select>

                </FormControl>

                {!normalizeIds(form.plantIds).length ? (

                  <Typography

                    variant="caption"

                    color="text.secondary"

                    sx={{
                      mt: 0.5,
                      display: 'block',
                    }}

                  >

                    Select at least one plant to assign sensors.

                  </Typography>

                ) : !loadingSensors &&
                  availableSensors.length === 0 ? (

                  <Typography

                    variant="caption"

                    color="text.secondary"

                    sx={{
                      mt: 0.5,
                      display: 'block',
                    }}

                  >

                    {isSuperAdmin

                      ? 'No field devices on this plant yet. Pair a SWARM hub or add a transmitter under Field Devices, then assign it here.'

                      : 'No field devices on the selected plants yet. Ask Super Admin to commission hardware under Field Devices.'}

                  </Typography>

                ) : null}

              </Grid>

            )}

          </Grid>

        </DialogContent>

        <DialogActions>

          <Button

            disabled={saving}

            onClick={() => setDialogOpen(false)}

          >

            Cancel

          </Button>

          <Button

            variant="contained"

            disabled={saving}

            onClick={handleSave}

          >

            {saving

              ? <CircularProgress size={20} />

              : 'Save'}

          </Button>

        </DialogActions>

      </Dialog>

    </Box>
  );
}
