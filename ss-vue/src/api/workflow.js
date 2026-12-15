/**
 * 工作流中心 API 封装
 * ============================================================
 * 在项目中位置：ss-vue/src/api/workflow.js
 *
 * 职责：
 *   把后端 workflow-center 的接口封装成前端易用的函数，供「可视化流程设计器」
 *   和其他工作流页面（定义列表 / 发起 / 待办 / 审批）调用。
 *
 * 关键概念（新手必读）：
 *   1. http 实例在 src/api/http.js，baseURL 是 '/api'，
 *      通过 Vite 代理转发到网关 8000，再由网关路由到 workflow-center 8010。
 *   2. 后端统一返回 Result 结构 {code, message, data}，
 *      http 拦截器已经拆掉外层，所以这里拿到的 res 就是 data 部分。
 *   3. Camunda 的 key 是 64 位整数（如 2251799813685339），
 *      JavaScript 的 Number 只有 53 位精度，超过会丢精度。学习项目数据量小通常不触发，
 *      生产环境建议后端把 key 转成字符串返回（见 workflow-center/README.md 的说明）。
 *
 * 与需求文档的对应：F-303-05（一键发布）、F-303-06（流程管理）。
 */

import http from './http'

/**
 * 一键发布：把设计器生成的 BPMN XML 部署到 Camunda 引擎
 * ------------------------------------------------------------
 * @param {string} xml          完整 BPMN XML 文本
 * @param {string} resourceName 资源文件名，如 expenseApprovalDesign.bpmn
 * @returns {Promise<Object>} 部署结果 {key, processDefinitionIds, versions}
 */
export function deployBpmnXml(xml, resourceName) {
  return http.post('/workflow/definitions/deploy-xml', {
    xml,
    resourceName
  })
}

/**
 * 查询流程定义列表
 * ------------------------------------------------------------
 * @param {boolean} latestOnly 是否只返回最新版本（默认 true）
 * @param {number} limit       最多返回条数
 * @returns {Promise<Array>} 流程定义数组
 */
export function listDefinitions(latestOnly = true, limit = 50) {
  return http.get('/workflow/definitions', {
    params: { latestOnly, limit }
  })
}

/**
 * 查看流程定义的 BPMN XML 原文
 * ------------------------------------------------------------
 * 注意：这个接口返回的是 text/plain，不是 JSON，
 * 所以不能走 http 实例（拦截器会尝试解析 JSON），用原生 fetch 更合适。
 *
 * @param {number|string} key 流程定义内部 key
 * @returns {Promise<string>} BPMN XML 文本
 */
export async function getDefinitionXml(key) {
  const response = await fetch(`/api/workflow/definitions/${key}/xml`)
  if (!response.ok) {
    throw new Error(`获取流程定义 XML 失败: HTTP ${response.status}`)
  }
  return response.text()
}

/**
 * 发起一个流程实例
 * ------------------------------------------------------------
 * @param {Object} data 启动参数
 *   - data.processDefinitionId {string} 流程标识（BPMN 里的 process id）
 *   - data.businessId          {string} 业务单号
 *   - data.variables           {Object}  初始流程变量，如 {amount: 26000, applicant: '张三'}
 * @returns {Promise<Object>} 实例信息 {processInstanceKey, ...}
 */
export function startProcessInstance(data) {
  return http.post('/workflow/instances', data)
}

/**
 * 查询流程实例列表
 * ------------------------------------------------------------
 * @param {Object} params 过滤条件 {processDefinitionId, state, businessId, limit}
 * @returns {Promise<Array>} 流程实例数组
 */
export function listInstances(params = {}) {
  return http.get('/workflow/instances', { params })
}

/**
 * 按角色/办理人查询任务列表（待办 / 已办）
 * ------------------------------------------------------------
 * @param {Object} params 过滤条件
 *   - candidateGroup {string} 候选角色组，如 team_lead
 *   - assignee       {string} 办理人
 *   - state          {string} CREATED（待办）/ COMPLETED（已办）
 *   - processInstanceKey {number} 所属流程实例 key
 * @returns {Promise<Array>} 任务数组
 */
export function listTasks(params = {}) {
  return http.get('/workflow/tasks', { params })
}

/**
 * 认领任务
 * ------------------------------------------------------------
 * @param {number|string} taskKey 任务 key
 * @param {string} assignee       认领人
 * @returns {Promise<void>}
 */
export function assignTask(taskKey, assignee) {
  return http.post(`/workflow/tasks/${taskKey}/assign`, {
    assignee,
    allowOverride: false
  })
}

/**
 * 完成任务（审批通过或驳回）
 * ------------------------------------------------------------
 * @param {number|string} taskKey 任务 key
 * @param {Object} data
 *   - data.variables {Object} 审批变量，如 {approved: true, comment: '同意'}
 *   - data.action    {string} approve / reject（会写入审计日志）
 * @returns {Promise<void>}
 */
export function completeTask(taskKey, data) {
  return http.post(`/workflow/tasks/${taskKey}/complete`, data)
}

/**
 * 查询指定任务的审批留痕
 * ------------------------------------------------------------
 * @param {number|string} taskKey 任务 key
 * @returns {Promise<Array>} 审计日志数组
 */
export function getTaskAudit(taskKey) {
  return http.get(`/workflow/tasks/${taskKey}/audit`)
}
