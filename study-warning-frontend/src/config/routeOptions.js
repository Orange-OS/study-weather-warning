/** 菜单只能映射到前端已有的静态页面路由，不允许由数据库决定加载哪个组件。 */
export const PAGE_ROUTE_OPTIONS = [
  { value: 'admin-workbench', label: '后台 · 工作台' },
  { value: 'admin-stations', label: '后台 · 站点管理' },
  { value: 'admin-data', label: '后台 · 数据管理' },
  { value: 'admin-warnings', label: '后台 · 预警发布' },
  { value: 'admin-tasks', label: '后台 · 任务调度' },
  { value: 'admin-users', label: '后台 · 用户管理' },
  { value: 'admin-roles', label: '后台 · 角色管理' },
  { value: 'admin-permissions', label: '后台 · 权限管理' },
  { value: 'admin-menus', label: '后台 · 菜单管理' },
  { value: 'admin-color-scales', label: '后台 · 色卡管理' },
  { value: 'admin-settings', label: '后台 · 系统设置' }
]

export const SCREEN_ROUTE_OPTIONS = [
  { value: 'dashboard', label: '气象监测大屏' }
]

export const MENU_ICON_OPTIONS = [
  'workbench',
  'grid',
  'pin',
  'database',
  'alert-triangle',
  'clock',
  'users',
  'diamond',
  'lock',
  'settings',
  'activity',
  'bell',
  'file-text',
  'megaphone',
  'monitor',
  'star',
  'sync',
  'calendar'
]
