package com.ms.learn.user.service;

import com.ms.learn.user.dto.UserProfile;
import com.ms.learn.user.dto.UserSearchRequest;

import java.util.List;

/**
 * 人员多条件查询服务接口（对应需求 F-111）。
 */
public interface UserSearchService {

    /**
     * 按员工号 / 姓名 / 电话 / 地址组合查询人员（AND 关系，模糊匹配见 DTO 注释）。
     */
    List<UserProfile> search(UserSearchRequest request);

    /**
     * 按组织查询成员。
     *
     * @param orgId           组织 ID
     * @param includeChildren false=仅直属成员；true=含所有子级组织成员（递归，去重）
     */
    List<UserProfile> searchByOrg(Long orgId, boolean includeChildren);
}
