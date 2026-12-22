import test from 'node:test'
import assert from 'node:assert/strict'
import { safeRedirect } from '../src/auth/redirect.js'
import { permissionAllowed } from '../src/auth/access.js'

test('登录回跳只接受站内路径', () => {
  assert.equal(safeRedirect('/admin/users'), '/admin/users')
  assert.equal(safeRedirect('https://evil.example'), '/portal')
  assert.equal(safeRedirect('//evil.example'), '/portal')
  assert.equal(safeRedirect('/login'), '/portal')
  assert.equal(safeRedirect('/\\evil.example'), '/portal')
  assert.equal(safeRedirect(undefined), '/portal')
})

test('权限判断支持通配符且不接受空权限', () => {
  assert.equal(permissionAllowed(['*'], 'system:user:create'), true)
  assert.equal(permissionAllowed(['system:user:query'], 'system:user:create'), false)
  assert.equal(permissionAllowed([], ''), true)
  assert.equal(permissionAllowed(null, 'system:user:query'), false)
})
