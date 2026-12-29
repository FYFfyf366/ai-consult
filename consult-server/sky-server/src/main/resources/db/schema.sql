-- ============================================================
-- AI 智能问诊系统 数据库结构（consult_db）
-- 说明：字段风格沿用 sky-take-out（id bigint auto_increment + create_time/update_time ...）
-- 执行方式（Windows）：
--   "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" -uroot -p --default-character-set=utf8mb4 < schema.sql
-- ============================================================

DROP DATABASE IF EXISTS consult_db;
CREATE DATABASE consult_db DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE consult_db;

-- 1. 员工（管理员 / 医生账号）
CREATE TABLE IF NOT EXISTS employee
(
    id          bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    username    varchar(32)  NOT NULL COMMENT '用户名',
    password    varchar(64)  NOT NULL COMMENT '密码（MD5）',
    name        varchar(32)  NOT NULL COMMENT '姓名',
    phone       varchar(20)           DEFAULT NULL COMMENT '手机号',
    sex         varchar(8)            DEFAULT NULL COMMENT '性别',
    id_number   varchar(20)           DEFAULT NULL COMMENT '身份证号',
    role        varchar(16)  NOT NULL DEFAULT 'admin' COMMENT '角色：admin/doctor',
    status      int          NOT NULL DEFAULT 1 COMMENT '状态 1启用 0禁用',
    create_time datetime              DEFAULT NULL,
    update_time datetime              DEFAULT NULL,
    create_user bigint                DEFAULT NULL,
    update_user bigint                DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_employee_username (username)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='员工账号';

-- 2. 患者（C 端用户）
CREATE TABLE IF NOT EXISTS patient
(
    id              bigint      NOT NULL AUTO_INCREMENT COMMENT '主键',
    phone           varchar(20) NOT NULL COMMENT '手机号（登录账号）',
    password        varchar(64) NOT NULL COMMENT '密码（MD5）',
    name            varchar(32)          DEFAULT NULL COMMENT '姓名',
    gender          varchar(8)           DEFAULT NULL COMMENT '性别',
    birth_date      date                 DEFAULT NULL COMMENT '出生日期',
    id_card         varchar(20)          DEFAULT NULL COMMENT '身份证号',
    allergy_history varchar(500)         DEFAULT NULL COMMENT '过敏史',
    past_history    varchar(500)         DEFAULT NULL COMMENT '既往史',
    emergency_name  varchar(32)          DEFAULT NULL COMMENT '紧急联系人',
    emergency_phone varchar(20)          DEFAULT NULL COMMENT '紧急联系电话',
    create_time     datetime             DEFAULT NULL,
    update_time     datetime             DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_patient_phone (phone)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='患者';

-- 3. 科室
CREATE TABLE IF NOT EXISTS department
(
    id          bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    name        varchar(64)  NOT NULL COMMENT '科室名称',
    code        varchar(32)           DEFAULT NULL COMMENT '科室编码',
    location    varchar(128)          DEFAULT NULL COMMENT '位置',
    description varchar(500)          DEFAULT NULL COMMENT '科室简介',
    sort        int          NOT NULL DEFAULT 100 COMMENT '排序',
    status      int          NOT NULL DEFAULT 1 COMMENT '状态 1启用 0停用',
    create_time datetime              DEFAULT NULL,
    update_time datetime              DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_department_name (name),
    UNIQUE KEY uk_department_code (code),
    KEY idx_department_status (status)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='科室';

-- 4. 医生
CREATE TABLE IF NOT EXISTS doctor
(
    id            bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    employee_id   bigint                DEFAULT NULL COMMENT '关联员工账号',
    name          varchar(32)  NOT NULL COMMENT '姓名',
    department_id bigint       NOT NULL COMMENT '所属科室',
    title         varchar(32)           DEFAULT NULL COMMENT '职称',
    specialty     varchar(500)          DEFAULT NULL COMMENT '擅长',
    introduction  varchar(1000)         DEFAULT NULL COMMENT '简介',
    avatar        varchar(255)          DEFAULT NULL COMMENT '头像',
    status        int          NOT NULL DEFAULT 1 COMMENT '状态 1启用 0停用',
    create_time   datetime              DEFAULT NULL,
    update_time   datetime              DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_doctor_department (department_id),
    KEY idx_doctor_status (status)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='医生';

-- 5. 排班 / 号源
CREATE TABLE IF NOT EXISTS doctor_schedule
(
    id              bigint   NOT NULL AUTO_INCREMENT COMMENT '主键',
    doctor_id       bigint   NOT NULL COMMENT '医生',
    department_id   bigint   NOT NULL COMMENT '科室',
    work_date       date     NOT NULL COMMENT '出诊日期',
    shift           varchar(8) NOT NULL COMMENT '班次 am/pm',
    start_time      time              DEFAULT NULL COMMENT '开始时间',
    end_time        time              DEFAULT NULL COMMENT '结束时间',
    total_quota     int      NOT NULL DEFAULT 0 COMMENT '总号源',
    remaining_quota int      NOT NULL DEFAULT 0 COMMENT '剩余号源',
    status          int      NOT NULL DEFAULT 1 COMMENT '状态 1正常 0停诊',
    create_time     datetime          DEFAULT NULL,
    update_time     datetime          DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_schedule_doctor_date_shift (doctor_id, work_date, shift),
    KEY idx_schedule_department_date (department_id, work_date),
    KEY idx_schedule_date (work_date)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='医生排班/号源';

-- 6. HIS 模拟的排班变动（停诊 / 加号）
CREATE TABLE IF NOT EXISTS his_schedule_change
(
    id            bigint      NOT NULL AUTO_INCREMENT COMMENT '主键',
    doctor_id     bigint      NOT NULL COMMENT '医生',
    department_id bigint      NOT NULL COMMENT '科室',
    change_type   varchar(8)  NOT NULL COMMENT 'stop-停诊 add-加号',
    work_date     date        NOT NULL COMMENT '变动日期',
    shift         varchar(8)           DEFAULT NULL COMMENT '班次 am/pm',
    reason        varchar(255)         DEFAULT NULL COMMENT '变动原因',
    create_time   datetime             DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_his_change_date (work_date),
    KEY idx_his_change_doctor (doctor_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='HIS排班变动';

-- 7. 问诊会话
CREATE TABLE IF NOT EXISTS consultation_session
(
    id           bigint      NOT NULL AUTO_INCREMENT COMMENT '主键',
    session_key  varchar(64) NOT NULL COMMENT '会话标识（= Agent thread_id）',
    patient_id   bigint      NOT NULL COMMENT '患者',
    title        varchar(128)         DEFAULT NULL COMMENT '会话标题',
    status       varchar(16) NOT NULL DEFAULT 'active' COMMENT '状态 active/closed',
    current_step varchar(64)          DEFAULT NULL COMMENT '当前步骤',
    summary      varchar(1000)        DEFAULT NULL COMMENT '会话摘要',
    create_time  datetime             DEFAULT NULL,
    update_time  datetime             DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_session_key (session_key),
    KEY idx_session_patient (patient_id),
    KEY idx_session_update_time (update_time)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='问诊会话';

-- 8. 会话消息
CREATE TABLE IF NOT EXISTS consultation_message
(
    id                    bigint      NOT NULL AUTO_INCREMENT COMMENT '主键',
    session_key           varchar(64) NOT NULL COMMENT '会话标识',
    role                  varchar(16) NOT NULL COMMENT '角色 user/assistant',
    content               text        NOT NULL COMMENT '消息内容',
    intent                varchar(32)          DEFAULT NULL COMMENT '意图',
    tool_calls_json       text                 DEFAULT NULL COMMENT '工具调用记录 JSON',
    retrieved_sources_json text                DEFAULT NULL COMMENT '检索来源 JSON',
    model_used            varchar(64)          DEFAULT NULL COMMENT '使用的模型',
    create_time           datetime             DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_message_session (session_key, id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='会话消息';

-- 9. 导诊结果
CREATE TABLE IF NOT EXISTS triage_record
(
    id                         bigint      NOT NULL AUTO_INCREMENT COMMENT '主键',
    session_key                varchar(64) NOT NULL COMMENT '会话标识',
    patient_id                 bigint               DEFAULT NULL COMMENT '患者',
    symptoms_json              text                 DEFAULT NULL COMMENT '症状信息 JSON',
    duration_text              varchar(64)          DEFAULT NULL COMMENT '持续时间',
    severity                   varchar(32)          DEFAULT NULL COMMENT '严重程度',
    red_flag                   tinyint      NOT NULL DEFAULT 0 COMMENT '危险信号 1是 0否',
    recommended_department_id  bigint               DEFAULT NULL COMMENT '推荐科室 id',
    recommended_department_name varchar(64)         DEFAULT NULL COMMENT '推荐科室名称',
    recommended_level          varchar(16)          DEFAULT NULL COMMENT 'elective/urgent/emergency',
    explanation                text                 DEFAULT NULL COMMENT '理由说明',
    model_used                 varchar(64)          DEFAULT NULL COMMENT '使用的模型',
    create_time                datetime             DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_triage_session (session_key, id),
    KEY idx_triage_department (recommended_department_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='导诊结果';

-- 10. 预约
CREATE TABLE IF NOT EXISTS appointment
(
    id               bigint      NOT NULL AUTO_INCREMENT COMMENT '主键',
    appointment_no   varchar(32) NOT NULL COMMENT '预约单号',
    patient_id       bigint      NOT NULL COMMENT '患者',
    session_key      varchar(64)          DEFAULT NULL COMMENT '来源会话',
    doctor_id        bigint      NOT NULL COMMENT '医生',
    department_id    bigint      NOT NULL COMMENT '科室',
    schedule_id      bigint      NOT NULL COMMENT '排班 id',
    appointment_date date        NOT NULL COMMENT '就诊日期',
    shift            varchar(8)           DEFAULT NULL COMMENT '班次',
    status           varchar(16) NOT NULL DEFAULT 'booked' COMMENT 'booked/cancelled/visited',
    create_time      datetime             DEFAULT NULL,
    update_time      datetime             DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_appointment_no (appointment_no),
    KEY idx_appointment_patient (patient_id),
    KEY idx_appointment_schedule (schedule_id),
    KEY idx_appointment_date (appointment_date)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='预约';

-- 11. 知识库文档
CREATE TABLE IF NOT EXISTS knowledge_doc
(
    id             bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
    title          varchar(200) NOT NULL COMMENT '标题',
    category       varchar(64)           DEFAULT NULL COMMENT '分类',
    content        text         NOT NULL COMMENT '正文',
    source         varchar(255)          DEFAULT NULL COMMENT '来源',
    status         varchar(16)  NOT NULL DEFAULT 'draft' COMMENT 'draft/published',
    milvus_indexed tinyint      NOT NULL DEFAULT 0 COMMENT '是否已写入 Milvus',
    create_time    datetime              DEFAULT NULL,
    update_time    datetime              DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_doc_status (status),
    KEY idx_doc_category (category)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='知识文档';

-- 12. 知识分片元数据
CREATE TABLE IF NOT EXISTS knowledge_chunk
(
    id          bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
    doc_id      bigint NOT NULL COMMENT '文档 id',
    chunk_index int    NOT NULL DEFAULT 0 COMMENT '分片序号',
    content     text            DEFAULT NULL COMMENT '分片内容',
    vector_id   varchar(64)     DEFAULT NULL COMMENT 'Milvus 向量主键',
    heading     varchar(200)    DEFAULT NULL COMMENT '小节标题',
    create_time datetime        DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_chunk_doc (doc_id, chunk_index)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='知识分片';

-- 13. 大模型配置
CREATE TABLE IF NOT EXISTS llm_model
(
    id           bigint      NOT NULL AUTO_INCREMENT COMMENT '主键',
    name         varchar(64) NOT NULL COMMENT '配置名称',
    provider     varchar(32) NOT NULL COMMENT 'dashscope/deepseek/openai',
    base_url     varchar(255)         DEFAULT NULL COMMENT 'base_url',
    api_key      varchar(255)         DEFAULT NULL COMMENT 'API Key',
    model_name   varchar(64) NOT NULL COMMENT '模型名',
    enabled      tinyint     NOT NULL DEFAULT 1 COMMENT '是否启用',
    priority     int         NOT NULL DEFAULT 100 COMMENT '优先级（越小越优先）',
    create_time  datetime             DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_model_enabled (enabled, priority)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='大模型配置';

-- 14. 可配置提示词
CREATE TABLE IF NOT EXISTS prompt_config
(
    id          bigint      NOT NULL AUTO_INCREMENT COMMENT '主键',
    config_key  varchar(64) NOT NULL COMMENT 'consult_system/triage/rag_answer',
    content     text        NOT NULL COMMENT '提示词内容',
    update_time datetime             DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_prompt_key (config_key)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='提示词配置';

-- 15. 审计日志
CREATE TABLE IF NOT EXISTS audit_log
(
    id          bigint      NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id     bigint               DEFAULT NULL COMMENT '操作人 id',
    user_type   varchar(16)          DEFAULT NULL COMMENT 'patient/employee',
    action      varchar(64)          DEFAULT NULL COMMENT '动作',
    target      varchar(128)         DEFAULT NULL COMMENT '操作对象',
    detail      text                 DEFAULT NULL COMMENT '详情',
    create_time datetime             DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_audit_user (user_id),
    KEY idx_audit_action (action),
    KEY idx_audit_create_time (create_time)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='审计日志';
