import request from '@/utils/request'

/** 医生管理（后台） */
export const getDoctorList = (params) => request.get('/admin/doctor', { params })

export const getDoctorPage = (params) => request.get('/admin/doctor/page', { params })

export const addDoctor = (data) => request.post('/admin/doctor', data)

export const updateDoctor = (data) => request.put('/admin/doctor', data)

export const deleteDoctor = (id) => request.delete('/admin/doctor', { params: { id } })
