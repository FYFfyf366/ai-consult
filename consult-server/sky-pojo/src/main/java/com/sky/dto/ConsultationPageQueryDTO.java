package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 问诊会话分页查询入参（管理端）
 */
@Data
public class ConsultationPageQueryDTO implements Serializable {

    private String sessionKey;

    private Long patientId;

    private String status;

    private int page = 1;

    private int pageSize = 10;

}
