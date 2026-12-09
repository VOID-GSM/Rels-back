package com.example.rels.global.security;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

	private final TokenAuthenticationFilter tokenAuthenticationFilter;
	private final List<String> allowedOrigins;

	public SecurityConfig(
			TokenAuthenticationFilter tokenAuthenticationFilter,
			@Value("${app.cors.allowed-origins:http://localhost:3000}") String allowedOrigins) {
		this.tokenAuthenticationFilter = tokenAuthenticationFilter;
		this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
				.map(String::trim)
				.filter(origin -> !origin.isEmpty())
				.collect(Collectors.toList());
	}

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		http
				.formLogin(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.csrf(AbstractHttpConfigurer::disable)
				.cors(cors -> cors.configurationSource(corsConfigurationSource()))
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.authorizeHttpRequests(auth -> auth
					.requestMatchers("/health").permitAll()
					.requestMatchers(
							"/swagger-ui/**",
							"/swagger-ui.html",
							"/v3/api-docs/**",
							"/swagger-resources/**",
							"/webjars/**")
					.permitAll()
					.requestMatchers(HttpMethod.GET, "/api/auth/dg/start", "/api/auth/dg/callback").permitAll()
					.requestMatchers(HttpMethod.POST, "/api/auth/signin", "/api/auth/refresh").permitAll()
					.requestMatchers(HttpMethod.GET, "/api/auth/oauth/*/start", "/api/auth/oauth/*/callback").permitAll()
					.requestMatchers(HttpMethod.POST, "/api/auth/oauth/signin", "/api/auth/signup", "/api/auth/logout").permitAll()
					.requestMatchers("/error").permitAll()
					// 기타 허용 경로
					.requestMatchers("/", "/intro", "/signin", "/callback").permitAll()
					.requestMatchers(HttpMethod.GET, "/api/auth/me").authenticated()
					.requestMatchers("/api/notices/**").authenticated()
					.requestMatchers(HttpMethod.GET, "/api/lectures/discord", "/api/lectures/discord/**").permitAll()
					.requestMatchers("/api/lectures/**").authenticated()
					.anyRequest().authenticated())
				.addFilterBefore(tokenAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

		return http.build();
	}

	@Bean
	public CorsConfigurationSource corsConfigurationSource() {
		CorsConfiguration configuration = new CorsConfiguration();
		configuration.setAllowedOrigins(allowedOrigins);
		configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
		configuration.setAllowedHeaders(List.of("*"));
		configuration.setAllowCredentials(false);

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", configuration);
		return source;
	}
}
