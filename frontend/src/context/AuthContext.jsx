// PURPOSE: Holds JWT session and role helpers for the React app.

import {
  createContext,
  useContext,
  useState,
  useCallback,
} from 'react';

import { authAPI } from '../services/api';
import { isNativeApp } from '../utils/networkError';

const AuthContext = createContext(null);

const toUserData = (authData) => ({
  id: authData.id,
  name: authData.name,
  email: authData.email,

  role: String(authData.role || '')
    .replace(/^ROLE_/, ''),

  plantIds: (authData.plantIds || []).map(Number),

  nodeIds: (authData.nodeIds || []).map(Number),

  companyId: authData.companyId || null,
});

export const useAuth = () => {

  const context = useContext(AuthContext);

  if (!context) {
    throw new Error(
      'useAuth must be used within AuthProvider'
    );
  }

  return context;
};

export const AuthProvider = ({ children }) => {

  const [user, setUser] = useState(() => {

    const stored = localStorage.getItem('user');

    return stored
      ? JSON.parse(stored)
      : null;
  });

  const [loading, setLoading] = useState(false);

  // ---------------------------------------------------------
  // Persist authenticated user
  // ---------------------------------------------------------

  const persistUser = useCallback((userData) => {

    localStorage.setItem(
      'user',
      JSON.stringify(userData)
    );

    setUser(userData);

    return userData;

  }, []);

  // ---------------------------------------------------------
  // Email and password authentication
  // ---------------------------------------------------------

  const login = useCallback(async (email, password) => {

    setLoading(true);

    try {

      const { data } = await authAPI.login({
        email,
        password,
      });

      const authData = data.data;

      localStorage.setItem(
        'token',
        authData.token
      );

      return persistUser(
        toUserData(authData)
      );

    } finally {

      setLoading(false);
    }

  }, [persistUser]);

  // ---------------------------------------------------------
  // Existing SSO authentication
  // ---------------------------------------------------------

  const loginWithSsoCode = useCallback(async (code) => {

    setLoading(true);

    try {

      const { data } = await authAPI.ssoCallback(
        code,
        isNativeApp()
      );

      const authData = data.data;

      localStorage.setItem(
        'token',
        authData.token
      );

      return persistUser(
        toUserData(authData)
      );

    } finally {

      setLoading(false);
    }

  }, [persistUser]);

  // ---------------------------------------------------------
  // Existing signup workflow
  // ---------------------------------------------------------

  const signup = useCallback(async (payload) => {

    setLoading(true);

    try {

      const { data } = await authAPI.signup(payload);

      const authData = data.data;

      if (!authData?.token) {

        return {
          pending: true,
        };
      }

      localStorage.setItem(
        'token',
        authData.token
      );

      return persistUser(
        toUserData(authData)
      );

    } finally {

      setLoading(false);
    }

  }, [persistUser]);

  // ---------------------------------------------------------
  // Refresh authenticated user
  // ---------------------------------------------------------

  const refreshUser = useCallback(async () => {

    const { data } = await authAPI.me();

    return persistUser(
      toUserData(data.data)
    );

  }, [persistUser]);

  // ---------------------------------------------------------
  // Logout
  // ---------------------------------------------------------

  const logout = useCallback(async () => {

    try {

      await authAPI.logout();

    } catch {

      // Preserve local logout even if API logout fails.
    }

    localStorage.removeItem('token');

    localStorage.removeItem('user');

    setUser(null);

  }, []);

  // ---------------------------------------------------------
  // Role recognition
  // ---------------------------------------------------------

  const isControlCenterAdmin =
    user?.role === 'CONTROL_CENTER_ADMIN';

  const isSuperAdmin =
    user?.role === 'SUPER_ADMIN';

  const isPlantAdmin =
    user?.role === 'PLANT_ADMIN';

  const isOperator =
    user?.role === 'OPERATOR';

  const isTechnician =
    user?.role === 'TECHNICIAN';

  // ---------------------------------------------------------
  // Existing management permissions
  // ---------------------------------------------------------

  const canManagePlants =
    isSuperAdmin || isPlantAdmin;

  const canManageUsers =
    isSuperAdmin || isPlantAdmin;

  // ---------------------------------------------------------
  // Hardware inventory permissions
  // ---------------------------------------------------------

  const canManageHardware =
    isControlCenterAdmin;

  const canCommissionHardware =
    isSuperAdmin || isTechnician;

  // ---------------------------------------------------------
  // Authentication context
  // ---------------------------------------------------------

  return (

    <AuthContext.Provider
      value={{

        user,

        login,

        loginWithSsoCode,

        signup,

        logout,

        refreshUser,

        loading,

        isControlCenterAdmin,

        isSuperAdmin,

        isPlantAdmin,

        isOperator,

        isTechnician,

        canManagePlants,

        canManageUsers,

        canManageHardware,

        canCommissionHardware,

      }}
    >

      {children}

    </AuthContext.Provider>
  );
};
