package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 可配置提示词
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PromptConfig implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    /** 配置键：consult_system/triage/rag_answer */
    private String configKey;

    /** 提示词内容 */
    private String content;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

}
