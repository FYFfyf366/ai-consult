import dayjs from 'dayjs'

/** 统一把接口返回值转成数组（兼容 list / records 两种分页结构） */
export function toArray(res) {
  if (!res) return []
  if (Array.isArray(res)) return res
  if (Array.isArray(res.records)) return res.records
  if (Array.isArray(res.rows)) return res.rows
  if (Array.isArray(res.list)) return res.list
  if (Array.isArray(res.data)) return res.data
  if (Array.isArray(res.items)) return res.items
  return []
}

/** 取分页总数 */
export function toTotal(res) {
  if (!res) return 0
  if (typeof res.total === 'number') return res.total
  if (typeof res === 'object' && res.total != null) return Number(res.total) || 0
  return toArray(res).length
}

/** 后端 JSON 字段（如 tool_calls_json）可能是字符串，统一解析成数组 */
export function parseJsonArray(value) {
  if (!value) return []
  if (Array.isArray(value)) return value
  if (typeof value === 'object') return [value]
  try {
    const parsed = JSON.parse(value)
    if (Array.isArray(parsed)) return parsed
    if (parsed) return [parsed]
    return []
  } catch (e) {
    return []
  }
}

export function formatDateTime(value) {
  if (!value) return '—'
  const d = dayjs(value)
  return d.isValid() ? d.format('YYYY-MM-DD HH:mm') : String(value)
}

export function formatDate(value) {
  if (!value) return ''
  const d = dayjs(value)
  return d.isValid() ? d.format('YYYY-MM-DD') : String(value)
}

/** 就诊班次中文文案 */
export function shiftText(shift) {
  if (shift === 'am') return '上午'
  if (shift === 'pm') return '下午'
  return shift || '—'
}

/** 紧急程度标签配置 */
export function levelMeta(level) {
  switch (level) {
    case 'emergency':
      return { text: '紧急（建议立即急诊）', type: 'danger' }
    case 'urgent':
      return { text: '较急（建议尽快就诊）', type: 'warning' }
    case 'elective':
      return { text: '普通（可择期就诊）', type: 'primary' }
    default:
      return { text: level || '未评估', type: 'info' }
  }
}

export function statusMeta(status) {
  switch (status) {
    case 'booked':
      return { text: '已预约', type: 'primary' }
    case 'cancelled':
      return { text: '已取消', type: 'info' }
    case 'visited':
      return { text: '已就诊', type: 'success' }
    case 'active':
      return { text: '进行中', type: 'primary' }
    case 'closed':
      return { text: '已关闭', type: 'info' }
    default:
      return { text: status || '—', type: 'info' }
  }
}

/** 从会话消息/详情中安全取字段（后端可能返回下划线或驼峰） */
export function pick(obj, keys, fallback = '') {
  if (!obj) return fallback
  for (const k of keys) {
    if (obj[k] !== undefined && obj[k] !== null && obj[k] !== '') return obj[k]
  }
  return fallback
}

/** 后端可能用 Boolean / 0-1 / 'true' 表示布尔，统一转成 boolean */
function toBool(value) {
  if (value === true || value === 1) return true
  if (typeof value === 'string') return value === '1' || value.toLowerCase() === 'true'
  return false
}

/**
 * 统一导诊结果字段名（前端所有读取处都走这里）
 * 后端存在两种形态，必须同时兼容：
 *  1) TriageRecordVO（/user/consult/session/{key}/triage、/admin/consultation/{key}/detail）：
 *     recommendedDepartmentId / recommendedDepartmentName / recommendedLevel / explanation / redFlag / durationText / severity
 *  2) SSE triage 事件：departmentId / departmentName / level / reason / redFlag / durationText / severity
 * 返回 null 表示没有有效的导诊结果。
 */
export function normalizeTriage(raw) {
  if (!raw || typeof raw !== 'object') return null

  const departmentId = pick(raw, ['recommendedDepartmentId', 'departmentId', 'triageDepartmentId'], null)
  const departmentName = pick(raw, ['recommendedDepartmentName', 'departmentName', 'triageDepartmentName'], '')
  const level = pick(raw, ['recommendedLevel', 'level', 'triageLevel'], '')
  const reason = pick(raw, ['explanation', 'reason'], '')
  const severity = pick(raw, ['severity'], '')
  const durationText = pick(raw, ['durationText', 'duration_text'], '')
  const redFlag = toBool(raw.redFlag ?? raw.red_flag)
  const sources = Array.isArray(raw.sources) ? raw.sources : parseJsonArray(raw.sourcesJson)

  // 空对象（后端无导诊记录时可能返回 {}）视为无结果
  if (
    !departmentId &&
    !departmentName &&
    !level &&
    !reason &&
    !severity &&
    !durationText &&
    !redFlag &&
    !sources.length
  ) {
    return null
  }

  return {
    departmentId,
    departmentName,
    level,
    redFlag,
    reason,
    severity,
    durationText,
    symptomsJson: pick(raw, ['symptomsJson', 'symptoms_json'], ''),
    sources,
    createTime: pick(raw, ['createTime', 'create_time'], '')
  }
}
