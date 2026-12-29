package com.sky.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 医生视图（含科室名称）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DoctorVO implements Serializable {

    private Long id;

    private Long employeeId;

    private String name;

    private Long departmentId;

    private String departmentName;

    private String title;

    private String specialty;

    private String introduction;

    private String avatar;

    private Integer status;

}
