import { getToken } from '../auth/token'

const BASE = (import.meta.env.VITE_API_BASE || '').replace(/\/$/, '')
const DEFAULT_TIMEOUT = 15000

let authFailureHandler = null

export class ApiError extends Error {
  constructor(message, status = 0, code = '') {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

export function setAuthFailureHandler(handler) {
  authFailureHandler = handler
}

export async function request(path, options = {}) {
  const {
    method = 'GET',
    body,
    timeout = DEFAULT_TIMEOUT,
    auth = true,
    signal
  } = options
  const headers = { Accept: 'application/json' }
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  const token = auth ? getToken() : ''
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }

  const controller = new AbortController()
  let timedOut = false
  const timer = window.setTimeout(() => {
    timedOut = true
    controller.abort()
  }, timeout)
  const onAbort = () => controller.abort()
  if (signal) {
    if (signal.aborted) controller.abort()
    else signal.addEventListener('abort', onAbort, { once: true })
  }

  try {
    const response = await fetch(`${BASE}${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: controller.signal
    })
    const contentType = response.headers.get('content-type') || ''
    let payload = null
    if (response.status !== 204 && contentType.includes('application/json')) {
      payload = await response.json().catch(() => null)
    } else if (response.status !== 204) {
      const text = await response.text().catch(() => '')
      payload = text || null
    }

    if (response.ok) {
      return payload
    }
    const error = new ApiError(
      payload?.message || payload?.error || `请求失败（HTTP ${response.status}）`,
      response.status,
      payload?.code || ''
    )
    if (auth && (response.status === 401 || payload?.code === 'PASSWORD_CHANGE_REQUIRED')) {
      // 清理由统一处理器完成；某些 401 来自并发请求，需要避免重复跳转
      authFailureHandler?.(error)
    }
    throw error
  } catch (err) {
    if (err instanceof ApiError) throw err
    if (err?.name === 'AbortError') {
      if (timedOut) throw new ApiError('请求超时，请稍后重试', 408)
      throw err
    }
    throw new ApiError('服务暂时不可用，请检查网络连接', 0)
  } finally {
    clearTimeout(timer)
    if (signal) signal.removeEventListener('abort', onAbort)
  }
}
