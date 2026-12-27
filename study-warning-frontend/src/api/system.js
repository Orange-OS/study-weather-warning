import { request } from './http'

function query(params = {}) {
  const search = new URLSearchParams()
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') search.set(key, String(value))
  })
  const text = search.toString()
  return text ? `?${text}` : ''
}

export const userApi = {
  page: (params) => request(`/api/system/users${query(params)}`),
  create: (payload) => request('/api/system/users', { method: 'POST', body: payload }),
  update: (id, payload) => request(`/api/system/users/${id}`, { method: 'PUT', body: payload }),
  remove: (id) => request(`/api/system/users/${id}`, { method: 'DELETE' }),
  assignRoles: (id, roleIds) =>
    request(`/api/system/users/${id}/roles`, { method: 'PUT', body: { roleIds } }),
  resetPassword: (id, newPassword) =>
    request(`/api/system/users/${id}/password/reset`, { method: 'PUT', body: { newPassword } }),
  roleOptions: () => request('/api/system/users/role-options')
}

export const roleApi = {
  list: () => request('/api/system/roles'),
  create: (payload) => request('/api/system/roles', { method: 'POST', body: payload }),
  update: (id, payload) => request(`/api/system/roles/${id}`, { method: 'PUT', body: payload }),
  remove: (id) => request(`/api/system/roles/${id}`, { method: 'DELETE' }),
  assignMenus: (id, menuIds) =>
    request(`/api/system/roles/${id}/menus`, { method: 'PUT', body: { menuIds } }),
  assignPermissions: (id, permissionIds) =>
    request(`/api/system/roles/${id}/permissions`, { method: 'PUT', body: { permissionIds } }),
  menuOptions: () => request('/api/system/roles/options/menus'),
  permissionOptions: () => request('/api/system/roles/options/permissions')
}

export const menuApi = {
  tree: () => request('/api/system/menus'),
  create: (payload) => request('/api/system/menus', { method: 'POST', body: payload }),
  update: (id, payload) => request(`/api/system/menus/${id}`, { method: 'PUT', body: payload }),
  remove: (id) => request(`/api/system/menus/${id}`, { method: 'DELETE' })
}

export const permissionApi = {
  list: () => request('/api/system/permissions'),
  create: (payload) => request('/api/system/permissions', { method: 'POST', body: payload }),
  update: (id, payload) => request(`/api/system/permissions/${id}`, { method: 'PUT', body: payload }),
  remove: (id) => request(`/api/system/permissions/${id}`, { method: 'DELETE' })
}

export const scheduleTaskApi = {
  list: () => request('/api/system/schedule-tasks'),
  update: (taskKey, payload) =>
    request(`/api/system/schedule-tasks/${encodeURIComponent(taskKey)}`, {
      method: 'PUT',
      body: payload
    }),
  start: (taskKey) =>
    request(`/api/system/schedule-tasks/${encodeURIComponent(taskKey)}/start`, { method: 'POST' }),
  stop: (taskKey) =>
    request(`/api/system/schedule-tasks/${encodeURIComponent(taskKey)}/stop`, { method: 'POST' }),
  run: (taskKey) =>
    request(`/api/system/schedule-tasks/${encodeURIComponent(taskKey)}/run`, { method: 'POST' }),
  logs: (taskKey, limit = 50) =>
    request(
      `/api/system/schedule-tasks/${encodeURIComponent(taskKey)}/logs?limit=${encodeURIComponent(limit)}`
    ),
  logLines: (logId) => request(`/api/system/schedule-tasks/logs/${encodeURIComponent(logId)}/lines`)
}

export const stationApi = {
  list: () => request('/api/weather/stations'),
  create: (payload) => request('/api/weather/stations', { method: 'POST', body: payload }),
  update: (id, payload) =>
    request(`/api/weather/stations/${encodeURIComponent(id)}`, { method: 'PUT', body: payload }),
  setEnabled: (id, enabled) =>
    request(`/api/weather/stations/${encodeURIComponent(id)}/enabled`, {
      method: 'PUT',
      body: { enabled }
    })
}
