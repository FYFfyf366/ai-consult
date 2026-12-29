package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 审计日志
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditLog implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    /** 操作人 id */
    private Long userId;

    /** 操作人类型：patient/employee */
    private String userType;

    /** 动作，如 login/create_appointment */
    private String action;

    /** 操作对象 */
    private String target;

    /** 详情 */
    private String detail;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

}
