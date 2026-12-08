# 组织架构与人员查询设计文档

> **职责**：本文记录"怎么做 / 为什么这么设计"。功能点清单与验收标准见 `REQUIREMENTS.md`（F-110 / F-111），接入用法见 `service-user/README.md`。
>
> **最后更新**：2026-12-08

---

## 一、需求背景与目标

`service-user` 原有的 `t_user` 仅有账号字段（username / nickname / email / enabled），无法表达：

1. **组织架构**：员工所属的分公司、部门、小组等层级关系；
2. **一人多组织**：同一员工可同时属于多个组织（如兼岗）；
3. **多维人员检索**：按员工号、姓名、电话、地址查询，以及按组织查成员（含/不含子级）。

本次设计目标：以最小表结构支撑任意层级组织树、多对多成员关系、灵活查询，并与现有 RBAC 体系兼容。

---

## 二、技术选型与理由

### 2.1 组织树：`parent_id` + 递归 CTE

| 方案 | 优点 | 缺点 | 选择 |
|---|---|---|---|
| parent_id + 递归 CTE | 表结构简单、层级无限、无冗余 | 深树查询性能略低 | ✅ 采用 |
| parent_id + path 字段 | 前缀查询快 | 路径需维护、有冗余 | 否 |
| 闭包表 | 查询最快 | 表结构复杂、写入维护成本高 | 否 |

MySQL 8.0 支持 `WITH RECURSIVE`，本项目 MySQL 版本为 8.0.46，可直接用递归 CTE 查子孙组织，无需冗余字段。

### 2.2 员工信息：扩展 `t_user`

在 `t_user` 增加 `employee_no`（唯一，可空）、`phone`、`address` 三列。理由：员工基本信息仍归属用户主表，1:1 关系无需额外 JOIN；员工号可空以兼容存量账号（存量数据无员工号）。

### 2.3 多组织关系：`t_user_org` 纯多对多

```
t_user (1) ────< t_user_org >──── (1) t_org
```

`PRIMARY KEY (user_id, org_id)` 保证不重复关联。不设 `is_primary` 主组织标记（需求明确不区分主次）。

### 2.4 权限与内部调用放行

- 管理端：新增 `org:create` / `org:update` / `org:delete` / `org:list` / `org:member:read` / `user:search` 权限码，授予 `admin`。
- 内部 Feign 调用：新增 `X-Internal-Call` 请求头校验。请求头值需匹配配置 `internal-call.token`（默认值仅本地/测试用，生产须由环境变量注入）。
- 实现：`SecurityConfig` 的 SaInterceptor 路由中，对查询类接口判断内部标识头——命中则跳过登录校验；否则走正常 `StpUtil.checkLogin()`。方法级 `@SaCheckPermission` 仅对管理端生效（内部调用通过时跳过权限注解——通过 Sa-Token 的"内部调用上下文"或接口分层实现，见 4.3）。

---

## 三、数据模型

### 3.1 `t_org` 组织表

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT AUTO_INCREMENT | 主键 |
| name | VARCHAR(128) | 组织名称 |
| type | VARCHAR(64) | 组织类型（分公司/部门/小组等，自由字符串，不写死枚举） |
| parent_id | BIGINT | 父组织 ID，0 表示根 |
| sort_order | INT | 同级排序 |
| enabled | TINYINT(1) | 是否启用 |
| create_time / update_time | DATETIME | 时间戳 |

索引：`idx_parent_id`（按父查子）、`idx_type`（按类型筛）。

### 3.2 `t_user_org` 用户-组织关联表

| 字段 | 类型 | 说明 |
|---|---|---|
| user_id | BIGINT | 用户 ID |
| org_id | BIGINT | 组织 ID |
| create_time | DATETIME | 关联时间 |

主键 `(user_id, org_id)`；索引 `idx_org_id`（按组织查成员）。

### 3.3 `t_user` 扩展字段

| 字段 | 类型 | 说明 |
|---|---|---|
| employee_no | VARCHAR(64) | 员工号，唯一，可空 |
| phone | VARCHAR(32) | 电话 |
| address | VARCHAR(255) | 地址 |

### 3.4 递归查询示例

```sql
-- 查组织 orgId 及其所有子孙组织 ID
WITH RECURSIVE org_tree(id) AS (
    SELECT id FROM t_org WHERE id = #{orgId} AND enabled = 1
    UNION ALL
    SELECT o.id FROM t_org o
    JOIN org_tree t ON o.parent_id = t.id
    WHERE o.enabled = 1
)
SELECT id FROM org_tree;
```

"含子级成员"查询：上述 CTE 结果 JOIN `t_user_org` 再 JOIN `t_user`，`DISTINCT` 去重。

---

## 四、接口设计约定

### 4.1 组织架构（路径前缀 `/api/user/org`）

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| POST | `/api/user/org` | 创建组织（parentId=0 为根） | `org:create` |
| GET | `/api/user/org/tree` | 完整组织树 | `org:list` |
| GET | `/api/user/org/{id}` | 组织详情 + 直属子级 | `org:list` |
| PUT | `/api/user/org/{id}` | 更新组织 | `org:update` |
| DELETE | `/api/user/org/{id}` | 删除组织（非空拒绝） | `org:delete` |

### 4.2 人员查询（路径前缀 `/api/user/search`）

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| GET | `/api/user/search?employeeNo=&name=&phone=&address=` | 多条件组合查询 | `user:search` |
| GET | `/api/user/search/by-org/{orgId}?includeChildren=false` | 按组织查成员 | `org:member:read` |

### 4.3 内部调用放行机制

内部服务调用查询接口时携带请求头：

```
X-Internal-Call: <internal-call.token>
```

`SecurityConfig` 在 SaInterceptor 路由判断中：若请求头 token 匹配配置值，则返回 `true` 跳过登录；管理端请求仍走 `StpUtil.checkLogin()`。方法级权限注解通过 Sa-Token 的 `@SaCheckPermission` 实现，内部放行时设置 Sa-Token 的"跳过检查"上下文（`SaHolder` 或自定义注解切面）以跳过权限校验——具体以代码注释说明。

> 注意：`internal-call.token` 默认值为 `dev-internal-call-token`，仅用于本地/测试；生产必须通过环境变量 `INTERNAL_CALL_TOKEN` 覆盖。

---

## 五、关键实现约束

1. **组织类型不写死**：`type` 为自由字符串，代码中不得用枚举限定"分公司/部门"；
2. **循环父子检测**：更新组织父级时必须防止形成环（A→B→A）；
3. **删除保护**：存在子组织或成员时拒绝删除，返回明确业务错误；
4. **SQL 幂等**：`sql/ms_ds_user/organization.sql` 使用 `CREATE TABLE IF NOT EXISTS` 与 `INSERT ... ON DUPLICATE KEY UPDATE`；
5. **测试**：新增 H2 集成测试覆盖组织树 CRUD、多人多组织、按组织查同级/含子级、内部调用放行；
6. **历史遗留修正**：`UserMapper.insertUserRole` 的 `ON CONFLICT DO NOTHING` 是 PostgreSQL 语法，MySQL 下应改为 `INSERT IGNORE`。

---

## 六、变更记录

| 日期 | 变更摘要 | 关联提交 |
|---|---|---|
| 2026-12-08 | 建立设计文档；确定 parent_id + 递归 CTE 组织树、t_user 扩展、t_user_org 多对多、RBAC + 内部标识头放行方案 | 本次 |
