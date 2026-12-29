package com.sky.service.impl;

import com.sky.constant.MessageConstant;
import com.sky.entity.PromptConfig;
import com.sky.exception.BaseException;
import com.sky.mapper.PromptConfigMapper;
import com.sky.service.PromptConfigService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 提示词配置业务实现
 */
@Service
@Slf4j
public class PromptConfigServiceImpl implements PromptConfigService {

    @Autowired
    private PromptConfigMapper promptConfigMapper;

    @Override
    public List<PromptConfig> list() {
        return promptConfigMapper.listAll();
    }

    @Override
    public void update(PromptConfig promptConfig) {
        PromptConfig target = null;
        if (promptConfig.getId() != null) {
            target = promptConfigMapper.getById(promptConfig.getId());
        } else if (StringUtils.hasText(promptConfig.getConfigKey())) {
            target = promptConfigMapper.getByKey(promptConfig.getConfigKey());
        }
        if (target == null) {
            throw new BaseException(MessageConstant.PROMPT_CONFIG_NOT_FOUND);
        }
        if (!StringUtils.hasText(promptConfig.getContent())) {
            throw new BaseException("提示词内容不能为空");
        }
        PromptConfig update = PromptConfig.builder()
                .id(target.getId())
                .configKey(promptConfig.getConfigKey())
                .content(promptConfig.getContent())
                .build();
        promptConfigMapper.update(update);
        log.info("提示词配置更新成功，id={}，configKey={}", target.getId(), target.getConfigKey());
    }

}
