import { reactive } from 'vue'

const state = reactive({
  visible: false,
  title: '确认操作',
  message: '',
  confirmText: '确定',
  cancelText: '取消',
  tone: 'primary'
})

let resolver = null

export function confirmAction(options = {}) {
  if (resolver) resolver(false)
  return new Promise((resolve) => {
    resolver = resolve
    Object.assign(state, {
      visible: true,
      title: options.title || '确认操作',
      message: options.message || '',
      confirmText: options.confirmText || '确定',
      cancelText: options.cancelText || '取消',
      tone: options.tone || 'primary'
    })
  })
}

export function settleConfirm(confirmed) {
  state.visible = false
  const current = resolver
  resolver = null
  current?.(Boolean(confirmed))
}

export function confirmState() {
  return state
}
