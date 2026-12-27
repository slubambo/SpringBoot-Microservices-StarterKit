package com.microservices.common.security;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param publicPaths paths that can be called without signing in, such as /auth/**
 */
@ConfigurationProperties("app.security")
public record ServiceSecurityProperties(@DefaultValue List<String> publicPaths) {
}
