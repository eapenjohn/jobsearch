import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

// Backend (Spring Boot) URL for the dev-server proxy. Override with BACKEND_URL=http://host:port.
const backendUrl = process.env.BACKEND_URL ?? 'http://localhost:8080';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
    proxy: {
      // Every /api/* request from the browser goes to the backend, so the app can use relative URLs.
      '/api': {
        target: backendUrl,
        changeOrigin: true,
        // Through the proxy the request is same-origin. Drop the browser's Origin header (sent on
        // POST/PATCH/DELETE), otherwise the backend sees Origin :5173 vs Host :8080 and applies CORS.
        configure: (proxy) => {
          proxy.on('proxyReq', (proxyReq) => proxyReq.removeHeader('origin'));
        },
      },
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    css: true,
  },
});
