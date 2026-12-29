package com.sky.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * 患者端创建预约入参
 */
@Data
public class AppointmentCreateDTO implements Serializable {

    private Long doctorId;

    private Long departmentId;

    /** 排班 id（号源扣减依据） */
    private Long scheduleId;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate date;

    /** am/pm */
    private String shift;

    /** 来源会话，可为空 */
    private String sessionKey;

}
