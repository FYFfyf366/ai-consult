package com.sky.constant;

/**
 * 信息提示常量类
 */
public class MessageConstant {

    public static final String PASSWORD_ERROR = "密码错误";
    public static final String ACCOUNT_NOT_FOUND = "账号不存在";
    public static final String ACCOUNT_LOCKED = "账号被锁定";
    public static final String UNKNOWN_ERROR = "未知错误";
    public static final String USER_NOT_LOGIN = "用户未登录";
    public static final String ALREADY_EXISTS = "已存在";
    public static final String LOGIN_FAILED = "登录失败";
    public static final String PASSWORD_EDIT_FAILED = "密码修改失败";
    public static final String PATIENT_NOT_FOUND = "患者不存在";

    /* 科室 */
    public static final String DEPARTMENT_NOT_FOUND = "科室不存在";
    public static final String DEPARTMENT_HAS_DOCTOR = "该科室下还有医生，不能删除";
    public static final String DEPARTMENT_NAME_EXISTS = "科室名称已存在";

    /* 医生 */
    public static final String DOCTOR_NOT_FOUND = "医生不存在";
    public static final String DOCTOR_HAS_SCHEDULE = "该医生还有排班，不能删除";

    /* 排班 */
    public static final String SCHEDULE_NOT_FOUND = "排班不存在";
    public static final String SCHEDULE_EXISTS = "该医生当天该班次排班已存在";
    public static final String SCHEDULE_QUOTA_INVALID = "号源总数必须大于 0";

    /* 预约 */
    public static final String QUOTA_NOT_ENOUGH = "号源不足";
    public static final String APPOINTMENT_NOT_FOUND = "预约记录不存在";
    public static final String APPOINTMENT_CANNOT_CANCEL = "该预约当前状态不允许取消";
    public static final String APPOINTMENT_DATE_INVALID = "预约日期与排班日期不一致";
    public static final String SCHEDULE_CLOSED = "该排班已停诊，无法预约";

    /* 会话 */
    public static final String SESSION_NOT_FOUND = "会话不存在";
    public static final String SESSION_NO_PERMISSION = "无权操作该会话";

    /* 知识库 */
    public static final String KNOWLEDGE_DOC_NOT_FOUND = "知识文档不存在";

    /* 模型 */
    public static final String MODEL_NOT_FOUND = "模型配置不存在";
    public static final String PROMPT_CONFIG_NOT_FOUND = "提示词配置不存在";

    /* Agent */
    public static final String AGENT_UNAVAILABLE = "智能问诊服务（Agent）当前不可达";
    public static final String INTERNAL_TOKEN_INVALID = "内部调用令牌校验失败";

    public static final String ALREADY_EXISTS_SUFFIX = "已存在";

}
