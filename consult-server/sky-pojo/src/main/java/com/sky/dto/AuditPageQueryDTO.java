package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 审计日志分页查询入参
 */
@Data
public class AuditPageQueryDTO implements Serializable {

    private Long userId;

    private String userType;

    private String action;

    private int page = 1;

    private int pageSize = 10;

}
