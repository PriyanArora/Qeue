import path from 'node:path';
import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

// The browser only calls same-origin /api, which dev and preview forward to the local gateway
const apiProxy = { '/api': { target: 'http://localhost:8080', changeOrigin: true } };

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: { '@': path.resolve(import.meta.dirname, './src') },
  },
  server: { proxy: apiProxy },
  preview: { proxy: apiProxy },
  test: {
    // Playwright owns e2e, so Vitest only collects tests under src.
    dir: 'src',
    environment: 'jsdom',
    // Pin the test clock to UTC so timezone tests fail if code falls back to the browser zone.
    env: { TZ: 'UTC' },
    setupFiles: ['./src/test/setup.ts'],
  },
});
