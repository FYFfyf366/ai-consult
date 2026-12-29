package com.sky.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 按日期批量生成排班入参
 */
@Data
public class ScheduleBatchDTO implements Serializable {

    /** 医生 id（与 departmentId 二选一，医生优先） */
    private Long doctorId;

    /** 科室 id（为空表示全部启用科室） */
    private Long departmentId;

    /** 起始日期 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    /** 结束日期（含） */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;

    /** 班次：am/pm；为空表示上午下午都生成 */
    private String shift;

    /** 每个班次总号源 */
    private Integer totalQuota;

    @JsonFormat(pattern = "HH:mm:ss")
    private LocalTime startTime;

    @JsonFormat(pattern = "HH:mm:ss")
    private LocalTime endTime;

}
