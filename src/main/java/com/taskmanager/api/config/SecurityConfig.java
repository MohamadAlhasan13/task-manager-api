package com.taskmanager.api.config;

import com.taskmanager.api.security.JsonSecurityErrorHandler;
import com.taskmanager.api.security.JwtConfig;
import com.taskmanager.api.security.RateLimitConfig;
import com.taskmanager.api.security.RateLimitFilter;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Stateless security for a JWT-based REST API.
 * Public: health, register and login. Everything else needs {@code Authorization: Bearer <JWT>};
 * Spring's resource-server filter validates the token ({@link JwtConfig}). A missing, invalid or
 * expired token gets the JSON 401 from {@link JsonSecurityErrorHandler}.
 */
@Configuration
@Import({ JwtConfig.class, RateLimitConfig.class })
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, JsonSecurityErrorHandler errorHandler,
			BearerTokenResolver bearerTokenResolver) throws Exception {
		http
				.csrf(csrf -> csrf.disable()) // no cookies/sessions: tokens are sent in the Authorization header
				.cors(Customizer.withDefaults())
				.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.headers(h -> h
						// A JSON API never serves pages, scripts or frames.
						.contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
						.referrerPolicy(r -> r.policy(ReferrerPolicy.NO_REFERRER)))
				.formLogin(f -> f.disable())
				.httpBasic(b -> b.disable())
				.oauth2ResourceServer(o -> o
						.jwt(Customizer.withDefaults())
						.bearerTokenResolver(bearerTokenResolver)
						.authenticationEntryPoint(errorHandler)
						.accessDeniedHandler(errorHandler))
				.exceptionHandling(e -> e
						.authenticationEntryPoint(errorHandler)
						.accessDeniedHandler(errorHandler))
				.authorizeHttpRequests(auth -> auth
						.requestMatchers(HttpMethod.GET, "/api/health").permitAll()
						.requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login").permitAll()
						.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
						.anyRequest().authenticated());
		return http.build();
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	CorsConfigurationSource corsConfigurationSource(
			@Value("${app.cors.allowed-origins}") List<String> allowedOrigins) {
		if (allowedOrigins.stream().anyMatch(origin -> origin.isBlank() || origin.contains("*"))) {
			throw new IllegalStateException("app.cors.allowed-origins (FRONTEND_ORIGIN) must list exact origins, not '*'");
		}
		CorsConfiguration config = new CorsConfiguration();
		config.setAllowedOrigins(allowedOrigins);
		config.setAllowedMethods(List.of("GET", "POST", "PATCH", "DELETE", "OPTIONS"));
		config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
		// Without this a browser hides every response header outside the CORS "safelist" from the
		// frontend's JavaScript, so it couldn't read how long to wait after a 429 or where a new item is.
		config.setExposedHeaders(List.of(HttpHeaders.RETRY_AFTER, RateLimitFilter.LIMIT_HEADER,
				RateLimitFilter.REMAINING_HEADER, HttpHeaders.LOCATION));
		config.setMaxAge(3600L);
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/api/**", config);
		return source;
	}

}
