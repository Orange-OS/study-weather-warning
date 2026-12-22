package com.example.weatherwarning.base.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.stp.StpUtil;
import com.example.weatherwarning.base.auth.AccountGuardInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class BaseWebConfiguration implements WebMvcConfigurer {

    private final AccountGuardInterceptor accountGuardInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(accountGuardInterceptor)
                .order(0)
                .addPathPatterns("/**")
                .excludePathPatterns("/api/auth/login", "/error");
        registry.addInterceptor(new SaInterceptor(handler -> StpUtil.checkLogin()))
                .order(1)
                .addPathPatterns("/**")
                .excludePathPatterns("/api/auth/login", "/error");
    }
}
