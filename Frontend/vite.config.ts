import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';
import path from 'node:path';

// https://vite.dev/config/
// Keep packaged Android and Netlify on one origin, including voice streaming.
// Use a dedicated deployment variable so legacy Render VITE_* settings cannot split traffic.
const backend = new URL(process.env.DUKAAN_BACKEND_ORIGIN || 'https://16.112.208.186');
if (backend.protocol !== 'https:' || backend.username || backend.password ||
    backend.pathname !== '/' || backend.search || backend.hash) {
  throw new Error('DUKAAN_BACKEND_ORIGIN must be an HTTPS origin');
}
export default defineConfig(({ command }) => ({
  define: command === 'build' ? {
    'import.meta.env.VITE_API_URL': JSON.stringify(backend.origin + '/api'),
    'import.meta.env.VITE_VOICE_WS_URL': JSON.stringify('wss://' + backend.host + '/ws/voice-assistant'),
  } : {},
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: {
      '@': path.resolve(import.meta.dirname, './src'),
    },
  },
  server: {
    port: 5173,
    open: false,
  },
  preview: {
    port: 4173,
  },
}));
