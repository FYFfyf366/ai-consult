package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 导诊结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TriageRecord implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String sessionKey;

    private Long patientId;

    /** 症状信息 JSON（含患者原始描述） */
    private String symptomsJson;

    /** 持续时间描述 */
    private String durationText;

    /** 严重程度描述 */
    private String severity;

    /** 危险信号 1是 0否 */
    private Integer redFlag;

    private Long recommendedDepartmentId;

    private String recommendedDepartmentName;

    /** 紧急程度：elective/urgent/emergency */
    private String recommendedLevel;

    /** 说明理由 */
    private String explanation;

    private String modelUsed;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

}
