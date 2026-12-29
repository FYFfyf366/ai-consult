/**
 * 登录态本地存储工具
 * 员工（admin/doctor）使用 header: token
 * 患者使用 header: authentication
 *
 * 患者与员工的 token **分开存**：员工端「切换到患者端」时不会把患者 token 一起删掉。
 * 当前激活的角色仍记录在 consult_role，authHeader() 依据它取对应 token。
 */
export const PATIENT_TOKEN_KEY = 'consult_patient_token'
export const EMPLOYEE_TOKEN_KEY = 'consult_employee_token'
/** 旧版单 token key，仅用于老数据迁移 */
export const TOKEN_KEY = 'consult_token'
export const ROLE_KEY = 'consult_role'
export const USER_KEY = 'consult_user'
export const PATIENT_USER_KEY = 'consult_patient_user'
export const EMPLOYEE_USER_KEY = 'consult_employee_user'
export const LAST_SESSION_KEY = 'consult_last_session'

function isPatientRole(role) {
  return role === 'patient'
}

function tokenKeyOf(role) {
  return isPatientRole(role) ? PATIENT_TOKEN_KEY : EMPLOYEE_TOKEN_KEY
}

function userKeyOf(role) {
  return isPatientRole(role) ? PATIENT_USER_KEY : EMPLOYEE_USER_KEY
}

let legacyMigrated = false

/** 把旧版单个 consult_token / consult_user 迁移到按角色分开的 key（只执行一次） */
function migrateLegacy() {
  if (legacyMigrated) return
  legacyMigrated = true
  try {
    const legacyToken = localStorage.getItem(TOKEN_KEY)
    const legacyUser = localStorage.getItem(USER_KEY)
    if (!legacyToken && !legacyUser) return
    const role = localStorage.getItem(ROLE_KEY) || ''
    if (legacyToken && !localStorage.getItem(tokenKeyOf(role))) {
      localStorage.setItem(tokenKeyOf(role), legacyToken)
    }
    if (legacyUser && !localStorage.getItem(userKeyOf(role))) {
      localStorage.setItem(userKeyOf(role), legacyUser)
    }
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(USER_KEY)
  } catch (e) {
    /* ignore */
  }
}

export function getRole() {
  return localStorage.getItem(ROLE_KEY) || ''
}

export function setRole(role) {
  if (role) localStorage.setItem(ROLE_KEY, role)
  else localStorage.removeItem(ROLE_KEY)
}

/** 取当前角色（或指定角色）的 token */
export function getToken(role) {
  migrateLegacy()
  const r = role || getRole()
  if (!r) return ''
  return localStorage.getItem(tokenKeyOf(r)) || ''
}

/** 指定角色是否还留着 token（用于「切换到患者端」判断） */
export function hasTokenForRole(role) {
  migrateLegacy()
  return Boolean(localStorage.getItem(tokenKeyOf(role)))
}

export function getStoredUser(role) {
  migrateLegacy()
  const r = role || getRole()
  if (!r) return null
  try {
    const raw = localStorage.getItem(userKeyOf(r))
    return raw ? JSON.parse(raw) : null
  } catch (e) {
    return null
  }
}

/** 写入登录态：只写当前角色对应的 token 与用户信息，另一侧的登录态保留 */
export function saveAuth({ role, token, userInfo }) {
  const r = role || 'patient'
  localStorage.setItem(ROLE_KEY, r)
  localStorage.setItem(tokenKeyOf(r), token || '')
  localStorage.setItem(userKeyOf(r), JSON.stringify(userInfo || {}))
}

export function saveUserInfo(userInfo) {
  const role = getRole()
  localStorage.setItem(userKeyOf(role || 'patient'), JSON.stringify(userInfo || {}))
}

/** 只清当前角色的登录态（另一侧 token 保留） */
export function clearAuth() {
  const role = getRole()
  if (role) {
    localStorage.removeItem(tokenKeyOf(role))
    localStorage.removeItem(userKeyOf(role))
    // 最近会话属于患者侧，员工退出时不影响
    if (isPatientRole(role)) localStorage.removeItem(LAST_SESSION_KEY)
  } else {
    // 角色未知时两侧都清，避免留下无主的 token
    localStorage.removeItem(PATIENT_TOKEN_KEY)
    localStorage.removeItem(EMPLOYEE_TOKEN_KEY)
    localStorage.removeItem(PATIENT_USER_KEY)
    localStorage.removeItem(EMPLOYEE_USER_KEY)
    localStorage.removeItem(LAST_SESSION_KEY)
  }
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_KEY)
  localStorage.removeItem(ROLE_KEY)
}

/** 清掉患者与员工两侧全部登录态 */
export function clearAllAuth() {
  localStorage.removeItem(PATIENT_TOKEN_KEY)
  localStorage.removeItem(EMPLOYEE_TOKEN_KEY)
  localStorage.removeItem(PATIENT_USER_KEY)
  localStorage.removeItem(EMPLOYEE_USER_KEY)
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_KEY)
  localStorage.removeItem(ROLE_KEY)
  localStorage.removeItem(LAST_SESSION_KEY)
}

/** 按角色生成鉴权 header（axios 与 fetch SSE 共用） */
export function authHeader() {
  const role = getRole()
  const token = getToken(role)
  if (!token) return {}
  return isPatientRole(role) ? { authentication: token } : { token }
}

export function getLastSessionKey() {
  return localStorage.getItem(LAST_SESSION_KEY) || ''
}

export function setLastSessionKey(sessionKey) {
  if (sessionKey) localStorage.setItem(LAST_SESSION_KEY, sessionKey)
  else localStorage.removeItem(LAST_SESSION_KEY)
}
