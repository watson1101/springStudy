package com.ms.learn.user.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 调整用户所属组织的请求参数。
 *
 * <p>采用"全量替换"语义：传入该用户最终所属的全部组织 ID 列表，
 * 服务层先删除旧关联再插入新关联。这样做比逐个增删接口更简单、不易产生中间不一致状态。</p>
 */
public record UserOrgRequest(

        /** 用户 ID */
        @NotNull(message = "用户ID不能为空")
        Long userId,

        /** 组织 ID 列表（可为空列表，表示清空该用户的所有组织） */
        List<Long> orgIds
) {
}
