package com.ms.learn.user.controller;

import com.ms.learn.common.result.Result;
import com.ms.learn.user.dto.OrgNode;
import com.ms.learn.user.dto.OrgRequest;
import com.ms.learn.user.dto.UserOrgRequest;
import com.ms.learn.user.helper.InternalCallHelper;
import com.ms.learn.user.service.OrgService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 组织架构接口（对应需求 F-110）。
 *
 * <p>路径前缀 {@code /api/user/org}。管理端请求需登录并具备对应权限码；
 * 查询接口（tree / get）额外支持内部服务通过 {@code X-Internal-Call} 请求头放行。</p>
 */
@RestController
@RequestMapping("/api/user/org")
@RequiredArgsConstructor
public class OrgController {

    private final OrgService orgService;
    private final InternalCallHelper internalCallHelper;

    /**
     * 创建组织。parentId=0 表示创建根组织。
     *
     * <p>组织类型（type）为自由字符串，管理员可创建"分公司"/"部门"/"项目组"等任意层级，
     * 代码不做枚举限制。</p>
     */
    @PostMapping
    public Result<Map<String, Long>> create(@Valid @RequestBody OrgRequest request) {
        internalCallHelper.checkPermission("org:create");
        return Result.success(Map.of("id", orgService.create(request)));
    }

    /** 查询完整组织树 */
    @GetMapping("/tree")
    public Result<List<OrgNode>> tree() {
        internalCallHelper.checkPermission("org:list");
        return Result.success(orgService.tree());
    }

    /** 查询组织详情及其直属子级 */
    @GetMapping("/{id}")
    public Result<OrgNode> get(@PathVariable Long id) {
        internalCallHelper.checkPermission("org:list");
        return Result.success(orgService.getWithChildren(id));
    }

    /** 更新组织 */
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody OrgRequest request) {
        internalCallHelper.checkPermission("org:update");
        orgService.update(id, request);
        return Result.success();
    }

    /** 删除组织（有子组织或成员时拒绝） */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        internalCallHelper.checkPermission("org:delete");
        orgService.delete(id);
        return Result.success();
    }

    /** 全量替换用户所属组织（一人可属多组织） */
    @PostMapping("/members")
    public Result<Void> replaceUserOrgs(@Valid @RequestBody UserOrgRequest request) {
        internalCallHelper.checkPermission("org:update");
        orgService.replaceUserOrgs(request.userId(), request.orgIds());
        return Result.success();
    }
}
