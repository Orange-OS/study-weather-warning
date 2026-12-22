const TOKEN_KEY = 'weather-console-token'
const REMEMBER_KEY = 'weather-console-remember'
const LEGACY_USER_KEY = 'weather-console-user'

function storageFor(remember) {
  return remember ? window.localStorage : window.sessionStorage
}

export function getToken() {
  try {
    return sessionStorage.getItem(TOKEN_KEY) || localStorage.getItem(TOKEN_KEY) || ''
  } catch {
    return ''
  }
}

export function saveToken(token, remember) {
  clearToken()
  try {
    storageFor(Boolean(remember)).setItem(TOKEN_KEY, token)
    localStorage.setItem(REMEMBER_KEY, remember ? '1' : '0')
    localStorage.removeItem(LEGACY_USER_KEY)
  } catch {
    // 浏览器禁用存储时本次会话仍可继续使用内存中的登录态
  }
}

export function wasRemembered() {
  try {
    return localStorage.getItem(REMEMBER_KEY) === '1'
  } catch {
    return false
  }
}

export function clearToken() {
  try {
    sessionStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(LEGACY_USER_KEY)
  } catch {
    // 忽略禁用存储的场景
  }
}
