package com.ms.learn.workflow.web;

import com.ms.learn.common.result.Result;
import com.ms.learn.workflow.dto.AssignTaskRequest;
import com.ms.learn.workflow.dto.CompleteTaskRequest;
import com.ms.learn.workflow.dto.WorkflowVO;
import com.ms.learn.workflow.service.TaskCenterService;
import lombok.RequiredArgsConstructor;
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
 * 用户任务中心接口（待办 / 已办 / 审批留痕）。
 *
 * <p>前端页面可参考 {@code ss-vue/src/views/Flowable.vue}，
 * 后续把接口地址从 {@code /api/flowable} 切换到 {@code /api/workflow} 即可接入本模块。</p>
 */
@RestController
@RequestMapping("/api/workflow/tasks")
@RequiredArgsConstructor
public class TaskController {

    private final TaskCenterService taskCenterService;

    /**
     * 查询任务列表。
     *
     * <p>常用查法：</p>
     * <ul>
     *   <li>{@code assignee=demo_lead}：查某人的待办 / 已办；</li>
     *   <li>{@code candidateGroup=team_lead&amp;state=CREATED}：查某角色的待办（多级报销审批用），
     *       同组任一用户都能认领；</li>
     *   <li>{@code state=COMPLETED}：查已办。</li>
     * </ul>
     */
    @GetMapping
    public Result<List<WorkflowVO.Task>> list(
            @RequestParam(required = false) String assignee,
            @RequestParam(required = false) String candidateGroup,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) Long processInstanceKey,
            @RequestParam(defaultValue = "50") int limit) {
        return Result.success(taskCenterService.list(
                assignee, candidateGroup, state, processInstanceKey, limit));
    }

    /** 查询任务详情 */
    @GetMapping("/{key}")
    public ResponseEntity<Result<WorkflowVO.Task>> get(@PathVariable long key) {
        WorkflowVO.Task task = taskCenterService.get(key);
        if (task == null) {
            return ResponseEntity.status(404).body(Result.fail(404, "用户任务不存在"));
        }
        return ResponseEntity.ok(Result.success(task));
    }

    /** 认领 / 转派任务 */
    @PostMapping("/{key}/assign")
    public Result<Void> assign(@PathVariable long key, @RequestBody AssignTaskRequest request) {
        taskCenterService.assign(key, request);
        return Result.success();
    }

    /** 完成任务（审批通过 / 驳回） */
    @PostMapping("/{key}/complete")
    public Result<Void> complete(@PathVariable long key,
                                 @RequestBody(required = false) CompleteTaskRequest request) {
        taskCenterService.complete(key, request);
        return Result.success();
    }

    /** 审批留痕：按任务查审计日志 */
    @GetMapping("/{key}/audit")
    public Result<List<WorkflowVO.AuditEntry>> audit(
            @PathVariable long key,
            @RequestParam(defaultValue = "50") int limit) {
        return Result.success(taskCenterService.audit(key, limit));
    }
}
