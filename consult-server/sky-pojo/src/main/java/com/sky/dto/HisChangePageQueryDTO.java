package com.sky.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * HIS 变动分页查询入参
 */
@Data
public class HisChangePageQueryDTO implements Serializable {

    private Long doctorId;

    private Long departmentId;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate date;

    /** stop/add */
    private String changeType;

    private int page = 1;

    private int pageSize = 10;

}
