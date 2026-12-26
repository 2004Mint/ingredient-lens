package com.cosme.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 把公开接口护栏挂到 /api/** 上。 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final ApiRateLimitInterceptor rateLimitInterceptor;

    public WebConfig(ApiRateLimitInterceptor rateLimitInterceptor) {
        this.rateLimitInterceptor = rateLimitInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(rateLimitInterceptor).addPathPatterns("/api/**");
    }
}
