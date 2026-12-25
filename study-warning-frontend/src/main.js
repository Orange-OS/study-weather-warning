import { createApp } from 'vue'
import autofit from 'autofit.js'
import './styles/fonts.css'
import 'maplibre-gl/dist/maplibre-gl.css'
// Element Plus 暗色主题变量（组件本体由 unplugin 按需引入）
import 'element-plus/theme-chalk/dark/css-vars.css'
import './styles/main.css'
import './styles/management.css'
import App from './App.vue'
import router from './router'
import { setAuthFailureHandler } from './api/http'
import { clearSession, markMustChangePassword } from './auth/session'

// Cesium 的工作线程与静态资源由 vite-plugin-static-copy 复制到该目录。
// 在路由懒加载三维地图页之前设置，保证首次进入 /weather-3d 时也能找到资源。
window.CESIUM_BASE_URL = new URL(
  `${import.meta.env.BASE_URL}cesium-assets/`,
  window.location.origin
).href

let redirecting = false

setAuthFailureHandler((err) => {
  if (err?.code === 'PASSWORD_CHANGE_REQUIRED') {
    markMustChangePassword()
    const current = router.currentRoute.value
    if (current.name && current.name !== 'change-password') {
      router.replace({ name: 'change-password' })
    }
    return
  }
  if (err?.status !== 401) return
  clearSession()
  const current = router.currentRoute.value
  if (!current.name || current.name === 'login' || redirecting) return
  redirecting = true
  const query = current.fullPath && current.fullPath !== '/' ? { redirect: current.fullPath } : {}
  router
    .replace({ name: 'login', query })
    .catch(() => {})
    .finally(() => {
      redirecting = false
    })
})

createApp(App).use(router).mount('#app')

// 全站统一按 1920×1080 设计稿等比缩放；挂在 body 上，Element Plus 传送到 body 的弹层也会一起缩放
autofit.init({
  el: 'body',
  dw: 1920,
  dh: 1080,
  resize: true,
  limit: 0
})
