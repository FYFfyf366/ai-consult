package com.sky.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 内部接口：患者档案（供 Agent 工具使用，含过敏史/既往史）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InternalPatientVO implements Serializable {

    private Long id;

    private String name;

    private String gender;

    /** 根据出生日期计算的年龄 */
    private Integer age;

    private String allergyHistory;

    private String pastHistory;

}
