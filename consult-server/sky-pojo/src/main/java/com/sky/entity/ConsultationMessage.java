package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 会话消息（用于可追溯：意图、工具调用、检索来源、模型）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsultationMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String sessionKey;

    /** 角色：user/assistant */
    private String role;

    private String content;

    /** 意图（导诊/健康咨询/挂号查号/停诊查询/闲聊/危急症状） */
    private String intent;

    /** 工具调用记录 JSON */
    private String toolCallsJson;

    /** 检索来源 JSON */
    private String retrievedSourcesJson;

    /** 使用的模型名 */
    private String modelUsed;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

}
