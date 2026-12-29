package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 医生排班 / 号源
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DoctorSchedule implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private Long doctorId;

    private Long departmentId;

    /** 出诊日期 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate workDate;

    /** 班次：am-上午 pm-下午 */
    private String shift;

    /** 开始时间 */
    @JsonFormat(pattern = "HH:mm:ss")
    private LocalTime startTime;

    /** 结束时间 */
    @JsonFormat(pattern = "HH:mm:ss")
    private LocalTime endTime;

    /** 总号源 */
    private Integer totalQuota;

    /** 剩余号源 */
    private Integer remainingQuota;

    /** 状态 1正常 0停诊 */
    private Integer status;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

}
