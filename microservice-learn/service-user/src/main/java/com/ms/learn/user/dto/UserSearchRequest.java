package com.ms.learn.user.dto;

/**
 * 人员多条件查询参数（GET /api/user/search 的查询参数绑定对象）。
 *
 * <p>所有字段均选填，传入多个字段时按 AND 组合查询；全部不传时返回全部用户。
 *
 * <p><b>模糊匹配规则</b>：
 * <ul>
 *   <li>{@code name}：对 nickname（昵称）和 username（登录名）做模糊匹配（LIKE %name%）；</li>
 *   <li>{@code employeeNo}：员工号精确匹配（有唯一索引）；</li>
 *   <li>{@code phone}：电话模糊匹配（便于按区号/尾号查）；</li>
 *   <li>{@code address}：地址模糊匹配。</li>
 * </ul>
 *
 * <p>用 Java record 的原因：查询参数只读、字段少，Spring MVC 可直接把 GET 参数绑定到 record 组件上
 * （Spring Boot 3.2+ 支持构造器绑定），无需写 POJO getter/setter。
 */
public record UserSearchRequest(
        String employeeNo,
        String name,
        String phone,
        String address
) {
}
