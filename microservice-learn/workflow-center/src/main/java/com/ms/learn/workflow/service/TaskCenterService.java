package com.ms.learn.workflow.service;

import com.ms.learn.common.exception.BizException;
import com.ms.learn.workflow.dto.AssignTaskRequest;
import com.ms.learn.workflow.dto.CompleteTaskRequest;
import com.ms.learn.workflow.dto.WorkflowVO;
import io.camunda.client.CamundaClient;
import io.camunda.client.api.search.enums.UserTaskState;
import io.camunda.client.api.search.request.UserTaskSearchRequest;
import io.camunda.client.api.search.response.AuditLogResult;
import io.camunda.client.api.search.response.UserTask;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 用户任务中心（待办/已办）。
 *
 * <p>职责（对应需求中的"任务中心"）：</p>
 * <ul>
 *   <li>按办理人 / 状态 / 流程实例查询任务；</li>
 *   <li>认领（assign）与完成（complete）任务；</li>
 *   <li>查询任务审计日志，实现审批留痕。</li>
 * </ul>
 *
 * <p>与 Camunda 8 Tasklist 的关系：</p>
 * <p>本模块不是要替代 Tasklist，而是把任务能力以业务方更易接入的 REST API 暴露出来。
 * 运维人员仍可用 Tasklist（http://localhost:8080/tasklist）查看和完成任务，
 * 两边操作的是同一份引擎数据。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TaskCenterService {

    private final CamundaClient camundaClient;

    /**
     * 查询用户任务列表。
     *
     * @param assignee          办理人（传空表示不过滤）
     * @param candidateGroup    候选角色组（传空表示不过滤），对应 BPMN 中 userTask 的 candidateGroups，
     *                          如 team_lead / dept_manager / tech_director / ceo；
     *                          多级报销审批 demo 用它实现"按角色查待办"
     * @param state             任务状态（CREATED / COMPLETED / CANCELED，传空表示不过滤）
     * @param processInstanceKey 流程实例 key（传空表示不过滤）
     * @param limit             最多返回条数
     * @return 任务视图列表
     */
    public List<WorkflowVO.Task> list(String assignee, String candidateGroup, String state,
                                      Long processInstanceKey, int limit) {
        UserTaskSearchRequest request = camundaClient.newUserTaskSearchRequest()
                .page(page -> page.from(0).limit(normalizeLimit(limit)));

        request.filter(filter -> {
            if (StringUtils.hasText(assignee)) {
                filter.assignee(assignee);
            }
            if (StringUtils.hasText(candidateGroup)) {
                filter.candidateGroup(candidateGroup);
            }
            if (processInstanceKey != null) {
                filter.processInstanceKey(processInstanceKey);
            }
            if (StringUtils.hasText(state)) {
                try {
                    filter.state(UserTaskState.valueOf(state.toUpperCase()));
                } catch (IllegalArgumentException e) {
                    throw new BizException("不支持的任务状态: " + state);
                }
            }
        });

        return request.execute().items().stream().map(this::toVO).toList();
    }

    /**
     * 查看单个任务详情。
     */
    public WorkflowVO.Task get(long userTaskKey) {
        try {
            return toVO(camundaClient.newUserTaskGetRequest(userTaskKey).execute());
        } catch (RuntimeException e) {
            log.debug("查询用户任务失败, key={}, 原因={}", userTaskKey, e.getMessage());
            return null;
        }
    }

    /**
     * 认领 / 转派任务。
     *
     * <p>注意：Camunda 8 默认不允许覆盖已有办理人。转派时必须传 allowOverride=true，
     * 否则引擎会拒绝请求。</p>
     */
    public void assign(long userTaskKey, AssignTaskRequest request) {
        if (request == null || !StringUtils.hasText(request.assignee())) {
            throw new BizException("assignee 不能为空");
        }
        camundaClient.newAssignUserTaskCommand(userTaskKey)
                .assignee(request.assignee())
                .allowOverride(Boolean.TRUE.equals(request.allowOverride()))
                .execute();
        log.info("用户任务已认领/转派: taskKey={}, assignee={}", userTaskKey, request.assignee());
    }

    /**
     * 完成任务（审批通过/驳回都走这个接口，区别在 variables.action）。
     *
     * <p>{@code variables} 写入流程作用域，后续节点可以读取；
     * {@code action} 是 8.8+ 的审计动作标识，会记录在审计日志中。</p>
     */
    public void complete(long userTaskKey, CompleteTaskRequest request) {
        Map<String, Object> variables = request == null || request.variables() == null
                ? Collections.emptyMap()
                : request.variables();

        var command = camundaClient.newCompleteUserTaskCommand(userTaskKey).variables(variables);
        if (request != null && StringUtils.hasText(request.action())) {
            command.action(request.action());
        }
        command.execute();
        log.info("用户任务已完成: taskKey={}, action={}", userTaskKey,
                request == null ? null : request.action());
    }

    /**
     * 查询任务审计日志（审批留痕）。
     *
     * <p>每条日志包含操作人、操作类型、时间和结果，可用于前端展示"审批记录"时间线。</p>
     */
    public List<WorkflowVO.AuditEntry> audit(long userTaskKey, int limit) {
        return camundaClient.newUserTaskAuditLogSearchRequest(userTaskKey)
                .page(page -> page.from(0).limit(normalizeLimit(limit)))
                .execute()
                .items()
                .stream()
                .map(this::toVO)
                .toList();
    }

    /** SDK 用户任务对象转 VO */
    private WorkflowVO.Task toVO(UserTask task) {
        return new WorkflowVO.Task(
                task.getUserTaskKey() == null ? 0L : task.getUserTaskKey(),
                task.getName(),
                task.getState() == null ? null : task.getState().name(),
                task.getAssignee(),
                task.getProcessInstanceKey(),
                task.getBpmnProcessId(),
                task.getCreationDate(),
                task.getPriority()
        );
    }

    /** SDK 审计日志对象转 VO，枚举统一转 name() 便于前端展示 */
    private WorkflowVO.AuditEntry toVO(AuditLogResult log) {
        return new WorkflowVO.AuditEntry(
                log.getTimestamp(),
                log.getOperationType() == null ? null : log.getOperationType().name(),
                log.getActorId(),
                log.getUserTaskKey(),
                log.getProcessInstanceKey(),
                log.getResult() == null ? null : log.getResult().name()
        );
    }

    private int normalizeLimit(int limit) {
        if (limit <= 0) {
            return 50;
        }
        return Math.min(limit, 200);
    }
}
