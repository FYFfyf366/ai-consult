package com.sky.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 问诊会话视图
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsultSessionVO implements Serializable {

    private Long id;

    private String sessionKey;

    private Long patientId;

    private String patientName;

    private String title;

    private String status;

    private String currentStep;

    private String summary;

    /** 消息条数 */
    private Integer messageCount;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

}
