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
 * 患者（C 端用户）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Patient implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    /** 手机号（登录账号） */
    private String phone;

    /** 密码（MD5 存储） */
    private String password;

    /** 姓名 */
    private String name;

    /** 性别 */
    private String gender;

    /** 出生日期 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate birthDate;

    /** 身份证号 */
    private String idCard;

    /** 过敏史 */
    private String allergyHistory;

    /** 既往史 */
    private String pastHistory;

    /** 紧急联系人 */
    private String emergencyName;

    /** 紧急联系电话 */
    private String emergencyPhone;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

}
