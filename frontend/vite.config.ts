/// <reference types="vitest/config" />
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// The backend's address during development. Override with KOSH_API_URL if it runs elsewhere.
const apiTarget = process.env.KOSH_API_URL ?? 'http://localhost:8081'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react(), tailwindcss()],
  test: {
    environment: 'jsdom', // a browser-like global scope (sessionStorage, DOMException) for unit tests
    setupFiles: ['./src/test/setup.ts'],
  },
  server: {
    port: 5173,
    strictPort: true, // fail loudly instead of silently moving to 5174 (bookmarks and docs say 5173)
    // Dev proxy: the browser only ever talks to localhost:5173. Requests to /api/* are forwarded to Spring Boot
    // by the Vite server (server-to-server), so the browser sees ONE origin and CORS never applies.
    // In production (milestone 10) a web server such as nginx plays the same role.
    proxy: {
      '/api': { target: apiTarget, changeOrigin: false },
    },
  },
})
