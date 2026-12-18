import { createApp } from 'vue'
import '../styles/fonts.css'
// Element Plus 暗色主题变量（组件本体由 unplugin 按需引入）
import 'element-plus/theme-chalk/dark/css-vars.css'
import '../styles/main.css'
import '../styles/admin.css'
import AdminApp from './AdminApp.vue'

createApp(AdminApp).mount('#app')
