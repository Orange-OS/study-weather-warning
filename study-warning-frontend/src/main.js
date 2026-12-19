import { createApp } from 'vue'
import './styles/fonts.css'
import 'maplibre-gl/dist/maplibre-gl.css'
// Element Plus 暗色主题变量（组件本体由 unplugin 按需引入）
import 'element-plus/theme-chalk/dark/css-vars.css'
import './styles/main.css'
import App from './App.vue'
import router from './router'

// Cesium 的工作线程与静态资源由 vite-plugin-static-copy 复制到该目录。
// 在路由懒加载三维地图页之前设置，保证首次进入 /weather-3d 时也能找到资源。
window.CESIUM_BASE_URL = new URL(
  `${import.meta.env.BASE_URL}cesium-assets/`,
  window.location.origin
).href

createApp(App).use(router).mount('#app')
