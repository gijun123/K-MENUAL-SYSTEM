package com.kone.manual.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** 환경변수로 받은 정보로 최초 관리자 계정을 한 번 생성합니다. */
@Component
public class InitialAdminBootstrap implements ApplicationRunner {
    private static final Logger logger = LoggerFactory.getLogger(InitialAdminBootstrap.class);

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final boolean enabled;
    private final String username;
    private final String password;

    public InitialAdminBootstrap(
            JdbcTemplate jdbcTemplate,
            PasswordEncoder passwordEncoder,
            @Value("${app.initial-admin.enabled:false}") boolean enabled,
            @Value("${app.initial-admin.username:}") String username,
            @Value("${app.initial-admin.password:}") String password) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.enabled = enabled;
        this.username = username;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }

        Integer accountCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users",
                Integer.class);
        if (accountCount == null || accountCount > 0) {
            logger.warn("사용자 테이블에 계정이 있어 최초 관리자 생성을 건너뜁니다.");
            return;
        }

        String initialUsername = username == null ? "" : username.trim();
        if (initialUsername.isEmpty() || initialUsername.length() > 50) {
            throw new IllegalStateException("INITIAL_ADMIN_USERNAME은 1~50자로 설정해야 합니다.");
        }
        if (password == null || password.isBlank()) {
            throw new IllegalStateException("INITIAL_ADMIN_PASSWORD를 설정해야 합니다.");
        }

        jdbcTemplate.update(
                """
                INSERT INTO users (username, password_hash, role, is_active)
                VALUES (?, ?, 'ADMIN', TRUE)
                """,
                initialUsername,
                passwordEncoder.encode(password));

        logger.info("최초 관리자 계정을 생성했습니다.");
    }
}
