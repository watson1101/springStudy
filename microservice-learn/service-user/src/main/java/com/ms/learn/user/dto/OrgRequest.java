package com.ms.learn.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 组织创建 / 更新请求参数。
 *
 * <p>用于两个接口：
 * <ul>
 *   <li>POST /api/user/org —— 创建组织；</li>
 *   <li>PUT  /api/user/org/{id} —— 更新组织（此时 id 走路径参数，本对象只带可修改字段）。</li>
 * </ul>
 *
 * <p><b>注意</b>：{@code type} 是自由字符串，不加枚举校验——组织类型由管理员按需填写，
 * 不写死"分公司/部门"等固定值（需求 F-110-01）。</p>
 */
public record OrgRequest(

        /** 组织名称，必填，最长 128 字符 */
        @NotBlank(message = "组织名称不能为空")
        @Size(max = 128, message = "组织名称最长 128 字符")
        String name,

        /** 组织类型，选填（如"分公司"/"部门"/"小组"，自由填写） */
        @Size(max = 64, message = "组织类型最长 64 字符")
        String type,

        /** 父组织 ID；创建时必填，传 0 表示创建根组织 */
        @NotNull(message = "父组织ID不能为空，根节点传 0")
        Long parentId,

        /** 同级排序号，选填，默认 0 */
        Integer sortOrder,

        /** 是否启用，选填，默认 true */
        Boolean enabled
) {
}
