package com.ms.learn.workflow.service;

import com.ms.learn.common.exception.BizException;
import com.ms.learn.workflow.dto.StartProcessRequest;
import com.ms.learn.workflow.dto.WorkflowVO;
import io.camunda.client.CamundaClient;
import io.camunda.client.api.command.CreateProcessInstanceCommandStep1;
import io.camunda.client.api.response.ProcessInstanceEvent;
import io.camunda.client.api.search.enums.ProcessInstanceState;
import io.camunda.client.api.search.request.ProcessInstanceSearchRequest;
import io.camunda.client.api.search.response.ProcessInstance;
import io.camunda.client.api.search.response.Variable;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 流程实例管理服务。
 *
 * <p>职责（对应需求中的"流程实例管理"）：</p>
 * <ul>
 *   <li>发起流程实例；</li>
 *   <li>按流程定义 / 状态 / 业务主键查询实例；</li>
 *   <li>查看与修改流程变量；</li>
 *   <li>取消（终止）流程实例。</li>
 * </ul>
 *
 * <p>关键设计：</p>
 * <p>启动实例时用 {@code bpmnProcessId + latestVersion()}，而不是写死流程定义 key。
 * 这样每次部署新版本后，业务方无需改代码就自动使用最新版本——这也是 Camunda 8
 * 推荐的做法；只有在"必须固定某个历史版本"的场景才改用 processDefinitionKey(version)。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProcessInstanceService {

    private final CamundaClient camundaClient;

    /**
     * 发起流程实例。
     *
     * @param request 启动参数（流程定义 ID、业务主键、初始变量）
     * @return 新建实例的关键信息
     */
    public Map<String, Object> start(StartProcessRequest request) {
        if (request == null || !StringUtils.hasText(request.processDefinitionId())) {
            throw new BizException("processDefinitionId 不能为空");
        }

        // Camunda API 不接受 null 变量集合；用 Map.of() 表示"没有初始变量"
        Map<String, Object> variables = request.variables() == null ? Map.of() : request.variables();

        // 命令式 API 采用 Step 链式构建：bpmnProcessId -> latestVersion -> (可选) businessId -> execute
        CreateProcessInstanceCommandStep1.CreateProcessInstanceCommandStep3 command =
                camundaClient.newCreateInstanceCommand()
                        .bpmnProcessId(request.processDefinitionId())
                        .latestVersion()
                        .variables(variables);

        // 8.9 客户端字段名为 businessId（旧版本叫 businessKey）。
        // 只有传了值才设置，避免把空字符串写入引擎。
        if (StringUtils.hasText(request.businessId())) {
            command.businessId(request.businessId());
        }

        ProcessInstanceEvent event = command.execute();
        log.info("流程实例已创建: processDefinitionId={}, instanceKey={}, businessId={}",
                event.getBpmnProcessId(), event.getProcessInstanceKey(), event.getBusinessId());

        Map<String, Object> result = new HashMap<>();
        result.put("processInstanceKey", event.getProcessInstanceKey());
        result.put("processDefinitionKey", event.getProcessDefinitionKey());
        result.put("processDefinitionId", event.getBpmnProcessId());
        result.put("version", event.getVersion());
        result.put("businessId", event.getBusinessId());
        return result;
    }

    /**
     * 查询流程实例列表。
     *
     * @param processDefinitionId 可选，按 BPMN process id 过滤
     * @param state               可选，按状态过滤（ACTIVE / COMPLETED / TERMINATED）
     * @param businessId          可选，按业务主键过滤
     * @param limit               最多返回条数
     * @return 实例视图列表
     */
    public List<WorkflowVO.Instance> list(String processDefinitionId, String state,
                                          String businessId, int limit) {
        ProcessInstanceSearchRequest request = camundaClient.newProcessInstanceSearchRequest()
                .page(page -> page.from(0).limit(normalizeLimit(limit)));

        request.filter(filter -> {
            if (StringUtils.hasText(processDefinitionId)) {
                filter.processDefinitionId(processDefinitionId);
            }
            if (StringUtils.hasText(businessId)) {
                filter.businessId(businessId);
            }
            if (StringUtils.hasText(state)) {
                // 状态字符串转枚举；非法值直接抛业务异常，避免静默返回空列表
                try {
                    filter.state(ProcessInstanceState.valueOf(state.toUpperCase()));
                } catch (IllegalArgumentException e) {
                    throw new BizException("不支持的流程实例状态: " + state);
                }
            }
        });

        return request.execute().items().stream().map(this::toVO).toList();
    }

    /**
     * 查询单个流程实例详情。
     *
     * @param processInstanceKey 实例 key
     * @return 实例视图；不存在时返回 null
     */
    public WorkflowVO.Instance get(long processInstanceKey) {
        try {
            return toVO(camundaClient.newProcessInstanceGetRequest(processInstanceKey).execute());
        } catch (RuntimeException e) {
            // 引擎查不到时会抛 404 类异常；这里统一转成 null，由 Controller 决定返回 404
            log.debug("查询流程实例失败, key={}, 原因={}", processInstanceKey, e.getMessage());
            return null;
        }
    }

    /**
     * 查询流程实例的当前变量。
     *
     * <p>查询走 REST 的 Variable Search API，返回的 value 是 JSON 字符串
     * （字符串值会带引号），前端展示时可再做一层反序列化。</p>
     */
    public List<WorkflowVO.Variable> variables(long processInstanceKey, int limit) {
        return camundaClient.newVariableSearchRequest()
                .filter(filter -> filter.processInstanceKey(processInstanceKey))
                .page(page -> page.from(0).limit(normalizeLimit(limit)))
                .execute()
                .items()
                .stream()
                .map(this::toVO)
                .toList();
    }

    /**
     * 批量设置流程变量（全局作用域，流程内所有节点可见）。
     *
     * @param processInstanceKey 实例 key
     * @param variables          待写入的变量
     */
    public void setVariables(long processInstanceKey, Map<String, Object> variables) {
        if (variables == null || variables.isEmpty()) {
            throw new BizException("变量集合不能为空");
        }
        camundaClient.newSetVariablesCommand(processInstanceKey)
                .variables(variables)
                // local=false 表示写到流程实例作用域；若写 true 则只作用于某个元素实例
                .local(false)
                .execute();
        log.info("已更新流程变量: processInstanceKey={}, keys={}", processInstanceKey, variables.keySet());
    }

    /**
     * 取消流程实例（等价于 Flowable 的 deleteProcessInstance）。
     *
     * <p>取消后该实例不再继续执行，正在等待的用户任务也会一并取消。</p>
     */
    public void cancel(long processInstanceKey) {
        camundaClient.newCancelInstanceCommand(processInstanceKey).execute();
        log.info("流程实例已取消: key={}", processInstanceKey);
    }

    /** SDK 响应对象转 VO */
    private WorkflowVO.Instance toVO(ProcessInstance instance) {
        return new WorkflowVO.Instance(
                instance.getProcessInstanceKey(),
                instance.getProcessDefinitionId(),
                instance.getProcessDefinitionName(),
                instance.getProcessDefinitionVersion(),
                instance.getState() == null ? null : instance.getState().name(),
                instance.getBusinessId(),
                instance.getStartDate(),
                instance.getEndDate(),
                instance.getHasIncident()
        );
    }

    /** SDK 变量对象转 VO */
    private WorkflowVO.Variable toVO(Variable variable) {
        return new WorkflowVO.Variable(
                variable.getName(),
                variable.getValue(),
                variable.getScopeKey(),
                variable.getProcessInstanceKey()
        );
    }

    private int normalizeLimit(int limit) {
        if (limit <= 0) {
            return 50;
        }
        return Math.min(limit, 200);
    }
}
