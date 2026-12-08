package com.ms.learn.user.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户详情视图（对外返回的用户信息）。
 *
 * <p>在原有账号信息基础上，按需求 F-111-01 增加员工号 / 电话 / 地址；
 * 按 F-111-03 增加 {@code orgIds} 字段表达用户所属的全部组织。</p>
 *
 * <p>注意：这里用 record 保持不可变，字段新增时需同步修改
 * {@code UserServiceImpl.toProfile()} 的构造调用（编译期会报错提醒，避免漏改）。</p>
 */
public record UserProfile(
        Long id,
        String username,
        String nickname,
        String email,
        /** 员工号（可空） */
        String employeeNo,
        /** 联系电话（可空） */
        String phone,
        /** 地址（可空） */
        String address,
        Boolean enabled,
        LocalDateTime createTime,
        List<String> roles,
        List<String> permissions,
        /** 所属组织 ID 列表（多对多，不区分主次） */
        List<Long> orgIds
) {
}
