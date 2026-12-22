import { request } from './http'

export function login(payload) {
  return request('/api/auth/login', { method: 'POST', body: payload, auth: false })
}

export function logout() {
  return request('/api/auth/logout', { method: 'POST' })
}

export function fetchMe() {
  return request('/api/auth/me')
}

export function changePassword(payload) {
  return request('/api/auth/password', { method: 'PUT', body: payload })
}
