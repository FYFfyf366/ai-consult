package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 问诊会话（session_key 与 Agent 的 thread_id 对应）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsultationSession implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    /** 会话唯一标识，同时作为 Agent 的 thread_id */
    private String sessionKey;

    private Long patientId;

    /** 会话标题（默认取首条用户消息摘要） */
    private String title;

    /** 状态：active/closed */
    private String status;

    /** 当前步骤（由 Agent 的 step 事件更新） */
    private String currentStep;

    /** 会话摘要 */
    private String summary;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

}
