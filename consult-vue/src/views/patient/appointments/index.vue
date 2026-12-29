<template>
  <div class="appointments-page">
    <div class="page-card block">
      <h3 class="page-title">预约挂号</h3>

      <div class="tool-bar">
        <span class="text-muted">科室</span>
        <el-select v-model="departmentId" placeholder="选择科室" clearable style="width: 180px" @change="handleDepartmentChange">
          <el-option v-for="d in departments" :key="d.id" :label="d.name" :value="d.id" />
        </el-select>
        <span class="text-muted">就诊日期</span>
        <el-date-picker
          v-model="date"
          type="date"
          value-format="YYYY-MM-DD"
          :disabled-date="disabledDate"
          placeholder="选择日期"
          style="width: 160px"
          @change="handleDateChange"
        />
        <el-button :icon="Refresh" @click="reloadAll">刷新</el-button>
        <div class="grow"></div>
        <span class="text-muted">数据来源：院内医生与排班号源表</span>
      </div>

      <el-alert
        v-if="stopChanges.length"
        type="warning"
        :closable="false"
        show-icon
        class="stop-alert"
        title="HIS 停诊/变动提示"
      >
        <div v-for="c in stopChanges" :key="c.id || c.doctorId + c.workDate" class="stop-item">
          {{ c.doctorName || '医生#' + c.doctorId }} · {{ c.workDate }} {{ shiftText(c.shift) }} ·
          {{ c.changeType === 'stop' ? '停诊' : '加号' }}{{ c.reason ? '：' + c.reason : '' }}
        </div>
      </el-alert>

      <div class="section-label">医生列表</div>
      <div v-if="doctors.length" class="doctor-grid">
        <div
          v-for="doc in doctors"
          :key="doc.id"
          class="doctor-card"
          :class="{ active: doc.id === doctorId }"
          @click="selectDoctor(doc)"
        >
          <div class="name">
            {{ doc.name }}
            <el-tag v-if="doc.title" size="small" effect="plain">{{ doc.title }}</el-tag>
          </div>
          <div class="specialty">{{ doc.specialty || '擅长方向暂未填写' }}</div>
          <div class="dept">{{ doc.departmentName || departmentName || '' }}</div>
        </div>
      </div>
      <div v-else class="empty-tip">暂未查到医生信息</div>

      <div class="section-label">
        号源（{{ date }}）
        <span v-if="selectedDoctor" class="text-muted">— {{ selectedDoctor.name }}</span>
      </div>
      <el-table :data="schedules" size="small" v-loading="loadingSchedule" empty-text="暂未查到该医生当日排班/号源">
        <el-table-column label="班次" width="90">
          <template #default="{ row }">{{ shiftText(row.shift) }}</template>
        </el-table-column>
        <el-table-column label="时间" width="150">
          <template #default="{ row }">{{ row.startTime || '—' }} ~ {{ row.endTime || '—' }}</template>
        </el-table-column>
        <el-table-column prop="totalQuota" label="总号源" width="90" />
        <el-table-column label="剩余号源" width="100">
          <template #default="{ row }">
            <span :class="{ 'quota-zero': Number(row.remainingQuota) <= 0 }">{{ row.remainingQuota }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag v-if="isStopped(row)" type="danger" size="small" effect="plain">已停诊</el-tag>
            <el-tag v-else-if="Number(row.remainingQuota) <= 0" type="info" size="small" effect="plain">号源已满</el-tag>
            <el-tag v-else type="success" size="small" effect="plain">可预约</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="120">
          <template #default="{ row }">
            <el-button
              size="small"
              type="primary"
              :disabled="bookingId === row.id || isStopped(row) || Number(row.remainingQuota) <= 0"
              :loading="bookingId === row.id"
              @click="handleBooking(row)"
            >
              确认预约
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="page-card block">
      <h3 class="page-title">我的预约</h3>
      <el-table :data="appointments" size="small" v-loading="loadingAppointments" empty-text="暂未查到预约记录">
        <el-table-column prop="appointmentNo" label="预约号" width="180" />
        <el-table-column label="科室" width="130">
          <template #default="{ row }">{{ row.departmentName || departmentNameMap[row.departmentId] || '—' }}</template>
        </el-table-column>
        <el-table-column label="医生" width="120">
          <template #default="{ row }">{{ row.doctorName || doctorNameMap[row.doctorId] || '—' }}</template>
        </el-table-column>
        <el-table-column label="就诊日期" width="130">
          <template #default="{ row }">{{ row.appointmentDate || '—' }}</template>
        </el-table-column>
        <el-table-column label="班次" width="90">
          <template #default="{ row }">{{ shiftText(row.shift) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="statusMeta(row.status).type" size="small" effect="plain">
              {{ statusMeta(row.status).text }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'booked'"
              size="small"
              type="danger"
              plain
              :loading="cancellingId === row.id"
              @click="handleCancel(row)"
            >
              取消预约
            </el-button>
            <span v-else class="text-muted">—</span>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import {
  getPublicDepartmentList,
  getPublicDoctorList,
  getPublicHisChangeList,
  getPublicScheduleList
} from '@/api/public'
import { cancelAppointment, createAppointment, getMyAppointmentList } from '@/api/appointment'
import { getLastSessionKey } from '@/utils/auth'
import dayjs from 'dayjs'
import { shiftText, statusMeta, toArray } from '@/utils/format'

const route = useRoute()

const departments = ref([])
const doctors = ref([])
const schedules = ref([])
const hisChanges = ref([])
const appointments = ref([])

const departmentId = ref(null)
const doctorId = ref(null)
const date = ref(dayjs().format('YYYY-MM-DD'))

const loadingSchedule = ref(false)
const loadingAppointments = ref(false)
const bookingId = ref(null)
const cancellingId = ref(null)

const selectedDoctor = computed(() => doctors.value.find((d) => d.id === doctorId.value) || null)
const departmentName = computed(
  () => departments.value.find((d) => d.id === departmentId.value)?.name || ''
)
const departmentNameMap = computed(() => {
  const map = {}
  departments.value.forEach((d) => {
    map[d.id] = d.name
  })
  return map
})
const doctorNameMap = computed(() => {
  const map = {}
  doctors.value.forEach((d) => {
    map[d.id] = d.name
  })
  return map
})

// 当日停诊记录（HIS 模拟表）
const stopChanges = computed(() =>
  hisChanges.value.filter((c) => {
    const type = (c.changeType || c.change_type || '').toLowerCase()
    if (type !== 'stop') return false
    const workDate = c.workDate || c.work_date
    if (date.value && workDate && workDate !== date.value) return false
    if (doctorId.value && c.doctorId && c.doctorId !== doctorId.value) return false
    return true
  })
)

function isStopped(schedule) {
  const docId = schedule.doctorId ?? schedule.doctor_id
  return stopChanges.value.some((c) => {
    const cDocId = c.doctorId ?? c.doctor_id
    const cShift = c.shift || ''
    const sShift = schedule.shift || ''
    return cDocId === docId && (!cShift || !sShift || cShift === sShift)
  })
}

function disabledDate(current) {
  return current && current < dayjs().startOf('day').toDate()
}

async function loadDepartments() {
  try {
    departments.value = toArray(await getPublicDepartmentList())
  } catch (e) {
    departments.value = []
  }
}

async function loadDoctors() {
  try {
    const res = await getPublicDoctorList(
      departmentId.value ? { departmentId: departmentId.value } : {}
    )
    doctors.value = toArray(res)
    if (!doctors.value.some((d) => d.id === doctorId.value)) {
      doctorId.value = doctors.value[0]?.id ?? null
    }
  } catch (e) {
    doctors.value = []
    doctorId.value = null
  }
}

async function loadSchedules() {
  schedules.value = []
  if (!doctorId.value) return
  loadingSchedule.value = true
  try {
    const res = await getPublicScheduleList({ doctorId: doctorId.value, date: date.value })
    schedules.value = toArray(res)
  } catch (e) {
    schedules.value = []
  } finally {
    loadingSchedule.value = false
  }
}

async function loadHisChanges() {
  try {
    const res = await getPublicHisChangeList(date.value ? { date: date.value } : {})
    hisChanges.value = toArray(res)
  } catch (e) {
    hisChanges.value = []
  }
}

async function loadAppointments() {
  loadingAppointments.value = true
  try {
    appointments.value = toArray(await getMyAppointmentList())
  } catch (e) {
    appointments.value = []
  } finally {
    loadingAppointments.value = false
  }
}

async function handleDepartmentChange() {
  await loadDoctors()
  await loadSchedules()
}

async function handleDateChange() {
  await loadHisChanges()
  await loadSchedules()
}

async function selectDoctor(doc) {
  if (doc.id === doctorId.value) return
  doctorId.value = doc.id
  await loadSchedules()
}

async function handleBooking(schedule) {
  if (!selectedDoctor.value) {
    ElMessage.warning('请先选择医生')
    return
  }
  const doc = selectedDoctor.value
  try {
    await ElMessageBox.confirm(
      `确认预约：${doc.name}（${departmentName.value || doc.departmentName || '—'}） ${date.value} ${shiftText(
        schedule.shift
      )}？`,
      '确认预约',
      { confirmButtonText: '确认预约', cancelButtonText: '取消' }
    )
  } catch (e) {
    return
  }
  bookingId.value = schedule.id
  try {
    await createAppointment({
      doctorId: doc.id,
      departmentId: doc.departmentId ?? departmentId.value,
      scheduleId: schedule.id,
      // 后端 AppointmentCreateDTO 的日期字段名是 date
      date: schedule.workDate || date.value,
      shift: schedule.shift,
      sessionKey: getLastSessionKey()
    })
    ElMessage.success('预约成功')
    await Promise.all([loadSchedules(), loadAppointments()])
  } catch (e) {
    /* 拦截器提示错误 */
  } finally {
    bookingId.value = null
  }
}

async function handleCancel(row) {
  try {
    await ElMessageBox.confirm(`确定取消预约「${row.appointmentNo || row.id}」吗？`, '取消预约', {
      type: 'warning',
      confirmButtonText: '取消预约',
      cancelButtonText: '返回'
    })
  } catch (e) {
    return
  }
  cancellingId.value = row.id
  try {
    await cancelAppointment(row.id)
    ElMessage.success('已取消预约')
    await Promise.all([loadSchedules(), loadAppointments()])
  } catch (e) {
    /* ignore */
  } finally {
    cancellingId.value = null
  }
}

async function reloadAll() {
  await loadDoctors()
  await Promise.all([loadSchedules(), loadHisChanges(), loadAppointments()])
}

onMounted(async () => {
  const qid = route.query.departmentId
  if (qid) departmentId.value = Number(qid) || qid
  await loadDepartments()
  await loadDoctors()
  await Promise.all([loadSchedules(), loadHisChanges(), loadAppointments()])
})
</script>

<style lang="scss" scoped>
.appointments-page {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-width: 0;
}

.block {
  width: 100%;
}

.stop-alert {
  margin-bottom: 12px;
}

.stop-item {
  font-size: 12px;
  line-height: 1.8;
}

.section-label {
  font-size: 13px;
  font-weight: 600;
  color: #4a5568;
  margin: 14px 0 8px;
}

.doctor-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 10px;

  .doctor-card {
    border: 1px solid #e8ebf0;
    border-radius: 8px;
    padding: 10px 12px;
    cursor: pointer;
    transition: all 0.15s;
    background: #fff;

    &:hover {
      border-color: #b6d0f5;
    }

    &.active {
      border-color: #1f6feb;
      background: #f5f9ff;
    }

    .name {
      font-size: 14px;
      font-weight: 600;
      color: #1f2d3d;
      display: flex;
      align-items: center;
      gap: 6px;
    }

    .specialty {
      margin-top: 6px;
      font-size: 12px;
      color: #7a869a;
      min-height: 32px;
    }

    .dept {
      margin-top: 4px;
      font-size: 12px;
      color: #a0a6b1;
    }
  }
}

.quota-zero {
  color: #c0c4cc;
}
</style>
