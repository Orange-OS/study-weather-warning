export function permissionAllowed(permissions, required) {
  if (!required) return true
  const list = Array.isArray(permissions) ? permissions : []
  return list.includes('*') || list.includes(required)
}
