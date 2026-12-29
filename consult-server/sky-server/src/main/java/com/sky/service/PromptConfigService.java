package com.sky.service;

import com.sky.entity.PromptConfig;

import java.util.List;

/**
 * 提示词配置业务
 */
public interface PromptConfigService {

    List<PromptConfig> list();

    /**
     * 更新提示词（按 id 或 configKey 定位）
     */
    void update(PromptConfig promptConfig);

}
