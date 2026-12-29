import { createRouter, createWebHistory } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '@/stores/user'
import AdminLayout from '@/layout/AdminLayout.vue'
import PatientLayout from '@/layout/PatientLayout.vue'

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/index.vue'),
    meta: { title: '登录', public: true }
  },
  {
    // 患者端
    path: '/patient',
    component: PatientLayout,
    redirect: '/patient/consult',
    meta: { role: 'patient' },
    children: [
      {
        path: 'consult',
        name: 'PatientConsult',
        component: () => import('@/views/patient/consult/index.vue'),
        meta: { title: '智能问诊', role: 'patient' }
      },
      {
        path: 'appointments',
        name: 'PatientAppointments',
        component: () => import('@/views/patient/appointments/index.vue'),
        meta: { title: '预约挂号', role: 'patient' }
      },
      {
        path: 'records',
        name: 'PatientRecords',
        component: () => import('@/views/patient/records/index.vue'),
        meta: { title: '我的记录', role: 'patient' }
      }
    ]
  },
  {
    // 管理端（admin / doctor）
    path: '/',
    component: AdminLayout,
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/dashboard/index.vue'),
        meta: { title: '工作台' }
      },
      {
        path: 'department',
        name: 'Department',
        component: () => import('@/views/department/index.vue'),
        // 科室/医生档案属于组织结构管理，仅管理员可见（后端同样会 403）
        meta: { title: '科室管理', requiresAdmin: true }
      },
      {
        path: 'doctor',
        name: 'Doctor',
        component: () => import('@/views/doctor/index.vue'),
        meta: { title: '医生管理', requiresAdmin: true }
      },
      {
        path: 'schedule',
        name: 'Schedule',
        component: () => import('@/views/schedule/index.vue'),
        // 医生要维护自己的出诊号源，医生角色也能进
        meta: { title: '排班号源' }
      },
      {
        path: 'his-change',
        name: 'HisChange',
        component: () => import('@/views/his-change/index.vue'),
        meta: { title: 'HIS 停诊' }
      },
      {
        path: 'knowledge',
        name: 'Knowledge',
        component: () => import('@/views/knowledge/index.vue'),
        meta: { title: '知识库', requiresAdmin: true }
      },
      {
        path: 'consultation',
        name: 'Consultation',
        component: () => import('@/views/consultation/index.vue'),
        meta: { title: '问诊记录' }
      },
      {
        path: 'model',
        name: 'Model',
        component: () => import('@/views/model/index.vue'),
        // 模型配置 + 可配置提示词，仅管理员可见（后端同样会 403）
        meta: { title: '模型配置', requiresAdmin: true }
      },
      {
        path: 'audit',
        name: 'Audit',
        component: () => import('@/views/audit/index.vue'),
        meta: { title: '审计日志', requiresAdmin: true }
      }
    ]
  },
  {
    path: '/404',
    name: 'NotFound',
    component: () => import('@/views/error/404.vue'),
    meta: { title: '页面不存在', public: true }
  },
  { path: '/:pathMatch(.*)*', redirect: '/404' }
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ left: 0, top: 0 })
})

const PATIENT_ROLES = ['patient']
const EMPLOYEE_ROLES = ['admin', 'doctor']
const ALLOWED_ROLES = [...PATIENT_ROLES, ...EMPLOYEE_ROLES]

/** 患者端路由白名单：/patient 及其子路由 */
function isPatientPath(path) {
  return path === '/patient' || path.startsWith('/patient/')
}

router.beforeEach((to) => {
  const store = useUserStore()
  document.title = to.meta?.title ? `${to.meta.title} - AI 智能问诊` : 'AI 智能问诊'

  if (to.meta?.public) return true

  // localStorage 里的 role 可被篡改：只有 token 存在且 role 在白名单内才算已登录
  const role = store.isLogin && ALLOWED_ROLES.includes(store.role) ? store.role : ''
  if (!role) {
    // 登录态不一致（有 token 但角色非法）时，按未登录处理并清空残留
    if (store.isLogin || store.role) store.logout()
    return { path: '/login', query: { redirect: to.fullPath } }
  }

  // 患者只能访问患者端
  if (PATIENT_ROLES.includes(role)) {
    return isPatientPath(to.path) ? true : '/patient/consult'
  }

  // 员工（admin / doctor）只能访问后台路由
  if (isPatientPath(to.path)) return '/dashboard'

  // 仅管理员的页面（科室管理、医生管理、知识库、模型配置/提示词、审计日志）
  // 后端同样会 403，这里只是体验层：直接挡在路由上，不让医生点进空白页
  if (to.meta?.requiresAdmin && role !== 'admin') {
    ElMessage.warning('该功能仅管理员可用')
    return '/dashboard'
  }

  return true
})

export default router
