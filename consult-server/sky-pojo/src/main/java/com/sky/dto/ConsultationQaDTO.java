package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 管理端问诊记录质检备注入参
 */
@Data
public class ConsultationQaDTO implements Serializable {

    /** 质检备注 */
    private String remark;

    /** 质检评分（1-5），可为空 */
    private Integer score;

}
