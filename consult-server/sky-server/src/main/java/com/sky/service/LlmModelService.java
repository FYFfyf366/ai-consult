package com.sky.service;

import com.sky.entity.LlmModel;

import java.util.List;
import java.util.Map;

/**
 * 模型配置业务
 */
public interface LlmModelService {

    /**
     * 管理端列表（apiKey 脱敏）
     */
    List<LlmModel> list();

    /**
     * 内部接口使用：启用的模型配置（含 apiKey，按优先级升序）
     */
    List<LlmModel> listEnabled();

    void save(LlmModel llmModel);

    void update(LlmModel llmModel);

    void deleteById(Long id);

    /**
     * 连通性测试（通过 Agent 健康检查与 apiKey 配置情况给出客观结论）
     */
    Map<String, Object> test(Long id);

}
