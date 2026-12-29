<template>
  <div class="page-card">
    <div class="tool-bar">
      <h3 class="page-title" style="margin: 0">HIS 停诊 / 加号</h3>
      <el-select v-model="query.doctorId" placeholder="医生" clearable filterable style="width: 150px">
        <el-option v-for="d in doctors" :key="d.id" :label="d.name" :value="d.id" />
      </el-select>
      <el-date-picker v-model="query.workDate" type="date" value-format="YYYY-MM-DD" placeholder="日期" style="width: 150px" />
      <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
      <el-button :icon="Refresh" @click="loadPage">刷新</el-button>
      <div class="grow"></div>
      <el-button type="primary" :icon="Plus" @click="openDialog()">新增变动</el-button>
    </div>

    <el-alert
      type="info"
      :closable="false"
      show-icon
      title="该表模拟 HIS 系统实时推送的停诊/加号；Agent 查询号源时会读取这些记录，修改后再次问诊结果会变化"
      style="margin-bottom: 14px"
    />

    <el-table :data="list" size="small" v-loading="loading" empty-text="暂未查到停诊/加号记录">
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column label="医生" width="120">
        <template #default="{ row }">{{ doctorName(row.doctorId) }}</template>
      </el-table-column>
      <el-table-column label="科室" width="130">
        <template #default="{ row }">{{ deptName(row.departmentId) }}</template>
      </el-table-column>
      <el-table-column label="类型" width="100">
        <template #default="{ row }">
          <el-tag :type="row.changeType === 'stop' ? 'danger' : 'success'" size="small" effect="plain">
            {{ row.changeType === 'stop' ? '停诊' : '加号' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="workDate" label="日期" width="120" />
      <el-table-column label="班次" width="90">
        <template #default="{ row }">{{ shiftText(row.shift) }}</template>
      </el-table-column>
      <el-table-column prop="reason" label="原因" min-width="180" show-overflow-tooltip />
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

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑变动' : '新增变动'" width="520px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="医生" prop="doctorId">
          <el-select v-model="form.doctorId" placeholder="选择医生" filterable style="width: 100%" @change="handleDoctorSelect">
            <el-option v-for="d in doctors" :key="d.id" :label="`${d.name}（${deptName(d.departmentId)}）`" :value="d.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="科室">
          <el-select v-model="form.departmentId" placeholder="选择科室" style="width: 100%">
            <el-option v-for="d in departments" :key="d.id" :label="d.name" :value="d.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="类型" prop="changeType">
          <el-radio-group v-model="form.changeType">
            <el-radio value="stop">停诊</el-radio>
            <el-radio value="add">加号</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="日期" prop="workDate">
          <el-date-picker v-model="form.workDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="班次">
          <el-select v-model="form.shift" placeholder="全天（不填表示全天）" clearable style="width: 100%">
            <el-option label="上午" value="am" />
            <el-option label="下午" value="pm" />
          </el-select>
        </el-form-item>
        <el-form-item label="原因">
          <el-input v-model="form.reason" type="textarea" :rows="2" placeholder="如 临时手术、会议" />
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
import { addHisChange, deleteHisChange, getHisChangeList, updateHisChange } from '@/api/hisChange'
// 下拉数据走只读的选项接口：/admin/doctor、/admin/department 是管理员的管理接口，医生调会 403
import { getDepartmentOptions, getDoctorOptions } from '@/api/option'
import { shiftText, toArray, toTotal } from '@/utils/format'
import dayjs from 'dayjs'

const list = ref([])
const total = ref(0)
const doctors = ref([])
const departments = ref([])
const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const formRef = ref()

const query = reactive({ page: 1, pageSize: 10, doctorId: null, workDate: '' })
const form = reactive({
  id: null,
  doctorId: null,
  departmentId: null,
  changeType: 'stop',
  workDate: dayjs().format('YYYY-MM-DD'),
  shift: '',
  reason: ''
})

const rules = {
  doctorId: [{ required: true, message: '请选择医生', trigger: 'change' }],
  changeType: [{ required: true, message: '请选择类型', trigger: 'change' }],
  workDate: [{ required: true, message: '请选择日期', trigger: 'change' }]
}

function doctorName(id) {
  return doctors.value.find((d) => d.id === id)?.name || (id ? `医生#${id}` : '—')
}

function deptName(id) {
  return departments.value.find((d) => d.id === id)?.name || '—'
}

function handleDoctorSelect(id) {
  const doc = doctors.value.find((d) => d.id === id)
  if (doc?.departmentId) form.departmentId = doc.departmentId
}

async function loadBase() {
  try {
    doctors.value = toArray(await getDoctorOptions())
  } catch (e) {
    doctors.value = []
  }
  try {
    departments.value = toArray(await getDepartmentOptions())
  } catch (e) {
    departments.value = []
  }
}

async function loadPage() {
  loading.value = true
  try {
    const res = await getHisChangeList({
      page: query.page,
      pageSize: query.pageSize,
      doctorId: query.doctorId || undefined,
      // 后端 HisChangePageQueryDTO / list 接口的日期字段名是 date（返回值仍是 workDate）
      date: query.workDate || undefined
    })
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
    doctorId: row?.doctorId ?? null,
    departmentId: row?.departmentId ?? null,
    changeType: row?.changeType ?? 'stop',
    workDate: row?.workDate ?? dayjs().format('YYYY-MM-DD'),
    shift: row?.shift ?? '',
    reason: row?.reason ?? ''
  })
  dialogVisible.value = true
}

async function handleSave() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (form.id) await updateHisChange({ ...form })
    else await addHisChange({ ...form })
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
    await ElMessageBox.confirm('确定删除该停诊/加号记录吗？', '删除确认', { type: 'warning' })
  } catch (e) {
    return
  }
  try {
    await deleteHisChange(row.id)
    ElMessage.success('已删除')
    loadPage()
  } catch (e) {
    /* ignore */
  }
}

onMounted(async () => {
  await loadBase()
  await loadPage()
})
</script>
