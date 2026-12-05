// PURPOSE: Generate and print permanent SWARM hardware QR labels.
// QR content contains only the permanent device UID.

import { useRef, useState } from 'react';

import {
  Alert,
  Box,
  Button,
  Card,
  CardContent,
  Stack,
  Typography,
} from '@mui/material';

import {
  Download,
  Print,
  QrCode2,
} from '@mui/icons-material';

import { QRCodeSVG } from 'qrcode.react';

// =========================================================
// HELPERS
// =========================================================

const normalizeUid = (value) =>
  String(value || '').trim().toUpperCase();

const typeLabel = (type) => {
  if (type === 'IOT') return 'DATA LOGGER';
  if (type === 'PLC') return 'PLC CONTROLLER';

  return 'SWARM HARDWARE';
};

// =========================================================
// HARDWARE QR LABEL
// =========================================================

export default function HardwareQrLabel({
  deviceUid,
  deviceType,
}) {

  const qrRef = useRef(null);

  const [error, setError] = useState('');

  const uid = normalizeUid(deviceUid);

  const label = typeLabel(deviceType);

  const validUid = /^[A-Z0-9_-]{1,64}$/.test(uid);

  // =======================================================
  // GENERATE SVG
  // =======================================================

  const getQrSvg = () => {

    const element =
      qrRef.current?.querySelector('svg');

    if (!element) {

      throw new Error('QR code is unavailable.');
    }

    const svg = element.cloneNode(true);

    svg.setAttribute(
      'xmlns',
      'http://www.w3.org/2000/svg'
    );

    return new XMLSerializer()
      .serializeToString(svg);
  };

  // =======================================================
  // DOWNLOAD QR CODE
  // =======================================================

  const downloadQr = () => {

    setError('');

    try {

      const svg = getQrSvg();

      const blob = new Blob(
        [svg],
        {
          type: 'image/svg+xml;charset=utf-8',
        }
      );

      const url = URL.createObjectURL(blob);

      const link = document.createElement('a');

      link.href = url;

      link.download = `${uid}-QR.svg`;

      document.body.appendChild(link);

      link.click();

      link.remove();

      window.setTimeout(
        () => URL.revokeObjectURL(url),
        1000
      );

    } catch {

      setError('Unable to download QR code.');
    }
  };

  // =======================================================
  // PRINT HARDWARE LABEL
  // =======================================================

  const printLabel = () => {

    setError('');

    let printWindow;

    try {

      const svg = getQrSvg();

      printWindow = window.open(
        '',
        '_blank',
        'width=600,height=700'
      );

      if (!printWindow) {

        setError(
          'Print window was blocked. '
          + 'Allow pop-ups and try again.'
        );

        return;
      }

      printWindow.opener = null;

      const doc = printWindow.document;

      doc.title = `${uid} - SWARM Hardware Label`;

      const style = doc.createElement('style');

      style.textContent = `
        @page {
          margin: 8mm;
        }

        * {
          box-sizing: border-box;
        }

        body {
          margin: 0;
          padding: 10mm;
          background: #ffffff;
          color: #000000;
          font-family: Arial, Helvetica, sans-serif;
        }

        .label {
          width: 70mm;
          padding: 4mm;
          margin: 0 auto;
          text-align: center;
          border: 1px solid #000000;
          break-inside: avoid;
        }

        .brand {
          font-size: 24px;
          font-weight: 800;
          letter-spacing: 3px;
        }

        .subtitle {
          font-size: 11px;
          margin-bottom: 3mm;
        }

        .qr {
          width: 42mm;
          height: 42mm;
          margin: 0 auto;
        }

        .qr svg {
          display: block;
          width: 100%;
          height: 100%;
        }

        .type {
          margin-top: 3mm;
          font-size: 13px;
          font-weight: 700;
        }

        .uid {
          margin-top: 2mm;
          font-family: monospace;
          font-size: 10px;
          font-weight: 600;
          overflow-wrap: anywhere;
        }

        .instruction {
          margin-top: 3mm;
          font-size: 10px;
        }

        @media print {
          body {
            padding: 0;
          }

          .label {
            margin: 0;
          }
        }
      `;

      doc.head.appendChild(style);

      const container = doc.createElement('div');

      container.className = 'label';

      const addText = (className, content) => {

        const element = doc.createElement('div');

        element.className = className;

        element.textContent = content;

        container.appendChild(element);
      };

      addText('brand', 'SWARM');

      addText('subtitle', 'by nanoFarm');

      const qrContainer =
        doc.createElement('div');

      qrContainer.className = 'qr';

      const parsedSvg = new DOMParser()
        .parseFromString(svg, 'image/svg+xml');

      const importedSvg = doc.importNode(
        parsedSvg.documentElement,
        true
      );

      qrContainer.appendChild(importedSvg);

      container.appendChild(qrContainer);

      addText('type', label);

      addText('uid', uid);

      addText(
        'instruction',
        'Scan for hardware commissioning'
      );

      doc.body.appendChild(container);

      printWindow.focus();

      printWindow.requestAnimationFrame(() => {

        printWindow.requestAnimationFrame(() => {

          printWindow.print();
        });
      });

    } catch {

      printWindow?.close();

      setError('Unable to print hardware label.');
    }
  };

  // =======================================================
  // VALIDATION
  // =======================================================

  if (!validUid) {

    return (

      <Alert severity="error">

        Invalid permanent hardware UID.

      </Alert>

    );
  }

  // =======================================================
  // RENDER
  // =======================================================

  return (

    <Card variant="outlined">

      <CardContent>

        <Stack spacing={2}>

          <Stack

            direction="row"

            spacing={1}

            alignItems="center"

          >

            <QrCode2 color="primary" />

            <Typography

              variant="subtitle1"

              fontWeight={700}

            >

              Permanent Hardware QR Code

            </Typography>

          </Stack>

          <Box

            sx={{

              display: 'flex',

              justifyContent: 'center',

              p: 1,

            }}

          >

            <Box

              sx={{

                bgcolor: '#ffffff',

                color: '#000000',

                border: '1px solid #dddddd',

                borderRadius: 1,

                p: 2,

                width: '100%',

                maxWidth: 300,

                textAlign: 'center',

              }}

            >

              <Typography

                fontWeight={800}

                sx={{

                  fontSize: 24,

                  letterSpacing: 3,

                }}

              >

                SWARM

              </Typography>

              <Typography

                variant="caption"

                sx={{

                  color: '#555555',

                  display: 'block',

                  mb: 1,

                }}

              >

                by nanoFarm

              </Typography>

              <Box

                ref={qrRef}

                sx={{

                  display: 'flex',

                  justifyContent: 'center',

                  '& svg': {

                    width: '100%',

                    maxWidth: 220,

                    height: 'auto',

                  },

                }}

              >

                <QRCodeSVG

                  value={uid}

                  size={256}

                  level="H"

                  marginSize={4}

                  bgColor="#ffffff"

                  fgColor="#000000"

                />

              </Box>

              <Typography

                variant="subtitle2"

                fontWeight={800}

                sx={{ mt: 1 }}

              >

                {label}

              </Typography>

              <Typography

                sx={{

                  fontFamily: 'monospace',

                  fontSize: 11,

                  fontWeight: 600,

                  overflowWrap: 'anywhere',

                  mt: 1,

                }}

              >

                {uid}

              </Typography>

              <Typography

                variant="caption"

                sx={{

                  display: 'block',

                  color: '#555555',

                  mt: 1.5,

                }}

              >

                Scan for hardware commissioning

              </Typography>

            </Box>

          </Box>

          <Alert severity="info">

            This QR code contains only the permanent

            hardware UID. It does not contain MQTT

            credentials or customer information.

          </Alert>

          {error && (

            <Alert

              severity="error"

              onClose={() => setError('')}

            >

              {error}

            </Alert>

          )}

          <Stack

            direction={{

              xs: 'column',

              sm: 'row',

            }}

            spacing={1}

          >

            <Button

              fullWidth

              variant="outlined"

              startIcon={<Download />}

              onClick={downloadQr}

            >

              Download QR SVG

            </Button>

            <Button

              fullWidth

              variant="contained"

              startIcon={<Print />}

              onClick={printLabel}

            >

              Print Hardware Label

            </Button>

          </Stack>

        </Stack>

      </CardContent>

    </Card>

  );
}
