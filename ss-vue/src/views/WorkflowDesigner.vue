<template>
  <div class="designer-page">
    <!-- ==================== 顶部标题与模板区 ==================== -->
    <el-card class="header-card">
      <template #header>
        <div class="card-header">
          <span>🎨 可视化流程设计器</span>
          <el-tag type="info" size="small">业务人员无需懂 BPMN，点选配置即可发布</el-tag>
        </div>
      </template>

      <el-alert
        title="使用说明：先选模板或填基本信息，再按顺序添加节点并配置，最后点「发布到引擎」。不熟悉 BPMN 也没关系，照着业务步骤配就行。"
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 16px"
      />

      <div class="template-bar">
        <span class="label">快速开始：</span>
        <el-button type="primary" plain size="small" @click="loadTemplate('expense')">
          📋 载入「多级费用报销」模板
        </el-button>
        <el-button type="success" plain size="small" @click="loadTemplate('leave')">
          🏖️ 载入「请假审批」模板
        </el-button>
        <el-button size="small" @click="resetFlow">🗑️ 清空重来</el-button>
      </div>
    </el-card>

    <!-- ==================== 第 1 步：流程基本信息 ==================== -->
    <el-card class="section-card">
      <template #header>
        <div class="card-header">
          <span class="step-title"><el-tag type="primary">1</el-tag> 流程基本信息</span>
        </div>
      </template>

      <el-form :model="flow" label-width="120px" class="basic-form">
        <el-form-item label="流程名称" required>
          <el-input
            v-model="flow.name"
            placeholder="例如：费用报销审批"
            maxlength="50"
            show-word-limit
          />
          <div class="field-hint">业务人员看到的名字，随便起，方便识别即可</div>
        </el-form-item>

        <el-form-item label="流程标识" required>
          <el-input
            v-model="flow.id"
            placeholder="例如：expenseApproval"
            maxlength="40"
          />
          <div class="field-hint">
            英文 + 数字，字母开头，不能有空格和中文。发布后接口用这个标识发起流程。
          </div>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- ==================== 第 2 步：节点编排 ==================== -->
    <el-card class="section-card">
      <template #header>
        <div class="card-header">
          <span class="step-title"><el-tag type="primary">2</el-tag> 编排审批步骤</span>
          <el-tag type="warning" size="small">按顺序从上到下执行</el-tag>
        </div>
      </template>

      <!-- 节点工具箱：点一下就把节点加到列表末尾 -->
      <div class="toolbox">
        <span class="label">添加节点：</span>
        <el-button
          v-for="tool in nodeTools"
          :key="tool.type"
          :type="tool.buttonType"
          plain
          size="small"
          @click="addNode(tool.type)"
        >
          {{ tool.icon }} {{ tool.label }}
        </el-button>
      </div>

      <!-- 步骤卡片列表：每个节点一张卡片，可展开配置 -->
      <div class="step-list">
        <div
          v-for="(step, index) in flow.steps"
          :key="step._uid"
          class="step-card"
          :class="{ 'step-card-active': activeStepUid === step._uid }"
        >
          <!-- 卡片头部：序号 + 类型 + 名称 + 操作按钮 -->
          <div class="step-card-header" @click="toggleStep(step)">
            <el-tag class="step-index" type="info" effect="plain">{{ index + 1 }}</el-tag>
            <span class="step-icon">{{ getNodeMeta(step.type).icon }}</span>
            <span class="step-name">{{ step.name || getNodeMeta(step.type).label }}</span>
            <el-tag size="small" :type="getNodeMeta(step.type).tagType">
              {{ getNodeMeta(step.type).label }}
            </el-tag>

            <div class="step-actions" @click.stop>
              <el-tooltip content="上移" placement="top">
                <el-button link :disabled="index === 0" @click="moveStep(index, -1)">⬆️</el-button>
              </el-tooltip>
              <el-tooltip content="下移" placement="top">
                <el-button link :disabled="index === flow.steps.length - 1" @click="moveStep(index, 1)">⬇️</el-button>
              </el-tooltip>
              <el-tooltip content="删除节点" placement="top">
                <el-button link type="danger" @click="removeStep(index)">🗑️</el-button>
              </el-tooltip>
              <el-button link @click="toggleStep(step)">
                {{ activeStepUid === step._uid ? '收起 ▲' : '配置 ▼' }}
              </el-button>
            </div>
          </div>

          <!-- 卡片展开区：按节点类型显示不同的配置表单 -->
          <div v-if="activeStepUid === step._uid" class="step-config">
            <!-- 通用：节点名称 -->
            <el-form :model="step" label-width="100px" size="small">
              <el-form-item :label="step.type === 'condition' ? '条件说明' : '节点名称'">
                <el-input
                  v-model="step.name"
                  :placeholder="step.type === 'condition' ? '例如：金额大于1000元' : '例如：部门经理审批'"
                />
              </el-form-item>

              <!-- 审批节点：选择角色或指定人 -->
              <template v-if="step.type === 'approval'">
                <el-form-item label="分配方式">
                  <el-radio-group v-model="step.mode">
                    <el-radio value="group">按角色（推荐）</el-radio>
                    <el-radio value="user">指定人</el-radio>
                  </el-radio-group>
                  <div class="field-hint">
                    按角色：同角色的所有人都能看到这个待办，谁先谁处理；指定人：只有填的人能处理。
                  </div>
                </el-form-item>

                <el-form-item v-if="step.mode === 'group'" label="审批角色" required>
                  <el-select v-model="step.role" placeholder="请选择角色" style="width: 100%">
                    <el-option
                      v-for="role in roleOptions"
                      :key="role.value"
                      :label="role.label"
                      :value="role.value"
                    />
                  </el-select>
                  <div class="field-hint">角色来自用户模块，如「直属主管」「部门经理」</div>
                </el-form-item>

                <el-form-item v-if="step.mode === 'user'" label="办理人" required>
                  <el-input v-model="step.assignee" placeholder="例如：manager" />
                </el-form-item>
              </template>

              <!-- 条件节点：字段 + 运算符 + 阈值 -->
              <template v-if="step.type === 'condition'">
                <el-form-item label="判断字段">
                  <el-select v-model="step.field" style="width: 100%">
                    <el-option label="报销金额 (amount)" value="amount" />
                    <el-option label="请假天数 (days)" value="days" />
                  </el-select>
                </el-form-item>
                <el-form-item label="判断条件">
                  <el-select v-model="step.operator" style="width: 100px">
                    <el-option label="大于 >" value=">" />
                    <el-option label="大于等于 >=" value=">=" />
                    <el-option label="小于 <" value="<" />
                    <el-option label="小于等于 <=" value="<=" />
                    <el-option label="等于 =" value="=" />
                  </el-select>
                  <el-input-number
                    v-model="step.value"
                    :min="0"
                    controls-position="right"
                    style="margin-left: 8px; width: 160px"
                  />
                  <div class="field-hint">
                    满足这个条件就继续往下一级审批；不满足就直接跳到归档节点，不再升级。
                  </div>
                </el-form-item>
              </template>

              <!-- 自动任务节点：Worker 类型 -->
              <template v-if="step.type === 'service'">
                <el-form-item label="任务类型" required>
                  <el-select v-model="step.workerType" style="width: 100%">
                    <el-option label="报销归档 (archiveExpense)" value="archiveExpense" />
                    <el-option label="请假归档 (archiveLeaveRequest)" value="archiveLeaveRequest" />
                  </el-select>
                  <div class="field-hint">对应后端自动处理的程序，选错会导致流程卡住</div>
                </el-form-item>
              </template>

              <!-- 开始节点提示 -->
              <el-alert
                v-if="step.type === 'start'"
                title="流程从这里开始。发起流程时填写的业务数据（如金额、申请人）会从这里进入。"
                type="info"
                :closable="false"
              />

              <!-- 结束节点提示 -->
              <el-alert
                v-if="step.type === 'end'"
                title="流程审批通过后到这里结束。审批不通过会自动走到「审批驳回」结束节点，无需配置。"
                type="info"
                :closable="false"
              />
            </el-form>
          </div>
        </div>

        <el-empty v-if="flow.steps.length === 0" description="还没有节点，点上面的按钮添加，或先载入模板" />
      </div>
    </el-card>

    <!-- ==================== 第 3 步：预览与发布 ==================== -->
    <el-card class="section-card">
      <template #header>
        <div class="card-header">
          <span class="step-title"><el-tag type="primary">3</el-tag> 预览并发布</span>
        </div>
      </template>

      <el-row :gutter="20">
        <!-- 左：图形化预览 -->
        <el-col :span="12">
          <div class="preview-title">📊 流程预览</div>
          <div class="flow-preview">
            <template v-for="(step, index) in flow.steps" :key="step._uid">
              <div class="preview-node" :class="'preview-' + step.type">
                <span class="preview-icon">{{ getNodeMeta(step.type).icon }}</span>
                <span>{{ step.name || getNodeMeta(step.type).label }}</span>
                <span v-if="step.role" class="preview-role">（{{ getRoleLabel(step.role) }}）</span>
                <span v-if="step.type === 'condition'" class="preview-role">
                  （{{ step.field }} {{ step.operator }} {{ step.value }}）
                </span>
              </div>
              <div v-if="index < flow.steps.length - 1" class="preview-arrow">⬇️</div>
            </template>
            <div v-if="flow.steps.length === 0" class="preview-empty">配置节点后这里会显示流程图</div>
          </div>
        </el-col>

        <!-- 右：BPMN XML 预览 -->
        <el-col :span="12">
          <div class="preview-title">
            📄 生成的 BPMN（技术细节，一般不用看）
            <el-button link type="primary" size="small" @click="openGeneratedXml">查看完整 XML</el-button>
          </div>
          <el-alert
            title="下面是自动生成的流程定义，引擎按它执行。业务人员不需要改，发布前可让技术人员核对。"
            type="info"
            :closable="false"
            show-icon
          />
          <div class="xml-summary">
            <el-tag>节点数：{{ flow.steps.length }}</el-tag>
            <el-tag type="success">审批节点：{{ approvalCount }}</el-tag>
            <el-tag type="warning">条件分支：{{ conditionCount }}</el-tag>
          </div>
        </el-col>
      </el-row>

      <!-- 发布按钮区 -->
      <div class="publish-bar">
        <el-button
          type="primary"
          size="large"
          :loading="publishing"
          :disabled="flow.steps.length === 0"
          @click="publishFlow"
        >
          🚀 发布到引擎
        </el-button>
        <span class="publish-hint">发布后流程立即生效，可以发起实例了</span>
      </div>
    </el-card>

    <!-- ==================== 流程管理区：定义列表 + 发起实例 ==================== -->
    <el-card class="section-card">
      <template #header>
        <div class="card-header">
          <span>📂 已发布的流程</span>
          <el-button size="small" @click="loadDefinitions" :loading="loadingDefs">🔄 刷新</el-button>
        </div>
      </template>

      <el-table :data="definitions" border v-loading="loadingDefs" size="small">
        <el-table-column prop="id" label="流程标识" width="180" />
        <el-table-column prop="name" label="流程名称" min-width="160" />
        <el-table-column prop="version" label="版本" width="80" />
        <el-table-column prop="state" label="状态" width="100" />
        <el-table-column label="操作" width="220">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openStartDialog(row)">发起实例</el-button>
            <el-button link size="small" @click="showXml(row)">查看 XML</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- ==================== 弹窗：完整 XML ==================== -->
    <el-dialog v-model="xmlDialogVisible" :title="xmlTitle" width="70%" top="5vh">
      <pre class="xml-code">{{ dialogXml }}</pre>
      <template #footer>
        <el-button @click="copyXml">📋 复制 XML</el-button>
        <el-button type="primary" @click="xmlDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- ==================== 弹窗：发起流程实例 ==================== -->
    <el-dialog v-model="startDialogVisible" title="发起流程实例" width="500px">
      <el-form :model="startForm" label-width="100px">
        <el-form-item label="业务单号">
          <el-input v-model="startForm.businessId" placeholder="例如：EXP-2026-001" />
        </el-form-item>
        <el-form-item label="申请人">
          <el-input v-model="startForm.applicant" placeholder="例如：张三" />
        </el-form-item>
        <el-form-item label="报销金额">
          <el-input-number v-model="startForm.amount" :min="0" style="width: 100%" />
        </el-form-item>
        <el-form-item label="事由">
          <el-input v-model="startForm.reason" placeholder="例如：服务器采购" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="startDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="starting" @click="startInstance">发起</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * 可视化流程设计器 - 交互逻辑
 * ============================================================
 * 这是 Vue 3 的 <script setup> 写法：变量和函数声明后模板里直接可用，
 * 不需要像 Options API 那样写 data()/methods() 返回。
 *
 * 响应式原理（新手必读）：
 *   ref(...)    包装一个值，改值时页面自动更新（用于单个值：数字、字符串、布尔）
 *   computed(...) 根据其他响应式值自动计算，依赖变化时自动重算（用于派生数据）
 */

import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  generateBpmnXml,
  validateFlow,
  FLOW_TEMPLATES
} from '../utils/bpmnGenerator'
import {
  deployBpmnXml,
  listDefinitions,
  startProcessInstance
} from '../api/workflow'

// ==================== 常量定义 ====================

/**
 * 节点元信息：界面上显示的图标、名称、颜色标签
 * 与 bpmnGenerator.js 的 ID_PREFIX 一一对应
 */
const NODE_META = {
  start: { icon: '🟢', label: '开始', tagType: 'success', buttonType: 'success' },
  approval: { icon: '👤', label: '审批', tagType: 'primary', buttonType: 'primary' },
  condition: { icon: '🔀', label: '条件分支', tagType: 'warning', buttonType: 'warning' },
  service: { icon: '⚙️', label: '自动任务', tagType: 'info', buttonType: 'info' },
  end: { icon: '🔴', label: '结束', tagType: 'danger', buttonType: 'danger' }
}

/** 工具箱按钮列表（从元信息转换而来） */
const nodeTools = ['start', 'approval', 'condition', 'service', 'end'].map(type => ({
  type,
  ...NODE_META[type]
}))

/** 可选审批角色（对应 service-user 模块的 t_role.code） */
const roleOptions = [
  { value: 'employee', label: '员工 (employee)' },
  { value: 'team_lead', label: '直属主管 (team_lead)' },
  { value: 'dept_manager', label: '部门经理 (dept_manager)' },
  { value: 'tech_director', label: '技术总监 (tech_director)' },
  { value: 'ceo', label: 'CEO (ceo)' },
  { value: 'admin', label: '管理员 (admin)' }
]

// ==================== 响应式状态 ====================

/** 当前正在编辑的流程配置（整个设计器的核心数据） */
const flow = reactive({
  id: '',
  name: '',
  steps: []
})

/** 当前展开配置的节点 uid（同一时间只展开一个，界面更清爽） */
const activeStepUid = ref(null)

/** 是否正在发布（控制按钮 loading 状态） */
const publishing = ref(false)

/** 是否显示完整 XML 弹窗 */
const xmlDialogVisible = ref(false)

/** 已发布的流程定义列表 */
const definitions = ref([])
const loadingDefs = ref(false)

/** 发起实例弹窗 */
const startDialogVisible = ref(false)
const starting = ref(false)
const currentDefinition = ref(null)
const startForm = reactive({
  businessId: '',
  applicant: '',
  amount: 0,
  reason: ''
})

/** 给节点生成唯一 uid 的计数器（Vue 列表渲染需要稳定的 key） */
let uidCounter = 0
function nextUid() {
  uidCounter += 1
  return `step_${uidCounter}`
}

// ==================== 计算属性 ====================

/** 审批节点数量 */
const approvalCount = computed(() => flow.steps.filter(s => s.type === 'approval').length)

/** 条件分支数量 */
const conditionCount = computed(() => flow.steps.filter(s => s.type === 'condition').length)

/** 实时生成的 BPMN XML（flow 任何字段变化都会自动重算） */
const generatedXml = computed(() => generateBpmnXml(flow))

/** 已发布流程的 XML（查看已发布流程时从后端读取，存这里） */
const importedXml = ref('')
const xmlTitle = ref('生成的 BPMN XML')

/**
 * 弹窗里显示的 XML：优先显示已发布流程的，没有则显示当前设计器生成的
 * 用计算属性而不是普通变量，保证设计器配置变化时弹窗内容也跟着更新
 */
const dialogXml = computed(() => importedXml.value || generatedXml.value)

// ==================== 工具函数 ====================

/** 根据节点类型取元信息 */
function getNodeMeta(type) {
  return NODE_META[type] || { icon: '❓', label: type, tagType: 'info' }
}

/** 把角色码转成中文名，用于预览显示 */
function getRoleLabel(code) {
  return roleOptions.find(r => r.value === code)?.label || code
}

// ==================== 节点操作 ====================

/**
 * 添加一个节点到步骤列表末尾
 * 注意：开始/结束节点只允许一个，避免生成非法 BPMN
 */
function addNode(type) {
  if ((type === 'start' || type === 'end') && flow.steps.some(s => s.type === type)) {
    ElMessage.warning(`${NODE_META[type].label}节点只能有一个`)
    return
  }

  // 默认配置：不同节点类型预填不同字段，减少业务人员输入
  const defaults = {
    start: { name: '提交申请' },
    approval: { name: '审批节点', mode: 'group', role: '' },
    condition: { name: '条件判断', field: 'amount', operator: '>', value: 1000 },
    service: { name: '归档', workerType: 'archiveExpense' },
    end: { name: '审批通过' }
  }

  const newStep = { type, _uid: nextUid(), ...defaults[type] }
  flow.steps.push(newStep)
  // 新加的节点自动展开配置，方便马上填写
  activeStepUid.value = newStep._uid
}

/** 展开/收起节点配置面板 */
function toggleStep(step) {
  activeStepUid.value = activeStepUid.value === step._uid ? null : step._uid
}

/** 上移/下移节点（交换数组元素位置） */
function moveStep(index, direction) {
  const target = index + direction
  if (target < 0 || target >= flow.steps.length) return
  // Vue 3 的 reactive 数组用解构赋值交换，能触发响应式更新
  const temp = flow.steps[index]
  flow.steps[index] = flow.steps[target]
  flow.steps[target] = temp
}

/** 删除节点 */
function removeStep(index) {
  flow.steps.splice(index, 1)
  if (activeStepUid.value === flow.steps[index]?._uid) {
    activeStepUid.value = null
  }
}

/** 载入内置模板（深拷贝，避免修改模板常量本身） */
function loadTemplate(key) {
  const template = FLOW_TEMPLATES[key]
  if (!template) return
  flow.id = template.id
  flow.name = template.name
  flow.steps = template.steps.map(s => ({ ...s, _uid: nextUid() }))
  activeStepUid.value = null
  ElMessage.success(`已载入「${template.name}」模板，可按需修改`)
}

/** 清空重来 */
function resetFlow() {
  flow.id = ''
  flow.name = ''
  flow.steps = []
  activeStepUid.value = null
}

// ==================== 发布与流程管理 ====================

/**
 * 一键发布：校验 → 生成 XML → 调后端接口部署
 */
async function publishFlow() {
  // 第 1 步：前端校验，提前拦截明显错误
  const errors = validateFlow(flow)
  if (errors.length > 0) {
    ElMessage.error('配置有误：' + errors[0])
    return
  }

  publishing.value = true
  try {
    const resourceName = `${flow.id}.bpmn`
    const result = await deployBpmnXml(generatedXml.value, resourceName)
    const ids = result?.processDefinitionIds || []
    const versions = result?.versions || []
    ElMessage.success({
      message: `发布成功！流程标识：${ids.join(', ')}，版本：${versions.join(', ')}`,
      duration: 4000
    })
    // 发布成功后刷新定义列表，让用户马上看到
    await loadDefinitions()
  } catch (e) {
    console.error('发布失败:', e)
    ElMessage.error('发布失败：' + (e.response?.data?.message || e.message || '未知错误'))
  } finally {
    publishing.value = false
  }
}

/** 加载已发布的流程定义列表 */
async function loadDefinitions() {
  loadingDefs.value = true
  try {
    const res = await listDefinitions(true, 100)
    definitions.value = res || []
  } catch (e) {
    console.error('加载流程定义失败:', e)
    ElMessage.error('加载流程定义失败：' + (e.response?.data?.message || e.message))
    definitions.value = []
  } finally {
    loadingDefs.value = false
  }
}

/** 打开发起实例弹窗 */
function openStartDialog(row) {
  currentDefinition.value = row
  startForm.businessId = `DEMO-${Date.now()}`
  startForm.applicant = ''
  startForm.amount = 0
  startForm.reason = ''
  startDialogVisible.value = true
}

/** 发起流程实例 */
async function startInstance() {
  if (!currentDefinition.value) return
  starting.value = true
  try {
    const result = await startProcessInstance({
      processDefinitionId: currentDefinition.value.id,
      businessId: startForm.businessId,
      variables: {
        applicant: startForm.applicant,
        amount: startForm.amount,
        reason: startForm.reason
      }
    })
    ElMessage.success(`发起成功！实例 key：${result?.processInstanceKey}`)
    startDialogVisible.value = false
  } catch (e) {
    console.error('发起流程失败:', e)
    ElMessage.error('发起失败：' + (e.response?.data?.message || e.message))
  } finally {
    starting.value = false
  }
}

/** 查看已发布流程的 XML（调后端接口读取） */
async function showXml(row) {
  try {
    const response = await fetch(`/api/workflow/definitions/${row.key}/xml`)
    if (!response.ok) throw new Error(`HTTP ${response.status}`)
    // 后端返回 text/plain，直接读文本
    importedXml.value = await response.text()
    xmlTitle.value = `${row.name}（v${row.version}）的 XML`
    xmlDialogVisible.value = true
  } catch (e) {
    ElMessage.error('读取 XML 失败：' + e.message)
  }
}

/** 查看当前设计器生成的 XML（先清空已发布流程的 XML） */
function openGeneratedXml() {
  importedXml.value = ''
  xmlTitle.value = '设计器生成的 BPMN XML'
  xmlDialogVisible.value = true
}

/** 复制 XML 到剪贴板 */
async function copyXml() {
  try {
    await navigator.clipboard.writeText(dialogXml.value)
    ElMessage.success('已复制到剪贴板')
  } catch (e) {
    ElMessage.warning('复制失败，请手动选中文本复制')
  }
}

// 页面加载时先拉取已发布的流程列表
onMounted(() => {
  loadDefinitions()
})
</script>

<style scoped>
/* ==================== 页面整体布局 ==================== */
.designer-page {
  padding: 16px;
  max-width: 1400px;
  margin: 0 auto;
}

.header-card,
.section-card {
  margin-bottom: 16px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-weight: 600;
}

.step-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
}

.label {
  font-size: 13px;
  color: #606266;
  font-weight: 500;
}

/* ==================== 模板工具栏 ==================== */
.template-bar,
.toolbox {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

/* ==================== 基本信息表单 ==================== */
.basic-form {
  max-width: 700px;
}

/* 字段说明文字：比正文小、灰色，帮助业务人员理解字段含义 */
.field-hint {
  font-size: 12px;
  color: #909399;
  line-height: 1.5;
  margin-top: 4px;
}

/* ==================== 步骤卡片列表 ==================== */
.step-list {
  margin-top: 16px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.step-card {
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  background: #fff;
  transition: all 0.2s;
}

.step-card:hover {
  border-color: #409eff;
}

.step-card-active {
  border-color: #409eff;
  box-shadow: 0 2px 8px rgba(64, 158, 255, 0.15);
}

.step-card-header {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  cursor: pointer;
  user-select: none;
}

.step-index {
  min-width: 32px;
  text-align: center;
}

.step-icon {
  font-size: 18px;
}

.step-name {
  flex: 1;
  font-weight: 500;
}

.step-actions {
  display: flex;
  gap: 2px;
}

/* 节点配置展开区 */
.step-config {
  padding: 12px 16px 16px;
  border-top: 1px dashed #e4e7ed;
  background: #fafcff;
  border-radius: 0 0 6px 6px;
}

/* ==================== 预览区 ==================== */
.preview-title {
  font-weight: 600;
  margin-bottom: 12px;
  display: flex;
  align-items: center;
  gap: 10px;
}

.flow-preview {
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  padding: 16px;
  background: #fafafa;
  min-height: 200px;
  max-height: 480px;
  overflow-y: auto;
}

.preview-node {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  border-radius: 6px;
  background: #fff;
  border: 1px solid #dcdfe6;
  font-size: 13px;
  flex-wrap: wrap;
}

.preview-icon {
  font-size: 16px;
}

.preview-role {
  color: #909399;
  font-size: 12px;
}

.preview-arrow {
  text-align: center;
  padding: 4px 0;
  font-size: 12px;
}

/* 不同类型节点的预览色条 */
.preview-start { border-left: 4px solid #67c23a; }
.preview-approval { border-left: 4px solid #409eff; }
.preview-condition { border-left: 4px solid #e6a23c; }
.preview-service { border-left: 4px solid #909399; }
.preview-end { border-left: 4px solid #f56c6c; }

.preview-empty {
  color: #c0c4cc;
  text-align: center;
  padding: 60px 0;
}

.xml-summary {
  margin-top: 12px;
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

/* ==================== 发布栏 ==================== */
.publish-bar {
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px solid #ebeef5;
  display: flex;
  align-items: center;
  gap: 16px;
}

.publish-hint {
  font-size: 13px;
  color: #909399;
}

/* ==================== XML 弹窗 ==================== */
.xml-code {
  background: #1d1e1f;
  color: #d4d4d4;
  padding: 16px;
  border-radius: 6px;
  font-size: 12px;
  line-height: 1.6;
  max-height: 65vh;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
