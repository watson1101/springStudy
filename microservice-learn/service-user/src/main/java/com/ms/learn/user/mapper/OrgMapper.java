package com.ms.learn.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ms.learn.user.entity.Org;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 组织 Mapper。
 *
 * <p>基础 CRUD 继承 MyBatis-Plus 的 {@link BaseMapper}；
 * 递归查询用 MySQL 8 的 WITH RECURSIVE 手写 SQL（MyBatis-Plus 不原生支持递归 CTE）。</p>
 */
@Mapper
public interface OrgMapper extends BaseMapper<Org> {

    /**
     * 查询指定组织及其所有子孙组织的 ID（包含自身）。
     *
     * <p>递归逻辑：
     * <ol>
     *   <li>锚点：先选出自身（id = #{orgId} 且 enabled = TRUE）；</li>
     *   <li>递归：不断选出 parent_id 属于上一轮结果的组织，直到没有更多子级；</li>
     *   <li>最终 SELECT id 返回全部层级 ID。</li>
     * </ol>
     *
     * <p>用途：按组织查"含子级"成员时，先拿到组织 ID 集合，再 JOIN 关联表查人。
     * 传空的 ID 集合会导致 SQL IN () 语法错误，服务层需处理空集情况。</p>
     *
     * @param orgId 起始组织 ID
     * @return 自身 + 所有子孙组织 ID（无重复）
     */
    @Select("""
            WITH RECURSIVE org_tree(id) AS (
                SELECT id FROM t_org WHERE id = #{orgId} AND enabled = TRUE
                UNION ALL
                SELECT o.id FROM t_org o
                JOIN org_tree t ON o.parent_id = t.id
                WHERE o.enabled = TRUE
            )
            SELECT id FROM org_tree
            """)
    List<Long> selectSelfAndDescendantIds(@Param("orgId") Long orgId);

    /**
     * 查询指定父组织下的直属子组织（按 sort_order 升序）。
     *
     * @param parentId 父组织 ID；0 表示查根组织列表
     * @return 直属子组织列表
     */
    @Select("""
            SELECT id, name, type, parent_id, sort_order, enabled, create_time, update_time
            FROM t_org
            WHERE parent_id = #{parentId} AND enabled = TRUE
            ORDER BY sort_order ASC, id ASC
            """)
    List<Org> selectByParentId(@Param("parentId") Long parentId);

    /**
     * 统计组织的直属子组织数量（删除保护用）。
     */
    @Select("SELECT COUNT(*) FROM t_org WHERE parent_id = #{orgId}")
    long countChildren(@Param("orgId") Long orgId);
}
