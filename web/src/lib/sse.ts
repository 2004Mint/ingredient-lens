/**
 * 以 POST 方式读取 SSE 流。
 *
 * 为什么不用 EventSource：它只支持 GET，而报告结构较大、塞不进 query。
 * 这里用 fetch + ReadableStream 自己切 `\n\n` 帧，并用 AbortController 支持中途取消。
 */

export interface StreamEvent {
  type: string
  [key: string]: any
}

interface StreamOptions {
  signal?: AbortSignal
  onEvent?: (event: StreamEvent) => void
}

export async function streamJSON(
  url: string,
  body: unknown,
  { signal, onEvent }: StreamOptions = {}
): Promise<void> {
  let res: Response
  try {
    res = await fetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
      body: JSON.stringify(body),
      signal
    })
  } catch (err: unknown) {
    if (err instanceof Error && err.name === 'AbortError') return
    throw new Error('连不上后端服务，先确认服务已启动')
  }

  if (!res.ok) {
    let detail = ''
    try {
      const data = (await res.json()) as { error?: string }
      detail = data && data.error ? String(data.error) : ''
    } catch {
      /* 非 JSON 错误体：保留状态码 */
    }
    if (res.status === 429) throw new Error(detail || '请求太频繁或今日额度已用完，请稍后再试')
    throw new Error(detail || `解释服务返回 ${res.status}`)
  }
  if (!res.body) throw new Error('当前浏览器不支持流式读取')

  const reader = res.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''

  try {
    for (;;) {
      const { value, done } = await reader.read()
      if (done) break
      buffer += decoder.decode(value, { stream: true })

      let index: number
      while ((index = buffer.indexOf('\n\n')) >= 0) {
        const frame = buffer.slice(0, index)
        buffer = buffer.slice(index + 2)
        const payload = parseFrame(frame)
        if (payload && onEvent) onEvent(payload)
      }
    }
  } catch (err: unknown) {
    if (!(err instanceof Error && err.name === 'AbortError')) throw err
  } finally {
    try {
      reader.releaseLock()
    } catch {
      /* 已经释放 */
    }
  }
}

function parseFrame(frame: string): StreamEvent | null {
  const data = frame
    .split('\n')
    .filter((line) => line.startsWith('data:'))
    .map((line) => line.slice(5))
    .join('')
    .trim()
  if (!data) return null
  try {
    const parsed: unknown = JSON.parse(data)
    if (parsed && typeof parsed === 'object' && typeof (parsed as StreamEvent).type === 'string') {
      return parsed as StreamEvent
    }
    return null
  } catch {
    return null
  }
}
