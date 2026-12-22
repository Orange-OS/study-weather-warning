import { reactive } from 'vue'

const state = reactive({
  message: '',
  type: 'info',
  visible: false
})

let timer = null

export function notify(message, type = 'info', duration = 2600) {
  state.message = String(message || '')
  state.type = type
  state.visible = true
  window.clearTimeout(timer)
  timer = window.setTimeout(() => {
    state.visible = false
  }, duration)
}

export function notifyError(error, fallback = '操作失败，请稍后重试') {
  notify(error?.message || fallback, 'error', 3600)
}

export function noticeState() {
  return state
}
