/**
 * BPMN XML 生成器 —— 可视化流程设计器的核心引擎
 * ============================================================
 * 在项目中位置：ss-vue/src/utils/bpmnGenerator.js
 *
 * 职责：
 *   把用户在界面上配置的「步骤数组」（纯业务概念：审批、条件、归档…）
 *   翻译成 Camunda 8 引擎可执行的 BPMN 2.0 XML。
 *   业务人员完全不需要接触本文件，也不看到 XML 细节。
 *
 * 关键概念（新手必读）：
 *   1. BPMN：业务流程建模标注，用 XML 描述「开始 → 审批 → 条件 → 结束」的流向。
 *   2. Zeebe：Camunda 8 的流程引擎，它对标准 BPMN 做了扩展（zeebe: 命名空间）。
 *   3. FEEL 表达式：Zeebe 用来判断条件的语言，必须写成 `=条件`，
 *      例如 `=amount > 1000` 表示「金额大于 1000 时走这条线」。
 *   4. candidateGroups：候选角色组，对应后端用户模块的 role.code，
 *      同一角色的用户都能在待办列表看到这个任务。
 *   5. <zeebe:userTask/>：原生用户任务声明，**必不可少**。
 *      2026-12-14 实测发现：缺少它时任务会退化成 job-worker 类型，
 *      导致 User Task API 查不到待办、无法审批（详见 docs/workflow-design.md）。
 *
 * 与需求文档的对应：F-303-04（实时预览）、F-303-05（一键发布）的生成部分。
 */

/**
 * XML 特殊字符转义
 * ------------------------------------------------------------
 * 为什么需要：用户在节点名称里输入「张三 & 李四」时，直接写进 XML 会破坏结构，
 * 必须把 & < > " ' 转成实体，否则引擎解析 XML 会报错。
 *
 * @param {string} value 原始文本
 * @returns {string} 转义后的文本
 */
function escapeXml(value) {
  if (value === undefined || value === null) return ''
  return String(value)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&apos;')
}

/**
 * 把步骤类型映射成 BPMN 元素 ID 前缀
 * ------------------------------------------------------------
 * BPMN 要求每个节点有唯一 id，这里用「类型_序号」保证唯一性，
 * 例如第一个审批节点是 approval_1，第二个条件节点是 condition_2。
 */
const ID_PREFIX = {
  start: 'start',
  approval: 'approval',
  condition: 'condition',
  service: 'service',
  end: 'end'
}

/**
 * 生成单个节点的 BPMN XML 片段
 * ------------------------------------------------------------
 * 这是本文件最核心的函数：根据用户配置的节点，输出对应的 BPMN 元素。
 *
 * @param {Object} step  步骤配置（type / name / role / field / operator / value / workerType）
 * @param {number} index 步骤序号（从 1 开始，用于生成唯一 id）
 * @param {string} incomingId  上一条连线的 id
 * @param {string} outgoingId  下一条连线的 id
 * @returns {string} 该节点的 XML 片段
 */
function buildNodeXml(step, index, incomingId, outgoingId) {
  const id = `${ID_PREFIX[step.type] || 'node'}_${index}`
  const name = escapeXml(step.name || id)

  // ---------- 1. 开始事件：流程入口，只进不出（没有 incoming） ----------
  if (step.type === 'start') {
    return `    <bpmn:startEvent id="${id}" name="${name}">
      <bpmn:outgoing>${outgoingId}</bpmn:outgoing>
    </bpmn:startEvent>`
  }

  // ---------- 2. 人工审批节点 ----------
  // 关键：<zeebe:userTask/> 让任务成为「原生用户任务」，否则待办 API 查不到！
  if (step.type === 'approval') {
    // 兼容两种配置模式：
    //   group  = 按角色组分配（推荐，同角色都能看到待办）
    //   user   = 指定具体办理人（assignee）
    const assignment = step.mode === 'user'
      ? `<zeebe:assignmentDefinition assignee="${escapeXml(step.assignee || '')}"/>`
      : `<zeebe:assignmentDefinition candidateGroups="${escapeXml(step.role || '')}"/>`

    return `    <bpmn:userTask id="${id}" name="${name}">
      <bpmn:extensionElements>
        ${assignment}
        <zeebe:userTask/>
      </bpmn:extensionElements>
      <bpmn:incoming>${incomingId}</bpmn:incoming>
      <bpmn:outgoing>${outgoingId}</bpmn:outgoing>
    </bpmn:userTask>`
  }

  // ---------- 3. 条件分支：排他网关 ----------
  // 网关本身不产生待办，只负责「判断走哪条路」。
  // 两条出口线的条件在 buildFlowXml 里生成（网关这里只声明有几条出口）。
  // 注意：isMarkerVisible 只能在 bpmndi:BPMNShape 上（图形信息），
  // 不能写在 bpmn:exclusiveGateway 流程元素上，否则引擎校验会报
  // cvc-complex-type.3.2.2 错误而拒绝部署。图形标记在底部 DI 部分设置。
  if (step.type === 'condition') {
    return `    <bpmn:exclusiveGateway id="${id}" name="${name}">
      <bpmn:incoming>${incomingId}</bpmn:incoming>
      <bpmn:outgoing>${outgoingId}</bpmn:outgoing>
      <bpmn:outgoing>${outgoingId}_else</bpmn:outgoing>
    </bpmn:exclusiveGateway>`
  }

  // ---------- 4. 自动任务（归档） ----------
  // Service Task 由后端 Job Worker 消费，type 必须和 Worker 代码里的一致，
  // 否则 Job 没人处理，流程会卡住。
  if (step.type === 'service') {
    const workerType = escapeXml(step.workerType || 'archiveExpense')
    return `    <bpmn:serviceTask id="${id}" name="${name}">
      <bpmn:extensionElements>
        <zeebe:taskDefinition type="${workerType}" retries="3"/>
      </bpmn:extensionElements>
      <bpmn:incoming>${incomingId}</bpmn:incoming>
      <bpmn:outgoing>${outgoingId}</bpmn:outgoing>
    </bpmn:serviceTask>`
  }

  // ---------- 5. 结束事件 ----------
  if (step.type === 'end') {
    return `    <bpmn:endEvent id="${id}" name="${name}">
      <bpmn:incoming>${incomingId}</bpmn:incoming>
    </bpmn:endEvent>`
  }

  return ''
}

/**
 * 生成 FEEL 条件表达式
 * ------------------------------------------------------------
 * 把用户填的「字段 / 运算符 / 阈值」拼成 Zeebe 能看懂的 FEEL 表达式。
 *
 * 举例：field=amount, operator='>', value=1000
 *   → 满足条件：`=approved = true and amount > 1000`
 *   → 不满足：  `=approved = true and not(amount > 1000)`
 *
 * 注意：字符串值要带引号，数字不加引号。这里判断方式是看 value 能否转成数字。
 */
function buildFeelCondition(step, negated) {
  const field = step.field || 'amount'
  const operator = step.operator || '>'
  let value = step.value
  // 数字直接写，字符串加双引号（FEEL 语法要求）
  if (typeof value !== 'number' && !/^-?\d+(\.\d+)?$/.test(String(value))) {
    value = `"${String(value).replace(/"/g, '\\"')}"`
  }
  const expr = `${field} ${operator} ${value}`
  return negated
    ? `=approved = true and not(${expr})`
    : `=approved = true and ${expr}`
}

/**
 * 主函数：根据步骤数组生成完整 BPMN XML
 * ------------------------------------------------------------
 * @param {Object} flow 流程配置
 *   - flow.id     {string} 流程标识（英文，如 expenseApproval）
 *   - flow.name   {string} 流程名称
 *   - flow.steps  {Array}  步骤数组
 * @returns {string} 完整 BPMN 2.0 XML 字符串
 */
export function generateBpmnXml(flow) {
  const steps = flow.steps || []

  // 为每个步骤预分配 id 和连线 id，避免多处重复计算
  const nodeIds = steps.map((s, i) => `${ID_PREFIX[s.type] || 'node'}_${i + 1}`)
  // 第 i 步到第 i+1 步的连线叫 flow_i_to_i+1
  const flowIds = steps.slice(0, -1).map((_, i) => `flow_${i + 1}_to_${i + 2}`)

  // 驳回结束节点：所有审批节点审批不通过时统一跳到这里
  const rejectNodeId = 'endRejected'
  const rejectFlowPrefix = 'flow_reject_'

  // ---------- 组装节点 XML ----------
  const nodeParts = steps.map((step, i) => {
    // 条件节点有两条出口，outgoingId 用于「满足条件」的主线
    const outgoingId = flowIds[i] || ''
    const incomingId = i === 0 ? '' : flowIds[i - 1]
    return buildNodeXml(step, i + 1, incomingId, outgoingId)
  })

  // 追加统一的「驳回结束」节点（业务人员不用手动加）
  nodeParts.push(`    <bpmn:endEvent id="${rejectNodeId}" name="审批驳回">
      ${steps.map((s, i) => s.type === 'approval' ? `      <bpmn:incoming>${rejectFlowPrefix}${i + 1}</bpmn:incoming>` : '').filter(Boolean).join('\n')}
    </bpmn:endEvent>`)

  // ---------- 组装连线 XML ----------
  const flowParts = []

  steps.forEach((step, i) => {
    const isLast = i === steps.length - 1
    const outId = flowIds[i]

    // 审批节点额外加一条「驳回」连线，指向驳回结束节点
    if (step.type === 'approval') {
      flowParts.push(`    <bpmn:sequenceFlow id="${rejectFlowPrefix}${i + 1}" name="驳回" sourceRef="${nodeIds[i]}" targetRef="${rejectNodeId}">
      <bpmn:conditionExpression xsi:type="bpmn:tFormalExpression">=approved = false</bpmn:conditionExpression>
    </bpmn:sequenceFlow>`)
    }

    if (isLast) return

    const targetId = nodeIds[i + 1]
    let condXml = ''

    // 条件节点：拆成「满足 → 下一节点」和「不满足 → 归档（跳过中间审批）」
    if (step.type === 'condition') {
      condXml = `\n      <bpmn:conditionExpression xsi:type="bpmn:tFormalExpression">${escapeXml(buildFeelCondition(step, false))}</bpmn:conditionExpression>`
      flowParts.push(`    <bpmn:sequenceFlow id="${outId}_else" name="不满足条件" sourceRef="${nodeIds[i]}" targetRef="service_skip">
      <bpmn:conditionExpression xsi:type="bpmn:tFormalExpression">${escapeXml(buildFeelCondition(step, true))}</bpmn:conditionExpression>
    </bpmn:sequenceFlow>`)
    }

    flowParts.push(`    <bpmn:sequenceFlow id="${outId}" name="${step.type === 'condition' ? '满足条件' : ''}" sourceRef="${nodeIds[i]}" targetRef="${targetId}">${condXml}
    </bpmn:sequenceFlow>`)
  })

  // 条件不满足时的跳转目标：一个归档任务 + 结束
  // 说明：这里简化为跳转到最后一个 service 节点；若流程没有 service，则跳到驳回结束
  const skipTarget = steps.some(s => s.type === 'service')
    ? `service_${steps.findIndex(s => s.type === 'service') + 1}`
    : rejectNodeId
  // 上面生成的 else 连线目标先占位，这里统一替换成真实目标
  const flowPartsFixed = flowParts.map(p =>
    p.includes('targetRef="service_skip"') ? p.replace('targetRef="service_skip"', `targetRef="${skipTarget}"`) : p
  )

  // ---------- bpmndi 图形信息 ----------
  // 这段只影响在 Camunda Modeler 里打开时的可视化布局，不影响引擎执行。
  // 用简单的纵向网格排布：每个节点间隔 120px。
  const shapes = steps.map((s, i) => {
    const y = 60 + i * 120
    const w = s.type === 'condition' ? 50 : 100
    const x = s.type === 'condition' ? 325 : 300
    const marker = s.type === 'condition' ? ' isMarkerVisible="true"' : ''
    return `      <bpmndi:BPMNShape id="Shape_${i + 1}" bpmnElement="${nodeIds[i]}"${marker}>
        <dc:Bounds x="${x}" y="${y}" width="${w}" height="80"/>
      </bpmndi:BPMNShape>`
  })
  shapes.push(`      <bpmndi:BPMNShape id="Shape_reject" bpmnElement="${rejectNodeId}">
        <dc:Bounds x="600" y="${60 + steps.length * 120}" width="36" height="36"/>
      </bpmndi:BPMNShape>`)

  const edges = flowPartsFixed.map((p, i) => {
    const idMatch = p.match(/id="([^"]+)"/)
    return `      <bpmndi:BPMNEdge id="Edge_${i + 1}" bpmnElement="${idMatch ? idMatch[1] : 'flow_' + i}">
        <di:waypoint x="350" y="${60 + i * 120 + 40}"/><di:waypoint x="350" y="${60 + (i + 1) * 120}"/>
      </bpmndi:BPMNEdge>`
  })

  // ---------- 组装完整 XML ----------
  // 注意：所有用户输入都经过 escapeXml 转义，防止注入破坏 XML 结构
  return `<?xml version="1.0" encoding="UTF-8"?>
<bpmn:definitions xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                  xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                  xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI"
                  xmlns:dc="http://www.omg.org/spec/DD/20100524/DC"
                  xmlns:di="http://www.omg.org/spec/DD/20100524/DI"
                  xmlns:zeebe="http://camunda.org/schema/zeebe/1.0"
                  id="Definitions_${escapeXml(flow.id || 'process')}"
                  targetNamespace="http://bpmn.io/schema/bpmn"
                  exporter="ss-vue-workflow-designer"
                  exporterVersion="1.0">
  <bpmn:process id="${escapeXml(flow.id || 'process')}" name="${escapeXml(flow.name || '未命名流程')}" isExecutable="true">
${nodeParts.join('\n')}
${flowPartsFixed.join('\n')}
  </bpmn:process>

  <bpmndi:BPMNDiagram id="BPMNDiagram_${escapeXml(flow.id || 'process')}">
    <bpmndi:BPMNPlane id="BPMNPlane_${escapeXml(flow.id || 'process')}" bpmnElement="${escapeXml(flow.id || 'process')}">
${shapes.join('\n')}
${edges.join('\n')}
    </bpmndi:BPMNPlane>
  </bpmndi:BPMNDiagram>
</bpmn:definitions>`
}

/**
 * 校验流程配置
 * ------------------------------------------------------------
 * 在生成 XML 前调用，提前拦截非法配置，避免「部署成功但跑不通」。
 *
 * @param {Object} flow 流程配置
 * @returns {string[]} 错误提示数组，空数组表示校验通过
 */
export function validateFlow(flow) {
  const errors = []
  if (!flow.id || !/^[a-zA-Z][a-zA-Z0-9_]*$/.test(flow.id)) {
    errors.push('流程标识必须是英文字母开头，只能包含字母、数字、下划线')
  }
  if (!flow.name || !flow.name.trim()) {
    errors.push('请填写流程名称')
  }
  if (!flow.steps || flow.steps.length < 2) {
    errors.push('流程至少需要「开始」和「结束」两个节点')
  } else {
    if (flow.steps[0].type !== 'start') errors.push('第一个节点必须是「开始」')
    if (flow.steps[flow.steps.length - 1].type !== 'end') errors.push('最后一个节点必须是「结束」')

    flow.steps.forEach((s, i) => {
      if (s.type === 'approval' && s.mode !== 'user' && !s.role) {
        errors.push(`第 ${i + 1} 步「${s.name || '审批'}」未选择审批角色`)
      }
      if (s.type === 'approval' && s.mode === 'user' && !s.assignee) {
        errors.push(`第 ${i + 1} 步「${s.name || '审批'}」未填写办理人`)
      }
      if (s.type === 'condition' && (s.value === '' || s.value === undefined || s.value === null)) {
        errors.push(`第 ${i + 1} 步条件分支未填写阈值`)
      }
    })
  }
  return errors
}

/**
 * 内置流程模板
 * ------------------------------------------------------------
 * 让业务人员一键载入常用流程，不用从零开始配置。
 * 模板结构与已有的 expense-approval.bpmn / leave-approval.bpmn 保持一致。
 */
export const FLOW_TEMPLATES = {
  // 多级费用报销：4 级审批 + 金额分级（对应 F-204）
  expense: {
    id: 'expenseApprovalDesign',
    name: '多级费用报销审批（设计器版）',
    steps: [
      { type: 'start', name: '提交报销单' },
      { type: 'approval', name: '直属主管审批', mode: 'group', role: 'team_lead' },
      { type: 'condition', name: '金额大于1000', field: 'amount', operator: '>', value: 1000 },
      { type: 'approval', name: '部门经理审批', mode: 'group', role: 'dept_manager' },
      { type: 'condition', name: '金额大于5000', field: 'amount', operator: '>', value: 5000 },
      { type: 'approval', name: '技术总监审批', mode: 'group', role: 'tech_director' },
      { type: 'condition', name: '金额大于20000', field: 'amount', operator: '>', value: 20000 },
      { type: 'approval', name: 'CEO审批', mode: 'group', role: 'ceo' },
      { type: 'service', name: '归档报销单', workerType: 'archiveExpense' },
      { type: 'end', name: '审批通过' }
    ]
  },
  // 请假审批：1 级审批（对应 F-202）
  leave: {
    id: 'leaveApprovalDesign',
    name: '请假审批（设计器版）',
    steps: [
      { type: 'start', name: '提交请假申请' },
      { type: 'approval', name: '部门经理审批', mode: 'user', assignee: 'manager' },
      { type: 'service', name: '归档申请', workerType: 'archiveLeaveRequest' },
      { type: 'end', name: '审批通过' }
    ]
  }
}
