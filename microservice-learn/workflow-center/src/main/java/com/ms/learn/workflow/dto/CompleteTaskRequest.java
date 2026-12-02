package com.ms.learn.workflow.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Map;

/**
 * 完成用户任务的请求参数。
 *
 * <p>对应接口：POST /api/workflow/tasks/{userTaskKey}/complete</p>
 *
 * <p>审批场景典型用法：</p>
 * <pre>{@code
 * {
 *   "variables": { "approved": true, "comment": "同意，注意交接" },
 *   "action": "approve"
 * }
 * }</pre>
 *
 * <p>{@code variables} 会写入流程作用域，后续节点（例如归档 Job Worker）可以读取；
 * {@code action} 是 Camunda 8.8+ 提供的审计动作标识，会记录在审计日志中，
 * 方便追溯"谁在什么时间做了同意/驳回操作"。</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CompleteTaskRequest(
        Map<String, Object> variables,
        String action
) {
}
