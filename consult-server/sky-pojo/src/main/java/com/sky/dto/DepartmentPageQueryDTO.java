package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 科室分页查询入参
 */
@Data
public class DepartmentPageQueryDTO implements Serializable {

    private String name;

    private Integer status;

    /** 页码 */
    private int page = 1;

    /** 每页记录数 */
    private int pageSize = 10;

}
