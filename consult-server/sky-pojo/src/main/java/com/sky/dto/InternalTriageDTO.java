package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * Agent 内部保存导诊结果入参
 */
@Data
public class InternalTriageDTO implements Serializable {

    private String sessionKey;

    private Long patientId;

    /** 症状描述（患者原始表述） */
    private String symptoms;

    /** 持续时间描述 */
    private String durationText;

    /** 严重程度 */
    private String severity;

    /** 危险信号 */
    private Boolean redFlag;

    private Long recommendedDepartmentId;

    private String recommendedDepartmentName;

    /** elective/urgent/emergency */
    private String recommendedLevel;

    private String explanation;

    private String modelUsed;

}
