package com.ms.learn.user.controller;

import com.ms.learn.common.result.Result;
import com.ms.learn.user.dto.UserProfile;
import com.ms.learn.user.dto.UserSearchRequest;
import com.ms.learn.user.helper.InternalCallHelper;
import com.ms.learn.user.service.UserSearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 人员多条件查询接口（对应需求 F-111）。
 *
 * <p>路径前缀 {@code /api/user/search}。管理端需登录 + 权限码；
 * 内部服务（Feign）可通过 {@code X-Internal-Call} 请求头免登录调用。</p>
 */
@RestController
@RequestMapping("/api/user/search")
@RequiredArgsConstructor
public class UserSearchController {

    private final UserSearchService userSearchService;
    private final InternalCallHelper internalCallHelper;

    /**
     * 多条件查询人员。
     *
     * <p>示例：{@code GET /api/user/search?name=张&phone=138&employeeNo=E001}</p>
     */
    @GetMapping
    public Result<List<UserProfile>> search(UserSearchRequest request) {
        internalCallHelper.checkPermission("user:search");
        return Result.success(userSearchService.search(request));
    }

    /**
     * 按组织查询成员。
     *
     * @param orgId            组织 ID
     * @param includeChildren  false=仅直属成员；true=含所有子级组织成员（递归去重）
     */
    @GetMapping("/by-org/{orgId}")
    public Result<List<UserProfile>> byOrg(
            @PathVariable Long orgId,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean includeChildren) {
        internalCallHelper.checkPermission("org:member:read");
        return Result.success(userSearchService.searchByOrg(orgId, includeChildren));
    }
}
