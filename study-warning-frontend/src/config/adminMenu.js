/**
 * 气象监测后台左侧菜单。
 *
 * 每个菜单项的 routeName 必须与 router/index.js 中 /admin 下的子路由名称一致；
 * meta.menuKey 用这里的 key 标记当前高亮项。
 */
export const ADMIN_MENU = [
  { key: 'workbench', label: '工作台', icon: 'workbench', routeName: 'admin-workbench' },
  { key: 'stations', label: '站点管理', icon: 'pin', routeName: 'admin-stations' },
  { key: 'data', label: '数据管理', icon: 'database', routeName: 'admin-data' },
  { key: 'warnings', label: '预警发布', icon: 'alert-triangle', routeName: 'admin-warnings' },
  { key: 'tasks', label: '任务调度', icon: 'clock', routeName: 'admin-tasks' },
  { key: 'users', label: '用户权限', icon: 'users', routeName: 'admin-users' },
  { key: 'settings', label: '系统设置', icon: 'settings', routeName: 'admin-settings' }
]
