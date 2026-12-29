import request from '@/utils/request'

/** 公开接口：科室列表（患者端/登录页可用） */
export const getPublicDepartmentList = () =>
  request.get('/user/department/list', { silent: true })

/** 公开接口：医生列表（按科室过滤） */
export const getPublicDoctorList = (params) =>
  request.get('/user/doctor/list', { params })

/** 公开接口：排班/号源（doctorId + date） */
export const getPublicScheduleList = (params) =>
  request.get('/user/schedule/list', { params })

/** 公开接口：HIS 停诊/加号变动 */
export const getPublicHisChangeList = (params) =>
  request.get('/user/his-change/list', { params })
