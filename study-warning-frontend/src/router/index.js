import { createRouter, createWebHistory } from 'vue-router'
import DashboardView from '../views/DashboardView.vue'

const DEFAULT_TITLE = '石家庄市气象监测与预警大屏'
const SYSTEM_TITLE = '石家庄市气象监测与预警系统'
const toColorScalePage = (to) => ({ name: 'system-color-scales', query: to.query })

const routes = [
  {
    path: '/login',
    name: 'login',
    component: () => import('../views/LoginView.vue'),
    meta: { title: `登录 · ${SYSTEM_TITLE}` }
  },
  {
    path: '/portal',
    name: 'portal',
    component: () => import('../views/PortalPage.vue'),
    meta: { title: `业务门户 · ${SYSTEM_TITLE}` }
  },
  {
    path: '/dashboard',
    name: 'dashboard',
    component: DashboardView,
    meta: { title: DEFAULT_TITLE }
  },
  {
    path: '/system',
    component: () => import('../views/system/SystemLayout.vue'),
    meta: { title: `系统管理 · ${SYSTEM_TITLE}` },
    children: [
      { path: '', name: 'system', redirect: '/system/color-scales' },
      {
        path: 'color-scales',
        name: 'system-color-scales',
        component: () => import('../views/system/ColorScalePage.vue'),
        meta: { title: `色卡管理 · ${DEFAULT_TITLE}`, menuKey: 'color-scales' }
      },
      { path: ':pathMatch(.*)*', redirect: '/system/color-scales' }
    ]
  },
  {
    path: '/weather-3d',
    name: 'weather-3d',
    component: () => import('../cesium/CesiumWeatherPage.vue'),
    meta: { title: '石家庄气象三维地图' }
  },
  // 根路径进入登录页，旧入口地址继续重定向到按页面功能命名的路由
  { path: '/', redirect: '/login' },
  { path: '/color-scales', redirect: toColorScalePage },
  { path: '/admin', redirect: toColorScalePage },
  { path: '/cesium', redirect: '/weather-3d' },
  { path: '/admin/index.html', redirect: toColorScalePage },
  { path: '/cesium/index.html', redirect: '/weather-3d' },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/login'
  }
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  scrollBehavior: () => ({ top: 0 })
})

router.afterEach((to) => {
  document.title = to.meta.title || DEFAULT_TITLE
})

export default router
