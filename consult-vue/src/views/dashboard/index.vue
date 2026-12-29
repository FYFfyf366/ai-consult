<template>
  <div class="dashboard" v-loading="loading">
    <div class="overview">
      <div class="stat-card">
        <div class="label">问诊会话总数</div>
        <div class="value">{{ consultTotal }}</div>
        <div class="extra">来自 /admin/consultation/page</div>
      </div>
      <div class="stat-card">
        <div class="label">今日问诊量</div>
        <div class="value">{{ todayConsultCount }}</div>
        <div class="extra">按会话创建时间聚合</div>
      </div>
      <div class="stat-card">
        <div class="label">启用科室数</div>
        <div class="value">{{ departmentCount }}</div>
        <div class="extra">来自 /admin/department</div>
      </div>
      <div class="stat-card">
        <div class="label">预约总量</div>
        <div class="value">{{ appointmentAvailable ? appointmentTotal : '暂未查到' }}</div>
        <div class="extra">{{ appointmentAvailable ? '来自 /admin/appointment/page' : '后端未提供预约统计接口' }}</div>
      </div>
    </div>

    <div class="chart-row">
      <div class="page-card chart-card">
        <h3 class="page-title">问诊量趋势（近 7 天）</h3>
        <ChartBox v-if="consultTrend.dates.length" :option="consultTrendOption" height="280px" />
        <div v-else class="empty-tip">暂未查到问诊数据</div>
      </div>
      <div class="page-card chart-card">
        <h3 class="page-title">预约量趋势（近 7 天）</h3>
        <ChartBox v-if="appointmentTrend.dates.length" :option="appointmentTrendOption" height="280px" />
        <div v-else class="empty-tip">{{ appointmentAvailable ? '暂未查到预约数据' : '暂未查到预约数据（后端未提供 /admin/appointment/page）' }}</div>
      </div>
    </div>

    <div class="chart-row">
      <div class="page-card chart-card">
        <h3 class="page-title">科室分布（按问诊记录建议科室聚合）</h3>
        <ChartBox v-if="departmentDistribution.length" :option="departmentOption" height="320px" />
        <div v-else class="empty-tip">暂未查到科室分布数据</div>
      </div>
      <div class="page-card chart-card">
        <h3 class="page-title">最新问诊会话</h3>
        <el-table :data="latestRecords" size="small" empty-text="暂未查到问诊记录">
          <el-table-column prop="title" label="会话" min-width="150">
            <template #default="{ row }">{{ row.title || '未命名会话' }}</template>
          </el-table-column>
          <el-table-column label="患者" width="100">
            <template #default="{ row }">{{ row.patientName || row.patientId || '—' }}</template>
          </el-table-column>
          <el-table-column label="建议科室" width="130">
            <template #default="{ row }">{{ departmentOf(row) }}</template>
          </el-table-column>
          <el-table-column label="时间" width="150">
            <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
          </el-table-column>
        </el-table>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import ChartBox from '@/components/ChartBox.vue'
import { getConsultationPage } from '@/api/consultation'
import { getDepartmentOptions } from '@/api/option'
import { getAdminAppointmentPage } from '@/api/appointment'
import { formatDate, formatDateTime, pick, toArray, toTotal } from '@/utils/format'
import dayjs from 'dayjs'

const records = ref([])
const consultTotal = ref(0)
const departmentCount = ref(0)
const appointmentRecords = ref([])
const appointmentTotal = ref(0)
const appointmentAvailable = ref(true)
const loading = ref(false)

const latestRecords = computed(() => records.value.slice(0, 6))

function departmentOf(row) {
  return pick(row, ['recommendedDepartmentName', 'departmentName', 'triageDepartmentName'], '—')
}

function dateOf(row, keys) {
  const raw = pick(row, keys, '')
  return raw ? formatDate(raw) : ''
}

function buildTrend(list, keys) {
  const days = Array.from({ length: 7 }).map((_, i) =>
    dayjs().subtract(6 - i, 'day').format('YYYY-MM-DD')
  )
  const map = {}
  days.forEach((d) => {
    map[d] = 0
  })
  list.forEach((row) => {
    const d = dateOf(row, keys)
    if (d && map[d] != null) map[d] += 1
  })
  return { dates: days, counts: days.map((d) => map[d]) }
}

const consultTrend = computed(() => buildTrend(records.value, ['createTime', 'create_time']))
const appointmentTrend = computed(() =>
  buildTrend(appointmentRecords.value, ['appointmentDate', 'createTime', 'create_time'])
)

const todayConsultCount = computed(() => {
  const today = dayjs().format('YYYY-MM-DD')
  return records.value.filter((r) => dateOf(r, ['createTime', 'create_time']) === today).length
})

const departmentDistribution = computed(() => {
  const map = {}
  records.value.forEach((row) => {
    const name = departmentOf(row)
    if (!name || name === '—') return
    map[name] = (map[name] || 0) + 1
  })
  return Object.entries(map)
    .map(([name, value]) => ({ name, value }))
    .sort((a, b) => b.value - a.value)
})

const consultTrendOption = computed(() => ({
  tooltip: { trigger: 'axis' },
  grid: { left: 40, right: 20, top: 24, bottom: 30 },
  xAxis: { type: 'category', data: consultTrend.value.dates, axisLabel: { fontSize: 11 } },
  yAxis: { type: 'value', minInterval: 1 },
  series: [
    {
      name: '问诊会话',
      type: 'line',
      smooth: true,
      areaStyle: { opacity: 0.15 },
      itemStyle: { color: '#1f6feb' },
      data: consultTrend.value.counts
    }
  ]
}))

const appointmentTrendOption = computed(() => ({
  tooltip: { trigger: 'axis' },
  grid: { left: 40, right: 20, top: 24, bottom: 30 },
  xAxis: { type: 'category', data: appointmentTrend.value.dates, axisLabel: { fontSize: 11 } },
  yAxis: { type: 'value', minInterval: 1 },
  series: [
    {
      name: '预约量',
      type: 'bar',
      barWidth: 16,
      itemStyle: { color: '#67c23a' },
      data: appointmentTrend.value.counts
    }
  ]
}))

const departmentOption = computed(() => ({
  tooltip: { trigger: 'item', formatter: '{b}: {c} ({d}%)' },
  legend: { orient: 'vertical', left: 'left', top: 10, textStyle: { fontSize: 12 } },
  series: [
    {
      name: '科室分布',
      type: 'pie',
      radius: ['40%', '68%'],
      center: ['62%', '52%'],
      avoidLabelOverlap: true,
      label: { formatter: '{b}\n{c}' },
      data: departmentDistribution.value
    }
  ]
}))

async function loadConsultations() {
  try {
    const res = await getConsultationPage({ page: 1, pageSize: 200 })
    records.value = toArray(res)
    consultTotal.value = toTotal(res) || records.value.length
  } catch (e) {
    records.value = []
    consultTotal.value = 0
  }
}

async function loadDepartments() {
  try {
    // 用只读的选项接口：/admin/department 是管理员的管理接口，医生调会 403
    departmentCount.value = toArray(await getDepartmentOptions()).length
  } catch (e) {
    departmentCount.value = 0
  }
}

async function loadAppointments() {
  try {
    const res = await getAdminAppointmentPage({ page: 1, pageSize: 200 })
    appointmentRecords.value = toArray(res)
    appointmentTotal.value = toTotal(res) || appointmentRecords.value.length
    appointmentAvailable.value = true
  } catch (e) {
    appointmentRecords.value = []
    appointmentTotal.value = 0
    appointmentAvailable.value = false
  }
}

onMounted(async () => {
  loading.value = true
  await Promise.all([loadConsultations(), loadDepartments(), loadAppointments()])
  loading.value = false
})
</script>

<style lang="scss" scoped>
.dashboard {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.overview {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 14px;

  .stat-card {
    background: #fff;
    border-radius: 8px;
    padding: 16px 18px;
    box-shadow: 0 1px 4px rgba(0, 0, 0, 0.04);

    .label {
      font-size: 13px;
      color: #7a869a;
    }

    .value {
      font-size: 26px;
      font-weight: 600;
      color: #1f2d3d;
      margin: 8px 0 4px;
    }

    .extra {
      font-size: 12px;
      color: #a0a6b1;
    }
  }
}

.chart-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px;
}

@media (max-width: 1200px) {
  .overview {
    grid-template-columns: repeat(2, 1fr);
  }

  .chart-row {
    grid-template-columns: 1fr;
  }
}
</style>
