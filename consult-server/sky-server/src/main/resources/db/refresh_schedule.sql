-- ============================================================
-- 排班刷新脚本（只操作 doctor_schedule 表，可重复执行）
--
-- 用途：
--   演示数据里的排班日期是相对 CURDATE() 生成的，时间久了会全部过期，
--   导致“当天/近 7 天”没有可选号源。本脚本用于随时把排班刷新到可用状态：
--     1）先删除 work_date < CURDATE() 的历史排班；
--     2）再为近 7 天（CURDATE() 到 CURDATE() + 6）补齐缺失的
--        「医生 × 日期 × am/pm」排班，total_quota = 20、remaining_quota = 20、status = 1。
--
-- 可重复执行：
--   补齐使用 INSERT IGNORE，依赖 doctor_schedule 上的唯一键
--   uk_schedule_doctor_date_shift (doctor_id, work_date, shift)：
--   已存在的排班不会被覆盖，因此不会破坏已有排班上的预约与剩余号源。
--
-- 注意：
--   第 1 步删除历史排班时，过去的 appointment 记录仍会保留（其 schedule_id 指向已删除的排班行），
--   如需完整的演示数据可重新执行 data.sql（会 TRUNCATE 全部表）。
--
-- 执行方式（任选其一）：
--   命令行：mysql -h127.0.0.1 -P3306 -uroot -p consult_db < refresh_schedule.sql
--   Navicat / DataGrip / MySQL Workbench：打开本文件后直接执行
--   IDEA Database 控制台：粘贴全部语句执行
-- ============================================================

USE consult_db;

SET NAMES utf8mb4;

-- ---------------- 1、删除已过期的历史排班 ----------------
DELETE FROM doctor_schedule WHERE work_date < CURDATE();

-- ---------------- 2、补齐近 7 天缺失的排班 ----------------
-- 日期辅助表写法与 data.sql 保持一致（0 ~ 6 共 7 天）
INSERT IGNORE INTO doctor_schedule (doctor_id, department_id, work_date, shift, start_time, end_time,
                                    total_quota, remaining_quota, status, create_time, update_time)
SELECT d.id,
       d.department_id,
       DATE_ADD(CURDATE(), INTERVAL n.n DAY),
       s.shift,
       s.start_time,
       s.end_time,
       20,
       20,
       1,
       NOW(),
       NOW()
FROM doctor d
         JOIN (SELECT 0 AS n
               UNION ALL SELECT 1
               UNION ALL SELECT 2
               UNION ALL SELECT 3
               UNION ALL SELECT 4
               UNION ALL SELECT 5
               UNION ALL SELECT 6) n
         JOIN (SELECT 'am' AS shift, '08:00:00' AS start_time, '12:00:00' AS end_time
               UNION ALL
               SELECT 'pm', '13:30:00', '17:00:00') s
WHERE d.status = 1;

-- ---------------- 执行结果自查（可选，需要时手工执行） ----------------
-- 已过期排班数（删除后应为 0）：
--   SELECT COUNT(1) AS expired_count FROM doctor_schedule WHERE work_date < CURDATE();
-- 近 7 天排班条数（正常情况下应为 医生数 × 7 × 2）：
--   SELECT COUNT(1) AS recent_count FROM doctor_schedule WHERE work_date >= CURDATE();
-- 近 7 天每天每班次的排班条数（用于发现缺失的医生/班次组合）：
--   SELECT work_date, shift, COUNT(1) AS cnt FROM doctor_schedule
--   WHERE work_date >= CURDATE() GROUP BY work_date, shift ORDER BY work_date, shift;
