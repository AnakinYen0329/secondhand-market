import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// 開發時 /api 代理到 API Gateway（localhost:8080）；compose 內由 nginx 代理。
export default defineConfig({
  plugins: [react()],
  server: { proxy: { '/api': 'http://localhost:8080' } },
})
