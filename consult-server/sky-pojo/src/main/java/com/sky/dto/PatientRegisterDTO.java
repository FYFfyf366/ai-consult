package com.sky.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * 患者注册入参
 */
@Data
public class PatientRegisterDTO implements Serializable {

    /** 手机号 */
    private String phone;

    /** 明文密码（服务端 MD5 存储） */
    private String password;

    private String name;

    private String gender;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate birthDate;

    private String idCard;

    /** 过敏史 */
    private String allergyHistory;

    /** 既往史 */
    private String pastHistory;

    private String emergencyName;

    private String emergencyPhone;

}
