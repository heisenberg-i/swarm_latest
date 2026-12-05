// PURPOSE: React router for Control Center,
// plant application and Technician commissioning.
// Existing NOVA and Capacitor routes preserved.

import { useEffect } from 'react';

import {
  Routes,
  Route,
  Navigate,
  useNavigate,
} from 'react-router-dom';

import { useAuth } from './context/AuthContext';

// =========================================================
// APPLICATION LAYOUTS
// =========================================================

import MainLayout from './components/layout/MainLayout';

import ControlCenterLayout from
  './components/control-center/ControlCenterLayout';

import TechnicianLayout from
  './components/technician/TechnicianLayout';

// =========================================================
// AUTHENTICATION PAGES
// =========================================================

import Login from './pages/Login';
import Signup from './pages/Signup';
import AuthCallback from './pages/AuthCallback';
import ChangePassword from './pages/ChangePassword';

// =========================================================
// PLANT APPLICATION PAGES
// =========================================================

import Dashboard from './pages/Dashboard';
import Plants from './pages/Plants';
import Sensors from './pages/Sensors';
import FieldDeviceDetail from './pages/FieldDeviceDetail';
import Analytics from './pages/Analytics';
import Alerts from './pages/Alerts';
import AIRecommendations from './pages/AIRecommendations';
import Maintenance from './pages/Maintenance';
import Reports from './pages/Reports';
import Users from './pages/Users';
import Settings from './pages/Settings';
import MainControl from './pages/MainControl';
import PlcManagement from './pages/PlcManagement';
import Partners from './pages/Partners';
import Notifications from './pages/Notifications';
import Help from './pages/Help';
import NovaSpaceOp from './pages/NovaSpaceOp';
import PlantHmi from './pages/PlantHmi';

// =========================================================
// CONTROL CENTER PAGES
// =========================================================

import Companies from './pages/control-center/Companies';

import CompanyDetail from
  './pages/control-center/CompanyDetail';

import PlantInventory from
  './pages/control-center/PlantInventory';

import Overview from './pages/control-center/Overview';
import Approvals from './pages/control-center/Approvals';
import HmiAccess from './pages/control-center/HmiAccess';
import Devices from './pages/control-center/Devices';
import DeviceDetail from './pages/control-center/DeviceDetail';
import IotStatus from './pages/control-center/IotStatus';

// =========================================================
// TECHNICIAN PAGES
// =========================================================

import TechnicianDashboard from
  './pages/TechnicianDashboard';

// =========================================================
// UTILITIES
// =========================================================

import { isNativeApp } from './utils/networkError';

import {
  getHomeRoute,
  shouldShowControlCenter,
  shouldShowTechnician,
} from './utils/homeRoute';

// =========================================================
// ROLE DEFINITIONS
// =========================================================

const PLANT_APPLICATION_ROLES = [
  'SUPER_ADMIN',
  'PLANT_ADMIN',
  'OPERATOR',
];

const COMMISSIONING_ROLES = [
  'SUPER_ADMIN',
  'TECHNICIAN',
];

// =========================================================
// PROTECTED ROUTE
// =========================================================

const ProtectedRoute = ({ children, roles }) => {

  const { user } = useAuth();

  if (!user) {
    return <Navigate to="/login" replace />;
  }

  if (roles && !roles.includes(user.role)) {

    return (
      <Navigate
        to={getHomeRoute(user.role)}
        replace
      />
    );
  }

  return children;
};

// =========================================================
// MAIN APPLICATION ROUTER
// =========================================================

function App() {

  const { user } = useAuth();

  const navigate = useNavigate();

  const home = user
    ? getHomeRoute(user.role)
    : '/login';

  const controlUi = shouldShowControlCenter(user);

  const technicianUi = shouldShowTechnician(user);

  // =======================================================
  // EXISTING CAPACITOR NATIVE APP INTEGRATION
  // =======================================================

  useEffect(() => {

    if (!isNativeApp()) return undefined;

    let backHandle;
    let urlHandle;

    (async () => {

      const { App: CapApp } =
        await import('@capacitor/app');

      backHandle = await CapApp.addListener(
        'backButton',
        ({ canGoBack }) => {

          if (
            canGoBack ||
            window.history.length > 1
          ) {

            window.history.back();

          } else {

            CapApp.exitApp();
          }
        }
      );

      urlHandle = await CapApp.addListener(
        'appUrlOpen',
        async ({ url }) => {

          try {

            const { Browser } =
              await import('@capacitor/browser');

            await Browser.close().catch(() => {});

          } catch {

            // Browser plugin may be unavailable.
          }

          try {

            const parsed = new URL(url);

            const isSsoCallback =
              parsed.protocol === 'com.nanofarm.swarm:' &&
              parsed.hostname === 'auth' &&
              parsed.pathname.startsWith('/callback');

            if (!isSsoCallback) return;

            const code =
              parsed.searchParams.get('code');

            const error =
              parsed.searchParams.get('error');

            const qs = new URLSearchParams();

            if (code) qs.set('code', code);

            if (error) qs.set('error', error);

            navigate(
              `/auth/callback?${qs.toString()}`,
              { replace: true }
            );

          } catch {

            // Ignore malformed deep links.
          }
        }
      );

    })();

    return () => {
      backHandle?.remove();
      urlHandle?.remove();
    };

  }, [navigate]);

  // =======================================================
  // APPLICATION ROUTES
  // =======================================================

  return (

    <Routes>

      {/* PUBLIC AUTHENTICATION ROUTES */}

      <Route
        path="/login"
        element={
          user
            ? <Navigate to={home} replace />
            : <Login />
        }
      />

      <Route
        path="/signup"
        element={
          user
            ? <Navigate to={home} replace />
            : <Signup />
        }
      />

      <Route
        path="/auth/callback"
        element={<AuthCallback />}
      />

      {/* =================================================
          CONTROL CENTER APPLICATION
          ================================================= */}

      {controlUi ? (

        <Route

          path="/"

          element={

            <ProtectedRoute
              roles={['CONTROL_CENTER_ADMIN']}
            >

              <ControlCenterLayout />

            </ProtectedRoute>

          }

        >

          <Route
            index
            element={<Navigate to="/overview" replace />}
          />

          <Route
            path="overview"
            element={<Overview />}
          />

          <Route
            path="companies"
            element={<Companies />}
          />

          <Route
            path="companies/:id"
            element={<CompanyDetail />}
          />

          <Route
            path="plants"
            element={<PlantInventory />}
          />

          <Route
            path="approvals"
            element={<Approvals />}
          />

          <Route
            path="hmi-access"
            element={<HmiAccess />}
          />

          <Route
            path="devices"
            element={<Devices />}
          />

          <Route
            path="devices/:id"
            element={<DeviceDetail />}
          />

          <Route
            path="iot"
            element={<IotStatus />}
          />

          <Route
            path="change-password"
            element={<ChangePassword />}
          />

        </Route>

      ) : technicianUi ? (

        /* ===============================================
           DEDICATED TECHNICIAN APPLICATION
           =============================================== */

        <Route

          path="/"

          element={

            <ProtectedRoute roles={['TECHNICIAN']}>

              <TechnicianLayout />

            </ProtectedRoute>

          }

        >

          <Route

            index

            element={
              <Navigate to="/technician" replace />
            }

          />

          <Route

            path="technician"

            element={<TechnicianDashboard />}

          />

          <Route

            path="change-password"

            element={<ChangePassword />}

          />

        </Route>

      ) : (

        /* ===============================================
           EXISTING PLANT MONITORING APPLICATION
           =============================================== */

        <Route

          path="/"

          element={

            <ProtectedRoute
              roles={PLANT_APPLICATION_ROLES}
            >

              <MainLayout />

            </ProtectedRoute>

          }

        >

          <Route
            index
            element={<Navigate to={home} replace />}
          />

          <Route
            path="dashboard"
            element={<Dashboard />}
          />

          <Route
            path="plant-hmi"
            element={<PlantHmi />}
          />

          <Route

            path="plants"

            element={

              <ProtectedRoute
                roles={['SUPER_ADMIN', 'PLANT_ADMIN']}
              >

                <Plants />

              </ProtectedRoute>

            }

          />

          <Route

            path="sensors"

            element={

              <ProtectedRoute
                roles={PLANT_APPLICATION_ROLES}
              >

                <Sensors />

              </ProtectedRoute>

            }

          />

          <Route

            path="sensors/:id"

            element={

              <ProtectedRoute
                roles={PLANT_APPLICATION_ROLES}
              >

                <FieldDeviceDetail />

              </ProtectedRoute>

            }

          />

          <Route

            path="connect-device"

            element={

              <Navigate
                to="/sensors?tab=pair"
                replace
              />

            }

          />

          <Route
            path="analytics"
            element={<Analytics />}
          />

          <Route
            path="alerts"
            element={<Alerts />}
          />

          <Route
            path="ai"
            element={<AIRecommendations />}
          />

          <Route
            path="maintenance"
            element={<Maintenance />}
          />

          <Route
            path="reports"
            element={<Reports />}
          />

          <Route

            path="users"

            element={

              <ProtectedRoute
                roles={['SUPER_ADMIN', 'PLANT_ADMIN']}
              >

                <Users />

              </ProtectedRoute>

            }

          />

          <Route

            path="partners"

            element={

              <ProtectedRoute roles={['SUPER_ADMIN']}>

                <Partners />

              </ProtectedRoute>

            }

          />

          <Route

            path="main-control"

            element={

              <ProtectedRoute roles={['SUPER_ADMIN']}>

                <MainControl />

              </ProtectedRoute>

            }

          />

          <Route

            path="plc"

            element={

              <ProtectedRoute roles={['SUPER_ADMIN']}>

                <PlcManagement />

              </ProtectedRoute>

            }

          />

          <Route

            path="settings"

            element={

              <ProtectedRoute roles={['SUPER_ADMIN']}>

                <Settings />

              </ProtectedRoute>

            }

          />

          {/* SUPER ADMIN HARDWARE COMMISSIONING */}

          <Route

            path="technician"

            element={

              <ProtectedRoute roles={COMMISSIONING_ROLES}>

                <TechnicianDashboard />

              </ProtectedRoute>

            }

          />

          <Route
            path="notifications"
            element={<Notifications />}
          />

          <Route
            path="change-password"
            element={<ChangePassword />}
          />

          <Route

            path="help"

            element={

              <ProtectedRoute
                roles={PLANT_APPLICATION_ROLES}
              >

                <Help />

              </ProtectedRoute>

            }

          />

          <Route
            path="nova-space-op"
            element={<NovaSpaceOp />}
          />

        </Route>

      )}

      {/* FALLBACK TO AUTHORIZED HOME PAGE */}

      <Route

        path="*"

        element={<Navigate to={home} replace />}

      />

    </Routes>

  );
}

export default App;

