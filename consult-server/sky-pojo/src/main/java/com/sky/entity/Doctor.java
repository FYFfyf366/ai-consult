package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 医生
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Doctor implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    /** 关联员工账号 id（可为空） */
    private Long employeeId;

    /** 医生姓名 */
    private String name;

    /** 所属科室 id */
    private Long departmentId;

    /** 职称：主任医师/副主任医师/主治医师/住院医师 */
    private String title;

    /** 擅长 */
    private String specialty;

    /** 简介 */
    private String introduction;

    /** 头像地址 */
    private String avatar;

    /** 状态 1启用 0停用 */
    private Integer status;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

}
