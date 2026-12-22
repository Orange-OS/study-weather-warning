import { confirmAction } from '../composables/useConfirm'

export function confirmLogout() {
  return confirmAction({
    title: '退出登录',
    message: '确定要退出当前账号吗？退出后需要重新输入账号密码才能继续访问系统。',
    confirmText: '退出登录',
    cancelText: '取消'
  })
}
