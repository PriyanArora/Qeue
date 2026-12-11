import { defineConfig, devices } from '@playwright/test';

// Runs against the Compose stack, which serves the web client on port 3000.
export default defineConfig({
  testDir: 'e2e',
  retries: 0,
  use: { baseURL: 'http://localhost:3000' },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
});
