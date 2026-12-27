import test from 'node:test'
import assert from 'node:assert/strict'
import { safeRedirect } from '../src/auth/redirect.js'
import { permissionAllowed } from '../src/auth/access.js'

test('登录回跳只接受站内路径', () => {
  assert.equal(safeRedirect('/admin/users'), '/admin/users')
  assert.equal(safeRedirect('https://evil.example'), '/admin/workbench')
  assert.equal(safeRedirect('//evil.example'), '/admin/workbench')
  assert.equal(safeRedirect('/login'), '/admin/workbench')
  assert.equal(safeRedirect('/\\evil.example'), '/admin/workbench')
  assert.equal(safeRedirect(undefined), '/admin/workbench')
})

test('权限判断支持通配符且不接受空权限', () => {
  assert.equal(permissionAllowed(['*'], 'system:user:create'), true)
  assert.equal(permissionAllowed(['system:user:query'], 'system:user:create'), false)
  assert.equal(permissionAllowed([], ''), true)
  assert.equal(permissionAllowed(null, 'system:user:query'), false)
})
