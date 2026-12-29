package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 患者登录入参
 */
@Data
public class PatientLoginDTO implements Serializable {

    /** 手机号 */
    private String phone;

    private String password;

}
