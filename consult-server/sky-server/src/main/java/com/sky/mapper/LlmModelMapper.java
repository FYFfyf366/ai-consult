package com.sky.mapper;

import com.sky.annotation.AutoFill;
import com.sky.entity.LlmModel;
import com.sky.enumeration.OperationType;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 大模型配置 Mapper
 */
@Mapper
public interface LlmModelMapper {

    @AutoFill(OperationType.INSERT)
    void insert(LlmModel llmModel);

    void update(LlmModel llmModel);

    void deleteById(Long id);

    @Select("select * from llm_model where id = #{id}")
    LlmModel getById(Long id);

    /**
     * 查询全部配置（按优先级升序）
     */
    List<LlmModel> listAll();

    /**
     * 查询启用的模型配置（按优先级升序，供 Agent 做多模型回退）
     */
    List<LlmModel> listEnabled();

}
