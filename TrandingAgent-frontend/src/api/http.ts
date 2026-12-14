const API_BASE = (import.meta.env.VITE_API_BASE as string | undefined) ?? '/api'
const TOKEN_KEY = 'qianjia:token'

export class ApiError extends Error {
  code: number
  status: number

  constructor(message: string, code = 50001, status = 500) {
    super(message)
    this.code = code
    this.status = status
  }
}

export function getToken(): string | null {
  try {
    return localStorage.getItem(TOKEN_KEY)
  } catch {
    return null
  }
}

export function setToken(token: string) {
  try {
    localStorage.setItem(TOKEN_KEY, token)
  } catch {
    /* 隐私模式下仅保留内存态 */
  }
}

export function clearToken() {
  try {
    localStorage.removeItem(TOKEN_KEY)
  } catch {
    /* ignore */
  }
}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  const token = getToken()
  if (token) headers.Authorization = `Bearer ${token}`
  if (body !== undefined) headers['Content-Type'] = 'application/json; charset=utf-8'

  let response: Response
  try {
    response = await fetch(`${API_BASE}${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch (error) {
    throw new ApiError('网络异常，请检查后端服务是否已启动', 50001, 0)
  }

  let payload: { code?: number; message?: string; data?: T } | undefined
  try {
    payload = (await response.json()) as { code?: number; message?: string; data?: T }
  } catch {
    payload = undefined
  }
  if (!response.ok || !payload || payload.code !== 0) {
    const message = payload?.message || `请求失败（HTTP ${response.status}）`
    throw new ApiError(message, payload?.code ?? 50001, response.status)
  }
  return payload.data as T
}

export const http = {
  get: <T>(path: string) => request<T>('GET', path),
  post: <T>(path: string, body?: unknown) => request<T>('POST', path, body),
  put: <T>(path: string, body?: unknown) => request<T>('PUT', path, body),
  patch: <T>(path: string, body?: unknown) => request<T>('PATCH', path, body),
  del: <T>(path: string) => request<T>('DELETE', path),
  upload: <T>(path: string, formData: FormData) => upload<T>(path, formData),
}

async function upload<T>(path: string, formData: FormData): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  const token = getToken()
  if (token) headers.Authorization = `Bearer ${token}`

  let response: Response
  try {
    response = await fetch(`${API_BASE}${path}`, {
      method: 'POST',
      headers,
      body: formData,
    })
  } catch {
    throw new ApiError('网络异常，请检查后端服务是否已启动', 50001, 0)
  }

  let payload: { code?: number; message?: string; data?: T } | undefined
  try {
    payload = (await response.json()) as { code?: number; message?: string; data?: T }
  } catch {
    payload = undefined
  }
  if (!response.ok || !payload || payload.code !== 0) {
    throw new ApiError(payload?.message || `上传失败（HTTP ${response.status}）`,
      payload?.code ?? 50001, response.status)
  }
  return payload.data as T
}

export function streamUrl(taskId?: string): string {
  const base = taskId ? `${API_BASE}/agent/tasks/${taskId}/stream` : `${API_BASE}/agent/stream`
  const url = new URL(base, window.location.origin)
  const token = getToken()
  if (token) url.searchParams.set('token', token)
  return url.toString()
}
