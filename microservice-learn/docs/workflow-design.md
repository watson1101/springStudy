# 工作流中心设计文档

> 项目：microservice-learn（Spring Cloud Alibaba 微服务学习项目）
> 对应需求：`docs/REQUIREMENTS.md` 中的 F-201 / F-202 / F-303
> 设计日期：2026-12-03
> 实现模块：`workflow-center/`
> 接入说明：见 `workflow-center/README.md`（curl 示例、配置表、排错）

---

## 一、设计目标与约束

| 目标 | 说明 |
|---|---|
| 跨服务流程编排能力 | 能演示「一个流程串起多个微服务」的编排场景，而不只是单服务内的审批 |
| 与存量模块共存 | 已有 `flowable-service`（Flowable 7）保持不动，新旧两套互不影响 |
| 学习成本可控 | 本地一键启动引擎；不要求 SaaS 账号；不引入需要长期维护的中间件 |
| 工程约定一致 | 复用 `common` 的 `Result` / `BizException`、Sa-Token 鉴权、Nacos 注册、Gateway 路由 |

约束：JDK 17 + Spring Boot 4.0.0 + Maven ≥ 3.6.3；Camunda Java 客户端必须与 Spring Boot 4 兼容。

---

## 二、技术选型：Camunda 8 还是 Camunda 7

这是本模块最关键的选型决策，记录结论与依据，避免后续反复讨论。

### 2.1 结论

**新建的 `workflow-center` 采用 Camunda 8（Zeebe 引擎）；存量 `flowable-service` 保持 Flowable 7 不变，两者并存。**

### 2.2 依据

| 维度 | Camunda 7 / Flowable（嵌入式） | Camunda 8（Zeebe，分布式） |
|---|---|---|
| 架构 | 引擎以 JAR 嵌入业务服务，流程状态存关系库 | 独立 Broker 集群 + gRPC，Job Worker 拉任务 |
| 事务 | 业务数据与流程状态同库同事务，一致性简单 | 业务与引擎分离提交，需自行保证最终一致 |
| 扩展性 | 垂直扩展，多实例共享库存在锁竞争 | 分区 + 副本，水平扩展，高吞吐 |
| 运维 | 低：一个服务 + 一个数据库 | 高：需运行 Broker / 二级存储，或购买 SaaS |
| 生命周期（2026 现状） | Camunda 7 **社区版已于 2025-10 停止维护**（最后版本 7.24，仓库归档）；企业版支持至 2030-04 | 官方主推方向，新功能持续投入 |
| 许可 | Apache 2.0（社区版） | Camunda License 1.0（非 OSI 开源），生产使用需注意许可边界 |
| 适配本项目的点 | 适合「单服务内嵌审批 + 本地事务」 | 适合「跨服务编排 + Worker 解耦」，正是本模块的学习目标 |

综合判断：
- 「一般微服务建议用 Camunda 7」的说法，本质是针对**单服务内嵌流程、规避分布式引擎运维成本**的场景，并非技术上更适合微服务编排；
- 该项目定位是学习微服务，已有一个嵌入式引擎（Flowable 7）作为对照，再用 Camunda 8 补齐「跨服务编排」这一课，形成完整对比；
- Camunda 7 社区版已停更，新模块不应再以它为基础。

### 2.3 版本组合

| 组件 | 版本 | 说明 |
|---|---|---|
| Camunda 引擎（本地） | `camunda/camunda:8.10.13` | 一体镜像，含 Zeebe + Operate + Tasklist；Compose 中可用 `CAMUNDA_VERSION` 覆盖 |
| Camunda Java 客户端 | `io.camunda:camunda-spring-boot-4-starter:8.9.28` | 适配 Spring Boot 4.0.x；8.9 客户端对 8.10 引擎向前兼容 |
| HTTP 客户端 | `httpclient5 5.6.5` | **必须显式覆盖**：Spring Boot 4.0.0 默认管理的 5.5.1 与 Camunda 8.9 不兼容，启动报 `NoSuchMethodError` |

**8.9 客户端 + 8.10 引擎的实测兼容约束（2026-12-14 端到端验证得出）**：

1. **分页限制**：调用流程定义搜索时，`isLatestVersion(true)` 过滤与 `from` 偏移量分页不能混用，否则引擎返回 `400 INVALID_ARGUMENT: When using isLatestVersion filter, pagination is limited to forward pagination using 'after' and 'limit'`。实现上带该过滤时只设置 `limit`（见 `ProcessDefinitionService.list()`）。
2. **User Task 建模**：BPMN 中的 User Task 必须包含 `<zeebe:userTask/>` 扩展元素才是原生用户任务，才能被 User Task 查询/认领/完成 API 及 Tasklist 管理；缺少该元素会退化为 job-worker 类型（`io.camunda.zeebe:userTask` job），任务中心查不到任何待办。两个示例 BPMN 均已补齐。
3. **审计日志**：8.10 轻量一体镜像虽默认 `camunda.data.audit-log.enabled=true`，但 RDBMS 二级存储未实际落库，`/v2/audit-logs/search` 为空；审批留痕接口暂不可用，不影响流程流转，需额外配置审计 exporter 才能启用。
4. **容器重启策略**：本地学习环境 Compose 引擎 `restart: "no"`，异常退出后需人工恢复，避免无限重启掩盖问题。

---

## 三、总体架构

```
                     ┌──────────────────────────────┐
   前端(ss-vue) ───▶ │  Gateway 8000                │
                     │  /api/workflow/**            │
                     └──────────────┬───────────────┘
                                    │ lb://workflow-center
                     ┌──────────────▼───────────────┐
                     │  workflow-center 8010        │
                     │  ├─ Web 层（3 个 Controller） │
                     │  ├─ Service 层（3 类服务）     │
                     │  ├─ @Deployment 自动部署 BPMN │
                     │  └─ DemoJobWorker 自动任务    │
                     └───────┬───────────────┬──────┘
                   gRPC 26500│               │REST 8080
                     ┌───────▼───────────────┴──────┐
                     │  Camunda 8 本地引擎          │
                     │  Zeebe + Operate + Tasklist  │
                     │  二级存储 H2（数据卷持久化）   │
                     └──────────────────────────────┘
```

关键设计点：

1. **命令与查询分离客户端调用**：部署 / 发起 / 完成任务走 gRPC（26500），定义 / 实例 / 任务搜索走 REST（8080）。两个地址都必须带 `http://` 前缀，否则客户端抛 `NullPointerException: target`。
2. **自动部署**：启动类用 `@Deployment(resources = {"bpmn/leave-approval.bpmn"})` 部署示例流程；新增流程只需追加资源路径。
3. **鉴权边界**：`/api/**` 由 Sa-Token 拦截，`local` profile 关闭；与工程其它服务保持一致。
4. **配置分层**：`application.yml` 放主配置；Nacos 配置导入移至 `application-dev.yml`，避免本地误连；`application-local.yml` 关闭 Nacos 与鉴权。

---

## 四、API 设计

网关路由：`/api/workflow/** → lb://workflow-center`。统一返回 `Result`（`{code, message, data}`）。

### 4.1 分组

| 分组 | 前缀 | 职责 |
|---|---|---|
| 流程定义 | `/api/workflow/definitions` | 部署、列表、详情、XML 查看 |
| 流程实例 | `/api/workflow/instances` | 发起、查询、详情、变量读写、取消 |
| 任务中心 | `/api/workflow/tasks` | 待办列表、详情、认领 / 转派、完成、审批留痕 |

### 4.2 关键设计约定

- **发起流程传 `processDefinitionId`**（BPMN 文件中的 process id），不传内部 key。业务 ID 字段在 Camunda 8.9 客户端为 `businessId`（旧版叫 `businessKey`）。
- **完成审批**通过 `variables` 传递 `approved` / `comment`，同时用 `action`（`approve` / `reject`）写入审计日志，实现审批留痕。
- **任务转派**若任务已有办理人，必须传 `allowOverride: true`，否则 400。
- **查询延迟**：Camunda 查询走二级存储，部署 / 发起后秒级延迟，立即查可能为空——这是引擎特性，不是 bug。
- **前端精度**：Camunda 的 key 是 64 位整数，超过 JS `2^53` 会丢精度。学习项目数据量小通常不触发；生产接入需后端把 key 序列化为字符串（对应需求 F-303 的约束）。

详细接口清单与 curl 示例见 `workflow-center/README.md` 第 5 节，本文不重复。

---

## 五、示例流程设计

`bpmn/leave-approval.bpmn`：

```
提交申请（StartEvent）
      ↓
部门经理审批 —— User Task，assignee = manager
      ↓
归档申请   —— Service Task，type = archiveLeaveRequest
      ↓
结束（EndEvent）
```

设计意图：
- User Task 演示人工审批与任务中心 API 的联动；
- Service Task 演示 `@JobWorker` 自动任务，体现「Worker 与引擎解耦、可独立扩容」；
- 审批结果 `approved` 作为流程变量驱动后续节点，演示变量传递。

---

## 六、新增流程 / Worker 的扩展约定

1. 用 Camunda Desktop Modeler 建模，BPMN 保存到 `src/main/resources/bpmn/`；
2. 在启动类 `@Deployment(resources = {...})` 数组中加入新文件；
3. 人工节点用 User Task，并在 `zeebe:assignmentDefinition` 指定 `assignee` 或 `candidateGroups`；
4. 自动节点用 Service Task，`zeebe:taskDefinition type="yourTaskType"`；
5. Worker 用 `@JobWorker(type = "...")`，参数用 `@Variable` 映射；默认 `autoComplete=true`，方法返回即完成 Job；需手动控制时设 `false` 并调用 `CamundaClient`；
6. 新增需求条目时同步更新 `docs/REQUIREMENTS.md`（做什么），本文只记录设计层面的约束。

---

## 七、多级费用报销审批设计（F-203 / F-204）

### 7.1 角色模型（对齐用户模块 RBAC）

在现有 `t_role` / `t_permission` / `t_user_role` / `t_role_permission` 四表模型上扩充，不引入新表：

| 角色 code | 名称 | 审批层级 | 新增权限 |
|---|---|---|---|
| `employee` | 员工 | 发起人 | `expense:apply` |
| `team_lead` | 直属主管 | 第 1 级 | `expense:approve` |
| `dept_manager` | 部门经理 | 第 2 级 | `expense:approve` |
| `tech_director` | 技术总监 | 第 3 级 | `expense:approve` |
| `ceo` | CEO | 第 4 级 | `expense:approve` |

- `admin` 保留全部权限（含新增的 `expense:*`），便于管理。
- demo 用户按角色各建 1 个，统一初始密码，便于本地联调。
- 初始化脚本为 `sql/init-pg-multilevel-approval.sql`，使用 `ON CONFLICT DO NOTHING` 保证幂等。

### 7.2 金额分级与 BPMN 结构

流程定义 key：`expense-approval`。

```
StartEvent（提交报销单，变量 amount / applicant / reason）
      ↓
┌─────────────────────────────────────────────┐
│ 排他网关：按 amount 决定审批深度                │
│  ≤1000        → 主管审批                       │
│  1000~5000    → 主管 → 经理                    │
│  5000~20000   → 主管 → 经理 → 总监              │
│  >20000       → 主管 → 经理 → 总监 → CEO        │
└─────────────────────────────────────────────┘
      ↓（逐级 User Task，candidateGroups = 角色 code）
                    ↓
             排他网关：approved == true ?
              ↙ 是                  否 ↘
       归档 Service Task        EndEvent（驳回）
       (type=archiveExpense)
              ↓
        EndEvent（通过）
```

关键设计点：

1. **条件分级用排他网关（Exclusive Gateway）**：每级审批后判断 `amount` 阈值与 `approved` 变量，决定是否继续升级。阈值写在 BPMN 表达式中，便于理解与修改。
2. **角色分派用 candidateGroups**：User Task 的 `zeebe:candidateGroups` 填角色 code（`team_lead` / `dept_manager` / `tech_director` / `ceo`）。审批人通过任务认领接口领取任务，天然支持"一组人共享待办"。
3. **驳回路径**：任一节点 `approved=false` 时走驳回终点；通过则继续判断是否需要升级。
4. **自动归档**：所有级别通过后，Service Task `archiveExpense` 由 `DemoJobWorker`（或新增专用 Worker）处理。
5. **与现有流程并存**：`leave-approval.bpmn` 保持不动；启动类 `@Deployment` 资源数组追加新流程文件。

### 7.3 与用户模块的边界

- 本模块**不直接查询用户库**：审批人身份通过 `candidateGroups` 角色码表达，由调用方（前端 / 其它服务）根据 Sa-Token 返回的角色决定谁能认领。
- `workflow-center` 的 Sa-Token 拦截器只做"是否登录"校验，不做角色校验；角色匹配交给 Camunda 的 candidateGroups 机制与前端过滤。
- 这样设计的理由：避免工作流服务与用户服务强耦合，符合微服务"服务自治"原则；代价是需要前端配合按角色过滤待办。

---

## 八、已知限制与后续演进

| 限制 | 说明 | 后续方向 |
|---|---|---|
| 引擎未纳入 K8s | 当前仅本地 Compose 运行 | 对应需求 F-007，后续把引擎纳入 K8s 清单 |
| 未接入 SaaS | 配置项保留，未实测 | 需要时切换 `camunda.client.mode=saas` |
| 无中国式审批能力 | 会签 / 加签 / 退回 / 代理未实现 | 属平台层能力，非当前学习范围 |
| 前端页面未做 | 后端 API 已完成，前端未接入 | 对应需求 F-303 |
| 事件 / 消息编排未演示 | 当前仅顺序流程 | 可新增消息中间事件示例，演示跨服务事件驱动 |
| 审批人角色写死在 BPMN | 组织变更需改 BPMN 并重新部署 | 可改为从用户服务动态查询审批人 |
| 金额阈值写在 BPMN | 调阈值需改流程定义 | 可改为流程变量由发起方传入 |

---

## 九、数据卷权限与一次性初始化容器（camunda-data-init）

> 本章解释一个常见困惑：`docker ps -a` 中为何总有一个处于 `Exited(0)` 的容器。这是**设计如此**，不是残留垃圾，请勿删除。

### 9.1 现象

用 `workflow-center/docker-compose.yml` 启动引擎后，执行 `docker ps -a` 会看到两个基于 `camunda/camunda:8.10.13` 的容器：

| 容器 | 状态 | 角色 |
|---|---|---|
| `workflow-camunda` | Up (healthy) | 主引擎（Zeebe + Operate + Tasklist） |
| `workflow-center-camunda-data-init-1` | **Exited (0)** | 一次性数据目录初始化容器 |

注意：**镜像只有一个**（`camunda/camunda:8.10.13`），两个容器共用它；停止的是**容器**而非镜像，不存在"重复镜像"。

### 9.2 为什么需要它

根因是「安全要求」与「卷权限」的冲突：

1. **安全基线**：Camunda 官方镜像的主进程**不以 root 运行**，而是 uid 1001（容器内用户 `camunda`）。这样即使容器被攻破，攻击者拿到的也不是宿主机 root。
2. **技术矛盾**：Docker 新建命名卷（如 `camunda-data`）时，目录属主默认是 root。uid 1001 的进程对该目录**没有写权限**，直接启动引擎会因无法写入数据而失败。
3. **解法**：在引擎启动前，临时起一个以 root（`user: "0:0"`）运行的容器，执行：
   ```sh
   chown -R 1001:1001 /usr/local/camunda/camunda-data
   chmod 775 /usr/local/camunda/camunda-data
   ```
   把目录授权"交接"给 uid 1001，然后正常退出（Exit 0）。

compose 中通过 `depends_on: camunda-data-init: condition: service_completed_successfully` 显式表达依赖——**授权成功后引擎才启动**，这是 Docker Compose 里标准的 init container 模式（与 Kubernetes 的 init container 概念一致）。

### 9.3 为什么不用其他方案

| 备选方案 | 为何不采用 |
|---|---|
| 让引擎以 root 运行 | 放弃最小权限原则，容器内逃逸即宿主机 root，安全风险高 |
| 在 Dockerfile 里 chown | 无效：卷挂载时卷的属主会覆盖镜像内目录的属主 |
| 宿主机预先 chown 卷 | 可行但需人工介入，破坏"一条 `docker compose up` 即可启动"的开箱即用性 |

### 9.4 "是不是永远有一个停止容器"——是的，但无害

只要使用这份 compose 文件，该容器就会一直以 `Exited(0)` 状态存在。这是 Compose 的标准行为：每个 service 对应一个容器，一次性任务跑完不会自动消失。实测影响：

| 指标 | 实测值 | 说明 |
|---|---|---|
| 额外磁盘占用 | **0B** | 可写层为 0；754MB 是与主容器**共享**的镜像层，不是两份 |
| CPU / 内存 | 零消耗 | 进程已退出 |
| 退出码 | `0` | 成功完成，非异常 |
| 重复启动 | 幂等无害 | 授权操作可重复执行；删除容器后下次 `up` 会自动重建 |

它的存在同时记录着"初始化已成功"这一状态，主引擎正是依赖该状态判断是否可以启动。

### 9.5 如果确实想消除它

改动成本由低到高（**均非必要**，保持现状是最优解）：

1. **保持现状**（推荐）：零成本、零风险。
2. **改为 `docker compose run --rm`**：从 compose 的 service 列表中移除 init 服务，启动时手动执行一次带 `--rm` 的一次性命令。启动步骤从一条变两条。
3. **预先创建并授权卷**：宿主机上先建卷并 `chown`，再移除 init service。丧失开箱即用性。

---

## 十、变更记录

| 日期 | 变更摘要 | 关联提交 |
|---|---|---|
| 2026-12-15 | 新增第九章：记录 data-init 一次性容器的设计原因、卷权限机制、"Exited(0) 常驻"的无害性与替换方案；README 常见问题同步 | 本次 |
| 2026-12-14 | 第二章补充 8.9 客户端 + 8.10 引擎实测兼容约束（分页 / User Task 建模 / 审计日志 / 容器重启策略） | 本次 |
| 2026-12-03 | 新增第七章：多级费用报销审批设计（IT 技术线角色模型、金额分级、BPMN 结构、用户模块边界） | 本次 |
| 2026-12-03 | 建立设计文档；记录 Camunda 8 选型结论、架构、API 约定、扩展方式与限制 | 本次 |
| 2026-12-02 | 实现 `workflow-center` 模块 | `947d881` |
