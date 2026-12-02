package com.ms.learn.workflow.web;

import com.ms.learn.common.result.Result;
import com.ms.learn.workflow.dto.StartProcessRequest;
import com.ms.learn.workflow.dto.WorkflowVO;
import com.ms.learn.workflow.service.ProcessInstanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 流程实例管理接口。
 *
 * <p>典型调用顺序（前端对接时参考）：</p>
 * <ol>
 *   <li>POST /api/workflow/instances 发起流程；</li>
 *   <li>GET  /api/workflow/tasks?assignee=xxx 查询待办；</li>
 *   <li>POST /api/workflow/tasks/{key}/complete 完成审批；</li>
 *   <li>GET  /api/workflow/instances/{key} 查看流程是否结束。</li>
 * </ol>
 */
@RestController
@RequestMapping("/api/workflow/instances")
@RequiredArgsConstructor
public class ProcessInstanceController {

    private final ProcessInstanceService processInstanceService;

    /** 发起流程实例 */
    @PostMapping
    public Result<Map<String, Object>> start(@RequestBody StartProcessRequest request) {
        return Result.success(processInstanceService.start(request));
    }

    /** 查询流程实例列表（支持按流程定义、状态、业务主键过滤） */
    @GetMapping
    public Result<List<WorkflowVO.Instance>> list(
            @RequestParam(required = false) String processDefinitionId,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String businessId,
            @RequestParam(defaultValue = "50") int limit) {
        return Result.success(processInstanceService.list(processDefinitionId, state, businessId, limit));
    }

    /** 查询单个流程实例 */
    @GetMapping("/{key}")
    public ResponseEntity<Result<WorkflowVO.Instance>> get(@PathVariable long key) {
        WorkflowVO.Instance instance = processInstanceService.get(key);
        if (instance == null) {
            return ResponseEntity.status(404).body(Result.fail(404, "流程实例不存在"));
        }
        return ResponseEntity.ok(Result.success(instance));
    }

    /** 查询流程实例的当前变量 */
    @GetMapping("/{key}/variables")
    public Result<List<WorkflowVO.Variable>> variables(
            @PathVariable long key,
            @RequestParam(defaultValue = "50") int limit) {
        return Result.success(processInstanceService.variables(key, limit));
    }

    /** 批量设置流程变量 */
    @PutMapping("/{key}/variables")
    public Result<Void> setVariables(@PathVariable long key,
                                     @RequestBody Map<String, Object> variables) {
        processInstanceService.setVariables(key, variables);
        return Result.success();
    }

    /** 取消流程实例 */
    @DeleteMapping("/{key}")
    public Result<Void> cancel(@PathVariable long key) {
        processInstanceService.cancel(key);
        return Result.success();
    }
}
