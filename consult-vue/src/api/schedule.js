import request from '@/utils/request'

/** 排班/号源管理（后台） */
export const getScheduleList = (params) => request.get('/admin/schedule', { params })

export const getSchedulePage = (params) => request.get('/admin/schedule/page', { params })

export const addSchedule = (data) => request.post('/admin/schedule', data)

export const updateSchedule = (data) => request.put('/admin/schedule', data)

export const deleteSchedule = (id) => request.delete('/admin/schedule', { params: { id } })

/** 按日期区间批量生成号源 */
export const batchGenerateSchedule = (data) => request.post('/admin/schedule/batch', data)
