import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
export default defineConfig(({mode}) => {
  const porta = loadEnv(mode, '.', 'CHATBOTTI_API_PORT').CHATBOTTI_API_PORT || '8081'
  if (!/^\d{1,5}$/.test(porta) || +porta < 1 || +porta > 65535) throw new Error('Porta da API inválida')
  return {
    plugins: [vue()],
    server: { port: 5173, strictPort: true, proxy: { '/api': 'http://127.0.0.1:' + porta } }
  }
})
