package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * Agent 内部写审计日志入参
 */
@Data
public class InternalAuditDTO implements Serializable {

    private Long userId;

    /** patient/employee */
    private String userType;

    private String action;

    private String target;

    private String detail;

}
