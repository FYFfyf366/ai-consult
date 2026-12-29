package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 预约
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Appointment implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    /** 预约单号 */
    private String appointmentNo;

    private Long patientId;

    /** 来源会话（线下挂号可为空） */
    private String sessionKey;

    private Long doctorId;

    private Long departmentId;

    private Long scheduleId;

    /** 就诊日期 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate appointmentDate;

    /** 班次 */
    private String shift;

    /** 状态：booked/cancelled/visited */
    private String status;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

}
