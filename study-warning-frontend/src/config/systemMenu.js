/**
 * 系统管理左侧菜单树。
 *
 * 两级结构：一级为模块分组，二级为具体功能页。
 * 叶子节点的 routeName 必须与 router/index.js 中的子路由名称一致。
 */
export const SYSTEM_MENU = [
  {
    key: 'system-config',
    label: '系统配置',
    icon: 'settings',
    children: [
      {
        key: 'color-scales',
        label: '色卡管理',
        icon: 'grid',
        routeName: 'system-color-scales'
      }
    ]
  }
]
