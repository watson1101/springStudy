package com.ms.learn.user.service;

import com.ms.learn.user.dto.OrgNode;
import com.ms.learn.user.dto.OrgRequest;

import java.util.List;

/**
 * 组织架构服务接口（对应需求 F-110）。
 */
public interface OrgService {

    /**
     * 创建组织。
     *
     * @param request 组织信息，parentId=0 表示创建根组织
     * @return 新建组织的 ID
     */
    Long create(OrgRequest request);

    /**
     * 查询完整组织树（从所有根组织出发）。
     */
    List<OrgNode> tree();

    /**
     * 查询指定组织及其直属子级。
     *
     * @param id 组织 ID
     * @return 组织节点（含 children 为直属子级）
     */
    OrgNode getWithChildren(Long id);

    /**
     * 更新组织（名称/类型/排序/启用状态）。
     *
     * <p>禁止把父组织设为自身或自己的后代，避免形成环。</p>
     */
    void update(Long id, OrgRequest request);

    /**
     * 删除组织。存在子组织或成员时拒绝删除。
     */
    void delete(Long id);

    /**
     * 全量替换用户的所属组织列表。
     *
     * @param userId 用户 ID
     * @param orgIds 最终组织 ID 列表（空列表表示清空）
     */
    void replaceUserOrgs(Long userId, List<Long> orgIds);
}
