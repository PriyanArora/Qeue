import path from 'node:path';
import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { loadEnv } from 'vite';
import { defineConfig } from 'vitest/config';

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '.', '');
  const apiBaseUrl = (env.VITE_API_BASE_URL ?? '').replace(/\/$/, '');
  const apiProxy = {
    target: apiBaseUrl || 'http://localhost:8080',
    changeOrigin: true,
  };

  return {
    plugins: [react(), tailwindcss()],
    resolve: {
      alias: { '@': path.resolve(__dirname, './src') },
    },
    server: {
      proxy: {
        '/api': apiProxy,
      },
    },
    preview: {
      proxy: {
        '/api': apiProxy,
      },
    },
    test: {
      environment: 'jsdom',
      // Pin the test clock to UTC so timezone tests fail if code falls back to the browser zone.
      env: { TZ: 'UTC' },
      setupFiles: ['./src/test/setup.ts'],
    },
  };
});
