# 可视化流程设计器设计文档（F-303）

> 本文档记录「怎么做 / 为什么」。需求见 `docs/REQUIREMENTS.md` 的 F-303。
>
> **使用说明分两份，按读者区分**：
> - 业务人员（配流程的人）→ `docs/workflow-designer-user-guide.md`：纯业务语言，无技术术语，手把手从零配一条流程；
> - 开发/运维人员 → `ss-vue/README.md` 第 10 节：含接口路径、本地联调配置等技术信息。

---

## 一、设计目标与约束

### 1.1 核心目标

让**业务人员**（不懂 BPMN / FEEL / XML）能自助配置审批流程并一键发布，替代此前「手写 XML → 放 classpath → 重启服务」的开发模式。

### 1.2 关键约束（来自 2026-12-14 端到端实测）

设计器生成的 BPMN 必须满足 Camunda 8.10 可执行规范，否则会出现「部署成功但任务查不到」的隐蔽问题：

1. **User Task 必须含 `<zeebe:userTask/>`**：否则退化为 job-worker 类型（`io.camunda.zeebe:userTask` job），无法通过 User Task API 查询/认领/完成。
2. **条件表达式必须是 FEEL 语法**：以 `=` 开头，如 `=approved = true and amount > 1000`。
3. **Service Task 的 type 必须与后端 Worker 一致**：归档固定为 `archiveExpense` / `archiveLeaveRequest`，否则 Job 无人消费。
4. **candidateGroups 填角色码**（`team_lead` / `dept_manager` 等），与用户模块 `t_role.code` 对应。

---

## 二、技术选型对比与结论

### 2.1 前端设计器形态

| 方案 | 优点 | 缺点 | 结论 |
|---|---|---|---|
| 引入 bpmn-js 专业建模器 | 完整 BPMN 能力，接近桌面版 Modeler | 依赖大；业务人员需理解网关/事件/扩展属性，学习成本高 | ❌ 不选 |
| **自研简化步骤流编排** | 只暴露业务概念，零 BPMN 知识；依赖轻量 | 仅支持项目用到的有限节点类型 | ✅ **选用** |
| 两者结合 | 能力最全 | 两套模型同步复杂，维护成本高 | ❌ 不选 |

**结论**：自研「纵向步骤流」设计器。交互模型借鉴钉钉/飞书审批流——从上到下排列步骤卡片，点选节点类型添加，右侧表单配置，画布实时预览，不提供自由连线（由系统按步骤顺序自动生成 BPMN 连线）。

### 2.2 流程发布方式

| 方案 | 优点 | 缺点 | 结论 |
|---|---|---|---|
| 导出 XML 文件人工部署 | 后端零改动 | 业务人员无法自助发布，链路长 | ❌ |
| **后端新增 XML 上传接口，一键部署** | 配置完立即生效 | 需新增后端接口 | ✅ **选用** |

---

## 三、整体架构

```
ss-vue 前端                          workflow-center 后端              Camunda 8 引擎
┌──────────────────────┐            ┌────────────────────┐          ┌──────────────┐
│ WorkflowDesigner.vue │            │ ProcessDefinition  │          │   Zeebe      │
│  - 节点工具箱         │            │ Controller         │          │  (gRPC 26500)│
│  - 步骤画布(纵向)     │            │                    │          │              │
│  - 节点配置表单       │  POST XML  │ POST /definitions  │  deploy  │              │
│  - BPMN 生成器(JS)   │ ─────────▶ │      /deploy-xml   │ ───────▶ │  流程定义    │
│  - 实时预览           │            │                    │          │              │
└──────────────────────┘            └────────────────────┘          └──────────────┘
         │                                    │
         │ GET /definitions /tasks             │ REST 查询 API (8080)
         └────────────────────────────────────┘
```

---

## 四、节点模型设计

### 4.1 五种节点类型

| 类型 | 业务含义 | 配置项 | 生成的 BPMN 元素 |
|---|---|---|---|
| `start` | 流程发起 | 流程名称、process id | `bpmn:startEvent` |
| `approval` | 人工审批 | 节点名称、审批角色 / 指定人 | `bpmn:userTask` + `<zeebe:userTask/>` + assignmentDefinition |
| `condition` | 条件分支 | 判断字段（如 amount）、运算符（> >= < <= =）、阈值 | `bpmn:exclusiveGateway` + 两条 sequenceFlow（FEEL 条件） |
| `service` | 自动任务 | 节点名称、Worker type | `bpmn:serviceTask` + zeebe:taskDefinition |
| `end` | 流程结束 | 结束类型（通过 / 驳回） | `bpmn:endEvent` |

### 4.2 步骤流转规则

- 节点按数组顺序串联，`start` 必须是第一个，`end` 必须在末尾。
- `condition` 节点产生两条分支：
  - **满足条件** → 继续下一个节点（升级审批 / 归档）
  - **不满足条件** → 跳转到「归档」→ 结束（金额不足，无需继续升级）
- 审批节点额外有「驳回」出口，统一跳转到「驳回结束」事件。
- 设计器自动补全隐藏节点（归档 Service Task、驳回 endEvent），业务人员无需手动添加。

### 4.3 前端数据结构

```js
// 流程定义（设计器的内存模型）
{
  id: 'expenseApproval',        // process id，英文
  name: '多级费用报销审批',
  steps: [
    { type: 'start', name: '提交报销单' },
    { type: 'approval', name: '直属主管审批', role: 'team_lead', mode: 'group' },
    { type: 'condition', field: 'amount', operator: '>', value: 1000 },
    { type: 'approval', name: '部门经理审批', role: 'dept_manager', mode: 'group' },
    // ...
    { type: 'service', name: '归档报销单', workerType: 'archiveExpense' },
    { type: 'end', name: '审批通过' }
  ]
}
```

---

## 五、BPMN 生成算法（前端 JS）

### 5.1 生成原则

- 把 `steps` 数组翻译成 BPMN XML 字符串；每个节点分配唯一 id（如 `approval_1`）。
- `condition` 节点拆成 exclusiveGateway + 两条带 FEEL 条件的 sequenceFlow。
- 所有审批节点统一追加一条驳回出口到 `endRejected`。
- 自动补全 bpmndi 图形信息（简单网格布局），保证生成的文件能在 Camunda Modeler 中打开编辑。

### 5.2 FEEL 条件拼接

```js
// 满足条件：继续升级
`=approved = true and ${field} ${operator} ${value}`
// 不满足：走归档（金额不足以升级）
`=approved = true and not(${field} ${operator} ${value})`
// 驳回（每个审批节点都有）
`=approved = false`
```

> 注意：`value` 为数字时不加引号，字符串需加引号；`approved` 由审批节点完成时的变量写入。

### 5.3 原生 User Task 模板（关键，不可省略 `<zeebe:userTask/>`）

```xml
<bpmn:userTask id="approval_1" name="直属主管审批">
  <bpmn:extensionElements>
    <zeebe:assignmentDefinition candidateGroups="team_lead"/>
    <zeebe:userTask/>
  </bpmn:extensionElements>
  <bpmn:incoming>flow_0_to_1</bpmn:incoming>
  <bpmn:outgoing>flow_1_to_2</bpmn:outgoing>
</bpmn:userTask>
```

---

## 六、后端接口设计

### 6.1 新增接口

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/workflow/definitions/deploy-xml` | 上传 BPMN XML 内容部署到引擎 |

请求体：

```json
{
  "xml": "<?xml version=\"1.0\" ... <bpmn:definitions>...</bpmn:definitions>",
  "resourceName": "expenseApproval.bpmn"
}
```

响应：复用 `WorkflowVO.DeploymentResult`（部署 key + 流程定义 ID + 版本）。

### 6.2 Service 层实现

在 `ProcessDefinitionService` 新增 `deployXml(String xml, String resourceName)`：

- 用 `camundaClient.newDeployResourceCommand().addResourceBytes(xml.getBytes(UTF_8), resourceName).execute()` 部署字节流（而非 classpath 路径）。
- 复用既有 `deploy()` 的返回值组装逻辑（遍历 `event.getProcesses()`）。
- 对空 XML / 空文件名做 `BizException` 校验。

> 兼容性说明：`addResourceBytes` / `addResourceString` 为 Camunda 8.9 Java Client 支持的 API；若客户端版本不支持，降级为临时文件 + `addResourceFromFile`。

### 6.3 安全

- 沿用现有 `/api/**` 的 Sa-Token 鉴权（local profile 下关闭，便于本地调试）。
- 对 XML 大小设上限（如 1MB），防止恶意大 payload。

---

## 七、前端实现要点

### 7.1 文件结构

```
ss-vue/src/
├── views/WorkflowDesigner.vue    ← 设计器主页面（工具箱 + 画布 + 配置 + 预览）
├── api/workflow.js               ← 工作流 API 封装（定义/实例/任务/部署）
└── router.js                     ← 新增 /workflow-designer 路由
```

### 7.2 交互设计（面向业务人员）

1. **三步走引导**：① 填流程基本信息 → ② 添加并配置节点 → ③ 预览并发布。
2. **节点工具箱**：五个大按钮（开始 / 审批 / 条件 / 归档 / 结束），点击即添加到步骤列表末尾。
3. **步骤卡片列表**：每个节点一张卡片，显示序号、类型图标、名称；支持上移/下移/删除。
4. **属性配置面板**：点击卡片展开表单，按节点类型显示不同字段（审批显示角色下拉，条件显示字段/运算符/阈值）。
5. **实时预览**：右侧用 Element Plus 的卡片 + 箭头展示流程结构树，同步生成 BPMN XML（可折叠查看）。
6. **模板**：页面顶部提供「多级报销」「请假审批」两个模板按钮，一键载入步骤数组。
7. **发布**：点击「发布到引擎」，调 `deploy-xml` 接口，成功后提示流程定义 ID 与版本。

### 7.3 新手友好要求（用户偏好）

- 所有 `.vue` / `.js` 文件加文件级注释（职责、在项目中位置、关键概念）。
- 关键逻辑加行级中文注释：数据的含义、为什么这样设计、与需求文档的对应关系。
- 表单项标注业务含义（如「审批角色：对应组织架构中的角色，同角色用户都能看到待办」）。

---

## 八、已知限制与后续演进

- 仅支持线性 + 简单条件分支，不支持会签 / 或签 / 子流程 / 会签等复杂模式。
- 条件目前只支持单字段数值比较（面向报销金额场景），未来可扩展多条件组合。
- 设计器生成的新版本会与旧版本共存（Camunda 版本机制），不自动停用旧版本。
- 流程定义的「启用/停用」暂通过引擎 API 操作，未在设计器内暴露。

---

## 九、变更记录

| 日期 | 变更摘要 | 关联提交 |
|---|---|---|
| 2026-12-15 | 新增业务人员使用手册 `docs/workflow-designer-user-guide.md`，设计与 README 增加引用 | 本次 |
| 2026-12-15 | 建立设计文档：确定「自研简化步骤流 + 后端 XML 上传接口」方案，记录节点模型、BPMN 生成算法与 Camunda 8 可执行约束 | 本次 |
