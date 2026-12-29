<template>
  <div class="page-card">
    <div class="tool-bar">
      <h3 class="page-title" style="margin: 0">知识库文档</h3>
      <el-input v-model="query.title" placeholder="文档标题" clearable style="width: 180px" @keyup.enter="handleSearch" />
      <el-select v-model="query.status" placeholder="状态" clearable style="width: 130px">
        <el-option label="草稿" value="draft" />
        <el-option label="已发布" value="published" />
      </el-select>
      <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
      <el-button :icon="Refresh" @click="loadPage">刷新</el-button>
      <div class="grow"></div>
      <el-button type="success" :icon="RefreshRight" :loading="reindexing" @click="handleReindex">
        重建向量索引
      </el-button>
      <el-button type="primary" :icon="Plus" @click="openDialog()">新增文档</el-button>
    </div>

    <el-alert v-if="reindexResult" type="success" :closable="true" show-icon class="result" @close="reindexResult = ''">
      {{ reindexResult }}
    </el-alert>

    <el-table :data="list" size="small" v-loading="loading" empty-text="暂未查到知识文档">
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="title" label="标题" min-width="180" show-overflow-tooltip />
      <el-table-column prop="category" label="分类" width="130" />
      <el-table-column prop="source" label="来源" width="150" show-overflow-tooltip />
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === 'published' ? 'success' : 'info'" size="small" effect="plain">
            {{ row.status === 'published' ? '已发布' : '草稿' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="向量索引" width="110">
        <template #default="{ row }">
          <el-tag :type="Number(row.milvusIndexed) === 1 ? 'success' : 'warning'" size="small" effect="plain">
            {{ Number(row.milvusIndexed) === 1 ? '已索引' : '未索引' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="更新时间" width="160">
        <template #default="{ row }">{{ formatDateTime(row.updateTime || row.createTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="200">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDialog(row)">编辑</el-button>
          <el-button
            v-if="row.status !== 'published'"
            link
            type="success"
            :loading="publishingId === row.id"
            @click="handlePublish(row)"
          >
            发布
          </el-button>
          <el-button link type="danger" @click="handleDelete(row)">删除</el-button>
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

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑文档' : '新增文档'" width="680px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="80px">
        <el-form-item label="标题" prop="title">
          <el-input v-model="form.title" placeholder="如 门诊就诊流程须知" />
        </el-form-item>
        <el-form-item label="分类">
          <el-input v-model="form.category" placeholder="如 就诊流程 / 科室介绍 / 护理须知" />
        </el-form-item>
        <el-form-item label="来源">
          <el-input v-model="form.source" placeholder="如 院内制度文件" />
        </el-form-item>
        <el-form-item label="正文" prop="content">
          <el-input v-model="form.content" type="textarea" :rows="12" placeholder="文档正文，将被分片写入向量库" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="handleSave">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh, RefreshRight, Search } from '@element-plus/icons-vue'
import {
  addDoc,
  deleteDoc,
  getDocList,
  publishDoc,
  reindexKnowledge,
  updateDoc
} from '@/api/knowledge'
import { formatDateTime, toArray, toTotal } from '@/utils/format'

const list = ref([])
const total = ref(0)
const loading = ref(false)
const saving = ref(false)
const reindexing = ref(false)
const publishingId = ref(null)
const dialogVisible = ref(false)
const reindexResult = ref('')
const formRef = ref()

const query = reactive({ page: 1, pageSize: 10, title: '', status: '' })
const form = reactive({ id: null, title: '', category: '', source: '', content: '' })

const rules = {
  title: [{ required: true, message: '请输入标题', trigger: 'blur' }],
  content: [{ required: true, message: '请输入正文', trigger: 'blur' }]
}

async function loadPage() {
  loading.value = true
  try {
    const params = {
      page: query.page,
      pageSize: query.pageSize,
      title: query.title || undefined,
      status: query.status || undefined
    }
    // getDocList 与 getDocPage 是同一个接口（GET /admin/knowledge/doc），
    // 之前的 catch 回退会重复请求同一个地址且静默吞掉错误，这里直接用非静默版本，失败由拦截器提示
    const res = await getDocList(params)
    list.value = toArray(res)
    total.value = toTotal(res) || list.value.length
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

function openDialog(row) {
  Object.assign(form, {
    id: row?.id ?? null,
    title: row?.title ?? '',
    category: row?.category ?? '',
    source: row?.source ?? '',
    content: row?.content ?? ''
  })
  dialogVisible.value = true
}

async function handleSave() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (form.id) await updateDoc({ ...form })
    else await addDoc({ ...form })
    ElMessage.success('保存成功')
    dialogVisible.value = false
    loadPage()
  } catch (e) {
    /* ignore */
  } finally {
    saving.value = false
  }
}

async function handlePublish(row) {
  publishingId.value = row.id
  try {
    await publishDoc(row.id)
    ElMessage.success('已发布，可执行「重建向量索引」写入向量库')
    loadPage()
  } catch (e) {
    /* ignore */
  } finally {
    publishingId.value = null
  }
}

async function handleReindex() {
  reindexing.value = true
  try {
    const res = await reindexKnowledge()
    reindexResult.value = describeReindex(res)
    ElMessage.success('索引重建完成')
    loadPage()
  } catch (e) {
    reindexResult.value = ''
  } finally {
    reindexing.value = false
  }
}

function describeReindex(res) {
  if (res == null) return '索引重建完成，后端未返回统计信息'
  if (typeof res === 'number') return `索引重建完成：处理 ${res} 条`
  if (typeof res === 'string') return `索引重建完成：${res}`
  const docCount = res.docCount ?? res.doc_count
  const chunkCount = res.chunkCount ?? res.chunk_count ?? res.count ?? res.total
  const parts = []
  if (docCount != null) parts.push(`文档 ${docCount} 篇`)
  if (chunkCount != null) parts.push(`分片 ${chunkCount} 条`)
  if (!parts.length) return `索引重建完成：${JSON.stringify(res)}`
  return `索引重建完成：${parts.join('，')}`
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(`确定删除文档「${row.title}」吗？`, '删除确认', { type: 'warning' })
  } catch (e) {
    return
  }
  try {
    await deleteDoc(row.id)
    ElMessage.success('已删除')
    loadPage()
  } catch (e) {
    /* ignore */
  }
}

onMounted(loadPage)
</script>

<style lang="scss" scoped>
.result {
  margin-bottom: 12px;
}
</style>
