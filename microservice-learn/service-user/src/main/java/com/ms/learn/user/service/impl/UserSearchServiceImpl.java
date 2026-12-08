package com.ms.learn.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ms.learn.common.exception.BizException;
import com.ms.learn.user.dto.UserProfile;
import com.ms.learn.user.dto.UserSearchRequest;
import com.ms.learn.user.entity.Org;
import com.ms.learn.user.entity.User;
import com.ms.learn.user.mapper.OrgMapper;
import com.ms.learn.user.mapper.UserMapper;
import com.ms.learn.user.mapper.UserOrgMapper;
import com.ms.learn.user.service.UserSearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;

/**
 * 人员多条件查询服务实现。
 *
 * <p>查询一律用 MyBatis-Plus 的 {@link LambdaQueryWrapper} 构造，
 * 参数用 #{...} 预编译，避免 SQL 注入；字段名为 null 或空串时不加条件。</p>
 */
@Service
@RequiredArgsConstructor
public class UserSearchServiceImpl implements UserSearchService {

    private final UserMapper userMapper;
    private final UserOrgMapper userOrgMapper;
    private final OrgMapper orgMapper;

    @Override
    public List<UserProfile> search(UserSearchRequest request) {
        // request 为 null 或全部字段为空时，返回全部用户
        UserSearchRequest q = request == null
                ? new UserSearchRequest(null, null, null, null)
                : request;

        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<User>()
                // 员工号：精确匹配（有唯一索引）
                .eq(StringUtils.hasText(q.employeeNo()), User::getEmployeeNo, q.employeeNo())
                // 姓名：昵称或登录名任一模糊匹配
                .and(StringUtils.hasText(q.name()), w -> w
                        .like(User::getNickname, q.name())
                        .or()
                        .like(User::getUsername, q.name()))
                .like(StringUtils.hasText(q.phone()), User::getPhone, q.phone())
                .like(StringUtils.hasText(q.address()), User::getAddress, q.address())
                .orderByAsc(User::getId);

        return userMapper.selectList(wrapper).stream()
                .map(this::toProfile)
                .toList();
    }

    @Override
    public List<UserProfile> searchByOrg(Long orgId, boolean includeChildren) {
        Org org = orgMapper.selectById(orgId);
        if (org == null || !Boolean.TRUE.equals(org.getEnabled())) {
            throw new BizException(404, "组织不存在或已停用: " + orgId);
        }

        List<Long> orgIds;
        if (includeChildren) {
            // 递归 CTE 查自身 + 所有子孙组织（F-111-04）
            orgIds = orgMapper.selectSelfAndDescendantIds(orgId);
        } else {
            // 仅直属组织
            orgIds = List.of(orgId);
        }

        if (orgIds.isEmpty()) {
            return Collections.emptyList();
        }

        // JOIN 查询 + DISTINCT 去重：同一员工属于多个子组织时只返回一次
        return userOrgMapper.selectUsersByOrgIds(orgIds).stream()
                .map(this::toProfile)
                .toList();
    }

    /** 用户实体转详情视图；组织 ID 列表按需查询（此处查询接口需要完整信息） */
    private UserProfile toProfile(User user) {
        return new UserProfile(
                user.getId(),
                user.getUsername(),
                user.getNickname(),
                user.getEmail(),
                user.getEmployeeNo(),
                user.getPhone(),
                user.getAddress(),
                user.getEnabled(),
                user.getCreateTime(),
                userMapper.selectRoleCodesByUserId(user.getId()),
                userMapper.selectPermissionCodesByUserId(user.getId()),
                userOrgMapper.selectOrgIdsByUserId(user.getId()));
    }
}
