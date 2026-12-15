package com.ms.learn.workflow.web;

import com.ms.learn.common.exception.BizException;
import com.ms.learn.common.result.Result;
import com.ms.learn.workflow.dto.DeployXmlRequest;
import com.ms.learn.workflow.dto.WorkflowVO;
import com.ms.learn.workflow.service.ProcessDefinitionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 流程定义管理接口。
 *
 * <p>路由前缀 {@code /api/workflow/definitions}：
 * 网关已配置 {@code /api/workflow/** -> lb://workflow-center}，
 * 前端通过网关访问即可，不需要知道本服务的 8010 端口。</p>
 *
 * <p>返回值统一使用 common 模块的 {@link Result}，与工程内其它微服务保持一致。</p>
 */
@RestController
@RequestMapping("/api/workflow/definitions")
@RequiredArgsConstructor
public class ProcessDefinitionController {

    private final ProcessDefinitionService processDefinitionService;

    /**
     * 查询流程定义列表。
     *
     * @param latestOnly 是否只看最新版本，默认 true
     * @param limit      条数上限，默认 50
     */
    @GetMapping
    public Result<List<WorkflowVO.Definition>> list(
            @RequestParam(defaultValue = "true") boolean latestOnly,
            @RequestParam(defaultValue = "50") int limit) {
        return Result.success(processDefinitionService.list(latestOnly, limit));
    }

    /**
     * 按 process id 查最新的流程定义（供前端判断某个流程是否已部署）。
     */
    @GetMapping("/by-id/{processDefinitionId}")
    public ResponseEntity<Result<WorkflowVO.Definition>> findById(
            @PathVariable String processDefinitionId) {
        WorkflowVO.Definition definition = processDefinitionService.findLatestById(processDefinitionId);
        if (definition == null) {
            return ResponseEntity.status(404).body(Result.fail(404, "流程定义不存在"));
        }
        return ResponseEntity.ok(Result.success(definition));
    }

    /**
     * 按流程定义 key 查详情。
     *
     * <p>这里复用列表查询并在内存中过滤，是因为 Camunda search API 只支持 key 过滤，
     * 而前端拿到 key 后偶尔也希望按 key 精确取一条；学习项目数据量小，这样实现足够直观。</p>
     */
    @GetMapping("/{key}")
    public ResponseEntity<Result<WorkflowVO.Definition>> get(@PathVariable long key) {
        WorkflowVO.Definition definition = processDefinitionService.list(false, 200).stream()
                .filter(item -> item.key() == key)
                .findFirst()
                .orElse(null);
        if (definition == null) {
            return ResponseEntity.status(404).body(Result.fail(404, "流程定义不存在"));
        }
        return ResponseEntity.ok(Result.success(definition));
    }

    /**
     * 查看 BPMN XML 原文。
     *
     * <p>直接返回 text/plain，前端可用 bpmn-js 渲染。</p>
     */
    @GetMapping(value = "/{key}/xml", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> xml(@PathVariable long key) {
        try {
            return ResponseEntity.ok(processDefinitionService.xml(key));
        } catch (RuntimeException e) {
            return ResponseEntity.status(404).body("流程定义不存在或 XML 读取失败: " + e.getMessage());
        }
    }

    /**
     * 手动部署 BPMN 资源。
     *
     * <p>应用启动时已通过 {@code @Deployment} 自动部署示例流程，
     * 这个接口留给"运行时新增/更新流程定义"的场景。</p>
     *
     * @param resource classpath 下的 BPMN 路径，例如 bpmn/leave-approval.bpmn
     */
    @PostMapping("/deploy")
    public Result<WorkflowVO.DeploymentResult> deploy(
            @RequestParam(defaultValue = "bpmn/leave-approval.bpmn") String resource) {
        return Result.success(processDefinitionService.deploy(resource));
    }

    /**
     * 一键发布：部署前端可视化设计器生成的 BPMN XML（F-303）。
     *
     * <p>与上面的 {@code /deploy} 区别：那个只能部署 jar 里预置的 classpath 资源，
     * 本接口接收请求体里的 XML 字符串，业务人员在界面上配好流程后立即生效，无需改代码重启。</p>
     *
     * @param request 包含 xml（完整 BPMN XML）与 resourceName（资源文件名）
     * @return 部署结果（部署 key + 流程定义 ID + 版本）
     */
    @PostMapping("/deploy-xml")
    public Result<WorkflowVO.DeploymentResult> deployXml(@RequestBody DeployXmlRequest request) {
        if (request == null) {
            throw new BizException("请求体不能为空");
        }
        return Result.success(processDefinitionService.deployXml(request.xml(), request.resourceName()));
    }
}
