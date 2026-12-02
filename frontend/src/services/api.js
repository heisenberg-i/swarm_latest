// PURPOSE: Axios API client used by non-NOVA SWARM pages.
import axios from 'axios';
import { Capacitor } from '@capacitor/core';

const PRODUCTION_API = 'https://api.swarm.co.in/api';

export function resolveApiBase() {
  const envUrl = import.meta.env.VITE_API_URL;
  if (envUrl && String(envUrl).trim()) {
    return String(envUrl).trim();
  }
  try {
    if (import.meta.env.PROD && Capacitor.isNativePlatform()) {
      return PRODUCTION_API;
    }
  } catch {
    /* ignore missing Capacitor in some test/build contexts */
  }
  return '/api';
}

const api = axios.create({
  baseURL: resolveApiBase(),
  headers: { 'Content-Type': 'application/json' },
});

api.interceptors.request.use((config) => {
  const token = localStorage.getItem('token');
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});

api.interceptors.response.use(
  (response) => response,
  (error) => {
    const status = error.response?.status;
    const url = error.config?.url || '';
    const isPublicAuth = /\/auth\/(login|signup|sso|forgot-password)/.test(url);
    if (status === 401 && !isPublicAuth && localStorage.getItem('token')) {
      localStorage.removeItem('token');
      localStorage.removeItem('user');
      if (window.location.pathname !== '/login') {
        window.location.href = '/login';
      }
    }
    return Promise.reject(error);
  }
);

export const authAPI = {
  login: (data) => api.post('/auth/login', data),
  signup: (data) => api.post('/auth/signup', data),
  logout: () => api.post('/auth/logout'),
  me: () => api.get('/auth/me'),
  forgotPassword: (data) => api.post('/auth/forgot-password', data),
  changePassword: (data) => api.post('/auth/change-password', data),
  ssoConfig: () => api.get('/auth/sso/config'),
  ssoLoginUrl: (returnTo, native = false) => api.get('/auth/sso/login-url', {
    params: { returnTo, ...(native ? { native: true } : {}) },
  }),
  ssoSignupUrl: (returnTo, native = false) => api.get('/auth/sso/signup-url', {
    params: { returnTo, ...(native ? { native: true } : {}) },
  }),
  ssoCallback: (code, native = false) => api.post('/auth/sso/callback', {
    code,
    ...(native ? { native: true } : {}),
  }),
};

export const plantAPI = {
  getAll: () => api.get('/plants'),
  getById: (id) => api.get(`/plants/${id}`),
  create: (data) => api.post('/plants', data),
  update: (id, data) => api.put(`/plants/${id}`, data),
  delete: (id) => api.delete(`/plants/${id}`),
};

export const sensorAPI = {
  getAll: () => api.get('/sensor-nodes'),
  getByPlant: (plantId) => api.get(`/sensor-nodes/plant/${plantId}`),
  create: (data) => api.post('/sensor-nodes', data),
  update: (id, data) => api.put(`/sensor-nodes/${id}`, data),
  toggle: (id, enable) => api.patch(`/sensor-nodes/${id}/toggle`, { enable }),
  delete: (id) => api.delete(`/sensor-nodes/${id}`),
};

export const deviceAPI = {
  pair: (data) => api.post('/devices/pair', data),
  getSwarmUrl: () => api.get('/devices/swarm-url'),
  syncReadings: (data) => api.post('/devices/sync-readings', data),
  espInfo: (ip) => api.get('/devices/esp/info', { params: { ip } }),
  espStatus: (ip, password) => api.get('/devices/esp/status', { params: { ip, password } }),
  espConfigure: (ip, password, config) => api.post('/devices/esp/configure', config, { params: { ip, password } }),
};

export const fieldDeviceAPI = {
  list: (plantId) => api.get('/field-devices', { params: plantId ? { plantId } : {} }),
  get: (id) => api.get(`/field-devices/${id}`),
  upsertChannel: (id, data) => api.put(`/field-devices/${id}/channels`, data),
  rotateSecret: (id) => api.post(`/field-devices/${id}/rotate-secret`),
};

export const dashboardAPI = {
  getDashboard: (plantId) => api.get(`/dashboard/${plantId}`),
  getAnalytics: (plantId, params) => api.get(`/analytics/${plantId}`, { params }),
};

export const alertAPI = {
  getAll: (params) => api.get('/alerts', { params }),
  acknowledge: (id) => api.patch(`/alerts/${id}/acknowledge`),
  resolve: (id) => api.patch(`/alerts/${id}/resolve`),
};

export const notificationAPI = {
  getAll: () => api.get('/notifications'),
};

export const aiAPI = {
  getRecommendations: (plantId) => api.get(`/ai/recommendations/${plantId}`),
  acknowledge: (id) => api.patch(`/ai/recommendations/${id}/acknowledge`),
};

export const maintenanceAPI = {
  getByPlant: (plantId) => api.get(`/maintenance/${plantId}`),
};

export const reportAPI = {
  getAll: (plantId) => api.get('/reports', { params: { plantId } }),
  generate: (data) => api.post('/reports/generate', data),
};

export const userAPI = {
  getAll: () => api.get('/users'),
  create: (data) => api.post('/users', data),
  update: (id, data) => api.put(`/users/${id}`, data),
  disable: (id) => api.patch(`/users/${id}/disable`),
  enable: (id) => api.patch(`/users/${id}/enable`),
  delete: (id) => api.delete(`/users/${id}`),
};

export const settingsAPI = {
  getAll: () => api.get('/settings'),
  save: (data) => api.post('/settings', data),
};

export const partnerAPI = {
  listOrganizations: () => api.get('/admin/partner/organizations'),
  createOrganization: (data) => api.post('/admin/partner/organizations', data),
  updateOrganization: (id, data) => api.put(`/admin/partner/organizations/${id}`, data),
  listApiKeys: (organizationId) => api.get('/admin/partner/api-keys', { params: { organizationId } }),
  createApiKey: (data) => api.post('/admin/partner/api-keys', data),
  revokeApiKey: (id) => api.delete(`/admin/partner/api-keys/${id}`),
};

export const catalogAPI = {
  getSensorTypes: () => api.get('/catalog/sensor-types'),
};

export const controlCenterAPI = {
  listCompanies: () => api.get('/control-center/companies'),
  createCompany: (data) => api.post('/control-center/companies', data),
  getCompany: (id) => api.get(`/control-center/companies/${id}`),
  updateCompany: (id, data) => api.patch(`/control-center/companies/${id}`, data),
  disableCompany: (id) => api.patch(`/control-center/companies/${id}/disable`),
  enableCompany: (id) => api.patch(`/control-center/companies/${id}/enable`),
  createSuperAdmin: (id, data) => api.post(`/control-center/companies/${id}/super-admin`, data),
  assignPlants: (id, data) => api.put(`/control-center/companies/${id}/plants`, data),
  listPlants: () => api.get('/control-center/plants'),
  listUnassignedPlants: () => api.get('/control-center/plants/unassigned'),
  createPlant: (data) => api.post('/control-center/plants', data),
  updatePlant: (id, data) => api.patch(`/control-center/plants/${id}`, data),
  setPlantHmi: (id, enabled) => api.patch(`/control-center/plants/${id}/hmi`, { enabled }),
  listDevices: (params) => api.get('/control-center/devices', { params }),
  registerDevice: (data) => api.post('/control-center/devices', data),
  getDevice: (id) => api.get(`/control-center/devices/${id}`),
  getProvisioning: (id) => api.get(`/control-center/devices/${id}/provisioning`),
  rotateDeviceSecret: (id) => api.post(`/control-center/devices/${id}/rotate-secret`),
  revokeDeviceSecret: (id) => api.post(`/control-center/devices/${id}/revoke-secret`),
  reassignDevice: (id, data) => api.patch(`/control-center/devices/${id}/assignment`, data),
  setDeviceLifecycle: (id, data) => api.patch(`/control-center/devices/${id}/lifecycle`, data),
  deviceAudit: (id) => api.get(`/control-center/devices/${id}/audit`),
  upsertDeviceChannel: (id, data) => api.put(`/control-center/devices/${id}/channels`, data),
  iotStatus: () => api.get('/control-center/iot/status'),
  overview: () => api.get('/control-center/overview'),
  listUsers: (queue = 'pending') => api.get('/control-center/users', { params: { queue } }),
  approveUser: (id, data) => api.post(`/control-center/users/${id}/approve`, data),
  rejectUser: (id) => api.post(`/control-center/users/${id}/reject`),
  deleteUser: (id) => api.delete(`/control-center/users/${id}`),
  deleteCompany: (id) => api.delete(`/control-center/companies/${id}`),
};

export const mainControlAPI = {
  get: () => api.get('/main-control'),
  setPlantPlc: (plantId, enabled) => api.patch(`/main-control/plants/${plantId}/plc`, { enabled }),
};

export const plcAPI = {
  listEquipment: (plantId) => api.get('/plc/equipment', { params: plantId ? { plantId } : {} }),
  sendCommand: (body) => api.post('/plc/commands', body),
  getPayloadConfig: (deviceId) => api.get(`/plc/devices/${deviceId}/payload-config`),
  savePayloadConfig: (deviceId, body) => api.put(`/plc/devices/${deviceId}/payload-config`, body),
  previewPayload: (deviceId, schemaJson) => api.post(`/plc/devices/${deviceId}/payload-preview`, { schemaJson }),
  mqttMessages: (deviceId) => api.get(`/plc/devices/${deviceId}/mqtt-messages`),
};

export const hmiAPI = {
  getDiagram: (plantId) => api.get(`/hmi/${plantId}/diagram`),
  getState: (plantId) => api.get(`/hmi/${plantId}/state`),
  sendCommand: (plantId, body) => api.post(`/hmi/${plantId}/commands`, body),
  sendMaster: (plantId, body) => api.post(`/hmi/${plantId}/master`, body),
};

export const novaSpaceOpAPI = {
  chat: (data) => api.post('/nova-space-op/chat', data),
  listThreads: () => api.get('/nova-space-op/threads'),
  getMessages: (threadId) => api.get(`/nova-space-op/threads/${threadId}/messages`),
  clearThread: (threadId) => api.post(`/nova-space-op/threads/${threadId}/clear`),
};

export default api;
