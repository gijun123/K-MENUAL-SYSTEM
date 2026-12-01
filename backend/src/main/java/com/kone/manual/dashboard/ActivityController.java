package com.kone.manual.dashboard;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.List;
import java.util.Set;

/** 본인의 표시 상태를 변경하고 활성 계정의 팀 상태를 조회합니다. */
@RestController
@RequestMapping("/api/activity")
public class ActivityController {
    private static final Set<String> ALLOWED_STATUSES = Set.of("ACTIVE", "AWAY", "OFFLINE");
    private final JdbcTemplate jdbc;

    public ActivityController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<MemberStatus> team() {
        return jdbc.query("""
                SELECT username, activity_status FROM users
                WHERE is_active = TRUE ORDER BY username
                """, (row, index) -> new MemberStatus(row.getString(1), row.getString(2)));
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
