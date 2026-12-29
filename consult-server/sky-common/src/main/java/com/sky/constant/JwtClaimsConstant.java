package com.sky.constant;

/**
 * JWT 载荷中的 key 常量
 */
public class JwtClaimsConstant {

    /** 员工（管理员/医生）id */
    public static final String EMP_ID = "empId";

    /** 员工角色（admin / doctor），用于管理端最小权限校验 */
    public static final String ROLE = "role";

    /** 患者 id */
    public static final String PATIENT_ID = "patientId";

}
