import { defineConfig } from '@playwright/test';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

function findPlaywrightFirefoxExecutable(): string | undefined {
  const localAppData = process.env['LOCALAPPDATA'];
  if (!localAppData) return undefined;
  const base = path.join(localAppData, 'ms-playwright');
  if (!fs.existsSync(base)) return undefined;
  const ffDir = fs.readdirSync(base).find(name => name.startsWith('firefox-'));
  if (!ffDir) return undefined;
  const exe = path.join(base, ffDir, 'firefox', 'firefox.exe');
  return fs.existsSync(exe) ? exe : undefined;
}

const firefoxExecutable = findPlaywrightFirefoxExecutable();

export default defineConfig({
  testDir: './e2e',
  outputDir: path.join(os.tmpdir(), 'sigesmed-playwright-results'),
  timeout: 180_000,
  expect: {
    timeout: 15_000
  },
  fullyParallel: false,
  workers: 1,
  retries: 0,
  reporter: [['list']],
  use: {
    baseURL: process.env['SIGESMED_E2E_BASE_URL'] || 'http://localhost:4200',
    headless: true,
    acceptDownloads: true,
    trace: 'off'
  },
  projects: [
    {
      name: 'chrome-desktop',
      use: {
        browserName: 'chromium',
        channel: 'chrome',
        viewport: { width: 1280, height: 800 }
      }
    },
    {
      name: 'chrome-mobile',
      use: {
        browserName: 'chromium',
        channel: 'chrome',
        viewport: { width: 375, height: 812 }
      }
    },
    {
      name: 'firefox-desktop',
      use: {
        browserName: 'firefox',
        viewport: { width: 1280, height: 800 },
        launchOptions: firefoxExecutable ? { executablePath: firefoxExecutable } : {}
      }
    }
  ]
});
