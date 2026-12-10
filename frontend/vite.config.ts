/// <reference types="vitest/config" />
import { tanstackRouter } from '@tanstack/router-plugin/vite'
import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'

// フロントエンドは 5173、バックエンドは 18080(backend の application.yml)。
// 5173 が埋まっているときは FRONTEND_PORT で、別のバックエンドに向けるときは BACKEND_URL で変える。
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '.', '')
  return {
    // ルーターのプラグインは React のプラグインより前に置く。
    plugins: [tanstackRouter({ target: 'react', autoCodeSplitting: true }), react()],
    server: {
      port: Number(env.FRONTEND_PORT ?? 5173),
      strictPort: true,
      // 開発中は同じオリジンに見せるので、バックエンドに CORS の設定は要らない。
      proxy: { '/api': env.BACKEND_URL ?? 'http://localhost:18080' },
    },
    test: {
      environment: 'jsdom',
      globals: true,
      setupFiles: ['./src/test/setup.ts'],
    },
  }
})
