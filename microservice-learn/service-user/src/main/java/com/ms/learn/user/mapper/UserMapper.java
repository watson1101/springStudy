package com.ms.learn.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ms.learn.user.entity.User;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface UserMapper extends BaseMapper<User> {

    @Select("""
            SELECT DISTINCT r.code
            FROM t_role r
            JOIN t_user_role ur ON ur.role_id = r.id
            WHERE ur.user_id = #{userId}
            ORDER BY r.code
            """)
    List<String> selectRoleCodesByUserId(@Param("userId") Long userId);

    @Select("""
            SELECT DISTINCT p.code
            FROM t_permission p
            JOIN t_role_permission rp ON rp.permission_id = p.id
            JOIN t_user_role ur ON ur.role_id = rp.role_id
            WHERE ur.user_id = #{userId}
            ORDER BY p.code
            """)
    List<String> selectPermissionCodesByUserId(@Param("userId") Long userId);

    @Select("SELECT id FROM t_role WHERE code = #{code}")
    Long selectRoleIdByCode(@Param("code") String code);

    /**
     * 新增用户-角色关联。
     *
     * <p>原实现用 PostgreSQL 的 {@code ON CONFLICT DO NOTHING}，
     * 项目迁移 MySQL 后该语法不可用。改为普通 INSERT：
     * <ol>
     *   <li>调用方（注册流程）是新建用户，不可能已存在角色关联，无需幂等语法；</li>
     *   <li>普通 INSERT 在 MySQL 与 H2（测试用 PostgreSQL 模式）下均可用，
     *       避免方言差异导致测试失败。</li>
     * </ol>
     * 若未来需要在已存在用户上幂等添加角色，应先用 {@code selectRoleCodesByUserId} 判断。</p>
     */
    @Insert("""
            INSERT INTO t_user_role (user_id, role_id)
            VALUES (#{userId}, #{roleId})
            """)
    int insertUserRole(@Param("userId") Long userId, @Param("roleId") Long roleId);
}
