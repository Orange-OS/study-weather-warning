import { createRouter, createWebHistory } from 'vue-router'
import DashboardView from '../views/DashboardView.vue'
import {
  accessibleMenu,
  authState,
  can,
  clearSession,
  ensureSession,
  hasToken
} from '../auth/session'

const DEFAULT_TITLE = '石家庄市气象监测与预警大屏'
const SYSTEM_TITLE = '石家庄市气象监测与预警系统'
const ADMIN_TITLE = '气象监测后台'
const toColorScalePage = (to) => ({ name: 'admin-color-scales', query: to.query })

function adminPlaceholder(path, name, menuRouteName, heading, subtitle, icon, placeholder) {
  return {
    path,
    name,
    component: () => import('../views/admin/AdminPlaceholder.vue'),
    meta: {
      title: `${heading} · ${ADMIN_TITLE}`,
      menuRouteName,
      heading,
      subtitle,
      icon,
      placeholder
    }
  }
}

function adminPage(path, name, menuRouteName, permission, heading, subtitle) {
  const component = {
    'admin-users': () => import('../views/admin/UserManagementPage.vue'),
    'admin-roles': () => import('../views/admin/RoleManagementPage.vue'),
    'admin-menus': () => import('../views/admin/MenuManagementPage.vue'),
    'admin-permissions': () => import('../views/admin/PermissionManagementPage.vue'),
    'admin-tasks': () => import('../views/admin/ScheduleTaskPage.vue')
  }[name]
  return {
    path,
    name,
    component,
    meta: {
      title: `${heading} · ${ADMIN_TITLE}`,
      menuRouteName,
      permission,
      heading,
      subtitle
    }
  }
}

const routes = [
  {
    path: '/login',
    name: 'login',
    component: () => import('../views/LoginView.vue'),
    meta: { title: `登录 · ${SYSTEM_TITLE}`, public: true }
  },
  {
    path: '/change-password',
    name: 'change-password',
    component: () => import('../views/ChangePasswordView.vue'),
    meta: { title: `修改密码 · ${SYSTEM_TITLE}` }
  },
  {
    path: '/403',
    name: 'forbidden',
    component: () => import('../views/ForbiddenView.vue'),
    meta: { title: `无权访问 · ${SYSTEM_TITLE}` }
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
    meta: { title: DEFAULT_TITLE, menuRouteName: 'dashboard' }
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
          menuRouteName: 'admin-workbench',
          heading: '工作台',
          subtitle: '欢迎回来，{user} | 石家庄市气象监测与预警系统'
        }
      },
      adminPlaceholder(
        'stations',
        'admin-stations',
        'admin-stations',
        '站点管理',
        '全市 22 个采集点位 · 站点布局与运行状态',
        'pin',
        '站点列表、运行状态与运维管理将在后续阶段接入。'
      ),
      adminPlaceholder(
        'data',
        'admin-data',
        'admin-data',
        '数据管理',
        '实况、预报与网格数据资源 · 接入与质量控制',
        'database',
        '数据接入、质量检查与资源目录将在后续阶段接入。'
      ),
      adminPlaceholder(
        'warnings',
        'admin-warnings',
        'admin-warnings',
        '预警发布',
        '预警制作、审核发布与分发跟踪',
        'alert-triangle',
        '预警制作、审核发布与分发跟踪将在后续阶段接入。'
      ),
      adminPage(
        'tasks',
        'admin-tasks',
        'admin-tasks',
        'system:task:query',
        '任务调度',
        '定时任务启停、cron 与参数配置、执行日志'
      ),
      adminPage(
        'users',
        'admin-users',
        'admin-users',
        'system:user:query',
        '用户管理',
        '账号开关、角色分配与密码重置'
      ),
      adminPage(
        'roles',
        'admin-roles',
        'admin-roles',
        'system:role:query',
        '角色管理',
        '按角色组合菜单与操作权限'
      ),
      adminPage(
        'permissions',
        'admin-permissions',
        'admin-permissions',
        'system:permission:query',
        '权限管理',
        '维护按钮与接口使用的权限标识'
      ),
      adminPage(
        'menus',
        'admin-menus',
        'admin-menus',
        'system:menu:query',
        '菜单管理',
        '配置导航结构、图标与页面可见性'
      ),
      {
        path: 'color-scales',
        name: 'admin-color-scales',
        component: () => import('../views/admin/ColorScalePage.vue'),
        meta: {
          title: `色卡管理 · ${ADMIN_TITLE}`,
          menuRouteName: 'admin-color-scales',
          heading: '色卡管理',
          subtitle: '地图要素色阶配置 · 保存后所有大屏统一生效'
        }
      },
      adminPlaceholder(
        'settings',
        'admin-settings',
        'admin-settings',
        '系统设置',
        '参数配置、日志管理与系统维护',
        'settings',
        '参数配置、日志管理与系统维护将在后续阶段接入。'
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
  { path: '/system', redirect: '/admin/color-scales' },
  { path: '/system/color-scales', redirect: '/admin/color-scales' },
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

router.beforeEach(async (to) => {
  if (to.meta.public) {
    if (!hasToken()) return true
    try {
      await ensureSession()
      const session = authState()
      if (session.user) {
        if (session.user.mustChangePassword) return { name: 'change-password' }
        return { name: 'portal' }
      }
    } catch {
      clearSession()
      return true
    }
    return true
  }

  if (!hasToken()) {
    return {
      name: 'login',
      query: to.fullPath && to.fullPath !== '/' ? { redirect: to.fullPath } : {}
    }
  }

  try {
    await ensureSession()
  } catch {
    clearSession()
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  const session = authState()
  if (!session.user) {
    clearSession()
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (session.user.mustChangePassword && to.name !== 'change-password') {
    return { name: 'change-password' }
  }
  if (to.name === 'forbidden' || to.name === 'change-password') return true
  if (to.meta.menuRouteName && !accessibleMenu(to.meta.menuRouteName)) {
    return { name: 'forbidden' }
  }
  if (to.meta.permission && !can(to.meta.permission)) {
    return { name: 'forbidden' }
  }
  return true
})

router.afterEach((to) => {
  document.title = to.meta.title || DEFAULT_TITLE
})

export default router
