<template>
  <div class="model-page">
    <div class="page-card">
      <div class="tool-bar">
        <h3 class="page-title" style="margin: 0">模型配置</h3>
        <div class="grow"></div>
        <el-button :icon="Refresh" @click="loadModels">刷新</el-button>
        <el-button type="primary" :icon="Plus" @click="openDialog()">新增模型</el-button>
      </div>

      <el-table :data="models" size="small" v-loading="loading" empty-text="暂未查到模型配置">
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="name" label="配置名" width="140" />
        <el-table-column prop="provider" label="提供方" width="110" />
        <el-table-column prop="modelName" label="模型名" width="150" />
        <el-table-column prop="baseUrl" label="Base URL" min-width="200" show-overflow-tooltip />
        <el-table-column label="优先级" width="90">
          <template #default="{ row }">{{ row.priority ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="启用" width="90">
          <template #default="{ row }">
            <el-switch
              :model-value="Number(row.enabled) === 1"
              :loading="enablingId === row.id"
              @change="(val) => handleToggle(row, val)"
            />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="200">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDialog(row)">编辑</el-button>
            <el-button link type="success" :loading="testingId === row.id" @click="handleTest(row)">连通测试</el-button>
            <el-button link type="danger" @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-alert
        v-if="testResult"
        :type="testResult.ok ? 'success' : 'error'"
        :closable="true"
        show-icon
        class="test-result"
        @close="testResult = null"
      >
        {{ testResult.text }}
      </el-alert>
    </div>

    <div class="page-card">
      <div class="tool-bar">
        <h3 class="page-title" style="margin: 0">可配置提示词</h3>
        <div class="grow"></div>
        <el-button :icon="Refresh" @click="loadPrompts">刷新</el-button>
      </div>

      <div v-if="!prompts.length" class="empty-tip">暂未查到提示词配置</div>
      <div v-for="(p, i) in prompts" :key="p.configKey || i" class="prompt-item">
        <div class="prompt-head">
          <el-tag size="small" effect="plain">{{ p.configKey }}</el-tag>
          <span class="text-muted">{{ formatDateTime(p.updateTime) }}</span>
          <div class="grow"></div>
          <el-button size="small" type="primary" plain :loading="savingKey === p.configKey" @click="savePrompt(p)">
            保存
          </el-button>
        </div>
        <el-input v-model="p.content" type="textarea" :rows="6" placeholder="提示词内容" />
      </div>
    </div>

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑模型' : '新增模型'" width="560px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="配置名" prop="name">
          <el-input v-model="form.name" placeholder="如 qwen-plus 主模型" />
        </el-form-item>
        <el-form-item label="提供方" prop="provider">
          <el-select v-model="form.provider" style="width: 100%">
            <el-option label="dashscope" value="dashscope" />
            <el-option label="deepseek" value="deepseek" />
            <el-option label="openai" value="openai" />
          </el-select>
        </el-form-item>
        <el-form-item label="模型名" prop="modelName">
          <el-input v-model="form.modelName" placeholder="如 qwen-plus" />
        </el-form-item>
        <el-form-item label="Base URL">
          <el-input v-model="form.baseUrl" placeholder="https://dashscope.aliyuncs.com/compatible-mode/v1" />
        </el-form-item>
        <el-form-item label="API Key">
          <el-input v-model="form.apiKey" type="password" show-password placeholder="仅后端保存，前端不回显完整值" />
        </el-form-item>
        <el-form-item label="优先级">
          <el-input-number v-model="form.priority" :min="0" :max="99" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="form.enabled" :active-value="1" :inactive-value="0" />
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
import { Plus, Refresh } from '@element-plus/icons-vue'
import {
  addModel,
  deleteModel,
  getModelList,
  getPromptConfig,
  testModel,
  updateModel,
  updatePromptConfig
} from '@/api/model'
import { formatDateTime, toArray } from '@/utils/format'

const models = ref([])
const prompts = ref([])
const loading = ref(false)
const saving = ref(false)
const enablingId = ref(null)
const testingId = ref(null)
const savingKey = ref('')
const dialogVisible = ref(false)
const testResult = ref(null)
const formRef = ref()

const form = reactive({
  id: null,
  name: '',
  provider: 'dashscope',
  modelName: '',
  baseUrl: '',
  apiKey: '',
  priority: 1,
  enabled: 1
})

const rules = {
  name: [{ required: true, message: '请输入配置名', trigger: 'blur' }],
  provider: [{ required: true, message: '请选择提供方', trigger: 'change' }],
  modelName: [{ required: true, message: '请输入模型名', trigger: 'blur' }]
}

async function loadModels() {
  loading.value = true
  try {
    models.value = toArray(await getModelList()).sort(
      (a, b) => Number(a.priority ?? 99) - Number(b.priority ?? 99)
    )
  } catch (e) {
    models.value = []
  } finally {
    loading.value = false
  }
}

async function loadPrompts() {
  try {
    const res = await getPromptConfig()
    if (Array.isArray(res)) {
      prompts.value = res.map((p) => ({
        id: p.id ?? null,
        configKey: p.configKey ?? p.config_key ?? '',
        content: p.content ?? '',
        updateTime: p.updateTime ?? p.update_time ?? ''
      }))
    } else if (res && typeof res === 'object') {
      prompts.value = Object.keys(res).map((key) => {
        const value = res[key]
        if (value && typeof value === 'object') {
          return {
            id: value.id ?? null,
            configKey: value.configKey ?? key,
            content: value.content ?? '',
            updateTime: value.updateTime ?? ''
          }
        }
        return { id: null, configKey: key, content: String(value ?? ''), updateTime: '' }
      })
    } else {
      prompts.value = []
    }
  } catch (e) {
    prompts.value = []
  }
}

function openDialog(row) {
  Object.assign(form, {
    id: row?.id ?? null,
    name: row?.name ?? '',
    provider: row?.provider ?? 'dashscope',
    modelName: row?.modelName ?? '',
    baseUrl: row?.baseUrl ?? '',
    apiKey: '',
    priority: row?.priority ?? 1,
    enabled: row?.enabled != null ? Number(row.enabled) : 1
  })
  dialogVisible.value = true
}

async function handleSave() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload = { ...form }
    if (!payload.apiKey) delete payload.apiKey
    if (form.id) await updateModel(payload)
    else await addModel(payload)
    ElMessage.success('保存成功')
    dialogVisible.value = false
    loadModels()
  } catch (e) {
    /* ignore */
  } finally {
    saving.value = false
  }
}

async function handleToggle(row, val) {
  enablingId.value = row.id
  try {
    // 只提交 id + enabled：row.apiKey 是后端脱敏后的 ******，整行回传有覆盖真实密钥的风险
    await updateModel({ id: row.id, enabled: val ? 1 : 0 })
    row.enabled = val ? 1 : 0
    ElMessage.success(val ? '已启用' : '已停用')
  } catch (e) {
    /* ignore */
  } finally {
    enablingId.value = null
  }
}

async function handleTest(row) {
  testingId.value = row.id
  testResult.value = null
  try {
    const res = await testModel(row.id)
    const ok =
      typeof res === 'boolean'
        ? res
        : res?.success != null
          ? Boolean(res.success)
          : res?.ok != null
            ? Boolean(res.ok)
            : true
    const detail =
      typeof res === 'string'
        ? res
        : res?.message || res?.msg || (res ? JSON.stringify(res) : '无返回内容')
    testResult.value = { ok, text: `${row.name || row.modelName} 连通测试：${ok ? '成功' : '失败'} — ${detail}` }
  } catch (e) {
    testResult.value = { ok: false, text: `${row.name || row.modelName} 连通测试失败：${e?.message || '请求异常'}` }
  } finally {
    testingId.value = null
  }
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(`确定删除模型配置「${row.name}」吗？`, '删除确认', { type: 'warning' })
  } catch (e) {
    return
  }
  try {
    await deleteModel(row.id)
    ElMessage.success('已删除')
    loadModels()
  } catch (e) {
    /* ignore */
  }
}

async function savePrompt(prompt) {
  savingKey.value = prompt.configKey
  try {
    await updatePromptConfig({
      id: prompt.id ?? undefined,
      configKey: prompt.configKey,
      content: prompt.content
    })
    ElMessage.success(`${prompt.configKey} 已保存`)
  } catch (e) {
    /* ignore */
  } finally {
    savingKey.value = ''
  }
}

onMounted(async () => {
  await Promise.all([loadModels(), loadPrompts()])
})
</script>

<style lang="scss" scoped>
.model-page {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.test-result {
  margin-top: 12px;
}

.prompt-item {
  border: 1px solid #eef0f3;
  border-radius: 8px;
  padding: 12px;
  margin-bottom: 12px;

  .prompt-head {
    display: flex;
    align-items: center;
    gap: 10px;
    margin-bottom: 8px;
  }
}
</style>
