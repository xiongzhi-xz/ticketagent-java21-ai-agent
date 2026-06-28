import request from '../utils/request'

export function askQuestion(question) {
  return request.post('/ask', { question }, {
    headers: { 'Accept': 'text/event-stream' },
    responseType: 'stream',
  })
}

export function getHistory() {
  return request.get('/ask/history')
}

export function getAskDetail(id) {
  return request.get(`/ask/${id}`)
}

/** SSE 流式提问 — 使用 fetch + ReadableStream */
export async function streamAsk(question, onChunk, onDone) {
  const token = localStorage.getItem('ticketagent_token')
  const res = await fetch('/api/ask', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Accept': 'text/event-stream',
      'Authorization': `Bearer ${token}`,
    },
    body: JSON.stringify({ question }),
  })

  if (!res.ok) {
    throw new Error(`HTTP ${res.status}`)
  }

  const reader = res.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''

  while (true) {
    const { done, value } = await reader.read()
    if (done) break

    buffer += decoder.decode(value, { stream: true })
    const lines = buffer.split('\n')
    buffer = lines.pop() || ''

    for (const line of lines) {
      if (line.startsWith('data:')) {
        const data = line.slice(5).trim()
        if (data === '[DONE]') {
          onDone?.()
          return
        }
        try {
          const parsed = JSON.parse(data)
          onChunk?.(parsed)
        } catch {
          // 纯文本 chunk
          onChunk?.({ content: data })
        }
      }
    }
  }
  onDone?.()
}
