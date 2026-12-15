package com.ms.learn.workflow.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 上传 BPMN XML 部署的请求参数（对应 F-303 可视化流程设计器的「一键发布」）。
 *
 * <p>背景：此前部署流程只能把 BPMN 文件放到 jar 的 classpath 下，再调用
 * {@code POST /api/workflow/definitions/deploy?resource=...}，业务人员无法自助发布。
 * 新增本 DTO 后，前端设计器把生成的 XML 字符串直接提交过来，后端以字节流方式部署到引擎。</p>
 *
 * <p>字段说明：</p>
 * <ul>
 *   <li>{@code xml}：完整的 BPMN 2.0 XML 文本，由前端设计器生成；</li>
 *   <li>{@code resourceName}：部署到引擎时显示的资源文件名，如 {@code expenseApproval.bpmn}。</li>
 * </ul>
 *
 * <p>使用 Java record：字段少、只读，Jackson 2.12+ 原生支持 record 反序列化。</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DeployXmlRequest(
        String xml,
        String resourceName
) {
}
