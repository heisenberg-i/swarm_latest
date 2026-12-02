// PURPOSE: Readable JSON payload preview with copy for PLC/IoT MQTT examples.
import { useState } from 'react';
import { Box, Button, Stack, Typography } from '@mui/material';
import { ContentCopy, Check } from '@mui/icons-material';
import { MONO } from '../../theme';

function highlight(json) {
  const escaped = json
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;');
  return escaped.replace(
    /("(\\u[a-zA-Z0-9]{4}|\\[^u]|[^\\"])*"(\s*:)?|\b(true|false|null)\b|-?\d+(?:\.\d*)?(?:[eE][+-]?\d+)?)/g,
    (match) => {
      let cls = 'json-number';
      if (/^"/.test(match)) {
        cls = /:$/.test(match) ? 'json-key' : 'json-string';
      } else if (/true|false/.test(match)) {
        cls = 'json-bool';
      } else if (/null/.test(match)) {
        cls = 'json-null';
      }
      return `<span class="${cls}">${match}</span>`;
    },
  );
}

export default function JsonPreview({ title, value, emptyLabel = 'No payload yet' }) {
  const [copied, setCopied] = useState(false);
  const text = value == null ? '' : JSON.stringify(value, null, 2);

  const copy = async () => {
    if (!text) return;
    try {
      await navigator.clipboard.writeText(text);
      setCopied(true);
      setTimeout(() => setCopied(false), 1500);
    } catch { /* ignore */ }
  };

  return (
    <Box>
      <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
        {title && <Typography variant="subtitle2">{title}</Typography>}
        <Button
          size="small"
          startIcon={copied ? <Check /> : <ContentCopy />}
          onClick={copy}
          disabled={!text}
        >
          {copied ? 'Copied' : 'Copy'}
        </Button>
      </Stack>
      <Box
        component="pre"
        sx={{
          m: 0,
          p: 2,
          borderRadius: 2,
          overflow: 'auto',
          maxHeight: 360,
          fontFamily: MONO,
          fontSize: 12.5,
          lineHeight: 1.55,
          bgcolor: (t) => (t.palette.mode === 'dark' ? '#0A101C' : '#0F172A'),
          color: '#E2E8F0',
          border: '1px solid rgba(148,163,184,0.16)',
          '& .json-key': { color: '#7DD3FC' },
          '& .json-string': { color: '#86EFAC' },
          '& .json-number': { color: '#FBBF24' },
          '& .json-bool': { color: '#C4B5FD' },
          '& .json-null': { color: '#94A3B8' },
        }}
        dangerouslySetInnerHTML={{ __html: text ? highlight(text) : emptyLabel }}
      />
    </Box>
  );
}
