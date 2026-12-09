package com.kone.manual.auth;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.List;
import java.util.Objects;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** 관리자의 사용자 계정 조회, 발급 및 역할 변경을 처리합니다. */
@RestController
@RequestMapping("/api/admin/users")
public class AdminUsersController {
    private static final int PAGE_SIZE = 10;
    private static final String ACCOUNTS_QUERY =
            "SELECT id, display_name, username, role FROM users ORDER BY username";
    private static final RowMapper<Account> ACCOUNT_MAPPER =
            (row, index) -> new Account(row.getInt("id"), row.getString("display_name"),
                    row.getString("username"), row.getString("role"));

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;

    public AdminUsersController(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
    }

    @GetMapping(params = "!page")
    public List<Account> users() {
        return jdbc.query(ACCOUNTS_QUERY, ACCOUNT_MAPPER);
    }

    @GetMapping(params = "page")
    @Transactional(readOnly = true)
    public AccountPage usersPage(@RequestParam("page") int page) {
        if (page < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "페이지는 1 이상이어야 합니다.");
        }
        long total = Objects.requireNonNullElse(jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class), 0L);
        int totalPages = (int) ((total + PAGE_SIZE - 1) / PAGE_SIZE);
        if (totalPages == 0) {
            return new AccountPage(List.of(), 1, 0, total);
        }

        // 목록이 줄어 페이지가 사라졌다면 조회할 수 있는 마지막 페이지를 반환합니다.
        int currentPage = Math.min(page, totalPages);
        long offset = (long) (currentPage - 1) * PAGE_SIZE;
        List<Account> items = jdbc.query(ACCOUNTS_QUERY + " LIMIT ? OFFSET ?", ACCOUNT_MAPPER, PAGE_SIZE, offset);
        return new AccountPage(items, currentPage, totalPages, total);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public void create(@RequestBody CreateAccount request) {
        String name = request.name() == null ? "" : request.name().strip();
        String username = request.username() == null ? "" : request.username().strip();
        String password = request.password();
        if (name.isBlank() || name.length() > 100 || username.isBlank() || username.length() > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "이름과 아이디를 확인하세요.");
        }
        if (password == null || password.isBlank() || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "비밀번호는 8자 이상, UTF-8 기준 72바이트 이하로 입력하세요.");
        }
        try {
            jdbc.update("INSERT INTO users (display_name, username, password_hash) VALUES (?, ?, ?)",
                    name, username, passwordEncoder.encode(password));
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 사용 중인 아이디입니다.");
        }
    }

    @PutMapping("/{id}/role")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void changeRole(@PathVariable int id, @RequestBody RoleChange request, Principal principal) {
        if (!"USER".equals(request.role()) && !"ADMIN".equals(request.role())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "사용자 권한을 확인하세요.");
        }

        // 동시에 권한을 변경해도 관리자 본인의 활성 권한을 확인한 뒤에만 반영합니다.
        List<String> administrators = jdbc.queryForList(
                "SELECT username FROM users WHERE role = 'ADMIN' AND is_active = TRUE ORDER BY id FOR UPDATE",
                String.class);
        if (!administrators.contains(principal.getName())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        List<String> accounts = jdbc.queryForList("SELECT username FROM users WHERE id = ? FOR UPDATE", String.class, id);
        if (accounts.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "사용자 계정을 찾을 수 없습니다.");
        }
        if ("USER".equals(request.role()) && principal.getName().equals(accounts.getFirst())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "본인의 관리자 권한은 해제할 수 없습니다.");
        }
        jdbc.update("UPDATE users SET role = ? WHERE id = ?", request.role(), id);
    }

    public record Account(int id, String name, String username, String role) {}
    public record AccountPage(List<Account> items, int page, int totalPages, long total) {}
    public record CreateAccount(String name, String username, String password) {}
    public record RoleChange(String role) {}
}
