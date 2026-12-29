package com.sky.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 内部接口：科室精简信息
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InternalDepartmentVO implements Serializable {

    private Long id;

    private String name;

    private String code;

    private String location;

    private String description;

}
