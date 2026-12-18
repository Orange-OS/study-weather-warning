import { createApp } from 'vue'
import './styles/fonts.css'
import 'maplibre-gl/dist/maplibre-gl.css'
// Element Plus 暗色主题变量（组件本体由 unplugin 按需引入）
import 'element-plus/theme-chalk/dark/css-vars.css'
import './styles/main.css'
import App from './App.vue'

createApp(App).mount('#app')
