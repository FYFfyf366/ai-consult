package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 大模型配置
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LlmModel implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    /** 配置名称 */
    private String name;

    /** 提供方：dashscope/deepseek/openai */
    private String provider;

    /** 兼容模式 base_url */
    private String baseUrl;

    /** API Key（仅在内部接口返回，管理端列表做脱敏） */
    private String apiKey;

    /** 模型名，如 qwen-plus */
    private String modelName;

    /** 是否启用 1是 0否 */
    private Integer enabled;

    /** 优先级，数字越小越优先 */
    private Integer priority;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

}
