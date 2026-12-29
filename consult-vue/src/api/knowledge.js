import request from '@/utils/request'

/** 知识库文档（分页）——与 getDocList 同一接口，区别仅在于静默失败 */
export const getDocPage = (params) => request.get('/admin/knowledge/doc', { params, silent: true })

/** 知识库文档（非静默，失败会弹错误提示） */
export const getDocList = (params) => request.get('/admin/knowledge/doc', { params })

export const addDoc = (data) => request.post('/admin/knowledge/doc', data)

export const updateDoc = (data) => request.put('/admin/knowledge/doc', data)

export const deleteDoc = (id) => request.delete('/admin/knowledge/doc', { params: { id } })

/** 发布文档（发布后才能进入向量索引） */
export const publishDoc = (id) => request.post(`/admin/knowledge/doc/${id}/publish`)

/** 重建向量索引，返回处理条数 */
export const reindexKnowledge = () => request.post('/admin/knowledge/reindex')
