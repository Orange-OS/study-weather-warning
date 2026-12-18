import { defineConfig } from 'vite'
import { resolve } from 'node:path'
import vue from '@vitejs/plugin-vue'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import { viteStaticCopy } from 'vite-plugin-static-copy'

// 后端地址可通过 VITE_API_PROXY 覆盖，默认指向已部署的 192.168.1.8
const API_TARGET = process.env.VITE_API_PROXY || 'http://192.168.1.8:8081'

export default defineConfig({
  plugins: [
    vue(),
    // Element Plus 按需引入：组件与样式都只打包实际用到的部分
    AutoImport({ resolvers: [ElementPlusResolver()], dts: false }),
    Components({ resolvers: [ElementPlusResolver({ importStyle: 'css' })], dts: false }),
    // Cesium 的工作线程与静态资源不经过打包，开发服务器和构建产物使用同一路径
    viteStaticCopy({
      targets: ['Workers', 'ThirdParty', 'Assets', 'Widgets'].map((name) => ({
        src: `node_modules/cesium/Build/Cesium/${name}/**/*`,
        dest: 'cesium-assets',
        // 去掉 node_modules/cesium/Build/Cesium，让页面按 /cesium-assets/Workers/... 访问
        rename: { stripBase: 4 }
      }))
    })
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
    chunkSizeWarningLimit: 1600,
    rollupOptions: {
      input: {
        // 监控大屏与独立色卡管理页（/admin/）共用同一套依赖和色卡逻辑
        main: resolve(__dirname, 'index.html'),
        admin: resolve(__dirname, 'admin/index.html'),
        cesium: resolve(__dirname, 'cesium/index.html')
      }
    }
  }
})
