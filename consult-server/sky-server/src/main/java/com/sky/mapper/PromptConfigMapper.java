package com.sky.mapper;

import com.sky.entity.PromptConfig;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 提示词配置 Mapper
 */
@Mapper
public interface PromptConfigMapper {

    void insert(PromptConfig promptConfig);

    void update(PromptConfig promptConfig);

    void deleteById(Long id);

    @Select("select * from prompt_config where id = #{id}")
    PromptConfig getById(Long id);

    @Select("select * from prompt_config where config_key = #{configKey} limit 1")
    PromptConfig getByKey(String configKey);

    @Select("select * from prompt_config order by id asc")
    List<PromptConfig> listAll();

}
