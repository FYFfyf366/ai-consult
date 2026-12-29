package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 医生分页查询入参
 */
@Data
public class DoctorPageQueryDTO implements Serializable {

    private String name;

    private Long departmentId;

    private Integer status;

    private int page = 1;

    private int pageSize = 10;

}
