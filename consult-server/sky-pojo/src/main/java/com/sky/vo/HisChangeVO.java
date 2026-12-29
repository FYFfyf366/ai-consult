package com.sky.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * HIS 变动视图（含医生、科室名称）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HisChangeVO implements Serializable {

    private Long id;

    private Long doctorId;

    private String doctorName;

    private Long departmentId;

    private String departmentName;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate workDate;

    private String shift;

    /** stop-停诊 add-加号 */
    private String changeType;

    private String reason;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

}
