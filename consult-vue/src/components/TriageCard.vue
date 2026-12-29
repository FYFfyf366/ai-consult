<template>
  <div v-if="info" class="triage-card">
    <div class="head">
      <el-icon class="icon"><FirstAidKit /></el-icon>
      <span class="title">导诊建议</span>
      <el-tag :type="level.type" size="small" effect="dark">{{ level.text }}</el-tag>
      <el-tag v-if="info.redFlag" type="danger" size="small" effect="plain">检出危险信号</el-tag>
    </div>

    <el-alert
      v-if="info.redFlag"
      class="alert"
      type="error"
      :closable="false"
      show-icon
      title="存在危险信号，请立即前往急诊或拨打 120，不要等待普通门诊"
    />

    <div class="row">
      <span class="label">建议科室</span>
      <span class="value strong">{{ info.departmentName || '暂未查到' }}</span>
    </div>
    <div v-if="info.durationText || info.severity" class="row">
      <span class="label">症状评估</span>
      <span class="value">
        <span v-if="info.durationText">病程：{{ info.durationText }}</span>
        <span v-if="info.severity">　严重度：{{ info.severity }}</span>
      </span>
    </div>
    <div class="row">
      <span class="label">判断依据</span>
      <span class="value">{{ info.reason || '—' }}</span>
    </div>
    <div v-if="sourceTags.length" class="row">
      <span class="label">数据来源</span>
      <span class="value">
        <el-tag v-for="(s, i) in sourceTags" :key="i" size="small" type="info" effect="plain" class="src">
          {{ s }}
        </el-tag>
      </span>
    </div>

    <div v-if="showAction" class="actions">
      <el-button size="small" type="primary" @click="goAppointments">查看医生/号源</el-button>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { levelMeta, normalizeTriage } from '@/utils/format'

const props = defineProps({
  triage: { type: Object, default: null },
  showAction: { type: Boolean, default: true }
})

const router = useRouter()

// 组件内统一归一化：TriageRecordVO 与 SSE triage 事件的字段名都能吃
const info = computed(() => normalizeTriage(props.triage))

const level = computed(() => levelMeta(info.value?.level))

const sourceTags = computed(() => {
  const list = info.value?.sources
  if (!Array.isArray(list)) return []
  return list
    .map((s) => (typeof s === 'string' ? s : s?.title || s?.type || ''))
    .filter(Boolean)
    .slice(0, 6)
})

function goAppointments() {
  const departmentId = info.value?.departmentId
  router.push({
    path: '/patient/appointments',
    query: departmentId ? { departmentId: String(departmentId) } : {}
  })
}
</script>

<style lang="scss" scoped>
.triage-card {
  margin-top: 8px;
  border: 1px solid #d7e3f5;
  border-left: 4px solid #1f6feb;
  border-radius: 8px;
  background: #f5f9ff;
  padding: 12px 14px;

  .head {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-bottom: 8px;

    .icon {
      color: #1f6feb;
    }

    .title {
      font-weight: 600;
      color: #1f2d3d;
    }
  }

  .alert {
    margin-bottom: 10px;
  }

  .row {
    display: flex;
    gap: 10px;
    font-size: 13px;
    line-height: 1.9;

    .label {
      flex: 0 0 64px;
      color: #7a869a;
    }

    .value {
      flex: 1;
      color: #303133;
      word-break: break-word;

      &.strong {
        font-weight: 600;
        color: #1f6feb;
      }
    }

    .src {
      margin-right: 6px;
      margin-bottom: 4px;
    }
  }

  .actions {
    margin-top: 10px;
  }
}
</style>
