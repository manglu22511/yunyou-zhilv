import request from './request'

// 与 request.js 保持一致的基础 URL，SSE 请求使用原生 fetch 时需要显式拼接
const BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api'

/**
 * 创建新聊天会话
 *
 * @param {string} [title] - 会话标题（可选，为空时后端自动生成）
 * @returns {Promise<Object>} { code, msg, data: { sessionId, title, createdAt, updatedAt, messageCount } }
 */
export function createSession(title) {
  return request.post('/chat/session', { title: title || '' })
}

/**
 * 获取当前用户的会话列表（按创建时间倒序）
 *
 * @returns {Promise<Object>} { code, msg, data: ChatSessionVO[] }
 */
export function getSessions() {
  return request.get('/chat/sessions')
}

/**
 * 删除会话（含消息）
 *
 * @param {string} sessionId - 会话 ID
 * @returns {Promise<Object>} { code, msg, data: null }
 */
export function deleteSession(sessionId) {
  return request.delete(`/chat/session/${sessionId}`)
}

/**
 * 分页获取会话消息（按时间倒序）
 *
 * @param {string} sessionId - 会话 ID
 * @param {number} [page=1] - 页码（从 1 开始）
 * @param {number} [size=20] - 每页大小
 * @returns {Promise<Object>} { code, msg, data: { items: ChatMessageVO[], total, page, size } }
 */
export function getMessages(sessionId, page = 1, size = 20) {
  return request.get(`/chat/session/${sessionId}/messages`, { params: { page, size } })
}

/**
 * 发送消息并获取 AI 回复（传统同步完整输出，已注释保留用于对比）
 *
 * @param {Object} data - 消息参数
 * @param {string} data.sessionId - 会话 ID
 * @param {string} data.message - 用户消息内容
 * @returns {Promise<Object>} { code, msg, data: { msgId, content, timestamp } }
 */
// export function sendMessage(data) {
//   return request.post('/chat/send', data)
// }

/**
 * 【SSE 流式输出改造】发送消息并以 Server-Sent Events 方式流式接收 AI 回复
 *
 * <p>与原 sendMessage 的差异：
 * <ul>
 *   <li>sendMessage：使用 axios 发送 POST，等待后端一次性返回完整 AI 回复</li>
 *   <li>sendMessageStream：使用原生 fetch + ReadableStream 读取 text/event-stream，
 *       每收到一个 chunk 事件立即通过 onChunk 回调渲染到页面</li>
 * </ul>
 *
 * <p>SSE 事件格式（后端发送）：
 * <pre>
 * data: {"type":"chunk","content":"你好"}
 * data: {"type":"done","msgId":"...","timestamp":...}
 * data: {"type":"error","message":"..."}
 * </pre>
 *
 * @param {Object} data - 消息参数
 * @param {string} data.sessionId - 会话 ID
 * @param {string} data.message - 用户消息内容
 * @param {Function} options.onChunk - 每收到一个内容片段时的回调（参数：content）
 * @param {Function} options.onDone - 流正常完成时的回调（参数：{ msgId, timestamp }）
 * @param {Function} options.onError - 发生错误时的回调（参数：error 对象或字符串）
 * @returns {{ promise: Promise<void>, abort: () => void }}
 *          promise：等待 SSE 流结束（正常完成 / 错误 / abort）
 *          abort：主动中断请求（用户点击"停止生成"时调用），会触发 fetch 的 AbortError
 */
export function sendMessageStream(data, { onChunk, onDone, onError }) {
  const token = localStorage.getItem('travel_token')
  // 使用 AbortController 实现前端主动中断
  const controller = new AbortController()

  const promise = fetch(`${BASE_URL}/chat/send`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Authorization': token ? `Bearer ${token}` : '',
    },
    body: JSON.stringify(data),
    signal: controller.signal,
  })
    .then(async (response) => {
      if (!response.ok) {
        // 401 等 HTTP 错误：尝试读取后端返回的 JSON 错误信息
        let msg = `请求失败 (${response.status})`
        try {
          const errData = await response.json()
          msg = errData?.msg || msg
        } catch {
          // 非 JSON 响应时忽略
        }
        throw new Error(msg)
      }

      const reader = response.body.getReader()
      const decoder = new TextDecoder()
      let buffer = ''

      while (true) {
        const { done, value } = await reader.read()
        if (done) break

        buffer += decoder.decode(value, { stream: true })
        // SSE 以 \n\n 分隔不同事件，按行拆分处理
        const lines = buffer.split('\n')
        // 最后一段可能不完整，保留到下一次解码
        buffer = lines.pop() || ''

        for (const line of lines) {
          // 兼容 data: 和 data: 两种格式（Spring SseEmitter 输出 data: 无空格）
          if (!line.startsWith('data:')) continue
          // 去掉 "data:" 前缀，并 trim 掉可能的空格（兼容 "data:value" 和 "data: value"）
          const eventData = line.slice(5).trim()
          try {
            const event = JSON.parse(eventData)
            if (event.type === 'chunk') {
              onChunk?.(event.content)
            } else if (event.type === 'done') {
              onDone?.({ msgId: event.msgId, timestamp: event.timestamp })
            } else if (event.type === 'error') {
              onError?.(new Error(event.message || '流式响应异常'))
            }
          } catch (e) {
            // 如果 data 字段不是 JSON，按纯文本 chunk 处理
            onChunk?.(eventData)
          }
        }
      }

      // 处理缓冲区中剩余的内容（正常情况已以 \n\n 结尾，这里做兜底）
      if (buffer.trim()) {
        const line = buffer.trim()
        if (line.startsWith('data:')) {
          const eventData = line.slice(5).trim()
          try {
            const event = JSON.parse(eventData)
            if (event.type === 'chunk') onChunk?.(event.content)
            else if (event.type === 'done') onDone?.({ msgId: event.msgId, timestamp: event.timestamp })
            else if (event.type === 'error') onError?.(new Error(event.message || '流式响应异常'))
          } catch {
            onChunk?.(eventData)
          }
        }
      }
    })
    .catch((error) => {
      // AbortError：用户主动停止，不算错误，不通过 onError 弹出红色错误
      if (error?.name === 'AbortError') {
        return
      }
      onError?.(error)
      throw error
    })

  return {
    promise,
    abort: () => controller.abort(),
  }
}

/**
 * 清空会话消息（保留会话本身）
 *
 * @param {string} sessionId - 会话 ID
 * @returns {Promise<Object>} { code, msg, data: null }
 */
export function clearMessages(sessionId) {
  return request.delete(`/chat/session/${sessionId}/messages`)
}
