package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * HIS 模拟的排班变动（停诊 / 加号）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HisScheduleChange implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private Long doctorId;

    private Long departmentId;

    /** 变动类型：stop-停诊 add-加号 */
    private String changeType;

    /** 变动日期 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate workDate;

    /** 班次：am/pm */
    private String shift;

    /** 变动原因 */
    private String reason;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

}
