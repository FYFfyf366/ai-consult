package com.sky.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * 创建预约返回（内部接口给 Agent、用户端给前端共用）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppointmentCreateVO implements Serializable {

    private Long id;

    /** 预约单号 */
    private String appointmentNo;

    private Long doctorId;

    private String doctorName;

    private Long departmentId;

    private String departmentName;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate appointmentDate;

    private String shift;

    private String status;

}
