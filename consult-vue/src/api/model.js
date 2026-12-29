import request from '@/utils/request'

/** 模型配置 */
export const getModelList = () => request.get('/admin/llm-model')

export const addModel = (data) => request.post('/admin/llm-model', data)

export const updateModel = (data) => request.put('/admin/llm-model', data)

export const deleteModel = (id) => request.delete('/admin/llm-model', { params: { id } })

/** 连通性测试 */
export const testModel = (id) => request.post(`/admin/llm-model/${id}/test`)

/** 提示词配置 */
export const getPromptConfig = () => request.get('/admin/prompt-config')

export const updatePromptConfig = (data) => request.put('/admin/prompt-config', data)
