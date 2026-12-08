-- ============================================================
-- PostgreSQL 初始化脚本：多级费用报销审批的角色与 demo 用户
-- ------------------------------------------------------------
-- 归属模块：workflow-center（Camunda 8 流程中心）
-- 对应需求：docs/REQUIREMENTS.md  F-203（多级审批角色体系）
-- 对应设计：docs/workflow-design.md 第七章
--
-- 前置条件：已执行 sql/init-pg.sql 建好 ms_ds_user 库及 t_user/t_role/
--           t_permission/t_user_role/t_role_permission 四张 RBAC 表。
--
-- 执行方式：
--   psql -h 127.0.0.1 -U postgres -d ms_ds_user -f init-pg-multilevel-approval.sql
--
-- 设计要点：
--   1. 全部 INSERT 使用 ON CONFLICT DO NOTHING，脚本可重复执行（幂等）。
--   2. 新增 4 个审批角色 + 员工角色（employee），共 5 个角色码；
--      这些角色码与 BPMN 中 userTask 的 candidateGroups 完全一致。
--   3. demo 用户密码统一为 Demo@123456，采用 BCrypt cost=12 哈希，
--      与 service-user 的 BCryptPasswordEncoder(12) 匹配。
--   4. admin 角色自动获得全部权限（含新增的 expense:*），便于管理员通办。
-- ============================================================

\c ms_ds_user

-- ------------------------------------------------------------
-- 1. 新增角色
--    code 即为 Camunda candidateGroups / Sa-Token 角色码，勿随意改动
-- ------------------------------------------------------------
INSERT INTO t_role (code, name) VALUES
    ('employee',      '员工'),        -- 报销发起人
    ('team_lead',     '直属主管'),    -- 第 1 级审批
    ('dept_manager',  '部门经理'),    -- 第 2 级审批
    ('tech_director', '技术总监'),    -- 第 3 级审批
    ('ceo',           'CEO')          -- 第 4 级审批
ON CONFLICT (code) DO NOTHING;

-- ------------------------------------------------------------
-- 2. 新增权限
--    expense:apply  提交报销单
--    expense:approve 审批报销单（各级审批人共用）
-- ------------------------------------------------------------
INSERT INTO t_permission (code, name) VALUES
    ('expense:apply',   '提交费用报销'),
    ('expense:approve', '审批费用报销')
ON CONFLICT (code) DO NOTHING;

-- ------------------------------------------------------------
-- 3. 分配角色-权限
--    employee 只有申请权；四级审批人同时具备申请权与审批权；
--    admin 通过下面的 CROSS JOIN 自动获得全部权限。
-- ------------------------------------------------------------
-- 3.1 员工：仅可提交报销
INSERT INTO t_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM t_role r
JOIN t_permission p ON p.code = 'expense:apply'
WHERE r.code = 'employee'
ON CONFLICT DO NOTHING;

-- 3.2 四级审批人：既有审批权，也可自己发起报销
INSERT INTO t_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM t_role r
CROSS JOIN t_permission p
WHERE r.code IN ('team_lead', 'dept_manager', 'tech_director', 'ceo')
  AND p.code IN ('expense:apply', 'expense:approve')
ON CONFLICT DO NOTHING;

-- 3.3 管理员：获得全部权限（含新增的两项）
INSERT INTO t_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM t_role r
CROSS JOIN t_permission p
WHERE r.code = 'admin'
ON CONFLICT DO NOTHING;

-- ------------------------------------------------------------
-- 4. 创建 demo 用户
--    密码统一 Demo@123456，BCrypt(cost=12) 哈希：
--    $2b$12$7dv.ejcfJKn2V5BSJOSt9.jRKD9TA0cBPkAcFlNUtBngW33tXpweW
--
--    注意：t_user.username 有唯一约束，重复执行不会插入重复记录。
-- ------------------------------------------------------------
INSERT INTO t_user (username, password_hash, nickname, email, enabled, create_time)
VALUES
    ('demo_employee', '$2b$12$7dv.ejcfJKn2V5BSJOSt9.jRKD9TA0cBPkAcFlNUtBngW33tXpweW', '演示-员工',   'demo_employee@example.com', TRUE, NOW()),
    ('demo_lead',     '$2b$12$7dv.ejcfJKn2V5BSJOSt9.jRKD9TA0cBPkAcFlNUtBngW33tXpweW', '演示-主管',   'demo_lead@example.com',     TRUE, NOW()),
    ('demo_manager',  '$2b$12$7dv.ejcfJKn2V5BSJOSt9.jRKD9TA0cBPkAcFlNUtBngW33tXpweW', '演示-经理',   'demo_manager@example.com',  TRUE, NOW()),
    ('demo_director', '$2b$12$7dv.ejcfJKn2V5BSJOSt9.jRKD9TA0cBPkAcFlNUtBngW33tXpweW', '演示-总监',   'demo_director@example.com', TRUE, NOW()),
    ('demo_ceo',      '$2b$12$7dv.ejcfJKn2V5BSJOSt9.jRKD9TA0cBPkAcFlNUtBngW33tXpweW', '演示-CEO',    'demo_ceo@example.com',      TRUE, NOW())
ON CONFLICT (username) DO NOTHING;

-- ------------------------------------------------------------
-- 5. 绑定用户-角色
--    每个 demo 用户绑定一个审批角色；角色码与 BPMN candidateGroups 对应。
-- ------------------------------------------------------------
INSERT INTO t_user_role (user_id, role_id)
SELECT u.id, r.id
FROM t_user u
JOIN t_role r ON r.code = 'employee'
WHERE u.username = 'demo_employee'
ON CONFLICT DO NOTHING;

INSERT INTO t_user_role (user_id, role_id)
SELECT u.id, r.id
FROM t_user u
JOIN t_role r ON r.code = 'team_lead'
WHERE u.username = 'demo_lead'
ON CONFLICT DO NOTHING;

INSERT INTO t_user_role (user_id, role_id)
SELECT u.id, r.id
FROM t_user u
JOIN t_role r ON r.code = 'dept_manager'
WHERE u.username = 'demo_manager'
ON CONFLICT DO NOTHING;

INSERT INTO t_user_role (user_id, role_id)
SELECT u.id, r.id
FROM t_user u
JOIN t_role r ON r.code = 'tech_director'
WHERE u.username = 'demo_director'
ON CONFLICT DO NOTHING;

INSERT INTO t_user_role (user_id, role_id)
SELECT u.id, r.id
FROM t_user u
JOIN t_role r ON r.code = 'ceo'
WHERE u.username = 'demo_ceo'
ON CONFLICT DO NOTHING;

-- ------------------------------------------------------------
-- 6. 验证查询（可选，执行后应看到 5 个角色、2 个权限、5 个用户）
-- ------------------------------------------------------------
-- SELECT r.code, r.name, COUNT(DISTINCT u.id) AS user_count
-- FROM t_role r
-- LEFT JOIN t_user_role ur ON ur.role_id = r.id
-- LEFT JOIN t_user u ON u.id = ur.user_id
-- WHERE r.code IN ('employee','team_lead','dept_manager','tech_director','ceo')
-- GROUP BY r.code, r.name ORDER BY r.code;
