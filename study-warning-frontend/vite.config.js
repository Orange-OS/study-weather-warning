import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'

// 后端地址可通过 VITE_API_PROXY 覆盖，默认指向已部署的 192.168.1.8
const API_TARGET = process.env.VITE_API_PROXY || 'http://192.168.1.8:8081'

export default defineConfig({
  plugins: [
    vue(),
    // Element Plus 按需引入：组件与样式都只打包实际用到的部分
    AutoImport({ resolvers: [ElementPlusResolver()], dts: false }),
    Components({ resolvers: [ElementPlusResolver({ importStyle: 'css' })], dts: false })
  ],
  // 相对路径产物，方便直接丢到 nginx / 后端的 static 目录
  base: './',
  server: {
    port: 5173,
    proxy: {
      '/api': { target: API_TARGET, changeOrigin: true },
      '/tiles': { target: 'http://192.168.1.8', changeOrigin: true }
    }
  },
  build: {
    outDir: 'dist',
    assetsDir: 'assets',
    chunkSizeWarningLimit: 1600
  }
})
