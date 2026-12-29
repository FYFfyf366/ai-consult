package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 前端发起问诊流式对话的入参
 */
@Data
public class ConsultStreamDTO implements Serializable {

    /** 会话标识（与 Agent thread_id 一致） */
    private String sessionKey;

    /** 患者本轮输入的文本 */
    private String message;

}
