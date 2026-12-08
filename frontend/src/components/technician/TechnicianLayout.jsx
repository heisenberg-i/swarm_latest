// PURPOSE: SWARM Technician application shell.
// Dedicated navigation for hardware commissioning personnel.

import {
  Engineering,
  LockReset,
} from '@mui/icons-material';

import AppChrome from '../layout/AppChrome';

// =========================================================
// TECHNICIAN NAVIGATION
// =========================================================

const menuItems = [

  {
    text: 'Hardware Commissioning',

    icon: <Engineering />,

    path: '/technician',

    section: 'Field Operations',
  },

  {
    text: 'Change Password',

    icon: <LockReset />,

    path: '/change-password',

    section: 'Account',
  },

];

// =========================================================
// TECHNICIAN APPLICATION LAYOUT
// =========================================================

export default function TechnicianLayout() {

  return (

    <AppChrome

      menuItems={menuItems}

      subtitle="Hardware commissioning and field operations"

    />

  );
}

