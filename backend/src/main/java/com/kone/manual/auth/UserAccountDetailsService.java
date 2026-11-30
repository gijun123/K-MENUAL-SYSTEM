package com.kone.manual.auth;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** MySQL 사용자 계정을 Spring Security 로그인 정보로 조회합니다. */
@Service
public class UserAccountDetailsService implements UserDetailsService {
    private final JdbcTemplate jdbcTemplate;

    public UserAccountDetailsService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        List<UserDetails> accounts = jdbcTemplate.query(
                """
                SELECT username, password_hash, role, is_active
                FROM users
                WHERE username = ?
                """,
                (resultSet, rowNumber) -> {
                    String role = resultSet.getString("role");
                    String authority = switch (role) {
                        case "USER" -> "ROLE_USER";
                        case "ADMIN" -> "ROLE_ADMIN";
                        default -> throw new UsernameNotFoundException("계정 역할이 올바르지 않습니다.");
                    };
                    return User.withUsername(resultSet.getString("username"))
                            .password(resultSet.getString("password_hash"))
                            .authorities(new SimpleGrantedAuthority(authority))
                            .disabled(!resultSet.getBoolean("is_active"))
                            .build();
                },
                username);

        if (accounts.isEmpty()) {
            throw new UsernameNotFoundException("사용자를 찾을 수 없습니다.");
        }
        return accounts.getFirst();
    }
}