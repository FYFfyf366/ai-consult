package com.sky.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 会话消息视图（含工具调用、检索来源，供前端折叠展示）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsultationMessageVO implements Serializable {

    private Long id;

    private String sessionKey;

    private String role;

    private String content;

    private String intent;

    private String toolCallsJson;

    private String retrievedSourcesJson;

    private String modelUsed;

    private LocalDateTime createTime;

}
