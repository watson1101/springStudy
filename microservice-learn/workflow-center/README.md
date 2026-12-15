# workflow-center · Camunda 8 流程中心接入文档

> 本模块是 `microservice-learn` 工程中的**统一工作流服务**，基于 **Camunda 8（Zeebe 引擎）+ Java 17 + Spring Boot 4**，把流程定义、流程实例、人工任务、自动任务（Job Worker）统一封装为 REST API。
>
> 与仓库中已有的 `flowable-service`（Flowable 7）**并存、互不冲突**：旧的 `/api/flowable/**` 保持不动，新模块走 `/api/workflow/**`。

---

## 1. 技术栈与能力范围

| 项目 | 选型 | 说明 |
|---|---|---|
| 流程引擎 | Camunda 8.10（Self-Managed） | 本地 Docker Compose 一键启动，Zeebe + Operate + Tasklist 一体 |
| Java 客户端 | `camunda-spring-boot-4-starter` 8.9.28 | 适配 Spring Boot 4.0.x；8.9 客户端对 8.10 引擎向前兼容 |
| 服务治理 | Nacos + Spring Cloud Gateway | 服务名 `workflow-center`，端口 `8010` |
| 鉴权 | Sa-Token（SSO 客户端） | 与 `service-goods` 一致；本地 profile 可关闭 |
| 统一返回 | common 模块 `Result` | 所有接口返回 `{code, message, data}` |

已实现的能力：

- **流程定义管理**：部署 BPMN、查询定义与版本、查看 BPMN XML；
- **流程实例管理**：发起、查询、变量读写、取消实例；
- **任务中心**：待办/已办查询、认领/转派、完成审批、审批留痕（审计日志）；
- **Job Worker 示例**：自动任务处理器，演示引擎与业务逻辑解耦。

---

## 2. 目录结构

```
workflow-center/
├── README.md                       ← 本文档（模块根目录）
├── pom.xml                         ← 依赖 Camunda Starter / common / Nacos / Sa-Token
├── Dockerfile                      ← 镜像构建（构建上下文为 microservice-learn 根目录）
├── docker-compose.yml              ← Camunda 8 本地引擎（Zeebe + Operate + Tasklist）
└── src/main/
    ├── java/com/ms/learn/workflow/
    │   ├── WorkflowCenterApplication.java       ← 启动类 + @Deployment 自动部署 BPMN
    │   ├── config/SaTokenConfig.java            ← /api/** 登录校验（可按配置关闭）
    │   ├── dto/                                  ← 请求参数与返回 VO
    │   ├── service/                              ← 三类业务服务（定义 / 实例 / 任务）
    │   ├── web/                                  ← 三个 REST Controller
    │   └── worker/DemoJobWorker.java            ← Job Worker 示例
    └── resources/
        ├── application.yml                      ← 主配置（Camunda / Nacos / Sa-Token）
        ├── application-dev.yml                  ← dev profile：加载 Nacos 配置
        ├── application-local.yml                ← 本地调试配置（关闭 Nacos 与鉴权）
        └── bpmn/
            ├── leave-approval.bpmn              ← 示例流程：请假审批（单级）
            └── expense-approval.bpmn            ← 示例流程：多级费用报销（4 级 + 金额分级）
```

---

## 3. 快速开始（本地跑通）

### 3.1 环境要求

- JDK **17**（本机可用 `C:\develop\jdk17`）
- Maven **3.6.3+**（Spring Boot 4 要求；本机自带的 3.3.3 不够用）
- Docker Engine 20.10.16+ / Docker Compose v2.24+（`docker compose version` 检查）

### 3.2 启动 Camunda 8 引擎

在 `workflow-center/` 目录下执行：

```bash
docker compose up -d
docker compose ps            # 等 orchestration 状态变 healthy（约 1~2 分钟）
```

启动后：

| 用途 | 地址 | 凭证 |
|---|---|---|
| gRPC（命令 API，本模块连接） | `localhost:26500` | 无 |
| REST（查询 API） | `http://localhost:8080/v2` | 无 |
| Operate（流程监控） | `http://localhost:8080/operate` | demo / demo |
| Tasklist（人工任务） | `http://localhost:8080/tasklist` | demo / demo |

> 数据保存在 `camunda-data` 卷中；`docker compose down -v` 会**清空**流程数据。

### 3.3 构建并启动流程中心

在 `microservice-learn/` 根目录构建（需先安装 `common`）：

```bash
mvn -pl workflow-center -am clean package -DskipTests
```

启动（本地调试模式：不依赖 Nacos / SSO）：

```bash
java -jar workflow-center/target/workflow-center-1.0.0.jar --spring.profiles.active=local
```

启动日志中应能看到：

```
流程已部署: id=leaveApproval, version=1, key=...
```

说明 `@Deployment` 已把示例 BPMN 部署到引擎。

### 3.4 三分钟跑通一个流程

```bash
# 1) 发起请假流程（变量：申请人、天数、事由）
curl -X POST http://localhost:8010/api/workflow/instances \
  -H 'Content-Type: application/json' \
  -d '{
        "processDefinitionId": "leaveApproval",
        "businessId": "LEAVE-2026-001",
        "variables": {"applicant": "张三", "days": 3, "reason": "年假"}
      }'
# 返回 data.processInstanceKey，后续步骤会用到

# 2) 查询部门经理的待办
curl 'http://localhost:8010/api/workflow/tasks?assignee=manager'

# 3) 认领任务（把 key 换成上一步返回的 data[0].key）
curl -X POST http://localhost:8010/api/workflow/tasks/<userTaskKey>/assign \
  -H 'Content-Type: application/json' \
  -d '{"assignee": "manager", "allowOverride": false}'

# 4) 完成审批（approved 变量会传给后续归档节点）
curl -X POST http://localhost:8010/api/workflow/tasks/<userTaskKey>/complete \
  -H 'Content-Type: application/json' \
  -d '{"variables": {"approved": true, "comment": "同意"}, "action": "approve"}'

# 5) 看归档 Job Worker 日志（控制台应输出 [归档Job] 申请人=张三, 天数=3）

# 6) 查看审批留痕
curl 'http://localhost:8010/api/workflow/tasks/<userTaskKey>/audit'

# 7) 确认流程已结束
curl 'http://localhost:8010/api/workflow/instances?state=COMPLETED'
```

也可以打开 `http://localhost:8080/operate` 图形化查看流程实例流转。

---

## 4. 配置说明

所有配置集中在 `application.yml`，关键项如下：

| 配置项 | 默认值 | 说明 |
|---|---|---|
| `server.port` | `8010` | 服务端口 |
| `camunda.client.mode` | `self-managed` | 连接本地/自建引擎；SaaS 改为 `saas` 并配置 cluster-id/region |
| `camunda.client.grpc-address` | `http://localhost:26500` | 命令 API 地址（部署、启动、Job） |
| `camunda.client.rest-address` | `http://localhost:8080` | 查询 API 地址（定义/实例/任务搜索） |
| `camunda.client.auth.method` | `none` | 本地轻量引擎 API 无认证；开启认证后改 `basic`/`oidc` |
| `camunda.client.deployment.own-jar-only` | `true` | 只部署本 jar 内的 BPMN |
| `camunda.client.worker.defaults.max-jobs-active` | `16` | 单个 Worker 并发上限 |
| `workflow.sa-token.enabled` | `true` | 是否要求 `/api/**` 登录；local profile 下为 `false` |

环境变量覆盖（便于 K8s / 不同机器部署）：

```bash
CAMUNDA_GRPC_ADDRESS=http://192.168.0.27:26500
CAMUNDA_REST_ADDRESS=http://192.168.0.27:8080
NACOS_SERVER_ADDR=192.168.0.27:8848
SSO_AUTH_URL=http://192.168.0.27:8001/sso/auth
```

> **重要**：两个 Camunda 地址必须带 `http://` 前缀，否则客户端内部会抛 `NullPointerException: target`。

---

## 5. REST API 接入

网关已增加路由：`/api/workflow/** → lb://workflow-center`。前端统一走网关前缀即可。

所有响应格式为 `Result`：`{"code":200,"message":"success","data":...}`；失败时 `code` 为 HTTP 状态对应码。

### 5.1 流程定义

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/workflow/definitions?latestOnly=true&limit=50` | 流程定义列表 |
| GET | `/api/workflow/definitions/by-id/{processDefinitionId}` | 按 BPMN process id 查最新版本 |
| GET | `/api/workflow/definitions/{key}` | 按内部 key 查详情 |
| GET | `/api/workflow/definitions/{key}/xml` | 查看 BPMN XML（text/plain） |
| POST | `/api/workflow/definitions/deploy?resource=bpmn/xxx.bpmn` | 部署/更新 classpath 中的流程定义 |
| POST | `/api/workflow/definitions/deploy-xml` | **一键发布**：上传 BPMN XML 内容部署（供可视化设计器使用，F-303） |

`deploy-xml` 请求体示例：

```bash
curl -X POST http://localhost:8010/api/workflow/definitions/deploy-xml \
  -H 'Content-Type: application/json' \
  -d '{
        "xml": "<?xml version=\"1.0\" ... <bpmn:definitions>...</bpmn:definitions>",
        "resourceName": "expenseApprovalDesign.bpmn"
      }'
```

> 前端 `ss-vue` 的可视化流程设计器（`/workflow-designer`）就是调这个接口发布流程的。XML 上限 1MB，User Task 必须含 `<zeebe:userTask/>` 才能被任务中心识别。

### 5.2 流程实例

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/workflow/instances` | 发起流程 |
| GET | `/api/workflow/instances?processDefinitionId=&state=&businessId=&limit=` | 实例列表 |
| GET | `/api/workflow/instances/{key}` | 实例详情 |
| GET | `/api/workflow/instances/{key}/variables` | 当前变量 |
| PUT | `/api/workflow/instances/{key}/variables` | 设置变量（body 为 Map） |
| DELETE | `/api/workflow/instances/{key}` | 取消实例 |

状态枚举：`ACTIVE`（运行中）、`COMPLETED`（已完成）、`TERMINATED`（已终止）。

> **版本兼容提示**：Camunda 8.9 起启动参数字段名为 `businessId`，旧版本叫 `businessKey`。本模块使用 8.9.28 客户端，按 `businessId` 传参。

### 5.3 任务中心

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/workflow/tasks?assignee=&state=&processInstanceKey=&limit=` | 任务列表 |
| GET | `/api/workflow/tasks/{key}` | 任务详情 |
| POST | `/api/workflow/tasks/{key}/assign` | 认领/转派 |
| POST | `/api/workflow/tasks/{key}/complete` | 完成任务（审批） |
| GET | `/api/workflow/tasks/{key}/audit` | 审批留痕 |

任务状态：`CREATED`（待办）、`COMPLETED`（已办）、`CANCELED`（已取消）。

完成任务的 body 示例：

```json
{
  "variables": {"approved": true, "comment": "同意"},
  "action": "approve"
}
```

`action` 会写入审计日志；驳回时传 `"action": "reject", "variables": {"approved": false}`。

### 5.4 前端接入（ss-vue）

```js
// src/api/http.js 中的 axios 实例 baseURL 已经是 /api
// 直接新增一个 workflow 模块即可：
export function startLeave(data) {
  return http.post('/workflow/instances', data)
}
export function myTasks(assignee) {
  return http.get('/workflow/tasks', { params: { assignee, state: 'CREATED' } })
}
export function completeTask(key, data) {
  return http.post(`/workflow/tasks/${key}/complete`, data)
}
```

> **注意**：Camunda 的 key 是 64 位整数，JS `Number` 超过 `2^53` 会丢精度。学习项目数据量小通常不会触发，生产接入建议后端把 key 序列化为字符串。

---

## 5.5 多级费用报销审批 demo（F-204）

本章是**按 IT 公司技术线设计的 4 级审批示例**，演示角色分派、金额条件分级与驳回。对应需求 `docs/REQUIREMENTS.md` 的 F-203 / F-204，设计见 `docs/workflow-design.md` 第七章。

### 5.5.1 准备角色与 demo 用户

先执行 SQL 脚本（幂等，可重复执行）：

```bash
psql -h 127.0.0.1 -U postgres -d ms_ds_user -f sql/init-pg-multilevel-approval.sql
```

脚本会新增 5 个角色（`employee` / `team_lead` / `dept_manager` / `tech_director` / `ceo`）、2 个权限（`expense:apply` / `expense:approve`）和 5 个 demo 用户，密码统一 `Demo@123456`。

| 用户 | 角色 | 审批层级 |
|---|---|---|
| `demo_employee` | employee | 发起人 |
| `demo_lead` | team_lead | 第 1 级：直属主管 |
| `demo_manager` | dept_manager | 第 2 级：部门经理 |
| `demo_director` | tech_director | 第 3 级：技术总监 |
| `demo_ceo` | ceo | 第 4 级：CEO |

> 认证走现有 SSO：先调 `POST /api/user/auth/login` 拿 token，后续请求带 `Authorization: Bearer <token>`。本地调试用 `local` profile 可跳过登录。

### 5.5.2 金额分级规则

| 报销金额 | 审批链路 | 级数 |
|---|---|---|
| ≤ 1,000 | 主管 | 1 |
| 1,000 ~ 5,000 | 主管 → 经理 | 2 |
| 5,000 ~ 20,000 | 主管 → 经理 → 总监 | 3 |
| > 20,000 | 主管 → 经理 → 总监 → CEO | 4 |

任一级传 `approved=false` 即进入「审批驳回」结束节点；全部通过后触发 `archiveExpense` Worker 归档。

### 5.5.3 完整跑通示例（以 26,000 元走满 4 级为例）

```bash
# 1) 发起报销（processDefinitionId 必须是 expenseApproval）
curl -X POST http://localhost:8010/api/workflow/instances \
  -H 'Content-Type: application/json' \
  -d '{
        "processDefinitionId": "expenseApproval",
        "businessId": "EXP-2026-001",
        "variables": {
          "applicant": "张三",
          "amount": 26000,
          "reason": "团队服务器采购"
        }
      }'
# 记下返回 data.processInstanceKey

# 2) 主管查自己的角色待办（candidateGroup=team_lead）
curl 'http://localhost:8010/api/workflow/tasks?candidateGroup=team_lead&state=CREATED'

# 3) 认领并完成（taskKey 用第 2 步返回 data[0].key；审批变量 approved=true）
curl -X POST http://localhost:8010/api/workflow/tasks/<taskKey>/assign \
  -H 'Content-Type: application/json' -d '{"assignee":"demo_lead"}'

curl -X POST http://localhost:8010/api/workflow/tasks/<taskKey>/complete \
  -H 'Content-Type: application/json' \
  -d '{"variables":{"approved":true,"comment":"同意"},"action":"approve"}'

# 4) 依次重复第 2~3 步，candidateGroup 改为：
#    dept_manager → tech_director → ceo（demo 用户对应 demo_manager / demo_director / demo_ceo）
#    每一级都要重新查待办拿新的 taskKey

# 5) 查看归档日志：控制台输出 [报销归档Job] 申请人=张三, 金额=26000, ...

# 6) 确认流程结束
curl 'http://localhost:8010/api/workflow/instances?processDefinitionId=expenseApproval&state=COMPLETED'
```

**驳回测试**：任意一级把 `approved` 改为 `false`，流程进入驳回终点，后续级别不再产生待办。

**验证分级**：把金额改为 `800` / `3000` / `10000` 分别发起，观察每档只产生预期级数的待办（1 / 2 / 3 级）。

### 5.5.4 任务查询新增参数

`/api/workflow/tasks` 新增 `candidateGroup` 查询参数，用于按角色查待办：

| 参数 | 说明 | 示例 |
|---|---|---|
| `candidateGroup` | 候选角色组，对应 BPMN 的 `candidateGroups`；同组用户均可认领 | `candidateGroup=team_lead` |
| `assignee` | 办理人（认领后才有值） | `assignee=demo_lead` |
| `state` | `CREATED` 待办 / `COMPLETED` 已办 | `state=CREATED` |

> 这是比 `assignee` 更贴近真实审批场景的查法：员工不必知道谁来处理，只需按自己的角色查"组待办"，再认领。

---

## 6. 新增业务流程的开发约定

**两种方式**（按使用者选择）：

**方式 A：业务人员自助配置（推荐）** —— 打开前端 `ss-vue` 的「🎨 流程设计器」页面（`/workflow-designer`），点选节点、配置角色与条件，点「发布到引擎」即调 `deploy-xml` 接口生效，无需改代码、无需重启服务。详细交互见 `ss-vue/README.md` 第 10 节。

**方式 B：开发人员手写 BPMN** —— 适合需要复杂网关、子流程等设计器暂不支持的场景：

1. 用 **Camunda Desktop Modeler** 画 BPMN，保存到 `src/main/resources/bpmn/`；
2. 在启动类的 `@Deployment(resources = {...})` 中加入新文件路径（数组形式）；
3. 需要有人工审批的节点，用 **User Task**，**务必包含 `<zeebe:userTask/>` 扩展元素**（否则退化为 job-worker 类型，任务中心查不到待办），并在 `zeebe:assignmentDefinition` 里指定 `assignee` 或 `candidateGroups`；
4. 需要自动执行的节点，用 **Service Task**，设置 `zeebe:taskDefinition type="yourTaskType"`；
5. 启动流程时传 `processDefinitionId`（BPMN 文件里的 process id），不要用内部 key。

示例流程 `leave-approval.bpmn` 的链路：

```
提交申请 → 部门经理审批(User Task, assignee=manager) → 归档申请(Service Task) → 结束
```

---

## 7. Job Worker 开发

```java
@Component
public class MyWorker {
    // type 必须与 BPMN 中 zeebe:taskDefinition 的 type 一致
    @JobWorker(type = "yourTaskType")
    public void handle(@Variable String applicant) {
        // 这里写业务逻辑；方法正常返回后 Starter 自动完成 Job
    }
}
```

要点：

- 默认 `autoComplete=true`，方法执行完即完成 Job；如需手动控制完成时机，设置 `autoComplete=false` 并调用 `CamundaClient` 完成；
- 参数用 `@Variable` 映射流程变量；父 POM 已开启 `-parameters` 编译参数，也可按参数名自动映射；
- Worker 与引擎通过网络交互，可以独立部署和扩容；本模块的 Worker 随服务一起启动。

---

## 8. 与现有工程的关系

- **与 `flowable-service` 共存**：两者是不同引擎、不同路径前缀，互不影响。后续新流程建议优先用 Camunda 8。
- **网关路由**：`gateway/src/main/resources/application.yml` 已增加 `workflow-center` 路由（`/api/workflow/**`）。
- **K8s**：本模块已提供 Dockerfile，端口 8010；引擎目前只在本地 Compose 中运行，尚未纳入 `k8s/` 部署清单。
- **鉴权**：默认要求登录后才能调用 API（与工程内其它服务一致），前端用现有 SSO 流程拿 token 即可；本地调试用 `--spring.profiles.active=local` 关闭。

---

## 9. 常见问题

| 现象 | 原因 / 处理 |
|---|---|
| Maven 报 `requires Maven version 3.6.3` | Spring Boot 4 要求 Maven ≥3.6.3，本机 3.3.3 需临时用新版 Maven（本次验证用 3.9.16，未改动系统环境） |
| 启动报 `NoSuchMethodError: disableContentCompression()` | Spring Boot 4.0.0 默认 `httpclient5 5.5.1` 与 Camunda 8.9 不兼容；模块 POM 已显式覆盖为 5.6.5，勿删除该依赖 |
| 启动报 `NullPointerException: target` | `camunda.client.grpc-address/rest-address` 忘写 `http://` 前缀 |
| 查不到刚部署的流程定义 | Camunda 查询走 secondary storage，有秒级延迟；稍等后重试，不要立刻判失败 |
| 任务转派返回 400 | 已有办理人时必须传 `allowOverride: true` |
| 前端拿到的 key 精度丢失 | 64 位整数超 JS 安全范围，需后端把 key 转字符串返回 |
| 本地不想连 Nacos/SSO | 启动加 `--spring.profiles.active=local`，配置已关闭 Nacos 注册与 Sa-Token 拦截 |
| 想改用 Camunda 8 SaaS | 把 `camunda.client.mode` 改为 `saas`，配置 cluster-id/region/client-id/client-secret，或设置对应环境变量 |
| 查询流程定义报 400 `When using isLatestVersion filter, pagination is limited to forward pagination` | 8.9 客户端 + 8.10 引擎的兼容问题：`isLatestVersion(true)` 不能和 `from` 偏移量分页混用。`ProcessDefinitionService` 已修复——带该过滤时只传 `limit`（前向分页）。勿改回 `from(0)` |
| 流程实例 ACTIVE 但 `/api/workflow/tasks` 查不到待办 | BPMN 的 User Task **必须**包含 `<zeebe:userTask/>` 扩展元素，否则退化成 job-worker 类型（`io.camunda.zeebe:userTask` job），只能通过 Job Worker 处理，不会进入 User Task API / Tasklist。两个示例 BPMN 已补上，新建流程务必照抄 |
| `/api/workflow/tasks/{key}/audit` 返回空数组 | Camunda 8.10 轻量 H2 配置下审计日志（audit-log）默认虽为 enabled，但 RDBMS 二级存储未落库，`/v2/audit-logs/search` 同样为空。属引擎侧配置问题，不影响流程审批流转；如需留痕需额外配置审计 exporter |
| `docker ps -a` 里有个 `workflow-center-camunda-data-init-1` 处于 Exited(0)，是不是残留垃圾？ | **不是垃圾，请勿删除**。它是 compose 定义的一次性初始化容器：以 root 身份把数据目录 `chown -R 1001:1001` 授权给引擎进程（官方镜像以非 root 的 uid 1001 运行，而新建卷属主是 root，不授权引擎无法写入）。跑完正常退出（Exit 0），主引擎靠 `depends_on: service_completed_successfully` 等它成功后才启动。实测额外占用 **0B**（共享镜像层），退出后零 CPU/内存。删除后下次 `docker compose up` 会自动重建。详见 `docs/workflow-design.md` 第九章 |

---

## 10. 版本信息

- 编写日期：2026-12-02
- Camunda 引擎镜像：`camunda/camunda:8.10.13`（Compose 中可通过 `CAMUNDA_VERSION` 覆盖）
- Camunda Java 客户端：`io.camunda:camunda-spring-boot-4-starter:8.9.28`
- 父工程：Spring Boot `4.0.0` / Java `17` / Spring Cloud Alibaba `2025.1.0.0`
