import { defineStore } from 'pinia'
import {
  clearAuth,
  getRole,
  getStoredUser,
  getToken,
  hasTokenForRole,
  saveAuth,
  saveUserInfo,
  setRole
} from '@/utils/auth'

/**
 * 用户状态：患者 / 员工（admin、doctor）
 * 手动持久化到 localStorage，刷新页面后登录态不丢
 * 患者与员工的 token 分开存（见 utils/auth.js），当前激活角色由 role 决定
 */
export const useUserStore = defineStore('user', {
  state: () => ({
    token: getToken(),
    role: getRole(), // patient | admin | doctor
    userInfo: getStoredUser() || {}
  }),
  getters: {
    isLogin: (state) => Boolean(state.token),
    isPatient: (state) => state.role === 'patient',
    isEmployee: (state) => state.role === 'admin' || state.role === 'doctor',
    isAdmin: (state) => state.role === 'admin',
    displayName: (state) => state.userInfo?.name || state.userInfo?.phone || '未登录',
    homePath: (state) => (state.role === 'patient' ? '/patient/consult' : '/dashboard')
  },
  actions: {
    /** 登录成功写入态：role 为 patient 或 admin/doctor */
    setLogin({ role, token, userInfo }) {
      this.role = role || 'patient'
      this.token = token || ''
      this.userInfo = userInfo || {}
      saveAuth({ role: this.role, token: this.token, userInfo: this.userInfo })
    },
    setUserInfo(userInfo) {
      this.userInfo = { ...this.userInfo, ...(userInfo || {}) }
      saveUserInfo(this.userInfo)
    },
    /** 用另一侧仍有效的 token 切换当前角色（员工端「切换到患者端」） */
    switchRole(role) {
      if (!hasTokenForRole(role)) return false
      const token = getToken(role)
      if (!token) return false
      this.role = role
      this.token = token
      this.userInfo = getStoredUser(role) || {}
      setRole(role)
      return true
    },
    /** 只退出当前角色，另一侧登录态保留 */
    logout() {
      this.token = ''
      this.role = ''
      this.userInfo = {}
      clearAuth()
    }
  }
})
