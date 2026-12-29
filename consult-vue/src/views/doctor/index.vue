<template>
  <div class="page-card">
    <div class="tool-bar">
      <h3 class="page-title" style="margin: 0">医生管理</h3>
      <el-input v-model="query.name" placeholder="医生姓名" clearable style="width: 160px" @keyup.enter="handleSearch" />
      <el-select v-model="query.departmentId" placeholder="科室" clearable style="width: 160px">
        <el-option v-for="d in departments" :key="d.id" :label="d.name" :value="d.id" />
      </el-select>
      <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
      <el-button :icon="Refresh" @click="loadPage">刷新</el-button>
      <div class="grow"></div>
      <el-button type="primary" :icon="Plus" @click="openDialog()">新增医生</el-button>
    </div>

    <el-table :data="list" size="small" v-loading="loading" empty-text="暂未查到医生数据">
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="name" label="姓名" width="110" />
      <el-table-column label="科室" width="140">
        <template #default="{ row }">{{ deptName(row.departmentId) }}</template>
      </el-table-column>
      <el-table-column prop="title" label="职称" width="120" />
      <el-table-column prop="specialty" label="擅长" min-width="180" show-overflow-tooltip />
      <el-table-column prop="employeeId" label="员工ID" width="90" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="Number(row.status) === 1 ? 'success' : 'info'" size="small" effect="plain">
            {{ Number(row.status) === 1 ? '启用' : '禁用' }}
          </el-tag>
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

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑医生' : '新增医生'" width="560px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="姓名" prop="name">
          <el-input v-model="form.name" placeholder="医生姓名" />
        </el-form-item>
        <el-form-item label="所属科室" prop="departmentId">
          <el-select v-model="form.departmentId" placeholder="选择科室" style="width: 100%">
            <el-option v-for="d in departments" :key="d.id" :label="d.name" :value="d.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="职称">
          <el-input v-model="form.title" placeholder="如 主任医师" />
        </el-form-item>
        <el-form-item label="擅长">
          <el-input v-model="form.specialty" type="textarea" :rows="2" placeholder="擅长方向" />
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="form.introduction" type="textarea" :rows="3" placeholder="医生简介" />
        </el-form-item>
        <el-form-item label="员工ID">
          <el-input v-model.number="form.employeeId" placeholder="关联员工账号ID（可空）" />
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
import { addDoctor, deleteDoctor, getDoctorPage, updateDoctor } from '@/api/doctor'
import { getDepartmentList } from '@/api/department'
import { toArray, toTotal } from '@/utils/format'

const list = ref([])
const total = ref(0)
const departments = ref([])
const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const formRef = ref()

const query = reactive({ page: 1, pageSize: 10, name: '', departmentId: null })
const form = reactive({
  id: null,
  name: '',
  departmentId: null,
  title: '',
  specialty: '',
  introduction: '',
  employeeId: null,
  status: 1
})

const rules = {
  name: [{ required: true, message: '请输入医生姓名', trigger: 'blur' }],
  departmentId: [{ required: true, message: '请选择所属科室', trigger: 'change' }]
}

function deptName(id) {
  return departments.value.find((d) => d.id === id)?.name || '—'
}

async function loadDepartments() {
  try {
    departments.value = toArray(await getDepartmentList())
  } catch (e) {
    departments.value = []
  }
}

async function loadPage() {
  loading.value = true
  try {
    const res = await getDoctorPage({
      page: query.page,
      pageSize: query.pageSize,
      name: query.name || undefined,
      departmentId: query.departmentId || undefined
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

function openDialog(row) {
  Object.assign(form, {
    id: row?.id ?? null,
    name: row?.name ?? '',
    departmentId: row?.departmentId ?? null,
    title: row?.title ?? '',
    specialty: row?.specialty ?? '',
    introduction: row?.introduction ?? '',
    employeeId: row?.employeeId ?? null,
    status: row?.status != null ? Number(row.status) : 1
  })
  dialogVisible.value = true
}

async function handleSave() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (form.id) await updateDoctor({ ...form })
    else await addDoctor({ ...form })
    ElMessage.success('保存成功')
    dialogVisible.value = false
    loadPage()
  } catch (e) {
    /* ignore */
  } finally {
    saving.value = false
  }
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(`确定删除医生「${row.name}」吗？`, '删除确认', { type: 'warning' })
  } catch (e) {
    return
  }
  try {
    await deleteDoctor(row.id)
    ElMessage.success('已删除')
    loadPage()
  } catch (e) {
    /* ignore */
  }
}

onMounted(async () => {
  await loadDepartments()
  await loadPage()
})
</script>
