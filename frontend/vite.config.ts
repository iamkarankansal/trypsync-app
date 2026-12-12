import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

// The Spring Boot backend has no CORS config, so in development we proxy
// /api and /auth through Vite. Port 3000 matches app.invitation.base-url,
// so invitation links in emails open this app.
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const target = env.VITE_BACKEND_URL || 'http://localhost:8080'
  return {
    plugins: [react()],
    server: {
      port: 3000,
      proxy: {
        '/api': { target, changeOrigin: true },
        '/auth': { target, changeOrigin: true },
      },
    },
    preview: {
      port: 3000,
      proxy: {
        '/api': { target, changeOrigin: true },
        '/auth': { target, changeOrigin: true },
      },
    },
  }
})
