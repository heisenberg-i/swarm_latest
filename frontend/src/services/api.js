// PURPOSE: Axios API client used by SWARM pages.

import axios from 'axios';
import { Capacitor } from '@capacitor/core';

const PRODUCTION_API = 'https://api.swarm.co.in/api';

// =========================================================
// API BASE CONFIGURATION
// =========================================================

export function resolveApiBase() {

  const envUrl = import.meta.env.VITE_API_URL;

  if (envUrl && String(envUrl).trim()) {
    return String(envUrl).trim();
  }

  try {

    if (
      import.meta.env.PROD &&
      Capacitor.isNativePlatform()
    ) {
      return PRODUCTION_API;
    }

  } catch {
    /* ignore missing Capacitor in some test/build contexts */
  }

  return '/api';
}

const api = axios.create({

  baseURL: resolveApiBase(),

  headers: {
    'Content-Type': 'application/json',
  },

});

// =========================================================
// AUTHENTICATION INTERCEPTORS
// =========================================================

api.interceptors.request.use((config) => {

  const token = localStorage.getItem('token');

  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }

  return config;
});

api.interceptors.response.use(

  (response) => response,

  (error) => {

    const status = error.response?.status;

    const url = error.config?.url || '';

    const isPublicAuth =
      /\/auth\/(login|signup|sso|forgot-password)/.test(url);

    if (
      status === 401 &&
      !isPublicAuth &&
      localStorage.getItem('token')
    ) {

      localStorage.removeItem('token');
      localStorage.removeItem('user');

      if (window.location.pathname !== '/login') {
        window.location.href = '/login';
      }
    }

    return Promise.reject(error);
  }
);

// =========================================================
// AUTHENTICATION API
// =========================================================

export const authAPI = {

  login: (data) =>
    api.post('/auth/login', data),

  signup: (data) =>
    api.post('/auth/signup', data),

  logout: () =>
    api.post('/auth/logout'),

  me: () =>
    api.get('/auth/me'),

  forgotPassword: (data) =>
    api.post('/auth/forgot-password', data),

  changePassword: (data) =>
    api.post('/auth/change-password', data),

  ssoConfig: () =>
    api.get('/auth/sso/config'),

  ssoLoginUrl: (returnTo, native = false) =>
    api.get('/auth/sso/login-url', {
      params: {
        returnTo,
        ...(native ? { native: true } : {}),
      },
    }),

  ssoSignupUrl: (returnTo, native = false) =>
    api.get('/auth/sso/signup-url', {
      params: {
        returnTo,
        ...(native ? { native: true } : {}),
      },
    }),

  ssoCallback: (code, native = false) =>
    api.post('/auth/sso/callback', {
      code,
      ...(native ? { native: true } : {}),
    }),

};

// =========================================================
// HARDWARE INVENTORY API
// CONTROL CENTER ADMIN ONLY
// =========================================================

export const hardwareAPI = {

  // List global hardware inventory.
  // Optional filters: deviceType and status.

  list: (params = {}) =>
    api.get('/admin/hardware', {
      params,
    }),

  // Manufacture new physical hardware.
  // Returns permanent UID and one-time MQTT credentials.

  register: (data) =>
    api.post('/admin/hardware', data),

  // List available, unassigned hardware.

  listAvailable: () =>
    api.get('/admin/hardware/available'),

  // Retrieve hardware using permanent UID.

  getByUid: (deviceUid) =>
    api.get(
      `/admin/hardware/${encodeURIComponent(deviceUid)}`
    ),

};

// =========================================================
// TECHNICIAN COMMISSIONING API
// TECHNICIAN AND SUPER ADMIN
// =========================================================

export const technicianAPI = {

  // Retrieve authorized tenant and plant assignments.

  listPlants: () =>
    api.get('/technician/plants'),

  // Resolve hardware using UID from its QR code.

  lookupHardware: (deviceUid) =>
    api.get(
      `/technician/hardware/${encodeURIComponent(deviceUid)}`
    ),

  // Commission available hardware to an authorized plant.

  assignHardware: (data) =>
    api.post('/technician/hardware/assign', data),

};

// =========================================================
// PLANT MANAGEMENT API
// =========================================================

export const plantAPI = {

  getAll: () =>
    api.get('/plants'),

  getById: (id) =>
    api.get(`/plants/${id}`),

  create: (data) =>
    api.post('/plants', data),

  update: (id, data) =>
    api.put(`/plants/${id}`, data),

  delete: (id) =>
    api.delete(`/plants/${id}`),

};

// =========================================================
// SENSOR MANAGEMENT API
// =========================================================

export const sensorAPI = {

  getAll: () =>
    api.get('/sensor-nodes'),

  getByPlant: (plantId) =>
    api.get(`/sensor-nodes/plant/${plantId}`),

  create: (data) =>
    api.post('/sensor-nodes', data),

  update: (id, data) =>
    api.put(`/sensor-nodes/${id}`, data),

  toggle: (id, enable) =>
    api.patch(`/sensor-nodes/${id}/toggle`, {
      enable,
    }),

  delete: (id) =>
    api.delete(`/sensor-nodes/${id}`),

};

// =========================================================
// EXISTING DEVICE API
// =========================================================

export const deviceAPI = {

  pair: (data) =>
    api.post('/devices/pair', data),

  getSwarmUrl: () =>
    api.get('/devices/swarm-url'),

  syncReadings: (data) =>
    api.post('/devices/sync-readings', data),

  espInfo: (ip) =>
    api.get('/devices/esp/info', {
      params: { ip },
    }),

  espStatus: (ip, password) =>
    api.get('/devices/esp/status', {
      params: { ip, password },
    }),

  espConfigure: (ip, password, config) =>
    api.post('/devices/esp/configure', config, {
      params: { ip, password },
    }),

};

// =========================================================
// FIELD DEVICE API
// =========================================================

export const fieldDeviceAPI = {

  list: (plantId) =>
    api.get('/field-devices', {
      params: plantId ? { plantId } : {},
    }),

  get: (id) =>
    api.get(`/field-devices/${id}`),

  upsertChannel: (id, data) =>
    api.put(`/field-devices/${id}/channels`, data),

  rotateSecret: (id) =>
    api.post(`/field-devices/${id}/rotate-secret`),

};

// =========================================================
// DASHBOARD AND ANALYTICS API
// =========================================================

export const dashboardAPI = {

  getDashboard: (plantId) =>
    api.get(`/dashboard/${plantId}`),

  getAnalytics: (plantId, params) =>
    api.get(`/analytics/${plantId}`, {
      params,
    }),

};

// =========================================================
// ALERT MANAGEMENT API
// =========================================================

export const alertAPI = {

  getAll: (params) =>
    api.get('/alerts', {
      params,
    }),

  acknowledge: (id) =>
    api.patch(`/alerts/${id}/acknowledge`),

  resolve: (id) =>
    api.patch(`/alerts/${id}/resolve`),

};

// =========================================================
// NOTIFICATION API
// =========================================================

export const notificationAPI = {

  getAll: () =>
    api.get('/notifications'),

};

// =========================================================
// AI RECOMMENDATIONS API
// =========================================================

export const aiAPI = {

  getRecommendations: (plantId) =>
    api.get(`/ai/recommendations/${plantId}`),

  acknowledge: (id) =>
    api.patch(`/ai/recommendations/${id}/acknowledge`),

};

// =========================================================
// MAINTENANCE API
// =========================================================

export const maintenanceAPI = {

  getByPlant: (plantId) =>
    api.get(`/maintenance/${plantId}`),

};

// =========================================================
// REPORT API
// =========================================================

export const reportAPI = {

  getAll: (plantId) =>
    api.get('/reports', {
      params: { plantId },
    }),

  generate: (data) =>
    api.post('/reports/generate', data),

};

// =========================================================
// USER MANAGEMENT API
// =========================================================

export const userAPI = {

  getAll: () =>
    api.get('/users'),

  create: (data) =>
    api.post('/users', data),

  update: (id, data) =>
    api.put(`/users/${id}`, data),

  disable: (id) =>
    api.patch(`/users/${id}/disable`),

  enable: (id) =>
    api.patch(`/users/${id}/enable`),

  delete: (id) =>
    api.delete(`/users/${id}`),

};

// =========================================================
// SETTINGS API
// =========================================================

export const settingsAPI = {

  getAll: () =>
    api.get('/settings'),

  save: (data) =>
    api.post('/settings', data),

};

// =========================================================
// PARTNER MANAGEMENT API
// =========================================================

export const partnerAPI = {

  listOrganizations: () =>
    api.get('/admin/partner/organizations'),

  createOrganization: (data) =>
    api.post('/admin/partner/organizations', data),

  updateOrganization: (id, data) =>
    api.put(
      `/admin/partner/organizations/${id}`,
      data
    ),

  listApiKeys: (organizationId) =>
    api.get('/admin/partner/api-keys', {
      params: { organizationId },
    }),

  createApiKey: (data) =>
    api.post('/admin/partner/api-keys', data),

  revokeApiKey: (id) =>
    api.delete(`/admin/partner/api-keys/${id}`),

};

// =========================================================
// SENSOR CATALOG API
// =========================================================

export const catalogAPI = {

  getSensorTypes: () =>
    api.get('/catalog/sensor-types'),

};

// =========================================================
// CONTROL CENTER API
// =========================================================

export const controlCenterAPI = {

  // Company management.

  listCompanies: () =>
    api.get('/control-center/companies'),

  createCompany: (data) =>
    api.post('/control-center/companies', data),

  getCompany: (id) =>
    api.get(`/control-center/companies/${id}`),

  updateCompany: (id, data) =>
    api.patch(`/control-center/companies/${id}`, data),

  disableCompany: (id) =>
    api.patch(`/control-center/companies/${id}/disable`),

  enableCompany: (id) =>
    api.patch(`/control-center/companies/${id}/enable`),

  createSuperAdmin: (id, data) =>
    api.post(
      `/control-center/companies/${id}/super-admin`,
      data
    ),

  assignPlants: (id, data) =>
    api.put(
      `/control-center/companies/${id}/plants`,
      data
    ),

  // Plant management.

  listPlants: () =>
    api.get('/control-center/plants'),

  listUnassignedPlants: () =>
    api.get('/control-center/plants/unassigned'),

  createPlant: (data) =>
    api.post('/control-center/plants', data),

  updatePlant: (id, data) =>
    api.patch(`/control-center/plants/${id}`, data),

  setPlantHmi: (id, enabled) =>
    api.patch(`/control-center/plants/${id}/hmi`, {
      enabled,
    }),

  // Existing registered device management.

  listDevices: (params) =>
    api.get('/control-center/devices', {
      params,
    }),

  registerDevice: (data) =>
    api.post('/control-center/devices', data),

  getDevice: (id) =>
    api.get(`/control-center/devices/${id}`),

  getProvisioning: (id) =>
    api.get(`/control-center/devices/${id}/provisioning`),

  rotateDeviceSecret: (id) =>
    api.post(`/control-center/devices/${id}/rotate-secret`),

  revokeDeviceSecret: (id) =>
    api.post(`/control-center/devices/${id}/revoke-secret`),

  reassignDevice: (id, data) =>
    api.patch(
      `/control-center/devices/${id}/assignment`,
      data
    ),

  setDeviceLifecycle: (id, data) =>
    api.patch(
      `/control-center/devices/${id}/lifecycle`,
      data
    ),

  deviceAudit: (id) =>
    api.get(`/control-center/devices/${id}/audit`),

  upsertDeviceChannel: (id, data) =>
    api.put(
      `/control-center/devices/${id}/channels`,
      data
    ),

  // IoT and dashboard monitoring.

  iotStatus: () =>
    api.get('/control-center/iot/status'),

  overview: () =>
    api.get('/control-center/overview'),

  // User approvals.

  listUsers: (queue = 'pending') =>
    api.get('/control-center/users', {
      params: { queue },
    }),

  approveUser: (id, data) =>
    api.post(
      `/control-center/users/${id}/approve`,
      data
    ),

  rejectUser: (id, data) =>
    api.post(
      `/control-center/users/${id}/reject`,
      data
    ),

  deleteUser: (id) =>
    api.delete(`/control-center/users/${id}`),

  deleteCompany: (id) =>
    api.delete(`/control-center/companies/${id}`),

};

// =========================================================
// MAIN CONTROL API
// =========================================================

export const mainControlAPI = {

  get: () =>
    api.get('/main-control'),

  setPlantPlc: (plantId, enabled) =>
    api.patch(
      `/main-control/plants/${plantId}/plc`,
      { enabled }
    ),

};

// =========================================================
// PLC API
// =========================================================

export const plcAPI = {

  listEquipment: (plantId) =>
    api.get('/plc/equipment', {
      params: plantId ? { plantId } : {},
    }),

  getEquipment: (id) =>
    api.get(`/plc/equipment/${id}`),

  listCommands: (params = {}) =>
    api.get('/plc/commands', { params }),

  sendCommand: (body) =>
    api.post('/plc/commands', body),

  /** Dedicated PLC protocol examples (DISCOVERY/TELEMETRY/COMMAND/COMMAND_RESULT). Not IoT. */
  getPayloadExamples: (deviceId) =>
    api.get(
      `/plc/devices/${deviceId}/payload-examples`
    ),

  /** @deprecated Prefer getPayloadExamples; retained for diagnostics only. */
  getPayloadConfig: (deviceId) =>
    api.get(
      `/plc/devices/${deviceId}/payload-config`
    ),

  mqttMessages: (deviceId) =>
    api.get(
      `/plc/devices/${deviceId}/mqtt-messages`
    ),

};

// =========================================================
// HMI API
// =========================================================

export const hmiAPI = {

  getDiagram: (plantId) =>
    api.get(`/hmi/${plantId}/diagram`),

  getState: (plantId) =>
    api.get(`/hmi/${plantId}/state`),

  sendCommand: (plantId, body) =>
    api.post(
      `/hmi/${plantId}/commands`,
      body
    ),

  sendMaster: (plantId, body) =>
    api.post(
      `/hmi/${plantId}/master`,
      body
    ),

};

// =========================================================
// NOVA SPACE OP API
// =========================================================

export const novaSpaceOpAPI = {

  chat: (data) =>
    api.post('/nova-space-op/chat', data),

  listThreads: () =>
    api.get('/nova-space-op/threads'),

  getMessages: (threadId) =>
    api.get(
      `/nova-space-op/threads/${threadId}/messages`
    ),

  clearThread: (threadId) =>
    api.post(
      `/nova-space-op/threads/${threadId}/clear`
    ),

};

export default api;
