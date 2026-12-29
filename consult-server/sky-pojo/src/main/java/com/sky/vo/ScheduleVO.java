package com.sky.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 排班视图（含医生、科室名称与剩余号源）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleVO implements Serializable {

    private Long id;

    private Long doctorId;

    private String doctorName;

    private Long departmentId;

    private String departmentName;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate workDate;

    private String shift;

    @JsonFormat(pattern = "HH:mm:ss")
    private LocalTime startTime;

    @JsonFormat(pattern = "HH:mm:ss")
    private LocalTime endTime;

    private Integer totalQuota;

    private Integer remainingQuota;

    private Integer status;

}
