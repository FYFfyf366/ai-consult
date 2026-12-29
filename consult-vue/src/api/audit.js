import request from '@/utils/request'

/** 审计日志分页 */
export const getAuditPage = (params) => request.get('/admin/audit/page', { params })
