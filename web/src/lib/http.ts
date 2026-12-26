import type { ApiErrorBody } from './types'

interface RequestOptions {
  method?: string
  body?: unknown
  timeout?: number
}

function networkMessage(): string {
  return '连不上后端服务。本机演示请先启动 start-server.bat，再点重试'
}

export async function requestJSON<T = unknown>(
  url: string,
  { method = 'GET', body, timeout = 15000 }: RequestOptions = {}
): Promise<T> {
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), timeout)
  const headers: Record<string, string> = {}
  if (body !== undefined) headers['Content-Type'] = 'application/json'

  try {
    const res = await fetch(url, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: controller.signal
    })

    const raw = await res.text()
    let data: unknown = null
    if (raw) {
      try {
        data = JSON.parse(raw)
      } catch {
        data = null
      }
    }

    if (!res.ok) {
      const message = data && typeof data === 'object' ? (data as ApiErrorBody).error : ''
      throw new Error(message || `服务返回 ${res.status}，请稍后重试`)
    }
    if (data === null) {
      throw new Error('服务返回的内容无法解析')
    }
    return data as T
  } catch (err: unknown) {
    if (err instanceof Error && err.name === 'AbortError') {
      throw new Error('请求超时了，请确认后端仍在运行')
    }
    if (err instanceof TypeError) {
      throw new Error(networkMessage())
    }
    throw err
  } finally {
    clearTimeout(timer)
  }
}

export function getJSON<T = unknown>(url: string, timeout = 8000): Promise<T> {
  return requestJSON<T>(url, { timeout })
}

export function postJSON<T = unknown>(url: string, body: unknown, timeout = 20000): Promise<T> {
  return requestJSON<T>(url, { method: 'POST', body, timeout })
}
