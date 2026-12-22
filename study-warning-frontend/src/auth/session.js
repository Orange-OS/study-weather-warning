import { reactive } from 'vue'
import { changePassword as changePasswordApi, fetchMe, login as loginApi, logout as logoutApi } from '../api/auth'
import { clearToken, getToken, saveToken } from './token'
import { permissionAllowed } from './access'

const state = reactive({
  user: null,
  roles: [],
  permissions: [],
  menus: [],
  loaded: false
})

let pending = null

export function authState() {
  return state
}

export function hasToken() {
  return Boolean(getToken())
}

export function clearSession() {
  clearToken()
  state.user = null
  state.roles = []
  state.permissions = []
  state.menus = []
  state.loaded = false
  pending = null
}

export async function ensureSession(force = false) {
  if (state.loaded && state.user && !force) return state
  if (pending) return pending
  if (!getToken()) {
    state.loaded = true
    return state
  }
  pending = fetchMe()
    .then((data) => {
      applySession(data)
      return state
    })
    .catch((err) => {
      if (err?.status === 401) clearSession()
      throw err
    })
    .finally(() => {
      pending = null
    })
  return pending
}

export async function login(payload) {
  const data = await loginApi(payload)
  saveToken(data.token, payload.rememberMe)
  try {
    await ensureSession(true)
  } catch (err) {
    clearSession()
    throw err
  }
  return data.user
}

export async function logout() {
  try {
    await logoutApi()
  } catch {
    // 令牌已失效也继续清理本地状态
  }
  clearSession()
}

export async function changePassword(payload) {
  await changePasswordApi(payload)
  clearSession()
}

export function markMustChangePassword() {
  if (state.user) state.user.mustChangePassword = true
}

export function can(permission) {
  return permissionAllowed(state.permissions, permission)
}

export function accessibleMenu(routeName) {
  if (!routeName) return true
  const stack = [...state.menus]
  while (stack.length) {
    const node = stack.pop()
    if (node.routeName === routeName) return true
    if (node.children?.length) stack.push(...node.children)
  }
  return false
}

export function menusForScope(scope) {
  return state.menus.filter((node) => node.scope === scope)
}

export function allMenusForScope(scope) {
  const result = []
  const visit = (nodes) => {
    nodes.forEach((node) => {
      result.push(node)
      if (node.children?.length) visit(node.children)
    })
  }
  visit(menusForScope(scope))
  return result
}

function applySession(data) {
  state.user = data.user || null
  state.roles = Array.isArray(data.roles) ? data.roles : []
  state.permissions = Array.isArray(data.permissions) ? data.permissions : []
  state.menus = Array.isArray(data.menus) ? data.menus : []
  state.loaded = true
}
