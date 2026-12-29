package com.sky.service.impl;

import com.sky.agent.AgentClient;
import com.sky.constant.MessageConstant;
import com.sky.entity.LlmModel;
import com.sky.exception.BaseException;
import com.sky.mapper.LlmModelMapper;
import com.sky.service.LlmModelService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 模型配置业务实现
 */
@Service
@Slf4j
public class LlmModelServiceImpl implements LlmModelService {

    /** 管理端展示用的 api_key 脱敏占位符 */
    private static final String MASKED_API_KEY = "******";

    @Autowired
    private LlmModelMapper llmModelMapper;

    @Autowired
    private AgentClient agentClient;

    @Override
    public List<LlmModel> list() {
        List<LlmModel> models = llmModelMapper.listAll();
        // 管理端不返回真实 apiKey，仅返回是否已配置（明文 api_key 只通过内部接口给 Agent）
        for (LlmModel model : models) {
            model.setApiKey(StringUtils.hasText(model.getApiKey()) ? MASKED_API_KEY : "");
        }
        return models;
    }

    @Override
    public List<LlmModel> listEnabled() {
        return llmModelMapper.listEnabled();
    }

    @Override
    public void save(LlmModel llmModel) {
        if (!StringUtils.hasText(llmModel.getName()) || !StringUtils.hasText(llmModel.getModelName())) {
            throw new BaseException("配置名称与模型名不能为空");
        }
        if (llmModel.getEnabled() == null) {
            llmModel.setEnabled(1);
        }
        if (llmModel.getPriority() == null) {
            llmModel.setPriority(100);
        }
        // 管理端回传的脱敏占位符不应当作真实 key 入库
        if (MASKED_API_KEY.equals(llmModel.getApiKey())) {
            llmModel.setApiKey(null);
        }
        llmModelMapper.insert(llmModel);
        log.info("新增模型配置成功，id={}，model={}", llmModel.getId(), llmModel.getModelName());
    }

    @Override
    public void update(LlmModel llmModel) {
        if (llmModel.getId() == null) {
            throw new BaseException("模型配置 id 不能为空");
        }
        if (llmModelMapper.getById(llmModel.getId()) == null) {
            throw new BaseException(MessageConstant.MODEL_NOT_FOUND);
        }
        // 管理端提交的脱敏占位不落库（置 null 后 MyBatis 动态 SQL 会跳过 api_key 字段，真实 key 保持不变）
        if (MASKED_API_KEY.equals(llmModel.getApiKey())) {
            llmModel.setApiKey(null);
        }
        llmModelMapper.update(llmModel);
    }

    @Override
    public void deleteById(Long id) {
        if (llmModelMapper.getById(id) == null) {
            throw new BaseException(MessageConstant.MODEL_NOT_FOUND);
        }
        llmModelMapper.deleteById(id);
    }

    @Override
    public Map<String, Object> test(Long id) {
        LlmModel model = llmModelMapper.getById(id);
        if (model == null) {
            throw new BaseException(MessageConstant.MODEL_NOT_FOUND);
        }
        boolean apiKeyConfigured = StringUtils.hasText(model.getApiKey());
        boolean agentReachable = agentClient.health();

        Map<String, Object> result = new HashMap<>();
        result.put("id", model.getId());
        result.put("modelName", model.getModelName());
        result.put("provider", model.getProvider());
        result.put("apiKeyConfigured", apiKeyConfigured);
        result.put("agentReachable", agentReachable);
        if (!agentReachable) {
            result.put("message", "Agent 服务不可达，无法发起真实模型调用；请先启动 Agent 服务");
        } else if (!apiKeyConfigured) {
            result.put("message", "该模型未配置 apiKey，Agent 侧无法调用真实模型（当前仅能确认服务可达）");
        } else {
            result.put("message", "Agent 服务可达且已配置 apiKey，实际连通性以 Agent 日志中的模型调用记录为准");
        }
        return result;
    }

}
