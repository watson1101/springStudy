package com.ms.learn.workflow.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Map;

/**
 * 发起流程实例的请求参数。
 *
 * <p>对应接口：POST /api/workflow/instances</p>
 *
 * <p>字段说明：</p>
 * <ul>
 *   <li>{@code processDefinitionId}：BPMN 文件里的 process id（例如 leaveApproval），
 *       不是数据库主键；Camunda 8 启动实例时用这个 ID + 最新版本定位流程定义。</li>
 *   <li>{@code businessId}：业务主键（例如请假单号 LEAVE-2026-001），
 *       便于把流程实例和业务数据关联起来。注意 Camunda 8.9 起 API 里叫 businessId，
 *       旧版本叫 businessKey，接入文档里已做兼容说明。</li>
 *   <li>{@code variables}：流程变量，会在流程启动时写入引擎，
 *       User Task 审批人和 Job Worker 都能读取这些变量。</li>
 * </ul>
 *
 * <p>使用 Java record 的原因：DTO 只读、字段少，record 自动生成构造器/getter，
 * 比传统 POJO 更少样板代码；Jackson 2.12+ 原生支持 record 反序列化。</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StartProcessRequest(
        String processDefinitionId,
        String businessId,
        Map<String, Object> variables
) {
}
