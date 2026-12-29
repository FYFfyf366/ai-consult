<template>
  <div class="page-card">
    <div class="tool-bar">
      <h3 class="page-title" style="margin: 0">排班 / 号源</h3>
      <el-select v-model="query.doctorId" placeholder="医生" clearable filterable style="width: 160px">
        <el-option v-for="d in doctors" :key="d.id" :label="d.name" :value="d.id" />
      </el-select>
      <el-date-picker v-model="query.workDate" type="date" value-format="YYYY-MM-DD" placeholder="排班日期" style="width: 150px" />
      <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
      <el-button :icon="Refresh" @click="loadPage">刷新</el-button>
      <div class="grow"></div>
      <el-button type="success" :icon="Calendar" @click="batchVisible = true">按日期批量生成</el-button>
      <el-button type="primary" :icon="Plus" @click="openDialog()">新增排班</el-button>
    </div>

    <el-table :data="list" size="small" v-loading="loading" empty-text="暂未查到排班数据">
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column label="医生" width="110">
        <template #default="{ row }">{{ doctorName(row.doctorId) }}</template>
      </el-table-column>
      <el-table-column label="科室" width="130">
        <template #default="{ row }">{{ deptName(row.departmentId) }}</template>
      </el-table-column>
      <el-table-column prop="workDate" label="日期" width="120" />
      <el-table-column label="班次" width="80">
        <template #default="{ row }">{{ shiftText(row.shift) }}</template>
      </el-table-column>
      <el-table-column label="时间" width="140">
        <template #default="{ row }">{{ row.startTime || '—' }} ~ {{ row.endTime || '—' }}</template>
      </el-table-column>
      <el-table-column prop="totalQuota" label="总号源" width="90" />
      <el-table-column prop="remainingQuota" label="剩余" width="80" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="Number(row.status) === 1 ? 'success' : 'info'" size="small" effect="plain">
            {{ Number(row.status) === 1 ? '正常' : '停用' }}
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

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑排班' : '新增排班'" width="540px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="医生" prop="doctorId">
          <el-select v-model="form.doctorId" placeholder="选择医生" filterable style="width: 100%" @change="handleDoctorSelect">
            <el-option v-for="d in doctors" :key="d.id" :label="`${d.name}（${deptName(d.departmentId)}）`" :value="d.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="科室" prop="departmentId">
          <el-select v-model="form.departmentId" placeholder="选择科室" style="width: 100%">
            <el-option v-for="d in departments" :key="d.id" :label="d.name" :value="d.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="日期" prop="workDate">
          <el-date-picker v-model="form.workDate" type="date" value-format="YYYY-MM-DD" placeholder="排班日期" style="width: 100%" />
        </el-form-item>
        <el-form-item label="班次" prop="shift">
          <el-radio-group v-model="form.shift">
            <el-radio value="am">上午</el-radio>
            <el-radio value="pm">下午</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="开始时间">
          <el-time-picker v-model="form.startTime" value-format="HH:mm:ss" placeholder="08:00:00" style="width: 100%" />
        </el-form-item>
        <el-form-item label="结束时间">
          <el-time-picker v-model="form.endTime" value-format="HH:mm:ss" placeholder="12:00:00" style="width: 100%" />
        </el-form-item>
        <el-form-item label="总号源" prop="totalQuota">
          <el-input-number v-model="form.totalQuota" :min="0" :max="200" />
        </el-form-item>
        <el-form-item label="剩余号源" prop="remainingQuota">
          <el-input-number v-model="form.remainingQuota" :min="0" :max="200" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">正常</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="handleSave">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="batchVisible" title="按日期批量生成号源" width="520px">
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="选择日期区间与班次，后端会为范围内每位启用医生生成对应号源（已存在的日期通常会被跳过）"
        style="margin-bottom: 14px"
      />
      <el-form :model="batchForm" label-width="100px">
        <el-form-item label="开始日期" required>
          <el-date-picker v-model="batchForm.startDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="结束日期" required>
          <el-date-picker v-model="batchForm.endDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="班次">
          <el-select v-model="batchForm.shift" style="width: 100%">
            <el-option label="上午 + 下午" value="all" />
            <el-option label="仅上午" value="am" />
            <el-option label="仅下午" value="pm" />
          </el-select>
        </el-form-item>
        <el-form-item label="每班号源">
          <el-input-number v-model="batchForm.totalQuota" :min="1" :max="200" />
        </el-form-item>
        <el-form-item label="指定医生">
          <el-select v-model="batchForm.doctorId" placeholder="不选则全部医生" clearable filterable style="width: 100%">
            <el-option v-for="d in doctors" :key="d.id" :label="d.name" :value="d.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="batchVisible = false">取消</el-button>
        <el-button type="primary" :loading="batching" @click="handleBatch">生成</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Calendar, Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  addSchedule,
  batchGenerateSchedule,
  deleteSchedule,
  getSchedulePage,
  updateSchedule
} from '@/api/schedule'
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
const batching = ref(false)
const dialogVisible = ref(false)
const batchVisible = ref(false)
const formRef = ref()

const query = reactive({ page: 1, pageSize: 10, doctorId: null, workDate: '' })

const form = reactive({
  id: null,
  doctorId: null,
  departmentId: null,
  workDate: dayjs().format('YYYY-MM-DD'),
  shift: 'am',
  startTime: '08:00:00',
  endTime: '12:00:00',
  totalQuota: 20,
  remainingQuota: 20,
  status: 1
})

const batchForm = reactive({
  startDate: dayjs().format('YYYY-MM-DD'),
  endDate: dayjs().add(6, 'day').format('YYYY-MM-DD'),
  shift: 'all',
  totalQuota: 20,
  doctorId: null
})

const rules = {
  doctorId: [{ required: true, message: '请选择医生', trigger: 'change' }],
  departmentId: [{ required: true, message: '请选择科室', trigger: 'change' }],
  workDate: [{ required: true, message: '请选择日期', trigger: 'change' }],
  shift: [{ required: true, message: '请选择班次', trigger: 'change' }],
  totalQuota: [{ required: true, message: '请输入总号源', trigger: 'blur' }],
  remainingQuota: [{ required: true, message: '请输入剩余号源', trigger: 'blur' }]
}

function doctorName(id) {
  return doctors.value.find((d) => d.id === id)?.name || '—'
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
    const res = await getSchedulePage({
      page: query.page,
      pageSize: query.pageSize,
      doctorId: query.doctorId || undefined,
      // 后端 SchedulePageQueryDTO 的日期字段名是 date（返回值仍是 workDate）
      date: query.workDate || undefined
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
    doctorId: row?.doctorId ?? null,
    departmentId: row?.departmentId ?? null,
    workDate: row?.workDate ?? dayjs().format('YYYY-MM-DD'),
    shift: row?.shift ?? 'am',
    startTime: row?.startTime ?? '08:00:00',
    endTime: row?.endTime ?? '12:00:00',
    totalQuota: row?.totalQuota ?? 20,
    remainingQuota: row?.remainingQuota ?? 20,
    status: row?.status != null ? Number(row.status) : 1
  })
  dialogVisible.value = true
}

async function handleSave() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (form.id) await updateSchedule({ ...form })
    else await addSchedule({ ...form })
    ElMessage.success('保存成功')
    dialogVisible.value = false
    loadPage()
  } catch (e) {
    /* ignore */
  } finally {
    saving.value = false
  }
}

async function handleBatch() {
  if (!batchForm.startDate || !batchForm.endDate) {
    ElMessage.warning('请选择日期区间')
    return
  }
  batching.value = true
  try {
    const res = await batchGenerateSchedule({
      startDate: batchForm.startDate,
      endDate: batchForm.endDate,
      shift: batchForm.shift === 'all' ? undefined : batchForm.shift,
      totalQuota: batchForm.totalQuota,
      doctorId: batchForm.doctorId || undefined
    })
    const count =
      typeof res === 'number' ? res : res?.count ?? res?.generated ?? res?.total ?? null
    ElMessage.success(count != null ? `批量生成完成，共 ${count} 条号源` : '批量生成完成')
    batchVisible.value = false
    loadPage()
  } catch (e) {
    /* ignore */
  } finally {
    batching.value = false
  }
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(
      `确定删除 ${row.workDate} ${shiftText(row.shift)} 的排班吗？`,
      '删除确认',
      { type: 'warning' }
    )
  } catch (e) {
    return
  }
  try {
    await deleteSchedule(row.id)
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
