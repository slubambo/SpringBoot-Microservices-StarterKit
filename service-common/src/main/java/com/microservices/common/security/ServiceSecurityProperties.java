package com.microservices.common.security;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param publicPaths paths that can be called without signing in, such as /auth/**
 * @param tokenUri where the user service exchanges tokens. Only for services that call others.
 * @param serviceSecret proves to the user service that this is the service it says it is
 */
@ConfigurationProperties("app.security")
public record ServiceSecurityProperties(@DefaultValue List<String> publicPaths, String tokenUri, String serviceSecret) {
}
