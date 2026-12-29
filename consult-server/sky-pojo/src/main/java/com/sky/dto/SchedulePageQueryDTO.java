package com.sky.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * 排班分页查询入参
 */
@Data
public class SchedulePageQueryDTO implements Serializable {

    private Long doctorId;

    private Long departmentId;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate date;

    private String shift;

    private int page = 1;

    private int pageSize = 10;

}
