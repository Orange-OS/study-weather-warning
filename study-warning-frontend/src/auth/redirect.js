export function safeRedirect(value, fallback = '/admin/workbench') {
  if (typeof value !== 'string') return fallback
  if (!value.startsWith('/') || value.startsWith('//') || value.startsWith('/login')) return fallback
  if (value.includes('\\')) return fallback
  return value
}
