package com.microservices.common.security;

import java.net.MalformedURLException;
import java.net.URI;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Secures a service: every request needs a valid token signed by the user service, and
 * method checks such as {@code @PreAuthorize("hasRole('ADMIN')")} work. A service that
 * needs something else can define its own {@link SecurityFilterChain}.
 */
@AutoConfiguration(beforeName = {
		"org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerAutoConfiguration",
		"org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration",
		"org.springframework.boot.security.oauth2.server.resource.autoconfigure.web.OAuth2ResourceServerWebSecurityAutoConfiguration" })
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties({ ServiceSecurityProperties.class, OAuth2ResourceServerProperties.class })
@EnableMethodSecurity
public class ServiceSecurityAutoConfiguration {

	private static final int KEY_TIMEOUT_MS = 2000;

	@Bean
	CallerParameter callerParameter() {
		return new CallerParameter();
	}

	/**
	 * Keeps the user service's public key until a token arrives that was signed with another
	 * one. Spring Boot's own version drops the key every five minutes, so it stops accepting
	 * tokens when the user service is away for longer.
	 *
	 * <p>A token must also be meant for this service, so one that leaked from another is refused.
	 */
	@Bean
	@ConditionalOnMissingBean
	JwtDecoder jwtDecoder(OAuth2ResourceServerProperties properties,
			@Value("${spring.application.name}") String thisService) throws MalformedURLException {
		var retriever = new DefaultResourceRetriever(KEY_TIMEOUT_MS, KEY_TIMEOUT_MS);
		JWKSource<SecurityContext> keys = JWKSourceBuilder
				.create(URI.create(properties.getJwt().getJwkSetUri()).toURL(), retriever)
				.cacheForever()
				.refreshAheadCache(false)
				.rateLimited(false)
				.build();
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSource(keys).jwsAlgorithm(SignatureAlgorithm.RS256).build();
		decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(
				new JwtIssuerValidator(properties.getJwt().getIssuerUri()), new JwtAudienceValidator(thisService)));
		return decoder;
	}

	@Bean
	@ConditionalOnMissingBean
	SecurityFilterChain securityFilterChain(HttpSecurity http, ServiceSecurityProperties properties, JsonMapper json) throws Exception {
		SecurityProblems problems = new SecurityProblems(json);
		return http
				// Tokens are sent in a header, not a cookie, so there is no session to protect from CSRF
				.csrf(csrf -> csrf.disable())
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(requests -> requests
						.requestMatchers("/actuator/health/**", "/error", "/v3/api-docs/**").permitAll()
						.requestMatchers(properties.publicPaths().toArray(String[]::new)).permitAll()
						.anyRequest().authenticated())
				.oauth2ResourceServer(server -> server.jwt(Customizer.withDefaults())
						.authenticationEntryPoint(problems).accessDeniedHandler(problems))
				.exceptionHandling(errors -> errors.authenticationEntryPoint(problems).accessDeniedHandler(problems))
				.build();
	}

}
