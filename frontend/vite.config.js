import { defineConfig } from 'vite'

const target = process.env.COUNCIL_BACKEND || 'http://127.0.0.1:8080'
export default defineConfig({
  server: {
    host: '127.0.0.1',
    port: 5173,
    strictPort: true,
    proxy: {
      '/api': { target },
      '/ws': { target, ws: true },
    },
  },
})
