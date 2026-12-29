import request from '@/utils/request'

/** 员工（管理员/医生）登录 */
export const employeeLogin = (data) => request.post('/admin/employee/login', data)

/** 员工当前登录信息 */
export const employeeMe = () => request.get('/admin/employee/me')

/** 员工退出 */
export const employeeLogout = () => request.post('/admin/employee/logout')

/** 患者登录（手机号 + 密码） */
export const patientLogin = (data) => request.post('/user/patient/login', data)

/** 患者注册 */
export const patientRegister = (data) => request.post('/user/patient/register', data)

/** 患者个人信息 */
export const patientMe = () => request.get('/user/patient/me')

/** 患者资料修改 */
export const updatePatientProfile = (data) => request.put('/user/patient/profile', data)
