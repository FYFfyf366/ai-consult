package com.sky.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 导诊结果视图
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TriageRecordVO implements Serializable {

    private Long id;

    private String sessionKey;

    private Long patientId;

    private String symptomsJson;

    private String durationText;

    private String severity;

    /** 危险信号 */
    private Boolean redFlag;

    private Long recommendedDepartmentId;

    private String recommendedDepartmentName;

    /** elective/urgent/emergency */
    private String recommendedLevel;

    private String explanation;

    private String modelUsed;

    private LocalDateTime createTime;

}
