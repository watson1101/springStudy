package com.ms.learn.workflow.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sa-Token 登录校验配置。
 *
 * <p>与工程内其它微服务保持一致：所有 {@code /api/**} 接口默认要求登录，
 * 未登录时由 common 模块的全局异常处理器统一返回 401。</p>
 *
 * <p>为什么加 {@code @ConditionalOnProperty}：</p>
 * <p>本地调试流程中心时，Camunda 引擎和 SSO 认证中心不一定同时可用。
 * 通过配置 {@code workflow.sa-token.enabled=false}（application-local.yml 已设置）
 * 可以临时关闭鉴权，方便直接用 curl 验证流程接口；生产/联调环境保持默认开启即可。</p>
 *
 * <p>注意：这里只做"是否登录"校验，不做细粒度权限校验。
 * 如果需要按角色控制"谁能审批哪类流程"，应在此基础上补充 Sa-Token 的角色/权限注解。</p>
 */
@Configuration
@ConditionalOnProperty(prefix = "workflow.sa-token", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SaTokenConfig implements WebMvcConfigurer {

    /**
     * 注册 Sa-Token 拦截器。
     *
     * <p>{@code SaInterceptor(handle -> StpUtil.checkLogin())} 表示每个匹配到的请求
     * 都先执行"检查登录状态"，未登录会抛出 NotLoginException，
     * 再由 common 模块的 GlobalExceptionHandler 转成 HTTP 401 + 统一 Result。</p>
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> StpUtil.checkLogin()))
                .addPathPatterns("/api/**");
    }
}
