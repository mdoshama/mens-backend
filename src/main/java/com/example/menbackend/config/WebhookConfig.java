package com.example.menbackend.config;


import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

@Configuration
public class WebhookConfig {

    @Bean
    public FilterRegistrationBean<OncePerRequestFilter> webhookFilter() {
        FilterRegistrationBean<OncePerRequestFilter> registration =
                new FilterRegistrationBean<>();
        registration.setFilter(new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request,
                                            HttpServletResponse response,
                                            FilterChain filterChain)
                    throws ServletException, IOException {
                if (request.getRequestURI().contains("/api/webhooks/stripe")) {
                    filterChain.doFilter(
                            new CachedBodyHttpServletRequest(request), response);
                } else {
                    filterChain.doFilter(request, response);
                }
            }
        });
        registration.addUrlPatterns("/api/webhooks/*");
        return registration;
    }
}