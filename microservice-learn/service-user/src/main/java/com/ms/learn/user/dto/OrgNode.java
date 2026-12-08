package com.ms.learn.user.dto;

import java.util.List;

/**
 * 组织树节点视图（给前端渲染树形结构用）。
 *
 * <p>{@code children} 递归嵌套子节点，形成完整组织树：
 * <pre>{@code
 * {
 *   "id": 1, "name": "总公司", "type": "公司",
 *   "children": [
 *     { "id": 2, "name": "技术分公司", "children": [ ... ] }
 *   ]
 * }
 * }</pre>
 *
 * <p>为什么单独定义 VO 而不直接返回 {@code Org} 实体：
 * <ol>
 *   <li>实体含 enabled / createTime 等前端树节点不需要的字段；</li>
 *   <li>实体没有 children 字段，需在服务层组装树结构。</li>
 * </ol>
 */
public record OrgNode(
        Long id,
        String name,
        String type,
        Long parentId,
        Integer sortOrder,
        /** 直属子组织列表；叶子节点为空列表 */
        List<OrgNode> children
) {
}
