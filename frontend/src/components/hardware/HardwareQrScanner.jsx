// PURPOSE: Local QR scanning for SWARM hardware commissioning.

import {
  useCallback,
  useEffect,
  useRef,
  useState,
} from 'react';

import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  Stack,
  Typography,
} from '@mui/material';

import {
  CameraAlt,
  Cameraswitch,
  QrCodeScanner,
  UploadFile,
} from '@mui/icons-material';

import jsQR from 'jsqr';

const UID_PATTERN = /^SWARM-(DL|PLC)-[A-F0-9]{32}$/;
const SCAN_INTERVAL = 150;
const MAX_IMAGE_SIZE = 15 * 1024 * 1024;

export default function HardwareQrScanner({
  open,
  onClose,
  onScan,
}) {
  const videoRef = useRef(null);
  const streamRef = useRef(null);
  const frameRef = useRef(null);
  const generationRef = useRef(0);
  const completedRef = useRef(false);
  const canvasRef = useRef(null);
  const fileRef = useRef(null);
  const callbacksRef = useRef({ onClose, onScan });

  const [busy, setBusy] = useState(false);
  const [running, setRunning] = useState(false);
  const [facing, setFacing] = useState('environment');
  const [error, setError] = useState('');

  useEffect(() => {
    callbacksRef.current = { onClose, onScan };
  }, [onClose, onScan]);

  // Stop scanning and release all camera tracks.

  const stopCamera = useCallback(() => {
    generationRef.current += 1;

    if (frameRef.current !== null) {
      cancelAnimationFrame(frameRef.current);
      frameRef.current = null;
    }

    streamRef.current?.getTracks().forEach(
      (track) => track.stop()
    );

    streamRef.current = null;

    if (videoRef.current) {
      videoRef.current.pause();
      videoRef.current.srcObject = null;
    }
  }, []);

  useEffect(() => {
    if (open) {
      completedRef.current = false;
      setError('');
      setBusy(false);
      setRunning(false);
      setFacing('environment');
    }

    return stopCamera;
  }, [open, stopCamera]);

  // Decode image data locally.

  const decode = useCallback((source, width, height) => {
    if (!width || !height) return null;

    const scale = Math.min(
      1,
      1280 / Math.max(width, height)
    );

    const w = Math.max(1, Math.round(width * scale));
    const h = Math.max(1, Math.round(height * scale));

    if (!canvasRef.current) {
      canvasRef.current = document.createElement('canvas');
    }

    const canvas = canvasRef.current;

    if (canvas.width !== w) canvas.width = w;
    if (canvas.height !== h) canvas.height = h;

    const context = canvas.getContext('2d', {
      willReadFrequently: true,
    });

    if (!context) return null;

    context.drawImage(source, 0, 0, w, h);

    const pixels = context.getImageData(0, 0, w, h);

    return jsQR(pixels.data, w, h, {
      inversionAttempts: 'attemptBoth',
    })?.data || null;
  }, []);

  // Accept only valid SWARM hardware identifiers.

  const acceptQr = useCallback((value) => {
    if (completedRef.current) return false;

    const uid = String(value || '')
      .trim()
      .toUpperCase();

    if (!UID_PATTERN.test(uid)) {
      setError('Invalid SWARM hardware QR code.');
      return false;
    }

    completedRef.current = true;

    stopCamera();

    setRunning(false);
    setBusy(false);
    setError('');

    callbacksRef.current.onClose?.();
    callbacksRef.current.onScan?.(uid);

    return true;
  }, [stopCamera]);

  // Start camera and continuously scan frames.

  const startCamera = async (mode = facing) => {
    stopCamera();

    const generation = generationRef.current;

    setRunning(false);
    setBusy(true);
    setError('');

    if (
      !window.isSecureContext ||
      !navigator.mediaDevices?.getUserMedia
    ) {
      setError(
        'Camera access requires HTTPS or localhost. '
        + 'Upload a QR image or enter the UID manually.'
      );

      setBusy(false);
      return;
    }

    let stream;

    try {
      stream = await navigator.mediaDevices.getUserMedia({
        audio: false,
        video: {
          facingMode: { ideal: mode },
          width: { ideal: 1280 },
          height: { ideal: 720 },
        },
      });

      if (
        generation !== generationRef.current ||
        completedRef.current
      ) {
        stream.getTracks().forEach(
          (track) => track.stop()
        );

        return;
      }

      streamRef.current = stream;

      const video = videoRef.current;

      if (!video) {
        throw new Error('Camera preview unavailable');
      }

      video.srcObject = stream;

      await video.play();

      if (
        generation !== generationRef.current ||
        completedRef.current
      ) {
        stream.getTracks().forEach(
          (track) => track.stop()
        );

        return;
      }

      setRunning(true);
      setBusy(false);

      let lastScan = 0;

      const scanFrame = (time) => {
        if (
          generation !== generationRef.current ||
          completedRef.current
        ) {
          return;
        }

        if (
          video.readyState >= 2 &&
          time - lastScan >= SCAN_INTERVAL
        ) {
          lastScan = time;

          try {
            const value = decode(
              video,
              video.videoWidth,
              video.videoHeight
            );

            if (value && acceptQr(value)) return;

          } catch {
            // Skip unreadable frames.
          }
        }

        frameRef.current =
          requestAnimationFrame(scanFrame);
      };

      frameRef.current =
        requestAnimationFrame(scanFrame);

    } catch (err) {
      stream?.getTracks().forEach(
        (track) => track.stop()
      );

      if (generation !== generationRef.current) {
        return;
      }

      stopCamera();

      setRunning(false);
      setBusy(false);

      setError(
        err.name === 'NotAllowedError'
          ? 'Camera permission denied.'
          : 'Camera unavailable. Try image upload or manual UID entry.'
      );
    }
  };

  // Switch between front and rear cameras.

  const switchCamera = () => {
    const next =
      facing === 'environment'
        ? 'user'
        : 'environment';

    setFacing(next);
    startCamera(next);
  };

  // Read QR code from a locally selected image.

  const scanImage = async (event) => {
    const file = event.target.files?.[0];

    event.target.value = '';

    if (!file) return;

    if (file.size > MAX_IMAGE_SIZE) {
      setError('Image exceeds the 15 MB limit.');
      return;
    }

    if (file.type && !file.type.startsWith('image/')) {
      setError('Select a valid image file.');
      return;
    }

    stopCamera();

    const generation = generationRef.current;

    setRunning(false);
    setBusy(true);
    setError('');

    const url = URL.createObjectURL(file);

    try {
      const image = new Image();

      await new Promise((resolve, reject) => {
        image.onload = resolve;
        image.onerror = reject;
        image.src = url;
      });

      if (
        generation !== generationRef.current ||
        completedRef.current
      ) {
        return;
      }

      const value = decode(
        image,
        image.naturalWidth,
        image.naturalHeight
      );

      if (!value) {
        setError('No readable QR code found.');
        return;
      }

      acceptQr(value);

    } catch {
      if (generation === generationRef.current) {
        setError('Unable to decode the selected image.');
      }

    } finally {
      URL.revokeObjectURL(url);

      if (generation === generationRef.current) {
        setBusy(false);
      }
    }
  };

  const close = () => {
    completedRef.current = true;

    stopCamera();

    setRunning(false);
    setBusy(false);

    callbacksRef.current.onClose?.();
  };

  return (
    <Dialog
      open={open}
      onClose={close}
      fullWidth
      maxWidth="sm"
    >
      <DialogTitle>
        <Stack
          direction="row"
          spacing={1}
          alignItems="center"
        >
          <QrCodeScanner color="primary" />
          <Typography variant="h6" fontWeight={700}>
            Scan SWARM Hardware
          </Typography>
        </Stack>
      </DialogTitle>

      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>

          <Typography
            variant="body2"
            color="text.secondary"
          >
            Position the permanent hardware QR label
            inside the camera preview.
          </Typography>

          <Box
            sx={{
              position: 'relative',
              width: '100%',
              aspectRatio: '4 / 3',
              bgcolor: '#101010',
              borderRadius: 2,
              overflow: 'hidden',
            }}
          >
            <Box
              component="video"
              ref={videoRef}
              autoPlay
              muted
              playsInline
              sx={{
                width: '100%',
                height: '100%',
                objectFit: 'contain',
              }}
            />

            {running && (
              <Box
                sx={{
                  position: 'absolute',
                  inset: '15%',
                  border: '2px solid white',
                  borderRadius: 2,
                  pointerEvents: 'none',
                }}
              />
            )}

            {!running && (
              <Stack
                spacing={1}
                alignItems="center"
                justifyContent="center"
                sx={{
                  position: 'absolute',
                  inset: 0,
                  color: 'white',
                }}
              >
                {busy
                  ? <CircularProgress color="inherit" />
                  : <CameraAlt sx={{ fontSize: 48 }} />}

                <Typography variant="body2">
                  {busy
                    ? 'Processing...'
                    : 'Camera is not running'}
                </Typography>
              </Stack>
            )}
          </Box>

          {error && (
            <Alert severity="warning">
              {error}
            </Alert>
          )}

          <Stack
            direction={{ xs: 'column', sm: 'row' }}
            spacing={1}
          >
            <Button
              fullWidth
              variant="contained"
              startIcon={<CameraAlt />}
              disabled={busy || running}
              onClick={() => startCamera()}
            >
              Start Camera
            </Button>

            <Button
              fullWidth
              variant="outlined"
              startIcon={<Cameraswitch />}
              disabled={busy || !running}
              onClick={switchCamera}
            >
              Switch Camera
            </Button>
          </Stack>

          <input
            ref={fileRef}
            type="file"
            accept="image/*"
            hidden
            onChange={scanImage}
          />

          <Button
            fullWidth
            variant="outlined"
            startIcon={<UploadFile />}
            disabled={busy}
            onClick={() => fileRef.current?.click()}
          >
            Upload QR Image
          </Button>

          <Alert severity="info">
            QR decoding happens locally. Camera images
            are not uploaded to the SWARM server.
          </Alert>

        </Stack>
      </DialogContent>

      <DialogActions>
        <Button onClick={close}>
          Close / Enter UID Manually
        </Button>
      </DialogActions>
    </Dialog>
  );
}
