package com.ms.learn.user.mapper;

import com.ms.learn.user.entity.User;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 用户-组织关联 Mapper。
 *
 * <p>负责 t_user_org 多对多关联表的读写，以及"按组织查成员"的联表查询。</p>
 */
@Mapper
public interface UserOrgMapper {

    /**
     * 查询指定组织集合中的所有成员（去重）。
     *
     * <p><b>为什么用 DISTINCT</b>：一个员工可属于多个组织（需求 F-111-03）。
     * 当查"含子级"时，ID 集合里有多个组织，若该员工同时属于其中两个，
     * JOIN 会产生重复行，必须 DISTINCT 去重。</p>
     *
     * @param orgIds 组织 ID 集合（由调用方决定是单个组织还是含子级的集合）
     * @return 用户实体列表
     */
    @Select("""
            <script>
            SELECT DISTINCT u.id, u.username, u.password_hash, u.nickname, u.email,
                   u.employee_no, u.phone, u.address, u.enabled, u.create_time
            FROM t_user u
            JOIN t_user_org uo ON uo.user_id = u.id
            WHERE uo.org_id IN
            <foreach collection="orgIds" item="id" open="(" separator="," close=")">
                #{id}
            </foreach>
            ORDER BY u.id
            </script>
            """)
    List<User> selectUsersByOrgIds(@Param("orgIds") List<Long> orgIds);

    /**
     * 查询指定用户所属的全部组织 ID。
     */
    @Select("SELECT org_id FROM t_user_org WHERE user_id = #{userId} ORDER BY org_id")
    List<Long> selectOrgIdsByUserId(@Param("userId") Long userId);

    /**
     * 统计组织的直属成员数量（删除保护用）。
     */
    @Select("SELECT COUNT(*) FROM t_user_org WHERE org_id = #{orgId}")
    long countMembers(@Param("orgId") Long orgId);

    /**
     * 新增用户-组织关联。
     *
     * <p>使用普通 INSERT 而非 MySQL 方言的 {@code INSERT IGNORE}：
     * 调用方 {@code replaceUserOrgs} 采用"先清空再插入"语义，不会产生重复关联；
     * 同时普通 INSERT 在 H2（测试环境）下也可执行，避免方言差异。</p>
     */
    @Insert("INSERT INTO t_user_org (user_id, org_id) VALUES (#{userId}, #{orgId})")
    int insertUserOrg(@Param("userId") Long userId, @Param("orgId") Long orgId);

    /**
     * 删除用户的某个组织关联。
     */
    @Delete("DELETE FROM t_user_org WHERE user_id = #{userId} AND org_id = #{orgId}")
    int deleteUserOrg(@Param("userId") Long userId, @Param("orgId") Long orgId);

    /**
     * 清空用户的全部组织关联（全量替换时先清空）。
     */
    @Delete("DELETE FROM t_user_org WHERE user_id = #{userId}")
    int deleteAllByUserId(@Param("userId") Long userId);
}
