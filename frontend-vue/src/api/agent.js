import http from './http'

export const listConversations = () => http.get('/agent/conversations')
export const getMessages = (id) => http.get(`/agent/conversations/${id}/messages`)
export const deleteConversation = (id) => http.delete(`/agent/conversations/${id}`)
export const renameConversation = (id, title) => http.put(`/agent/conversations/${id}`, { title })
export const getMemories = () => http.get('/agent/memories')
export const deleteFact = (id) => http.delete(`/agent/memories/fact/${id}`)
export const deleteSemantic = (id) => http.delete(`/agent/memories/semantic/${id}`)
export const clearMemories = () => http.delete('/agent/memories')

/**
 * 以 SSE 方式调用 /api/v1/agent/chat，逐事件回调 onEvent(event, data)。
 * 返回一个 Promise，在流结束时 resolve。
 */
export async function streamChat({ conversationId, message, onEvent, signal }) {
  const token = localStorage.getItem('token')
  const resp = await fetch('/api/v1/agent/chat', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${token}`,
    },
    body: JSON.stringify({ conversationId: conversationId || null, message }),
    signal,
  })
  if (!resp.ok) {
    const text = await resp.text().catch(() => '')
    throw new Error(`请求失败 (${resp.status}) ${text}`)
  }
  const reader = resp.body.getReader()
  const decoder = new TextDecoder()
  let buf = ''
  while (true) {
    const { done, value } = await reader.read()
    if (done) break
    buf += decoder.decode(value, { stream: true })
    let idx
    while ((idx = buf.indexOf('\n\n')) >= 0) {
      const raw = buf.slice(0, idx)
      buf = buf.slice(idx + 2)
      let event = 'message'
      let data = ''
      for (const line of raw.split('\n')) {
        if (line.startsWith('event:')) event = line.slice(6).trim()
        else if (line.startsWith('data:')) data += line.slice(5).trim()
      }
      if (!data) continue
      let payload
      try {
        payload = JSON.parse(data)
      } catch (e) {
        payload = { raw: data }
      }
      onEvent(event, payload)
    }
  }
}
