import axios from 'axios'
import { ElMessage } from 'element-plus'
import router from '@/router'
import { authHeader, clearAuth, getToken } from './auth'

const service = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 20000
})

// 请求拦截：按当前角色决定 header（员工 token / 患者 authentication）
service.interceptors.request.use(
  (config) => {
    const headers = authHeader()
    Object.keys(headers).forEach((key) => {
      config.headers[key] = headers[key]
    })
    return config
  },
  (error) => Promise.reject(error)
)

/**
 * 401 统一处理：清 localStorage + 清 Pinia 登录态 + 跳登录页（带 redirect）
 * SSE 的 401 处理（views/patient/consult）复用同一函数，保证行为一致
 */
function handleUnauthorized() {
  const current = router.currentRoute.value
  const redirect =
    current.path !== '/login' ? { path: '/login', query: { redirect: current.fullPath } } : null
  clearAuth()
  // 动态 import 取 store，避免 request.js <-> stores/user.js 的循环依赖
  import('@/stores/user')
    .then((mod) => {
      try {
        mod.useUserStore().logout()
      } catch (e) {
        /* pinia 未就绪时忽略，localStorage 已清空 */
      }
    })
    .catch(() => {})
    .finally(() => {
      if (redirect) router.replace(redirect)
    })
}

function isSilent(config) {
  return Boolean(config && config.silent)
}

// 响应拦截：统一解包 Result {code,msg,data}，code!==1 弹错并 reject
service.interceptors.response.use(
  (response) => {
    const body = response.data
    if (body && typeof body === 'object' && Object.prototype.hasOwnProperty.call(body, 'code')) {
      if (body.code === 1) return body.data
      const msg = body.msg || '请求失败'
      if (body.code === 401) {
        handleUnauthorized()
        if (!isSilent(response.config)) ElMessage.error('登录已失效，请重新登录')
      } else if (!isSilent(response.config)) {
        ElMessage.error(msg)
      }
      return Promise.reject(new Error(msg))
    }
    return body
  },
  (error) => {
    const status = error?.response?.status
    const silent = isSilent(error?.config)
    if (status === 401) {
      handleUnauthorized()
      if (!silent) ElMessage.error('登录已失效，请重新登录')
    } else if (!silent) {
      const msg = error?.response?.data?.msg || error.message || '网络异常，请稍后重试'
      ElMessage.error(msg)
    }
    return Promise.reject(error)
  }
)

export { getToken, handleUnauthorized }
export default service
