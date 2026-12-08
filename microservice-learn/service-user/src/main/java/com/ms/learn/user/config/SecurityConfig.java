package com.ms.learn.user.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.stp.StpUtil;
import com.ms.learn.user.helper.InternalCallHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class SecurityConfig implements WebMvcConfigurer {

    private final InternalCallHelper internalCallHelper;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 鉴权逻辑：内部服务调用（携带 X-Internal-Call 且 token 匹配）直接放行登录校验；
        // 其余请求仍要求 Sa-Token 登录。方法级权限码由 Controller 中 InternalCallHelper#checkPermission 校验，
        // 这样内部调用可统一跳过"登录 + 权限码"两层检查。
        registry.addInterceptor(new SaInterceptor(handle -> {
                    if (internalCallHelper.isInternalCall()) {
                        return;
                    }
                    StpUtil.checkLogin();
                }))
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/user/auth/register", "/api/user/auth/login");
    }
}
