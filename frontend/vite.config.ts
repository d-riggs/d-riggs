import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

// In development, /api calls go to the Spring Boot backend, so the browser sees one origin (no CORS).
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: { '/api': 'http://localhost:8080' },
  },
  test: {
    globals: true, // lets Testing Library clean up the DOM after each test
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    css: false,
  },
})
