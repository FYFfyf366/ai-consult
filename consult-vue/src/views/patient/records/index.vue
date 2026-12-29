<template>
  <div class="records-page">
    <div class="page-card block">
      <div class="tool-bar">
        <h3 class="page-title" style="margin: 0">历史问诊会话</h3>
        <div class="grow"></div>
        <el-button :icon="Refresh" size="small" :loading="loading" @click="loadAll">刷新</el-button>
      </div>

      <el-table :data="sessions" size="small" v-loading="loading" empty-text="暂未查到问诊会话">
        <el-table-column prop="title" label="会话标题" min-width="200">
          <template #default="{ row }">{{ row.title || '未命名会话' }}</template>
        </el-table-column>
        <el-table-column prop="sessionKey" label="会话标识" min-width="220" show-overflow-tooltip />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="statusMeta(row.status).type" size="small" effect="plain">
              {{ statusMeta(row.status).text }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="160">
          <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="200">
          <template #default="{ row }">
            <el-button size="small" type="primary" plain @click="openDetail(row)">查看详情</el-button>
            <el-button size="small" type="success" plain @click="openTriage(row)">导诊结果</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="page-card block">
      <div class="tool-bar">
        <h3 class="page-title" style="margin: 0">导诊记录</h3>
        <div class="grow"></div>
        <span class="text-muted">按需查询各会话的导诊结果，避免逐个会话请求</span>
        <el-button
          size="small"
          type="primary"
          plain
          :loading="triageLoading"
          @click="loadTriageRecords"
        >
          {{ triageLoaded ? '重新加载导诊结果' : '加载导诊结果' }}
        </el-button>
      </div>
      <el-table
        :data="triageRecords"
        size="small"
        v-loading="triageLoading"
        :empty-text="triageLoaded ? '暂未查到导诊记录' : '点击「加载导诊结果」按需查询'"
      >
        <el-table-column label="会话" min-width="180">
          <template #default="{ row }">{{ row.sessionTitle || row.sessionKey }}</template>
        </el-table-column>
        <el-table-column label="建议科室" width="150">
          <template #default="{ row }">{{ row.triage.departmentName || '暂未查到' }}</template>
        </el-table-column>
        <el-table-column label="紧急程度" width="170">
          <template #default="{ row }">
            <el-tag :type="levelMeta(row.triage.level).type" size="small" effect="plain">
              {{ levelMeta(row.triage.level).text }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="危险信号" width="110">
          <template #default="{ row }">
            <el-tag v-if="row.triage.redFlag" type="danger" size="small" effect="plain">有</el-tag>
            <span v-else class="text-muted">无</span>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="时间" width="160">
          <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="120">
          <template #default="{ row }">
            <el-button size="small" type="primary" plain @click="openDetail(row.session)">查看</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-drawer v-model="detailVisible" title="会话详情" size="720px">
      <div v-loading="detailLoading">
        <TriageCard v-if="detailTriage" :triage="detailTriage" />
        <div v-if="!detailMessages.length" class="empty-tip">暂未查到会话消息</div>
        <div v-for="(m, i) in detailMessages" :key="i" class="detail-msg" :class="m.role">
          <div class="who">
            <el-tag size="small" :type="m.role === 'user' ? 'success' : 'primary'" effect="plain">
              {{ m.role === 'user' ? '患者' : 'AI 助手' }}
            </el-tag>
            <span class="time">{{ formatDateTime(m.createTime) }}</span>
            <span v-if="m.modelUsed" class="time">模型：{{ m.modelUsed }}</span>
          </div>
          <div class="content">{{ m.content }}</div>
          <ToolCallPanel :tools="m.tools" />
          <SourceList :sources="m.sources" />
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import TriageCard from '@/components/TriageCard.vue'
import ToolCallPanel from '@/components/ToolCallPanel.vue'
import SourceList from '@/components/SourceList.vue'
import { getSessionList, getSessionMessages, getSessionTriage } from '@/api/consultation'
import {
  formatDateTime,
  levelMeta,
  normalizeTriage,
  parseJsonArray,
  pick,
  statusMeta,
  toArray
} from '@/utils/format'

const loading = ref(false)
const triageLoading = ref(false)
const triageLoaded = ref(false)
const sessions = ref([])
const triageRecords = ref([])

const detailVisible = ref(false)
const detailLoading = ref(false)
const detailMessages = ref([])
const detailTriage = ref(null)

function normalizeSession(s) {
  return {
    sessionKey: pick(s, ['sessionKey', 'session_key', 'key'], ''),
    title: pick(s, ['title'], ''),
    status: pick(s, ['status'], ''),
    createTime: pick(s, ['createTime', 'create_time', 'updateTime'], '')
  }
}

async function loadAll() {
  loading.value = true
  try {
    const res = await getSessionList()
    sessions.value = toArray(res).map(normalizeSession).filter((s) => s.sessionKey)
    // 导诊结果默认不请求（原先对每个会话各发一次 /triage，是 N+1）
    if (triageLoaded.value) await loadTriageRecords()
  } catch (e) {
    sessions.value = []
    triageRecords.value = []
  } finally {
    loading.value = false
  }
}

/** 单个会话的导诊结果（懒加载：只在用户点开某个会话时查询） */
async function fetchTriage(sessionKey) {
  try {
    return normalizeTriage(await getSessionTriage(sessionKey))
  } catch (e) {
    return null
  }
}

const TRIAGE_CONCURRENCY = 4

/** 批量查询导诊记录：仅在用户点击时触发，并限制并发数 */
async function loadTriageRecords() {
  const targets = [...sessions.value]
  triageLoaded.value = true
  if (!targets.length) {
    triageRecords.value = []
    return
  }
  triageLoading.value = true
  const records = []
  let cursor = 0
  const worker = async () => {
    while (cursor < targets.length) {
      const session = targets[cursor]
      cursor += 1
      const triage = await fetchTriage(session.sessionKey)
      if (triage) {
        records.push({
          session,
          sessionKey: session.sessionKey,
          sessionTitle: session.title,
          createTime: triage.createTime || session.createTime,
          triage
        })
      }
    }
  }
  try {
    const workers = Math.min(TRIAGE_CONCURRENCY, targets.length)
    await Promise.all(Array.from({ length: workers }, () => worker()))
    triageRecords.value = records.sort((a, b) =>
      String(b.createTime).localeCompare(String(a.createTime))
    )
  } finally {
    triageLoading.value = false
  }
}

function normalizeMessage(m) {
  const rawRole = String(pick(m, ['role', 'messageRole'], 'assistant')).toLowerCase()
  return {
    role: rawRole === 'user' ? 'user' : 'assistant',
    content: pick(m, ['content', 'message'], ''),
    modelUsed: pick(m, ['modelUsed', 'model_used'], ''),
    createTime: pick(m, ['createTime', 'create_time'], ''),
    tools: parseJsonArray(m?.toolCallsJson ?? m?.tool_calls_json).map((t) => {
      const fn = (t && t.function) || {}
      return {
        tool: pick(t, ['tool', 'name'], '') || fn.name || '未知工具',
        args: t?.args ?? t?.arguments ?? fn.arguments ?? null,
        count: t?.count ?? t?.resultCount ?? null,
        preview: pick(t, ['preview', 'resultPreview'], ''),
        status: 'done'
      }
    }),
    sources: parseJsonArray(m?.retrievedSourcesJson ?? m?.retrieved_sources_json)
  }
}

async function openDetail(session) {
  if (!session?.sessionKey) return
  detailVisible.value = true
  detailLoading.value = true
  detailMessages.value = []
  detailTriage.value = null
  try {
    const res = await getSessionMessages(session.sessionKey)
    detailMessages.value = toArray(res).map(normalizeMessage)
    // 展开某条会话时才查该会话的导诊结果（懒加载）
    detailTriage.value = await fetchTriage(session.sessionKey)
  } catch (e) {
    detailMessages.value = []
  } finally {
    detailLoading.value = false
  }
}

async function openTriage(session) {
  await openDetail(session)
}

onMounted(loadAll)
</script>

<style lang="scss" scoped>
.records-page {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-width: 0;
}

.block {
  width: 100%;
}

.detail-msg {
  border-bottom: 1px solid #f0f2f5;
  padding: 10px 0;

  .who {
    display: flex;
    align-items: center;
    gap: 10px;
    margin-bottom: 6px;

    .time {
      font-size: 12px;
      color: #a0a6b1;
    }
  }

  .content {
    font-size: 13px;
    line-height: 1.8;
    color: #303133;
    white-space: pre-wrap;
    word-break: break-word;
    background: #fafbfd;
    border-radius: 6px;
    padding: 8px 10px;
  }

  &.user .content {
    background: #eef5ff;
  }
}
</style>
