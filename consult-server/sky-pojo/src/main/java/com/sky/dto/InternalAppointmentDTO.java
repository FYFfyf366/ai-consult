package com.sky.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * Agent 内部创建预约入参
 */
@Data
public class InternalAppointmentDTO implements Serializable {

    private Long patientId;

    private Long doctorId;

    private Long departmentId;

    private Long scheduleId;

    /** 日期，yyyy-MM-dd */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate date;

    private String shift;

    private String sessionKey;

}
