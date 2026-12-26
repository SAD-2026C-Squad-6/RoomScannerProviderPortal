import { fileURLToPath, URL } from 'node:url'

import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { loadEnv } from 'vite'
import { defineConfig } from 'vitest/config'

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  // In dev the SPA talks to the API Gateway through this proxy, so no CORS setup is needed locally.
  const gatewayUrl = env.VITE_DEV_PROXY_TARGET || 'http://localhost:8080'

  return {
    plugins: [react(), tailwindcss()],
    // Always a literal, so builds without mock mode drop src/mocks entirely (see src/main.tsx).
    define: {
      'import.meta.env.VITE_API_MOCK': JSON.stringify(env.VITE_API_MOCK === 'true' ? 'true' : 'false'),
    },
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url)),
      },
    },
    server: {
      port: 5173,
      proxy: {
        '/api': {
          target: gatewayUrl,
          changeOrigin: true,
          // The gateway only accepts calls from the deployed website's address and refuses this
          // port's, so the proxy sends the gateway's own address instead.
          headers: { origin: new URL(gatewayUrl).origin },
        },
      },
    },
    test: {
      environment: 'happy-dom',
      globals: true,
      setupFiles: ['./src/test/setup.ts'],
      css: false,
      coverage: {
        provider: 'v8',
        reporter: ['text', 'html'],
        reportsDirectory: 'coverage',
        // Reported: every layer below the UI. Gated (thresholds): the three modules US-1824 names.
        include: ['src/modules/*/hooks/**', 'src/modules/*/services/**', 'src/shared/**', 'src/state/**', 'src/headless/**'],
        exclude: ['**/*.test.*', '**/index.ts', '**/types.ts', '**/*.styles.ts'],
        // US-1824: hooks and services of auth, rooms and bookings stay at 70% or more.
        thresholds: {
          'src/modules/auth/{hooks,services}/**': { lines: 70, functions: 70, statements: 70, branches: 70 },
          'src/modules/rooms/{hooks,services}/**': { lines: 70, functions: 70, statements: 70, branches: 70 },
          'src/modules/bookings/{hooks,services}/**': { lines: 70, functions: 70, statements: 70, branches: 70 },
        },
      },
    },
  }
})
