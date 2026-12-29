<template>
  <div class="page-card">
    <div class="tool-bar">
      <h3 class="page-title" style="margin: 0">科室管理</h3>
      <el-input v-model="query.name" placeholder="科室名称" clearable style="width: 180px" @keyup.enter="handleSearch" />
      <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
      <el-button :icon="Refresh" @click="loadPage">刷新</el-button>
      <div class="grow"></div>
      <el-button type="primary" :icon="Plus" @click="openDialog()">新增科室</el-button>
    </div>

    <el-table :data="list" size="small" v-loading="loading" empty-text="暂未查到科室数据">
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="name" label="科室名称" min-width="140" />
      <el-table-column prop="code" label="编码" width="110" />
      <el-table-column prop="location" label="位置" width="150" />
      <el-table-column prop="description" label="简介" min-width="200" show-overflow-tooltip />
      <el-table-column prop="sort" label="排序" width="80" />
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-switch
            :model-value="Number(row.status) === 1"
            :loading="statusLoadingId === row.id"
            @change="(val) => handleStatus(row, val)"
          />
        </template>
      </el-table-column>
      <el-table-column label="操作" width="150">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDialog(row)">编辑</el-button>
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

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑科室' : '新增科室'" width="520px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="科室名称" prop="name">
          <el-input v-model="form.name" placeholder="如 呼吸内科" />
        </el-form-item>
        <el-form-item label="编码" prop="code">
          <el-input v-model="form.code" placeholder="如 RESP" />
        </el-form-item>
        <el-form-item label="位置">
          <el-input v-model="form.location" placeholder="如 门诊楼 3 层" />
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="form.description" type="textarea" :rows="3" placeholder="科室简介" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0" :max="999" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">禁用</el-radio>
          </el-radio-group>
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
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  addDepartment,
  changeDepartmentStatus,
  deleteDepartment,
  getDepartmentPage,
  updateDepartment
} from '@/api/department'
import { toArray, toTotal } from '@/utils/format'

const list = ref([])
const total = ref(0)
const loading = ref(false)
const saving = ref(false)
const statusLoadingId = ref(null)
const dialogVisible = ref(false)
const formRef = ref()

const query = reactive({ page: 1, pageSize: 10, name: '' })
const form = reactive({ id: null, name: '', code: '', location: '', description: '', sort: 0, status: 1 })

const rules = {
  name: [{ required: true, message: '请输入科室名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入科室编码', trigger: 'blur' }]
}

async function loadPage() {
  loading.value = true
  try {
    const res = await getDepartmentPage({ ...query, name: query.name || undefined })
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

function openDialog(row) {
  Object.assign(form, {
    id: row?.id ?? null,
    name: row?.name ?? '',
    code: row?.code ?? '',
    location: row?.location ?? '',
    description: row?.description ?? '',
    sort: row?.sort ?? 0,
    status: row?.status != null ? Number(row.status) : 1
  })
  dialogVisible.value = true
}

async function handleSave() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (form.id) await updateDepartment({ ...form })
    else await addDepartment({ ...form })
    ElMessage.success('保存成功')
    dialogVisible.value = false
    loadPage()
  } catch (e) {
    /* ignore */
  } finally {
    saving.value = false
  }
}

async function handleStatus(row, val) {
  statusLoadingId.value = row.id
  try {
    await changeDepartmentStatus(row.id, val ? 1 : 0)
    row.status = val ? 1 : 0
    ElMessage.success(val ? '已启用' : '已禁用')
  } catch (e) {
    /* ignore */
  } finally {
    statusLoadingId.value = null
  }
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(`确定删除科室「${row.name}」吗？`, '删除确认', { type: 'warning' })
  } catch (e) {
    return
  }
  try {
    await deleteDepartment(row.id)
    ElMessage.success('已删除')
    loadPage()
  } catch (e) {
    /* ignore */
  }
}

onMounted(loadPage)
</script>
