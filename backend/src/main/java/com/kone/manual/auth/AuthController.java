package com.kone.manual.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** CSRF 토큰과 로그인한 사용자 정보를 제공합니다. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    public AuthController(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
    }

    @GetMapping("/csrf")
    public CsrfToken csrf(CsrfToken csrfToken) {
        return csrfToken;
    }

    @GetMapping("/me")
    public AuthUserResponse currentUser(@AuthenticationPrincipal UserDetails userDetails) {
        String role = userDetails.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority != null && authority.startsWith("ROLE_"))
                .map(authority -> authority.substring("ROLE_".length()))
                .findFirst()
                .orElse("USER");
        String activityStatus = jdbcTemplate.queryForObject(
                "SELECT activity_status FROM users WHERE username = ?",
                String.class,
                userDetails.getUsername());
        return new AuthUserResponse(userDetails.getUsername(), role, activityStatus);
    }

    @PutMapping("/password")
    public ResponseEntity<Void> changePassword(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody PasswordChangeRequest request
    ) {
        String currentPassword = request.currentPassword() == null ? "" : request.currentPassword();
        String newPassword = request.newPassword() == null ? "" : request.newPassword();
        if (newPassword.length() < 8 || newPassword.length() > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "새 비밀번호는 8~72자로 입력하세요.");
        }

        String storedPassword = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE username = ? AND is_active = TRUE",
                String.class,
                userDetails.getUsername());
        if (!passwordEncoder.matches(currentPassword, storedPassword)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "현재 비밀번호가 올바르지 않습니다.");
        }

        jdbcTemplate.update(
                "UPDATE users SET password_hash = ? WHERE username = ?",
                passwordEncoder.encode(newPassword),
                userDetails.getUsername());
        return ResponseEntity.noContent().build();
    }

    public record AuthUserResponse(String username, String role, String activityStatus) {
    }

    public record PasswordChangeRequest(String currentPassword, String newPassword) {
    }
}
