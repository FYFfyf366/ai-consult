package com.sky.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * 患者资料修改入参（不允许通过该接口改手机号与密码）
 */
@Data
public class PatientProfileDTO implements Serializable {

    private String name;

    private String gender;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate birthDate;

    private String idCard;

    private String allergyHistory;

    private String pastHistory;

    private String emergencyName;

    private String emergencyPhone;

}
