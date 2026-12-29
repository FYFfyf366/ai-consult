import request from '@/utils/request'
import { authHeader } from '@/utils/auth'

const API_BASE = import.meta.env.VITE_API_BASE_URL || '/api'

/* ---------------- 患者端：会话 ---------------- */
export const getSessionList = () => request.get('/user/consult/session/list')

export const createSession = (data) => request.post('/user/consult/session', data || {})

export const deleteSession = (sessionKey) =>
  request.delete(`/user/consult/session/${sessionKey}`)

export const getSessionMessages = (sessionKey) =>
  request.get(`/user/consult/session/${sessionKey}/messages`, { silent: true })

export const getSessionTriage = (sessionKey) =>
  request.get(`/user/consult/session/${sessionKey}/triage`, { silent: true })

/* ---------------- 管理端：问诊记录 / 质检 ---------------- */
export const getConsultationPage = (params) =>
  request.get('/admin/consultation/page', { params })

export const getConsultationDetail = (sessionKey) =>
  request.get(`/admin/consultation/${sessionKey}/detail`)

export const saveConsultationQa = (sessionKey, data) =>
  request.post(`/admin/consultation/${sessionKey}/qa`, data)

/* ---------------- SSE 解析 ---------------- */

/** 解析单个 SSE 事件块（支持多行 data） */
function parseEventBlock(block) {
  if (!block || !block.trim()) return null
  const lines = block.split(/\r?\n/)
  let event = 'message'
  const dataLines = []
  for (const line of lines) {
    if (!line || line.startsWith(':')) continue
    const idx = line.indexOf(':')
    const field = idx === -1 ? line : line.slice(0, idx)
    let value = idx === -1 ? '' : line.slice(idx + 1)
    if (value.startsWith(' ')) value = value.slice(1)
    if (field === 'event') event = value.trim()
    else if (field === 'data') dataLines.push(value)
  }
  if (!dataLines.length) return null
  const raw = dataLines.join('\n')
  let data = raw
  try {
    data = JSON.parse(raw)
  } catch (e) {
    data = raw
  }
  return { event, data, raw }
}

/**
 * 流式问诊（必须用 fetch + getReader，因为要带 authentication header，EventSource 不支持自定义 header）
 * @param {Object} payload { sessionKey, message }
 * @param {Object} handlers { onEvent(event, data) } 或按事件名注册：token/step/tool_call/tool_result/triage/source/done/error
 * @param {Object} options { signal } AbortController.signal
 */
export async function streamConsult(payload, handlers = {}, options = {}) {
  const { signal } = options
  const headers = {
    'Content-Type': 'application/json',
    Accept: 'text/event-stream',
    ...authHeader()
  }

  let response
  try {
    response = await fetch(`${API_BASE}/user/consult/stream`, {
      method: 'POST',
      headers,
      body: JSON.stringify(payload),
      signal
    })
  } catch (err) {
    if (err && err.name === 'AbortError') return
    throw new Error('无法连接问诊服务，请确认后端服务已启动')
  }

  if (!response.ok) {
    let detail = ''
    try {
      const text = await response.text()
      detail = text ? text.slice(0, 200) : ''
    } catch (e) {
      detail = ''
    }
    const error = new Error(
      response.status === 401
        ? '登录已失效，请重新登录'
        : `问诊服务返回错误(${response.status})${detail ? '：' + detail : ''}`
    )
    error.status = response.status
    throw error
  }

  // 后端在创建 SseEmitter 之前抛业务异常时，返回的是 HTTP 200 + Result JSON（不是 text/event-stream）
  const contentType = response.headers.get('content-type') || ''
  if (!contentType.includes('text/event-stream')) {
    const text = await response.text()
    let msg = '问诊服务返回了非流式响应'
    let bizCode = null
    try {
      const json = JSON.parse(text)
      if (json && json.msg) msg = json.msg
      if (json && typeof json.code === 'number') bizCode = json.code
    } catch (e) {
      /* 非 JSON 时用默认文案 */
    }
    const error = new Error(msg)
    // 业务码 401 同样按登录失效处理（调用侧见 error.status === 401 会清登录态并跳登录页）
    if (bizCode === 401) error.status = 401
    throw error
  }

  if (!response.body) {
    throw new Error('当前浏览器不支持流式响应')
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''

  const emit = (parsed) => {
    if (!parsed) return
    if (typeof handlers.onEvent === 'function') handlers.onEvent(parsed.event, parsed.data)
    const named = handlers[parsed.event]
    if (typeof named === 'function') named(parsed.data)
  }

  try {
    // eslint-disable-next-line no-constant-condition
    while (true) {
      let chunk
      try {
        chunk = await reader.read()
      } catch (err) {
        if (err && err.name === 'AbortError') break
        throw err
      }
      if (chunk.done) break
      buffer += decoder.decode(chunk.value, { stream: true })
      const blocks = buffer.split(/\r?\n\r?\n/)
      buffer = blocks.pop()
      blocks.forEach((block) => emit(parseEventBlock(block)))
    }
    buffer += decoder.decode()
    if (buffer.trim()) emit(parseEventBlock(buffer))
  } finally {
    // 提前退出（停止生成 / 异常）时主动取消底层流，避免后端等到 stream-timeout(300s) 才释放
    try {
      await reader.cancel()
    } catch (e) {
      /* 流可能已关闭，忽略 */
    }
    try {
      reader.releaseLock()
    } catch (e) {
      /* ignore */
    }
  }
}
