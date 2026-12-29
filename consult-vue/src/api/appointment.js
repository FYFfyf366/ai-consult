import request from '@/utils/request'

/** 患者：创建预约 */
export const createAppointment = (data) => request.post('/user/appointment', data)

/** 患者：我的预约列表 */
export const getMyAppointmentList = () => request.get('/user/appointment/list')

/** 患者：取消预约 */
export const cancelAppointment = (id) => request.post(`/user/appointment/${id}/cancel`)

/**
 * 后台：预约分页（需求接口清单未列该接口，仪表盘会以 silent 方式尝试；
 * 若后端未提供则图表显示“暂未查到”，绝不使用假数据）
 */
export const getAdminAppointmentPage = (params) =>
  request.get('/admin/appointment/page', { params, silent: true })
