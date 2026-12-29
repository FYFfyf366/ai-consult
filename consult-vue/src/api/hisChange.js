import request from '@/utils/request'

/** HIS 停诊/加号变动（后台维护） */
export const getHisChangeList = (params) => request.get('/admin/his-change', { params })

export const addHisChange = (data) => request.post('/admin/his-change', data)

export const updateHisChange = (data) => request.put('/admin/his-change', data)

export const deleteHisChange = (id) => request.delete('/admin/his-change', { params: { id } })
