<template>
  <div class="page-card">
    <div class="tool-bar">
      <h3 class="page-title" style="margin: 0">问诊记录 / 质检</h3>
      <el-input v-model="query.keyword" placeholder="会话标题 / 会话标识" clearable style="width: 220px" @keyup.enter="handleSearch" />
      <el-select v-model="query.status" placeholder="会话状态" clearable style="width: 140px">
        <el-option label="进行中" value="active" />
        <el-option label="已关闭" value="closed" />
      </el-select>
      <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
      <el-button :icon="Refresh" @click="loadPage">刷新</el-button>
    </div>

    <el-table :data="list" size="small" v-loading="loading" empty-text="暂未查到问诊记录">
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="sessionKey" label="会话标识" min-width="220" show-overflow-tooltip />
      <el-table-column prop="title" label="标题" min-width="150">
        <template #default="{ row }">{{ row.title || '未命名会话' }}</template>
      </el-table-column>
      <el-table-column label="患者" width="110">
        <template #default="{ row }">{{ row.patientName || row.patientId || '—' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="statusMeta(row.status).type" size="small" effect="plain">
            {{ statusMeta(row.status).text }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="建议科室" width="130">
        <template #default="{ row }">{{ deptOf(row) }}</template>
      </el-table-column>
      <el-table-column label="创建时间" width="160">
        <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="110" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情/质检</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.pageSize"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        @size-change="loadPage"
        @current-change="loadPage"
      />
    </div>

    <el-drawer v-model="detailVisible" title="问诊详情" size="760px">
      <div v-loading="detailLoading">
        <el-descriptions :column="2" border size="small" class="desc">
          <el-descriptions-item label="会话标识">{{ detailSession.sessionKey || currentKey }}</el-descriptions-item>
          <el-descriptions-item label="患者">{{ detailSession.patientName || detailSession.patientId || '—' }}</el-descriptions-item>
          <el-descriptions-item label="状态">{{ statusMeta(detailSession.status).text }}</el-descriptions-item>
          <el-descriptions-item label="创建时间">{{ formatDateTime(detailSession.createTime) }}</el-descriptions-item>
          <el-descriptions-item label="摘要" :span="2">{{ detailSession.summary || '—' }}</el-descriptions-item>
        </el-descriptions>

        <div class="block-title">导诊结果</div>
        <TriageCard v-if="detailTriage" :triage="detailTriage" :show-action="false" />
        <div v-else class="empty-tip">暂未查到导诊结果</div>

        <div class="block-title">会话消息</div>
        <div v-if="!detailMessages.length" class="empty-tip">暂未查到会话消息</div>
        <div v-for="m in detailMessages" :key="m.id" class="detail-msg" :class="m.role">
          <div class="who">
            <el-tag size="small" :type="m.role === 'user' ? 'success' : 'primary'" effect="plain">
              {{ m.role === 'user' ? '患者' : 'AI 助手' }}
            </el-tag>
            <span class="time">{{ formatDateTime(m.createTime) }}</span>
            <span v-if="m.intent" class="time">意图：{{ m.intent }}</span>
            <span v-if="m.modelUsed" class="time">模型：{{ m.modelUsed }}</span>
          </div>
          <div class="content">{{ m.content }}</div>
          <ToolCallPanel :tools="m.tools" />
          <SourceList :sources="m.sources" />
        </div>

        <div class="block-title">质检备注</div>
        <div v-if="qaList.length" class="qa-list">
          <div v-for="(q, i) in qaList" :key="i" class="qa-item">
            <span class="text-muted">{{ formatDateTime(q.createTime) }}</span>
            <div>{{ q.content || q.qa || q.remark }}</div>
          </div>
        </div>
        <!-- 写入质检备注是管理员动作（后端 POST /{sessionKey}/qa 带 @RequireAdmin）：
             医生角色直接不显示这块，避免点下去才 403 -->
        <template v-if="isAdmin">
          <el-input
            v-model="qaContent"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="填写质检意见，例如：导诊建议科室与症状匹配，追问充分"
          />
          <div class="qa-actions">
            <el-button type="primary" :loading="qaSaving" @click="handleSaveQa">提交质检备注</el-button>
          </div>
        </template>
        <div v-else class="text-muted">仅管理员（admin）可填写质检备注。</div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh, Search } from '@element-plus/icons-vue'
import TriageCard from '@/components/TriageCard.vue'
import ToolCallPanel from '@/components/ToolCallPanel.vue'
import SourceList from '@/components/SourceList.vue'
import {
  getConsultationDetail,
  getConsultationPage,
  saveConsultationQa
} from '@/api/consultation'
import {
  formatDateTime,
  normalizeTriage,
  parseJsonArray,
  pick,
  statusMeta,
  toArray,
  toTotal
} from '@/utils/format'
import { useUserStore } from '@/stores/user'

// 质检备注仅管理员可写（后端 @RequireAdmin）：按角色决定是否渲染输入区
const userStore = useUserStore()
const isAdmin = computed(() => userStore.isAdmin)

const list = ref([])
const total = ref(0)
const loading = ref(false)

const detailVisible = ref(false)
const detailLoading = ref(false)
const detailSession = ref({})
const detailMessages = ref([])
const detailTriage = ref(null)
const qaList = ref([])
const currentKey = ref('')
const qaContent = ref('')
const qaSaving = ref(false)

const query = reactive({ page: 1, pageSize: 10, keyword: '', status: '' })

let msgUid = 0

function deptOf(row) {
  return pick(row, ['recommendedDepartmentName', 'departmentName', 'triageDepartmentName'], '—')
}

async function loadPage() {
  loading.value = true
  try {
    const res = await getConsultationPage({
      page: query.page,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      status: query.status || undefined
    })
    list.value = toArray(res)
    total.value = toTotal(res)
  } catch (e) {
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.page = 1
  loadPage()
}

function normalizeMessage(m) {
  const rawRole = String(pick(m, ['role', 'messageRole'], 'assistant')).toLowerCase()
  return {
    // 稳定 key：优先用后端消息 id，缺失时本地自增
    id: pick(m, ['id'], '') || `local-${++msgUid}`,
    role: rawRole === 'user' ? 'user' : 'assistant',
    content: pick(m, ['content', 'message'], ''),
    intent: pick(m, ['intent'], ''),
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

async function openDetail(row) {
  currentKey.value = row.sessionKey
  detailVisible.value = true
  detailLoading.value = true
  detailSession.value = row
  detailMessages.value = []
  detailTriage.value = null
  qaList.value = []
  qaContent.value = ''
  try {
    const res = await getConsultationDetail(row.sessionKey)
    if (res && typeof res === 'object') {
      detailSession.value = res.session || res.sessionInfo || row
      detailMessages.value = toArray(res.messages || res.messageList).map(normalizeMessage)
      detailTriage.value = normalizeTriage(res.triage || res.triageRecord)
      qaList.value = toArray(res.qaList || res.qa || res.qaRecords)
    }
  } catch (e) {
    detailMessages.value = []
  } finally {
    detailLoading.value = false
  }
}

async function handleSaveQa() {
  const content = qaContent.value.trim()
  if (!content) {
    ElMessage.warning('请填写质检备注')
    return
  }
  qaSaving.value = true
  try {
    // 后端 ConsultationQaDTO 字段为 remark / score
    await saveConsultationQa(currentKey.value, { remark: content })
    ElMessage.success('质检备注已保存')
    qaList.value.unshift({ content, createTime: new Date().toISOString() })
    qaContent.value = ''
  } catch (e) {
    /* ignore */
  } finally {
    qaSaving.value = false
  }
}

onMounted(loadPage)
</script>

<style lang="scss" scoped>
.desc {
  margin-bottom: 14px;
}

.block-title {
  font-size: 13px;
  font-weight: 600;
  color: #1f2d3d;
  margin: 16px 0 8px;
  padding-left: 8px;
  border-left: 3px solid #1f6feb;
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

.qa-list {
  margin-bottom: 10px;

  .qa-item {
    background: #f8f9fb;
    border-radius: 6px;
    padding: 8px 10px;
    margin-bottom: 8px;
    font-size: 13px;
  }
}

.qa-actions {
  margin-top: 10px;
  text-align: right;
}
</style>
