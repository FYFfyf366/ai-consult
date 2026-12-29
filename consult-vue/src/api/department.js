import request from '@/utils/request'

/** 科室管理（后台） */
export const getDepartmentList = () => request.get('/admin/department')

export const getDepartmentPage = (params) =>
  request.get('/admin/department/page', { params })

export const addDepartment = (data) => request.post('/admin/department', data)

export const updateDepartment = (data) => request.put('/admin/department', data)

export const deleteDepartment = (id) => request.delete('/admin/department', { params: { id } })

/** 启用/禁用科室 */
export const changeDepartmentStatus = (id, status) =>
  request.post(`/admin/department/status/${id}`, null, { params: { status } })
