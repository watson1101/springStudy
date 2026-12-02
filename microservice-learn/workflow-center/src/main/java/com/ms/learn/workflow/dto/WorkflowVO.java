package com.ms.learn.workflow.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 流程中心对外返回的视图对象（VO）集合。
 *
 * <p>为什么要把 Camunda 客户端的响应对象再转一层 VO：</p>
 * <ol>
 *   <li>客户端接口（如 {@code io.camunda.client.api.search.response.ProcessDefinition}）
 *       属于第三方 SDK，直接序列化到 HTTP 响应会让 API 契约强依赖 SDK 版本；</li>
 *   <li>只暴露对接方真正需要的字段，接口更稳定、文档更好写；</li>
 *   <li>Int64 类型的 key 在 JSON 中以数字返回，前端 JS 可能有精度问题，
 *       后续如需兼容前端可把 key 改为 String 类型（当前学习项目保持数字）。</li>
 * </ol>
 *
 * <p>所有 VO 都是静态嵌套 record，既保持文件数量可控，又各自独立可序列化。</p>
 */
public final class WorkflowVO {

    /** 防止实例化：本类仅作为 VO 容器 */
    private WorkflowVO() {
    }

    /**
     * 流程定义视图。
     *
     * @param key          流程定义主键（Camunda 内部 key）
     * @param id           BPMN 中的 process id，例如 leaveApproval
     * @param name         流程名称
     * @param resourceName 部署资源文件名
     * @param version      版本号，同一个 process id 每次部署会递增
     * @param state        状态（ACTIVE / INACTIVE）
     */
    public record Definition(
            long key,
            String id,
            String name,
            String resourceName,
            int version,
            String state
    ) {
    }

    /**
     * 流程实例视图。
     *
     * @param key           流程实例主键
     * @param definitionId  流程定义 ID（BPMN process id）
     * @param definitionName 流程定义名称
     * @param version       使用的流程定义版本
     * @param state         实例状态（ACTIVE / COMPLETED / CANCELED）
     * @param businessId    业务主键
     * @param startDate     开始时间
     * @param endDate       结束时间（未结束为 null）
     * @param hasIncident   是否存在异常事件
     */
    public record Instance(
            long key,
            String definitionId,
            String definitionName,
            Integer version,
            String state,
            String businessId,
            OffsetDateTime startDate,
            OffsetDateTime endDate,
            Boolean hasIncident
    ) {
    }

    /**
     * 用户任务视图（待办/已办列表的基本信息）。
     *
     * @param key              用户任务 key
     * @param name             任务名称（BPMN 中 name 属性）
     * @param state            任务状态（CREATED / COMPLETED / CANCELED）
     * @param assignee         当前办理人
     * @param processInstanceKey 所属流程实例 key
     * @param bpmnProcessId     所属流程定义 ID
     * @param creationDate      创建时间
     * @param priority          优先级
     */
    public record Task(
            long key,
            String name,
            String state,
            String assignee,
            Long processInstanceKey,
            String bpmnProcessId,
            OffsetDateTime creationDate,
            Integer priority
    ) {
    }

    /**
     * 流程变量视图。
     *
     * <p>注意：Camunda 8 查询接口返回的 {@code value} 是 JSON 字符串，
     * 例如字符串值会是 {@code "\"张三\""}，接入方按需自行反序列化。</p>
     */
    public record Variable(
            String name,
            String value,
            Long scopeKey,
            Long processInstanceKey
    ) {
    }

    /**
     * 流程部署结果视图。
     *
     * @param deploymentKey       部署 key
     * @param processDefinitionIds 本次部署包含的流程定义 ID 列表
     * @param versions             各流程定义的版本号，与上面的 ID 列表一一对应
     */
    public record DeploymentResult(
            long deploymentKey,
            List<String> processDefinitionIds,
            List<Integer> versions
    ) {
    }

    /**
     * 审计日志视图（审批留痕）。
     *
     * @param timestamp     操作时间
     * @param operationType 操作类型（如 ASSIGN / COMPLETE）
     * @param actorId       操作人 ID
     * @param userTaskKey   关联的用户任务 key
     * @param processInstanceKey 关联的流程实例 key
     * @param result        操作结果（如 SUCCEEDED）
     */
    public record AuditEntry(
            OffsetDateTime timestamp,
            String operationType,
            String actorId,
            String userTaskKey,
            String processInstanceKey,
            String result
    ) {
    }
}
