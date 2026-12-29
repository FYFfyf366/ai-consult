/**
 * 后台侧边栏菜单（Element Plus 图标名，图标已在 main.js 全局注册）
 *
 * requiresAdmin: 仅管理员（role=admin）可见并可以进入，后端对应 @RequireAdmin 同样会 403。
 * 权限口径（前后端一致）：
 *   医生（doctor）可用：工作台、排班号源、HIS 停诊、问诊记录
 *   仅管理员（admin）：科室管理、医生管理、知识库、模型配置（含提示词）、审计日志
 */
export const adminMenus = [
  { path: '/dashboard', title: '工作台', icon: 'Odometer' },
  { path: '/department', title: '科室管理', icon: 'OfficeBuilding', requiresAdmin: true },
  { path: '/doctor', title: '医生管理', icon: 'UserFilled', requiresAdmin: true },
  { path: '/schedule', title: '排班号源', icon: 'Calendar' },
  { path: '/his-change', title: 'HIS 停诊', icon: 'BellFilled' },
  { path: '/knowledge', title: '知识库', icon: 'Reading', requiresAdmin: true },
  { path: '/consultation', title: '问诊记录', icon: 'ChatDotRound' },
  { path: '/model', title: '模型配置', icon: 'Cpu', requiresAdmin: true },
  { path: '/audit', title: '审计日志', icon: 'Tickets', requiresAdmin: true }
]
