package com.kone.manual.dashboard;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.time.Duration;
import java.util.List;
import java.util.Set;

/** 본인의 표시 상태를 변경하고 활성 계정의 팀 상태를 조회합니다. */
@RestController
@RequestMapping("/api/activity")
public class ActivityController {
    private static final Set<String> ALLOWED_STATUSES = Set.of("ACTIVE", "AWAY", "OFFLINE");
    private final JdbcTemplate jdbc;
    private final Duration sessionTimeout;

    public ActivityController(JdbcTemplate jdbc,
                              @Value("${app.activity.session-timeout:PT30M}") Duration sessionTimeout) {
        this.jdbc = jdbc;
        this.sessionTimeout = sessionTimeout;
    }

    @GetMapping
    public List<MemberStatus> team() {
        // 유휴 상태 자체가 로그아웃은 아니므로, 브라우저 타이머 지연을 고려해 충분한 유예 시간을 둡니다.
        jdbc.update("""
                DELETE FROM user_sessions
                WHERE last_seen_at < DATE_SUB(UTC_TIMESTAMP(), INTERVAL ? SECOND)
                """, sessionTimeout.toSeconds());
        jdbc.update("""
                UPDATE users SET activity_status = 'OFFLINE'
                WHERE activity_status IN ('ACTIVE', 'AWAY')
                  AND NOT EXISTS (
                    SELECT 1 FROM user_sessions sessions WHERE sessions.user_id = users.id
                  )
                """);
        return jdbc.query("""
                SELECT username, activity_status FROM users
                WHERE is_active = TRUE ORDER BY username
                """, (row, index) -> new MemberStatus(row.getString(1), row.getString(2)));
    }

    @PutMapping("/heartbeat")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void heartbeat(Principal principal, HttpServletRequest request) {
        jdbc.update("""
                UPDATE user_sessions sessions
                JOIN users ON users.id = sessions.user_id
                SET sessions.last_seen_at = UTC_TIMESTAMP()
                WHERE sessions.session_id = ? AND users.username = ? AND users.is_active = TRUE
                """, request.getRequestedSessionId(), principal.getName());
    }

    @PutMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(Principal principal, @RequestBody StatusChange request) {
        String status = request.status();
        if (status == null || !ALLOWED_STATUSES.contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "활동 상태를 선택하세요.");
        }
        jdbc.update("""
                UPDATE users SET activity_status = ?
                WHERE username = ? AND is_active = TRUE
                """, status, principal.getName());
    }

    public record MemberStatus(String username, String status) {}

    public record StatusChange(String status) {}
}
