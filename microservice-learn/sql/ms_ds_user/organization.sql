-- ============================================================
-- 组织架构与人员查询功能初始化脚本（service-user，对应需求 F-110 / F-111）
--
-- 设计要点：
--   1. 组织表 t_org 用 parent_id 表达任意层级树，type 为自由字符串（分公司/部门/小组等，不写死枚举）；
--   2. t_user_org 为纯多对多关联，一个员工可属于多个组织，不区分主次；
--   3. t_user 增加 employee_no / phone / address，员工号唯一且可空以兼容存量账号；
--   4. 新增权限码并授予 admin（org:list/create/update/delete、org:member:read、user:search）。
--
-- 执行：mysql -uroot -p < sql/ms_ds_user/organization.sql
-- 幂等：全部使用 CREATE TABLE IF NOT EXISTS / ADD COLUMN 判断 / ON DUPLICATE KEY UPDATE。
-- ============================================================

USE ms_ds_user;

-- ------------------------------------------------------------
-- 1) 组织表 t_org
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS t_org (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    name        VARCHAR(128) NOT NULL COMMENT '组织名称',
    type        VARCHAR(64)           DEFAULT NULL COMMENT '组织类型（分公司/部门/小组等，自由字符串不写死）',
    parent_id   BIGINT       NOT NULL DEFAULT 0 COMMENT '父组织ID，0表示根组织',
    sort_order  INT          NOT NULL DEFAULT 0 COMMENT '同级排序（升序）',
    enabled     TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否启用：1=启用，0=停用',
    create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_org_parent_id (parent_id),
    KEY idx_org_type (type)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COMMENT = '组织架构表（任意层级，parent_id 表达父子关系）';

-- ------------------------------------------------------------
-- 2) 用户-组织关联表 t_user_org（多对多，不区分主次）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS t_user_org (
    user_id     BIGINT   NOT NULL COMMENT '用户ID（关联 t_user.id）',
    org_id      BIGINT   NOT NULL COMMENT '组织ID（关联 t_org.id）',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '关联时间',
    PRIMARY KEY (user_id, org_id),
    KEY idx_user_org_org_id (org_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COMMENT = '用户-组织多对多关联表（一人可属多组织）';

-- ------------------------------------------------------------
-- 3) t_user 扩展字段（员工号 / 电话 / 地址）
--    MySQL 8.0 不支持 ADD COLUMN IF NOT EXISTS，用 information_schema 判断实现幂等
-- ------------------------------------------------------------
SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = 'ms_ds_user' AND TABLE_NAME = 't_user' AND COLUMN_NAME = 'employee_no');
SET @sql := IF(@col_exists = 0,
    'ALTER TABLE t_user ADD COLUMN employee_no VARCHAR(64) DEFAULT NULL COMMENT ''员工号（唯一，可空）'' AFTER email',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @idx_exists := (SELECT COUNT(*) FROM information_schema.STATISTICS
                    WHERE TABLE_SCHEMA = 'ms_ds_user' AND TABLE_NAME = 't_user' AND INDEX_NAME = 'uk_employee_no');
SET @sql := IF(@idx_exists = 0,
    'ALTER TABLE t_user ADD UNIQUE KEY uk_employee_no (employee_no)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = 'ms_ds_user' AND TABLE_NAME = 't_user' AND COLUMN_NAME = 'phone');
SET @sql := IF(@col_exists = 0,
    'ALTER TABLE t_user ADD COLUMN phone VARCHAR(32) DEFAULT NULL COMMENT ''联系电话'' AFTER employee_no',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*) FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = 'ms_ds_user' AND TABLE_NAME = 't_user' AND COLUMN_NAME = 'address');
SET @sql := IF(@col_exists = 0,
    'ALTER TABLE t_user ADD COLUMN address VARCHAR(255) DEFAULT NULL COMMENT ''地址'' AFTER phone',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 4) 新增权限码并授予 admin
-- ------------------------------------------------------------
INSERT INTO t_permission (code, name) VALUES
    ('org:list',         '查询组织架构'),
    ('org:create',       '创建组织'),
    ('org:update',       '更新组织'),
    ('org:delete',       '删除组织'),
    ('org:member:read',  '查询组织成员'),
    ('user:search',      '多条件查询人员')
ON DUPLICATE KEY UPDATE name = VALUES(name);

INSERT INTO t_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM t_role r
JOIN t_permission p ON p.code IN ('org:list','org:create','org:update','org:delete','org:member:read','user:search')
WHERE r.code = 'admin'
ON DUPLICATE KEY UPDATE role_id = VALUES(role_id);

-- ------------------------------------------------------------
-- 5) 示例组织数据（幂等，便于本地调试）
--    层级：总公司(root) → 技术分公司 → 研发部 / 运维部
--    说明：这些只是演示数据，type 字段为自由字符串，业务可创建任意类型层级
-- ------------------------------------------------------------
INSERT INTO t_org (id, name, type, parent_id, sort_order) VALUES
    (1, '总公司',     '公司',   0, 0),
    (2, '技术分公司', '分公司', 1, 0),
    (3, '研发部',     '部门',   2, 0),
    (4, '运维部',     '部门',   2, 1),
    (5, '华东分公司', '分公司', 1, 1)
ON DUPLICATE KEY UPDATE name = VALUES(name), type = VALUES(type), parent_id = VALUES(parent_id);

-- AUTO_INCREMENT 需跳过已占用的示例 ID，避免后续新建组织主键冲突
ALTER TABLE t_org AUTO_INCREMENT = 100;
