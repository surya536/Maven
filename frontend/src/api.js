const API_BASE = (import.meta.env.VITE_API_BASE_URL || 'http://localhost:8081').replace(/\/$/, '')
const ACCESS_KEY = 'maven_access_token'
const REFRESH_KEY = 'maven_refresh_token'

export const tokens = {
  get: () => localStorage.getItem(ACCESS_KEY),
  refresh: () => localStorage.getItem(REFRESH_KEY),
  save: (data) => {
    if (data?.accessToken) localStorage.setItem(ACCESS_KEY, data.accessToken)
    if (data?.refreshToken) localStorage.setItem(REFRESH_KEY, data.refreshToken)
  },
  clear: () => { localStorage.removeItem(ACCESS_KEY); localStorage.removeItem(REFRESH_KEY) }
}

async function request(path, options = {}, retry = true) {
  const headers = { 'Content-Type': 'application/json', ...(options.headers || {}) }
  if (tokens.get() && !options.public) headers.Authorization = `Bearer ${tokens.get()}`
  const response = await fetch(`${API_BASE}${path}`, { ...options, headers })
  if (response.status === 401 && retry && tokens.refresh() && path !== '/api/auth/refresh') {
    const refreshed = await fetch(`${API_BASE}/api/auth/refresh`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken: tokens.refresh() })
    })
    if (refreshed.ok) {
      tokens.save(await refreshed.json())
      return request(path, options, false)
    }
    tokens.clear()
  }
  if (!response.ok) {
    let message = `Request failed (${response.status})`
    try {
      const body = await response.json()
      message = body.message || body.error || body.detail || message
      if (body.validationErrors) message = Object.values(body.validationErrors).join(', ')
    } catch { if (response.status === 403) message = 'Your account does not have permission for this action (ADMIN role required).' }
    throw new Error(message)
  }
  if (response.status === 204 || response.status === 201 && !response.headers.get('content-type')?.includes('json')) return null
  const type = response.headers.get('content-type') || ''
  return type.includes('application/json') ? response.json() : null
}

const json = (method, body, isPublic = false) => ({ method, body: JSON.stringify(body), public: isPublic })
export const api = {
  register: (email, password) => request('/api/auth/register', json('POST', { email, password }, true)),
  login: async (email, password) => {
    const data = await request('/api/auth/login', json('POST', { email, password }, true))
    tokens.save(data); return data
  },
  verifyEmail: (token) => request('/api/auth/verify-email', json('POST', { token }, true)),
  resendVerification: (email) => request('/api/auth/resend-verification', json('POST', { email }, true)),
  forgotPassword: (email) => request('/api/auth/forgot-password', json('POST', { email }, true)),
  resetPassword: (token, newPassword) => request('/api/auth/reset-password', json('POST', { token, newPassword }, true)),
  logout: async () => {
    const refreshToken = tokens.refresh()
    try { if (refreshToken) await request('/api/auth/logout', json('POST', { refreshToken })) } finally { tokens.clear() }
  },
  chat: (message) => request('/api/ai/chat', json('POST', { message })),
  students: () => request('/api/students'),
  createStudent: (student) => request('/api/students', json('POST', student)),
  updateStudent: (id, student) => request(`/api/students/${id}`, json('PUT', student)),
  deleteStudent: (id) => request(`/api/students/${id}`, { method: 'DELETE' })
}
