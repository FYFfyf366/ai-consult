package com.sky.constant;

/**
 * 内部接口（Agent 调用）相关常量
 */
public class InternalConstant {

    /** 内部调用校验请求头 */
    public static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";

    /** 内部路径前缀 */
    public static final String INTERNAL_PATH = "/internal/**";

    /* 会话状态 */
    public static final String SESSION_ACTIVE = "active";
    public static final String SESSION_CLOSED = "closed";

    /* 消息角色 */
    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";

    /* 预约状态 */
    public static final String APPOINTMENT_BOOKED = "booked";
    public static final String APPOINTMENT_CANCELLED = "cancelled";
    public static final String APPOINTMENT_VISITED = "visited";

    /* 员工角色 */
    public static final String ROLE_ADMIN = "admin";
    public static final String ROLE_DOCTOR = "doctor";

    /* 知识文档状态 */
    public static final String DOC_DRAFT = "draft";
    public static final String DOC_PUBLISHED = "published";

    /* 患者/员工类型 */
    public static final String USER_TYPE_PATIENT = "patient";
    public static final String USER_TYPE_EMPLOYEE = "employee";

    /* SSE 事件名 */
    public static final String SSE_EVENT_TOKEN = "token";
    public static final String SSE_EVENT_STEP = "step";
    public static final String SSE_EVENT_TOOL_CALL = "tool_call";
    public static final String SSE_EVENT_TOOL_RESULT = "tool_result";
    public static final String SSE_EVENT_TRIAGE = "triage";
    public static final String SSE_EVENT_SOURCE = "source";
    public static final String SSE_EVENT_DONE = "done";
    public static final String SSE_EVENT_ERROR = "error";

}
