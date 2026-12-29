<template>
  <div class="consult-page">
    <!-- 左侧会话列表 -->
    <aside class="session-panel">
      <el-button class="new-btn" type="primary" :icon="Plus" :loading="creating" @click="handleNewSession">
        新建会话
      </el-button>

      <div class="session-list">
        <div
          v-for="s in sessions"
          :key="s.sessionKey"
          class="session-item"
          :class="{ active: s.sessionKey === activeKey }"
          @click="selectSession(s.sessionKey)"
        >
          <div class="row-1">
            <el-icon><ChatLineRound /></el-icon>
            <span class="title">{{ s.title || '未命名会话' }}</span>
          </div>
          <div class="row-2">
            <span class="time">{{ formatDateTime(s.createTime) }}</span>
            <el-icon class="del" title="删除会话" @click.stop="handleDelete(s)"><Delete /></el-icon>
          </div>
        </div>
        <div v-if="!sessions.length" class="empty-tip">暂未查到会话，点击「新建会话」开始问诊</div>
      </div>
    </aside>

    <!-- 右侧聊天区 -->
    <section class="chat-panel">
      <header class="chat-head">
        <div class="left">
          <h3>{{ activeSession?.title || '智能问诊' }}</h3>
          <el-tag v-if="currentStep" size="small" type="info" effect="plain">{{ currentStep }}</el-tag>
        </div>
        <div class="right">
          <el-button v-if="streaming" size="small" type="danger" plain @click="stopStream">停止生成</el-button>
        </div>
      </header>

      <div ref="scrollRef" class="message-area" v-loading="loadingMessages">
        <div v-if="!messages.length && !loadingMessages" class="welcome">
          <h2>您好，我是医院智能导诊助手</h2>
          <p>请描述您的不适，例如症状表现、持续时间、是否伴随发热等，我会先追问关键信息，再给出建议就诊科室。</p>
          <p class="warn">
            出现胸痛、呼吸困难、意识不清、大出血、剧烈头痛等情况，请立即前往急诊或拨打 120。
          </p>
          <p class="tip">科室、医生、号源、停诊信息均来自院内实时数据，查询不到时会明确告知。</p>
        </div>

        <div v-for="m in messages" :key="m.id" class="msg" :class="m.role">
          <div class="avatar">{{ m.role === 'user' ? '我' : 'AI' }}</div>
          <div class="bubble-wrap">
            <div class="bubble">
              <div v-if="m.role === 'assistant'" class="markdown" v-html="msgHtml(m)"></div>
              <div v-else class="plain">{{ m.content }}</div>
              <span v-if="m.streaming" class="cursor"></span>
              <div v-if="!m.content && !m.streaming && m.role === 'assistant'" class="text-muted">（无内容）</div>
              <div v-if="m.error" class="msg-error">
                <el-icon><WarningFilled /></el-icon>
                {{ m.error }}
              </div>
            </div>

            <div v-if="m.steps && m.steps.length" class="step-line">
              <el-icon><Loading v-if="m.streaming" class="is-loading" /><CircleCheck v-else /></el-icon>
              <span>{{ stepSummary(m) }}</span>
            </div>

            <ToolCallPanel :tools="m.tools" />
            <SourceList :sources="m.sources" />
            <TriageCard :triage="m.triage" />

            <div v-if="m.role === 'assistant' && (m.intent || m.modelUsed)" class="meta">
              <span v-if="m.intent">意图：{{ m.intent }}</span>
              <span v-if="m.modelUsed">模型：{{ m.modelUsed }}</span>
            </div>
          </div>
        </div>
      </div>

      <div class="quick-area">
        <el-tag
          v-for="q in quickQuestions"
          :key="q"
          class="quick-tag"
          effect="plain"
          @click="applyQuick(q)"
        >
          {{ q }}
        </el-tag>
        <el-button link type="primary" size="small" @click="quickDialog = true">编辑快捷问题</el-button>
      </div>

      <div class="input-area">
        <el-input
          v-model="input"
          type="textarea"
          :rows="3"
          resize="none"
          maxlength="1000"
          show-word-limit
          placeholder="请描述您的不适，例如：咳嗽三天，伴低热，晚上更明显（Enter 发送，Shift+Enter 换行）"
          :disabled="streaming"
          @keydown.enter.exact.prevent="handleSend"
        />
        <el-button
          type="primary"
          :icon="Promotion"
          class="send-btn"
          :loading="streaming"
          :disabled="!input.trim() || streaming"
          @click="handleSend"
        >
          发送
        </el-button>
      </div>

      <div class="disclaimer">AI 建议仅供参考，不能替代医生诊断</div>
    </section>

    <el-dialog v-model="quickDialog" title="编辑快捷问题" width="520px">
      <div class="quick-edit">
        <div v-for="(q, i) in quickDraft" :key="i" class="quick-row">
          <el-input v-model="quickDraft[i]" maxlength="60" placeholder="输入一个常用问题" />
          <el-button :icon="Delete" circle plain type="danger" @click="quickDraft.splice(i, 1)" />
        </div>
        <el-button :icon="Plus" plain @click="quickDraft.push('')">添加一条</el-button>
        <div class="text-muted" style="margin-top: 8px">仅本地保存，用于快速填入输入框</div>
      </div>
      <template #footer>
        <el-button @click="quickDialog = false">取消</el-button>
        <el-button type="primary" @click="saveQuick">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, Plus, Promotion } from '@element-plus/icons-vue'
import ToolCallPanel from '@/components/ToolCallPanel.vue'
import SourceList from '@/components/SourceList.vue'
import TriageCard from '@/components/TriageCard.vue'
import {
  createSession,
  deleteSession,
  getSessionList,
  getSessionMessages,
  getSessionTriage,
  streamConsult
} from '@/api/consultation'
import { getLastSessionKey, setLastSessionKey } from '@/utils/auth'
import { handleUnauthorized } from '@/utils/request'
import { formatDateTime, normalizeTriage, parseJsonArray, pick, toArray } from '@/utils/format'
import { renderMarkdown } from '@/utils/markdown'

const router = useRouter()

const sessions = ref([])
const activeKey = ref('')
const messages = ref([])
const input = ref('')
const streaming = ref(false)
const creating = ref(false)
const loadingMessages = ref(false)
const currentStep = ref('')
const scrollRef = ref(null)
const quickDialog = ref(false)

const DEFAULT_QUICK = [
  '我最近总是咳嗽，需要看什么科？',
  '今天有哪些科室还有号？',
  '头痛伴发热两天了，怎么办？',
  '今天有医生停诊吗？',
  '如何预约挂号？'
]

const QUICK_STORE_KEY = 'consult_quick_questions'

function loadQuick() {
  try {
    const raw = localStorage.getItem(QUICK_STORE_KEY)
    const list = raw ? JSON.parse(raw) : null
    if (Array.isArray(list) && list.length) return list
  } catch (e) {
    /* ignore */
  }
  return [...DEFAULT_QUICK]
}

const quickQuestions = ref(loadQuick())
const quickDraft = ref(loadQuick())

watch(quickDialog, (visible) => {
  if (visible) quickDraft.value = [...quickQuestions.value]
})

const activeSession = computed(
  () => sessions.value.find((s) => s.sessionKey === activeKey.value) || null
)

let controller = null
let msgUid = 0

/** 消息稳定 key（后端消息有 id 时优先用后端 id） */
function nextMsgId() {
  msgUid += 1
  return `local-${msgUid}`
}

/* ---------------- markdown 缓存（按消息 id + 内容） ---------------- */

const htmlCache = new Map()

function msgHtml(m) {
  const content = m?.content || ''
  const key = `${m?.id || ''}|${content}`
  const hit = htmlCache.get(key)
  if (hit !== undefined) return hit
  const html = renderMarkdown(content)
  // 防止长时间会话缓存无限增长
  if (htmlCache.size > 300) htmlCache.delete(htmlCache.keys().next().value)
  htmlCache.set(key, html)
  return html
}

/* ---------------- 数据加载 ---------------- */

function normalizeSession(s) {
  return {
    sessionKey: pick(s, ['sessionKey', 'session_key', 'key'], ''),
    title: pick(s, ['title'], ''),
    status: pick(s, ['status'], ''),
    currentStep: pick(s, ['currentStep', 'current_step'], ''),
    createTime: pick(s, ['createTime', 'create_time', 'updateTime'], '')
  }
}

function normalizeTool(t) {
  const fn = (t && t.function) || {}
  return {
    tool: pick(t, ['tool', 'name'], '') || fn.name || '未知工具',
    args: t?.args ?? t?.arguments ?? fn.arguments ?? null,
    count: t?.count ?? t?.resultCount ?? null,
    preview: pick(t, ['preview', 'resultPreview'], ''),
    status: 'done'
  }
}

function normalizeMessage(m) {
  const rawRole = String(pick(m, ['role', 'messageRole'], 'assistant')).toLowerCase()
  return {
    // 稳定 key：后端消息 id 优先，缺失时本地自增
    id: pick(m, ['id'], '') || nextMsgId(),
    role: rawRole === 'user' ? 'user' : 'assistant',
    content: pick(m, ['content', 'message'], ''),
    intent: pick(m, ['intent'], ''),
    modelUsed: pick(m, ['modelUsed', 'model_used'], ''),
    tools: parseJsonArray(m?.toolCallsJson ?? m?.tool_calls_json).map(normalizeTool),
    sources: parseJsonArray(m?.retrievedSourcesJson ?? m?.retrieved_sources_json),
    triage: null,
    steps: [],
    streaming: false,
    error: '',
    createTime: pick(m, ['createTime', 'create_time'], '')
  }
}

async function fetchSessions() {
  try {
    const res = await getSessionList()
    sessions.value = toArray(res)
      .map(normalizeSession)
      .filter((s) => s.sessionKey)
      .sort((a, b) => String(b.createTime).localeCompare(String(a.createTime)))
  } catch (e) {
    sessions.value = []
  }
}

async function loadMessages(sessionKey) {
  loadingMessages.value = true
  try {
    const res = await getSessionMessages(sessionKey)
    messages.value = toArray(res).map(normalizeMessage)
    // 最近一次导诊结果
    try {
      const triage = normalizeTriage(await getSessionTriage(sessionKey))
      if (triage) {
        const lastAi = [...messages.value].reverse().find((m) => m.role === 'assistant')
        if (lastAi) lastAi.triage = triage
        else
          messages.value.push({
            id: nextMsgId(),
            role: 'assistant',
            content: '',
            tools: [],
            sources: [],
            triage,
            steps: [],
            streaming: false,
            error: '',
            intent: '',
            modelUsed: ''
          })
      }
    } catch (e) {
      /* 会话可能还没有导诊结果 */
    }
    scrollToBottom(true)
  } catch (e) {
    messages.value = []
  } finally {
    loadingMessages.value = false
  }
}

async function selectSession(sessionKey) {
  if (!sessionKey || sessionKey === activeKey.value) return
  if (streaming.value) {
    ElMessage.warning('请先等待当前回答结束')
    return
  }
  activeKey.value = sessionKey
  setLastSessionKey(sessionKey)
  currentStep.value = ''
  await loadMessages(sessionKey)
}

async function handleNewSession() {
  if (streaming.value) {
    ElMessage.warning('请先等待当前回答结束')
    return
  }
  creating.value = true
  try {
    const data = await createSession({})
    const key =
      typeof data === 'string'
        ? data
        : pick(data, ['sessionKey', 'session_key', 'key'], '')
    await fetchSessions()
    const target = key || sessions.value[0]?.sessionKey || ''
    if (!target) {
      ElMessage.warning('新建会话失败：未返回会话标识')
      return
    }
    activeKey.value = target
    setLastSessionKey(target)
    currentStep.value = ''
    messages.value = []
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    creating.value = false
  }
}

async function handleDelete(session) {
  try {
    await ElMessageBox.confirm(
      `确定删除会话「${session.title || '未命名会话'}」吗？删除后不可恢复。`,
      '删除会话',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch (e) {
    return
  }
  try {
    await deleteSession(session.sessionKey)
    if (activeKey.value === session.sessionKey) {
      activeKey.value = ''
      messages.value = []
      setLastSessionKey('')
    }
    await fetchSessions()
    ElMessage.success('已删除')
  } catch (e) {
    /* ignore */
  }
}

/* ---------------- 流式问答 ---------------- */

let scrollRafId = 0
let scrollForcePending = false

/**
 * 滚动到底部：用 requestAnimationFrame 节流，每个 token 都触发时不会重复强制同步布局
 */
function scrollToBottom(force = false) {
  scrollForcePending = scrollForcePending || force
  if (scrollRafId) return
  scrollRafId = requestAnimationFrame(() => {
    scrollRafId = 0
    const forceNow = scrollForcePending
    scrollForcePending = false
    nextTick(() => {
      const el = scrollRef.value
      if (!el) return
      const nearBottom = el.scrollHeight - el.scrollTop - el.clientHeight < 160
      if (forceNow || nearBottom) el.scrollTop = el.scrollHeight
    })
  })
}

function handleStreamEvent(target, event, data) {
  const payload = typeof data === 'string' ? { text: data } : data || {}
  switch (event) {
    case 'token':
      target.content += payload.text || payload.content || ''
      break
    case 'step': {
      const detail = payload.detail || payload.step || ''
      currentStep.value = detail
      if (detail) target.steps.push({ step: payload.step, detail })
      break
    }
    case 'tool_call':
      target.tools.push({
        tool: payload.tool || '未知工具',
        args: payload.args ?? null,
        status: 'calling'
      })
      currentStep.value = `调用工具：${payload.tool || ''}`
      break
    case 'tool_result': {
      const tool = payload.tool || ''
      const exist = [...target.tools].reverse().find((t) => t.tool === tool && t.status === 'calling')
      if (exist) {
        exist.count = payload.count ?? null
        exist.preview = payload.preview || ''
        exist.status = 'done'
      } else {
        target.tools.push({
          tool: tool || '未知工具',
          args: null,
          count: payload.count ?? null,
          preview: payload.preview || '',
          status: 'done'
        })
      }
      break
    }
    case 'triage':
      // SSE triage 事件是短字段名（departmentName/level/departmentId），统一归一化后再存
      target.triage = normalizeTriage(payload) || payload
      break
    case 'source': {
      const dup = target.sources.some(
        (s) => (s.title || '') === (payload.title || '') && (s.chunk || '') === (payload.chunk || '')
      )
      if (!dup) target.sources.push(payload)
      break
    }
    case 'done':
      target.streaming = false
      target.modelUsed = payload.modelUsed || target.modelUsed
      streaming.value = false
      currentStep.value = ''
      break
    case 'error':
      target.streaming = false
      target.error = payload.message || '模型服务异常'
      streaming.value = false
      ElMessage.error(target.error)
      break
    default:
      break
  }
  scrollToBottom()
}

async function handleSend() {
  const text = input.value.trim()
  if (!text || streaming.value) return

  if (!activeKey.value) {
    await handleNewSession()
    if (!activeKey.value) {
      ElMessage.warning('请先新建会话')
      return
    }
  }

  input.value = ''
  currentStep.value = ''
  messages.value.push({
    id: nextMsgId(),
    role: 'user',
    content: text,
    tools: [],
    sources: [],
    triage: null,
    steps: [],
    streaming: false,
    error: '',
    intent: '',
    modelUsed: ''
  })
  messages.value.push({
    id: nextMsgId(),
    role: 'assistant',
    content: '',
    tools: [],
    sources: [],
    triage: null,
    steps: [],
    streaming: true,
    error: '',
    intent: '',
    modelUsed: ''
  })

  const target = messages.value[messages.value.length - 1]
  // 局部捕获本次流的 controller：停止后立即重发时，旧流的 finally 不会清掉新流的 controller
  const myController = new AbortController()
  controller = myController
  streaming.value = true
  scrollToBottom(true)

  try {
    await streamConsult(
      { sessionKey: activeKey.value, message: text },
      { onEvent: (event, data) => handleStreamEvent(target, event, data) },
      { signal: myController.signal }
    )
  } catch (e) {
    if (e?.status === 401) {
      // 与 request.js 的 401 处理保持一致：清登录态 + 跳 /login（带 redirect）
      handleUnauthorized()
      ElMessage.error('登录已失效，请重新登录')
    } else {
      target.error = e?.message || '问答失败，请稍后重试'
      ElMessage.error(target.error)
    }
  } finally {
    target.streaming = false
    // 只有当前流才允许清理全局状态
    if (controller === myController) {
      controller = null
      streaming.value = false
      currentStep.value = ''
      setLastSessionKey(activeKey.value)
      fetchSessions()
      scrollToBottom()
    }
  }
}

function stopStream() {
  if (controller) controller.abort()
  streaming.value = false
  currentStep.value = ''
  const last = messages.value[messages.value.length - 1]
  if (last && last.role === 'assistant') last.streaming = false
}

function applyQuick(q) {
  input.value = q
}

function saveQuick() {
  quickQuestions.value = quickDraft.value.map((q) => q.trim()).filter(Boolean)
  localStorage.setItem(QUICK_STORE_KEY, JSON.stringify(quickQuestions.value))
  quickDialog.value = false
}

function stepSummary(m) {
  if (!m.steps.length) return ''
  return m.steps.map((s) => s.detail || s.step).filter(Boolean).join(' → ')
}

onMounted(async () => {
  await fetchSessions()
  const last = getLastSessionKey()
  const target = sessions.value.find((s) => s.sessionKey === last)?.sessionKey || sessions.value[0]?.sessionKey
  if (target) {
    activeKey.value = target
    setLastSessionKey(target)
    await loadMessages(target)
  }
})

onBeforeUnmount(() => {
  if (controller) controller.abort()
  if (scrollRafId) {
    cancelAnimationFrame(scrollRafId)
    scrollRafId = 0
  }
})

// 路由离开（例如点导诊卡跳到预约页）时同样断开
watch(
  () => router.currentRoute.value.path,
  (path) => {
    if (path !== '/patient/consult' && controller) controller.abort()
  }
)
</script>

<style lang="scss" scoped>
.consult-page {
  flex: 1;
  display: flex;
  gap: 14px;
  min-height: 0;
  height: calc(100vh - 160px);
}

.session-panel {
  width: 260px;
  flex: 0 0 260px;
  background: #fff;
  border-radius: 10px;
  padding: 14px;
  display: flex;
  flex-direction: column;
  min-height: 0;

  .new-btn {
    width: 100%;
    margin-bottom: 12px;
  }

  .session-list {
    flex: 1;
    overflow-y: auto;
  }

  .session-item {
    border: 1px solid #edeff2;
    border-radius: 8px;
    padding: 8px 10px;
    margin-bottom: 8px;
    cursor: pointer;
    transition: all 0.15s;

    &:hover {
      border-color: #b6d0f5;
      background: #f7faff;
    }

    &.active {
      border-color: #1f6feb;
      background: #eef5ff;
    }

    .row-1 {
      display: flex;
      align-items: center;
      gap: 6px;

      .title {
        flex: 1;
        font-size: 13px;
        color: #303133;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
    }

    .row-2 {
      display: flex;
      align-items: center;
      justify-content: space-between;
      margin-top: 4px;

      .time {
        font-size: 12px;
        color: #a0a6b1;
      }

      .del {
        color: #c0c4cc;
        cursor: pointer;

        &:hover {
          color: #f56c6c;
        }
      }
    }
  }
}

.chat-panel {
  flex: 1;
  min-width: 0;
  background: #fff;
  border-radius: 10px;
  display: flex;
  flex-direction: column;
  min-height: 0;

  .chat-head {
    height: 48px;
    padding: 0 16px;
    border-bottom: 1px solid #f0f2f5;
    display: flex;
    align-items: center;
    justify-content: space-between;

    .left {
      display: flex;
      align-items: center;
      gap: 10px;

      h3 {
        margin: 0;
        font-size: 14px;
        font-weight: 600;
      }
    }
  }

  .message-area {
    flex: 1;
    overflow-y: auto;
    padding: 16px;
    background: #fafbfd;
  }

  .welcome {
    max-width: 640px;
    margin: 40px auto;
    text-align: center;
    color: #4a5568;

    h2 {
      font-size: 18px;
      color: #1f2d3d;
      margin-bottom: 10px;
    }

    p {
      font-size: 13px;
      line-height: 1.9;
      margin: 6px 0;
    }

    .warn {
      color: #e6a23c;
    }

    .tip {
      color: #909399;
    }
  }
}

.msg {
  display: flex;
  gap: 10px;
  margin-bottom: 18px;

  .avatar {
    width: 32px;
    height: 32px;
    flex: 0 0 32px;
    border-radius: 50%;
    display: flex;
    align-items: center;
    justify-content: center;
    font-size: 12px;
    color: #fff;
    background: #1f6feb;
  }

  .bubble-wrap {
    max-width: 78%;
    min-width: 0;
  }

  .bubble {
    background: #fff;
    border: 1px solid #e8ebf0;
    border-radius: 10px;
    padding: 10px 12px;
    font-size: 14px;
    line-height: 1.75;
    word-break: break-word;

    .cursor {
      display: inline-block;
      width: 7px;
      height: 15px;
      background: #1f6feb;
      vertical-align: -2px;
      margin-left: 2px;
      animation: blink 1s steps(2, start) infinite;
    }

    .msg-error {
      margin-top: 8px;
      color: #f56c6c;
      font-size: 12px;
      display: flex;
      align-items: center;
      gap: 4px;
    }
  }

  &.user {
    flex-direction: row-reverse;

    .avatar {
      background: #67c23a;
    }

    .bubble {
      background: #e8f0fe;
      border-color: #cfe0fb;
    }

    .bubble-wrap {
      text-align: right;
    }

    .plain {
      white-space: pre-wrap;
      text-align: left;
    }
  }

  .step-line {
    margin-top: 6px;
    font-size: 12px;
    color: #909399;
    display: flex;
    align-items: center;
    gap: 4px;
  }

  .meta {
    margin-top: 6px;
    display: flex;
    gap: 14px;
    font-size: 12px;
    color: #a0a6b1;
  }
}

@keyframes blink {
  to {
    opacity: 0;
  }
}

.quick-area {
  padding: 8px 16px 0;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  border-top: 1px solid #f0f2f5;

  .quick-tag {
    cursor: pointer;
    max-width: 280px;
    overflow: hidden;
    text-overflow: ellipsis;
  }
}

.input-area {
  padding: 8px 16px 10px;
  display: flex;
  gap: 10px;
  align-items: flex-end;

  .send-btn {
    height: 68px;
    width: 84px;
  }
}

.disclaimer {
  text-align: center;
  font-size: 12px;
  color: #a0a6b1;
  padding: 0 0 8px;
}

.quick-edit {
  .quick-row {
    display: flex;
    gap: 8px;
    margin-bottom: 8px;
  }
}

.markdown {
  :deep(p) {
    margin: 0 0 8px;
  }

  :deep(ul),
  :deep(ol) {
    padding-left: 20px;
    margin: 6px 0;
  }

  :deep(table) {
    border-collapse: collapse;
    margin: 8px 0;

    th,
    td {
      border: 1px solid #e4e7ed;
      padding: 4px 8px;
      font-size: 13px;
    }
  }

  :deep(code) {
    background: #f2f3f5;
    padding: 1px 4px;
    border-radius: 3px;
    font-size: 13px;
  }

  :deep(strong) {
    color: #1f2d3d;
  }
}
</style>
