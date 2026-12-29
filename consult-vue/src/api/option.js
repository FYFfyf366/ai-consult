import request from '@/utils/request'

/**
 * 下拉选项接口（任何员工角色都能调，不加 @RequireAdmin）
 *
 * 为什么单独有这一套：排班号源 / HIS 停诊 / 工作台这三个页面医生也要用，
 * 它们都需要「医生、科室」下拉。以前它们直接调 /admin/doctor、/admin/department
 * （管理员的管理接口），医生登录后会 403、页面弹「该功能仅管理员可用」，
 * 医生姓名还会退化成「医生#7」。所以下拉数据走这一套只读选项接口。
 */
export const getDoctorOptions = () => request.get('/admin/option/doctors', { silent: true })

export const getDepartmentOptions = () => request.get('/admin/option/departments', { silent: true })
