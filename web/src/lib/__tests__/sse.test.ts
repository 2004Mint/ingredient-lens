import { afterEach, describe, expect, it, vi } from 'vitest'
import { streamJSON } from '../sse'

function streamResponse(chunks: string[], status = 200): Response {
  const encoder = new TextEncoder()
  const body = new ReadableStream<Uint8Array>({
    start(controller) {
      for (const chunk of chunks) controller.enqueue(encoder.encode(chunk))
      controller.close()
    }
  })
  return new Response(body, { status, headers: { 'Content-Type': 'text/event-stream' } })
}

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('sse：POST 流式读取', () => {
  it('能拼好跨 chunk 的 SSE 帧，并按顺序派发事件', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        streamResponse([
          'data:{"type":"step","id":"retrieve","status":"done"}\n\n',
          'data:{"type":"delta","text":"烟酰',
          '胺排在后面"}\n\ndata:{"type":"done","source":"llm"}\n\n'
        ])
      )
    )
    const events: Array<{ type: string; [key: string]: any }> = []
    await streamJSON('/api/qa/stream', { question: 'x' }, { onEvent: (e) => events.push(e) })
    expect(events.map((e) => e.type)).toEqual(['step', 'delta', 'done'])
    expect(events[1].text).toBe('烟酰胺排在后面')
  })

  it('429 时把后端的可读错误抛给调用方', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response(JSON.stringify({ error: '请求太频繁了，请稍后再试' }), { status: 429 }))
    )
    await expect(streamJSON('/api/qa/stream', {}, {})).rejects.toThrow('请求太频繁了，请稍后再试')
  })

  it('AbortError 是正常取消，不向用户报错', async () => {
    const abort = new Error('aborted')
    abort.name = 'AbortError'
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        throw abort
      })
    )
    await expect(streamJSON('/api/qa/stream', {}, {})).resolves.toBeUndefined()
  })

  it('忽略无法解析的帧，而不是把整个流打断', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => streamResponse(['data:not-json\n\n', 'data:{"type":"delta","text":"ok"}\n\n']))
    )
    const events: Array<{ type: string }> = []
    await streamJSON('/x', {}, { onEvent: (e) => events.push(e) })
    expect(events).toHaveLength(1)
    expect(events[0].type).toBe('delta')
  })
})
