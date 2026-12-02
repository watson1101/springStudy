package com.ms.learn.workflow.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 认领/转派用户任务的请求参数。
 *
 * <p>对应接口：POST /api/workflow/tasks/{userTaskKey}/assign</p>
 *
 * <p>字段说明：</p>
 * <ul>
 *   <li>{@code assignee}：办理人账号（通常就是 Sa-Token 登录用户名）。</li>
 *   <li>{@code allowOverride}：任务已有办理人时是否允许覆盖。
 *       Camunda 8 默认不允许覆盖，转派场景需要显式传 true。</li>
 * </ul>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AssignTaskRequest(
        String assignee,
        Boolean allowOverride
) {
}
