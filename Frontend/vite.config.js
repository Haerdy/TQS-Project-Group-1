import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// The backend runs on :8080; proxying /api avoids CORS during development.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': process.env.API_URL || 'http://localhost:8080',
    },
  },
});
