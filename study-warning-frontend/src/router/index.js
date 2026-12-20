import { createRouter, createWebHistory } from 'vue-router'
import DashboardView from '../views/DashboardView.vue'

const DEFAULT_TITLE = '石家庄市气象监测与预警大屏'
const SYSTEM_TITLE = '石家庄市气象监测与预警系统'
const ADMIN_TITLE = '气象监测后台'
const toColorScalePage = (to) => ({ name: 'system-color-scales', query: to.query })

/** /admin 下的占位子页面：沿用后台壳层，只切换标题与占位文案 */
function adminPlaceholder(path, name, menuKey, heading, subtitle, icon, placeholder) {
  return {
    path,
    name,
    component: () => import('../views/admin/AdminPlaceholder.vue'),
    meta: {
      title: `${heading} · ${ADMIN_TITLE}`,
      menuKey,
      heading,
      subtitle,
      icon,
      placeholder
    }
  }
}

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
    path: '/admin',
    component: () => import('../views/admin/AdminLayout.vue'),
    meta: { title: `工作台 · ${ADMIN_TITLE}` },
    children: [
      { path: '', redirect: '/admin/workbench' },
      {
        path: 'workbench',
        name: 'admin-workbench',
        component: () => import('../views/admin/AdminWorkbench.vue'),
        meta: {
          title: `工作台 · ${ADMIN_TITLE}`,
          menuKey: 'workbench',
          heading: '工作台',
          subtitle: '欢迎回来，{user} | 石家庄市气象监测与预警系统'
        }
      },
      adminPlaceholder(
        'stations',
        'admin-stations',
        'stations',
        '站点管理',
        '全市 22 个采集点位 · 站点布局与运行状态',
        'pin',
        '站点列表、运行状态与运维管理将在后续阶段接入。'
      ),
      adminPlaceholder(
        'data',
        'admin-data',
        'data',
        '数据管理',
        '实况、预报与网格数据资源 · 接入与质量控制',
        'database',
        '数据接入、质量检查与资源目录将在后续阶段接入。'
      ),
      adminPlaceholder(
        'warnings',
        'admin-warnings',
        'warnings',
        '预警发布',
        '预警制作、审核发布与分发跟踪',
        'alert-triangle',
        '预警制作、审核发布与分发跟踪将在后续阶段接入。'
      ),
      adminPlaceholder(
        'tasks',
        'admin-tasks',
        'tasks',
        '任务调度',
        '定时任务、流程调度与执行监控',
        'clock',
        '定时任务、流程调度与执行监控将在后续阶段接入。'
      ),
      adminPlaceholder(
        'users',
        'admin-users',
        'users',
        '用户权限',
        '账号管理、角色授权与安全审计',
        'users',
        '账号管理、角色授权与安全审计将在后续阶段接入。'
      ),
      adminPlaceholder(
        'settings',
        'admin-settings',
        'settings',
        '系统设置',
        '参数配置、日志管理与系统维护',
        'settings',
        '参数配置、日志管理与系统维护将在后续阶段接入。'
      ),
      adminPlaceholder(
        'notices',
        'admin-notices',
        '',
        '公告通知',
        '系统公告与运维通知',
        'megaphone',
        '公告列表将在后续阶段接入。'
      )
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
  { path: '/cesium', redirect: '/weather-3d' },
  { path: '/admin/index.html', redirect: '/admin/workbench' },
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
