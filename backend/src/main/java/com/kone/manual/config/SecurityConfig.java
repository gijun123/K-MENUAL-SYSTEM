package com.kone.manual.config;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

/** 서버 세션 기반 로그인과 역할별 API 접근 정책을 설정합니다. */
@Configuration
public class SecurityConfig {
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JdbcTemplate jdbc) {
        // 로그인 세션이 유지되는 동안에도 관리자 요청마다 현재 DB 권한을 확인합니다.
        AuthorizationManager<RequestAuthorizationContext> administrator = (authentication, context) -> {
            var user = authentication.get();
            if (user == null || !(user.getPrincipal() instanceof UserDetails)) {
                return new AuthorizationDecision(false);
            }
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM users WHERE username = ? AND role = 'ADMIN' AND is_active = TRUE",
                    Integer.class, user.getName());
            return new AuthorizationDecision(count != null && count > 0);
        };
        http
                .csrf(Customizer.withDefaults())
                .headers(headers -> headers
                        .frameOptions(frame -> frame.deny())
                        .addHeaderWriter((request, response) -> {
                            if (request.getRequestURI().matches("/api/manuals/\\d+/versions/\\d+/file")) {
                                response.setHeader("X-Frame-Options", "SAMEORIGIN");
                            }
                        }))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/api/auth/csrf", "/api/auth/login").permitAll()
                        .requestMatchers("/api/admin/**").access(administrator)
                        .requestMatchers(HttpMethod.POST, "/api/manuals", "/api/manuals/*/versions",
                                "/api/manuals/*/versions/merge").access(administrator)
                        .requestMatchers(HttpMethod.DELETE, "/api/manuals/*").access(administrator)
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .formLogin(form -> form
                        .loginProcessingUrl("/api/auth/login")
                        .successHandler((request, response, authentication) -> {
                            String sessionId = request.getSession(false).getId();
                            jdbc.update("""
                                    INSERT INTO user_sessions (session_id, user_id, last_seen_at)
                                    SELECT ?, id, UTC_TIMESTAMP() FROM users
                                    WHERE username = ? AND is_active = TRUE
                                    ON DUPLICATE KEY UPDATE user_id = VALUES(user_id), last_seen_at = VALUES(last_seen_at)
                                    """, sessionId, authentication.getName());
                            jdbc.update("UPDATE users SET activity_status = 'ACTIVE' WHERE username = ?",
                                    authentication.getName());
                            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                        })
                        .failureHandler((request, response, exception) ->
                                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED)))
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler((request, response, authentication) -> {
                            if (authentication != null) {
                                jdbc.update("DELETE FROM user_sessions WHERE session_id = ?", request.getRequestedSessionId());
                                jdbc.update("""
                                        UPDATE users SET activity_status = 'OFFLINE'
                                        WHERE username = ? AND NOT EXISTS (
                                            SELECT 1 FROM user_sessions sessions
                                            WHERE sessions.user_id = users.id
                                        )
                                        """, authentication.getName());
                            }
                            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                        })
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("JSESSIONID"))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) ->
                                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED)));
        return http.build();
    }
}
