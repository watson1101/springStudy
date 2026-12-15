package com.ms.learn.workflow.service;

import com.ms.learn.common.exception.BizException;
import com.ms.learn.workflow.dto.WorkflowVO;
import io.camunda.client.CamundaClient;
import io.camunda.client.api.response.DeploymentEvent;
import io.camunda.client.api.response.Process;
import io.camunda.client.api.search.request.ProcessDefinitionSearchRequest;
import io.camunda.client.api.search.response.ProcessDefinition;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 流程定义管理服务。
 *
 * <p>职责（对应需求中的"流程定义管理"）：</p>
 * <ul>
 *   <li>把 BPMN 文件部署到 Camunda 8 引擎；</li>
 *   <li>查询已部署的流程定义及版本；</li>
 *   <li>查看流程定义对应的 BPMN XML。</li>
 * </ul>
 *
 * <p>核心机制：</p>
 * <p>Camunda 8 把"部署"和"启动"拆开——BPMN 文件先部署到集群，引擎分配流程定义 key 和版本，
 * 之后才能按 process id 启动实例。同一个 process id 重复部署会产生新版本（version + 1），
 * 启动接口默认使用最新版本。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProcessDefinitionService {

    /** Camunda 官方 Starter 自动装配的客户端，线程安全，可单例复用 */
    private final CamundaClient camundaClient;

    /**
     * 从 classpath 部署一个 BPMN 资源。
     *
     * <p>资源路径可写成 {@code bpmn/leave-approval.bpmn} 或 {@code classpath:bpmn/leave-approval.bpmn}，
     * 方法内部统一去掉 classpath: 前缀，因为客户端 API 只接收纯相对路径。</p>
     *
     * @param resource 资源路径
     * @return 部署结果（部署 key + 本次包含的流程定义 ID 与版本）
     */
    public WorkflowVO.DeploymentResult deploy(String resource) {
        if (!StringUtils.hasText(resource)) {
            throw new BizException("BPMN 资源路径不能为空");
        }
        // 兼容调用方带 classpath: 前缀的写法
        String path = resource.startsWith("classpath:")
                ? resource.substring("classpath:".length())
                : resource;

        log.info("部署 BPMN 资源: {}", path);
        // addResourceFromClasspath 会在当前应用 jar 的 classpath 中查找文件，
        // 因此 BPMN 文件必须放在 src/main/resources 下
        DeploymentEvent event = camundaClient.newDeployResourceCommand()
                .addResourceFromClasspath(path)
                .execute();
        return toDeploymentResult(event);
    }

    /**
     * 部署前端设计器生成的 BPMN XML 内容（对应 F-303「一键发布」）。
     *
     * <p>与 {@link #deploy(String)} 的区别：那个从 classpath 读文件（开发时预置流程），
     * 这个直接接收 XML 字符串（业务人员在界面上配置后即时发布）。底层都用同一个
     * DeployResourceCommand，只是添加资源的方式不同——这里是
     * {@code addResourceStringUtf8(xml, resourceName)}，把字符串按 UTF-8 转成字节流部署。</p>
     *
     * @param xml          完整 BPMN 2.0 XML 文本
     * @param resourceName 资源文件名（如 expenseApproval.bpmn）
     * @return 部署结果（部署 key + 流程定义 ID + 版本）
     */
    public WorkflowVO.DeploymentResult deployXml(String xml, String resourceName) {
        // 必填校验：空 XML 或空文件名直接拒绝，避免部署到引擎后产生无法识别的定义
        if (!StringUtils.hasText(xml)) {
            throw new BizException("BPMN XML 内容不能为空");
        }
        if (!StringUtils.hasText(resourceName)) {
            throw new BizException("资源文件名不能为空");
        }
        // 限制 XML 大小（1MB）：设计器生成的流程远小于此，防止恶意超大 payload 拖垮引擎
        final int maxXmlBytes = 1024 * 1024;
        if (xml.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > maxXmlBytes) {
            throw new BizException("BPMN XML 超出 1MB 上限");
        }
        // 统一资源名后缀：Camunda 依据扩展名识别 BPMN 文件
        String fileName = resourceName.endsWith(".bpmn") ? resourceName : resourceName + ".bpmn";

        log.info("部署设计器生成的 BPMN: resourceName={}, xmlLength={}", fileName, xml.length());
        DeploymentEvent event = camundaClient.newDeployResourceCommand()
                .addResourceStringUtf8(xml, fileName)
                .execute();
        return toDeploymentResult(event);
    }

    /** 把引擎返回的部署事件转换成对外 VO，两个部署入口共用 */
    private WorkflowVO.DeploymentResult toDeploymentResult(DeploymentEvent event) {
        // 一次部署可以包含多个 process / decision，这里把它们全部返回给调用方
        List<String> ids = new ArrayList<>();
        List<Integer> versions = new ArrayList<>();
        for (Process process : event.getProcesses()) {
            ids.add(process.getBpmnProcessId());
            versions.add(process.getVersion());
            log.info("流程已部署: id={}, version={}, key={}",
                    process.getBpmnProcessId(), process.getVersion(), process.getProcessDefinitionKey());
        }
        return new WorkflowVO.DeploymentResult(event.getKey(), ids, versions);
    }

    /**
     * 查询流程定义列表。
     *
     * @param latestOnly 是否只返回每个 process id 的最新版本
     * @param limit      最多返回条数，避免一次拉取过多数据
     * @return 流程定义视图列表
     */
    public List<WorkflowVO.Definition> list(boolean latestOnly, int limit) {
        int size = normalizeLimit(limit);
        // Camunda 8.8+ 统一客户端使用 SearchRequest 系列 API 做查询（走 REST），
        // filter 用 Lambda 组装，page 用 Lambda 指定偏移量与条数
        ProcessDefinitionSearchRequest request = camundaClient.newProcessDefinitionSearchRequest();
        if (latestOnly) {
            // 兼容性修复（8.9 客户端 + 8.10 引擎）：
            // 8.10 的 /v2/process-definitions/search 规定使用 isLatestVersion 过滤时，
            // 分页只能是 after+limit 的前向分页，传 from 偏移量会返回
            // 400 INVALID_ARGUMENT: "When using isLatestVersion filter, pagination is
            // limited to forward pagination using 'after' and 'limit'"。
            // 因此这里不调用 from，只设置 limit。
            request.filter(filter -> filter.isLatestVersion(true));
            request.page(page -> page.limit(size));
        } else {
            // 不过滤最新版本时，from 偏移量分页仍然合法
            request.page(page -> page.from(0).limit(size));
        }
        return request.execute().items().stream()
                .map(this::toVO)
                .toList();
    }

    /**
     * 按 process id 查询最新的流程定义。
     *
     * @param processDefinitionId BPMN 中的 process id
     * @return 流程定义视图；不存在时返回 null（由 Controller 转成 404）
     */
    public WorkflowVO.Definition findLatestById(String processDefinitionId) {
        if (!StringUtils.hasText(processDefinitionId)) {
            return null;
        }
        // 与 list() 同理：isLatestVersion 过滤只支持 after+limit 前向分页，
        // 显式只设置 limit，避免 SDK 默认带 from 触发 8.10 的 400 INVALID_ARGUMENT。
        return camundaClient.newProcessDefinitionSearchRequest()
                .filter(filter -> filter.processDefinitionId(processDefinitionId)
                        .isLatestVersion(true))
                .page(page -> page.limit(1))
                .execute()
                .items()
                .stream()
                .findFirst()
                .map(this::toVO)
                .orElse(null);
    }

    /**
     * 查看流程定义的 BPMN XML 源码。
     *
     * <p>接入方可以由此实现"在线查看流程图原始定义"；注意返回的 XML 可能很大，
     * 前端展示建议用 Camunda Modeler 或 bpmn-js 渲染而不是直接打印文本。</p>
     *
     * @param processDefinitionKey 流程定义 key
     * @return BPMN XML 字符串
     */
    public String xml(long processDefinitionKey) {
        return camundaClient.newProcessDefinitionGetXmlRequest(processDefinitionKey).execute();
    }

    /** 把 SDK 的 ProcessDefinition 转成对外 VO，隔离第三方 SDK 契约 */
    private WorkflowVO.Definition toVO(ProcessDefinition definition) {
        return new WorkflowVO.Definition(
                definition.getProcessDefinitionKey(),
                definition.getProcessDefinitionId(),
                definition.getName(),
                definition.getResourceName(),
                definition.getVersion(),
                definition.getState() == null ? null : definition.getState().name()
        );
    }

    /** 限制分页大小，防止调用方传入超大值拖垮查询 */
    private int normalizeLimit(int limit) {
        if (limit <= 0) {
            return 50;
        }
        return Math.min(limit, 200);
    }
}
