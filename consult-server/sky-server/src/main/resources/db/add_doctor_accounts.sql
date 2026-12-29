-- ============================================================
-- 给每个医生补一个员工账号（可重复执行，不清表、不动业务数据）
--
-- 背景：原来 data.sql 里 10 个医生只有 1 个有账号（doctor.employee_id 只有王强那一行有值），
--       其余 9 个医生根本登不进后台。这个脚本补齐账号并建立双向对应关系。
--
-- 命名约定：用户名 = doctor + 两位医生 id（doctor01 ↔ doctor.id=1）
--   doctor01 张伟(内科)      doctor06 刘洋(心内科)
--   doctor02 李静(内科)      doctor07 孙鹏(骨科)
--   doctor03 王强(呼吸内科)  doctor08 周慧(儿科)
--   doctor04 赵敏(呼吸内科)  doctor09 吴丹(皮肤科)
--   doctor05 陈立(消化内科)  doctor10 郑浩(急诊科)
-- 注意：王强原来的账号叫 doctor01，本脚本会按上面的约定把它规范成 doctor03。
--
-- 密码统一 123456（加盐 MD5：md5("consult$" + 明文) = f0ccb8c923fc40b2abf7f70dd7b6dfa0）
--
-- 执行：
--   & $mysql -uroot -p --default-character-set=utf8mb4 -D consult_db `
--       -e "source consult-server/sky-server/src/main/resources/db/add_doctor_accounts.sql"
-- ============================================================

-- 1) 已存在且已关联医生档案的 doctor 账号，用户名规范成 doctorNN（如 doctor01 王强 → doctor03）
UPDATE employee e
    JOIN doctor d ON d.employee_id = e.id
SET e.username = CONCAT('doctor', LPAD(d.id, 2, '0')),
    e.name     = d.name,
    e.role     = 'doctor'
WHERE e.role = 'doctor';

-- 2) 给还没有账号的医生补建账号
--    （NOT EXISTS 里套一层派生表，否则 MySQL 会报 1093 不能在子查询里引用被插入的表）
INSERT INTO employee (username, password, name, phone, sex, id_number, role, status,
                      create_time, update_time, create_user, update_user)
SELECT CONCAT('doctor', LPAD(d.id, 2, '0')),
       'f0ccb8c923fc40b2abf7f70dd7b6dfa0',
       d.name,
       CONCAT('139000000', LPAD(d.id + 1, 2, '0')),
       NULL,
       NULL,
       'doctor',
       1, NOW(), NOW(), 1, 1
FROM doctor d
WHERE NOT EXISTS (SELECT 1
                  FROM (SELECT username FROM employee) e
                  WHERE e.username = CONCAT('doctor', LPAD(d.id, 2, '0')));

-- 3) 回填 doctor.employee_id，建立医生档案 ↔ 员工账号的对应
UPDATE doctor d
    JOIN employee e ON e.username = CONCAT('doctor', LPAD(d.id, 2, '0'))
SET d.employee_id = e.id
WHERE d.employee_id IS NULL OR d.employee_id <> e.id;

-- 4) 自查（应看到 11 行：admin + doctor01..doctor10，且每个医生的 employee_id 都不为空）
SELECT e.id, e.username, e.name, e.role, d.id AS doctor_id, d.department_id
FROM employee e
         LEFT JOIN doctor d ON d.employee_id = e.id
ORDER BY e.id;

SELECT COUNT(*) AS total_doctors,
       SUM(employee_id IS NULL) AS doctors_without_account
FROM doctor;
