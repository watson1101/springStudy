package com.ms.learn.user.helper;

import cn.dev33.satoken.stp.StpUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 内部服务调用放行工具。
 *
 * <p><b>背景</b>：微服务之间的 Feign 调用没有用户登录态（无 Sa-Token），
 * 但查询类接口（按员工号/组织查人）需要被其它服务调用（需求 F-111 内部放行）。
 * 直接把这些接口改成免登录会失去管理端的 RBAC 保护，因此采用"内部标识头"方案：
 * <ul>
 *   <li>内部调用：请求头 {@code X-Internal-Call} 携带约定的 token → 放行登录与权限校验；</li>
 *   <li>管理端调用：无该请求头 → 正常走 {@code StpUtil.checkLogin()} + 权限码校验。</li>
 * </ul>
 *
 * <p><b>安全提示</b>：token 默认值为开发用途，生产环境必须通过环境变量
 * {@code INTERNAL_CALL_TOKEN} 覆盖，且仅在内网使用。该 header 不能替代网络层隔离。</p>
 */
@Slf4j
@Component
public class InternalCallHelper {

    /** 内部调用请求头名称 */
    public static final String HEADER_NAME = "X-Internal-Call";

    /** 内部调用 token，生产由环境变量覆盖 */
    @Value("${internal-call.token:dev-internal-call-token}")
    private String token;

    /**
     * 判断当前请求是否为合法的内部服务调用。
     *
     * <p>从 Spring 的 RequestContextHolder 获取当前 HttpServletRequest
     * （无需在 Controller 方法参数中显式声明 request 对象）。</p>
     */
    public boolean isInternalCall() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) {
            return false;
        }
        HttpServletRequest request = attrs.getRequest();
        boolean match = token.equals(request.getHeader(HEADER_NAME));
        if (match) {
            log.debug("内部调用放行: {} {}", request.getMethod(), request.getRequestURI());
        }
        return match;
    }

    /**
     * 权限校验：内部调用直接放行，否则要求登录并拥有指定权限码。
     *
     * <p>为什么不直接用 {@code @SaCheckPermission} 注解：注解在 AOP 层检查，
     * 内部调用无登录态会直接抛 NotLoginException，无法按请求头条件跳过。
     * 因此在 Controller 中显式调用本方法，逻辑更清晰可控。</p>
     *
     * @param permission 权限码，如 {@code org:list}
     */
    public void checkPermission(String permission) {
        if (isInternalCall()) {
            return;
        }
        StpUtil.checkPermission(permission);
    }
}
