package com.kone.manual.dashboard;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;

/** 대시보드 공지 목록·본문을 제공하고 관리자 등록·수정을 처리합니다. */
@RestController
public class NoticeController {
    private static final int PAGE_SIZE = 20;
    private final JdbcTemplate jdbc;

    public NoticeController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/notices")
    public List<NoticeSummary> list() {
        return jdbc.query("SELECT id, title FROM notice ORDER BY created_at DESC, id DESC LIMIT 5",
                (row, index) -> new NoticeSummary(row.getInt("id"), row.getString("title")));
    }

    @GetMapping("/api/notices/page")
    public NoticePage page(@org.springframework.web.bind.annotation.RequestParam(defaultValue = "1") int page) {
        if (page < 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "페이지는 1 이상이어야 합니다.");
        long total = jdbc.queryForObject("SELECT COUNT(*) FROM notice", Long.class);
        int totalPages = (int) ((total + PAGE_SIZE - 1) / PAGE_SIZE);
        if (totalPages == 0) return new NoticePage(List.of(), 1, 0, 0);
        int currentPage = Math.min(page, totalPages);
        List<NoticeSummary> items = jdbc.query("""
                SELECT id, title FROM notice ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?
                """, (row, index) -> new NoticeSummary(row.getInt("id"), row.getString("title")),
                PAGE_SIZE, (long) (currentPage - 1) * PAGE_SIZE);
        return new NoticePage(items, currentPage, totalPages, total);
    }

    @GetMapping("/api/notices/{id}")
    public NoticeDetail detail(@PathVariable("id") int id) {
        return jdbc.query("SELECT id, title, content, created_at FROM notice WHERE id = ?",
                (row, index) -> new NoticeDetail(row.getInt("id"), row.getString("title"),
                        row.getString("content"), row.getObject("created_at", LocalDateTime.class)), id)
                .stream().findFirst().orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "공지를 찾을 수 없습니다."));
    }

    @PostMapping("/api/admin/notices")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void create(Principal principal, @RequestBody NoticeWriteRequest body) {
        NoticeWriteRequest notice = validate(body);
        int inserted = jdbc.update("""
                INSERT INTO notice (title, content, author_id)
                SELECT ?, ?, id FROM users WHERE username = ? AND is_active = TRUE
                """, notice.title(), notice.content(), principal.getName());
        if (inserted == 0) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "공지 작성 권한이 없습니다.");
        }
    }

    @PutMapping("/api/admin/notices/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@PathVariable("id") int id, @RequestBody NoticeWriteRequest body) {
        NoticeWriteRequest notice = validate(body);
        int updated = jdbc.update("UPDATE notice SET title = ?, content = ? WHERE id = ?",
                notice.title(), notice.content(), id);
        if (updated == 0 && !Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM notice WHERE id = ?)", Boolean.class, id))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "공지를 찾을 수 없습니다.");
        }
    }

    @DeleteMapping("/api/admin/notices/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") int id) {
        if (jdbc.update("DELETE FROM notice WHERE id = ?", id) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "공지를 찾을 수 없습니다.");
        }
    }

    private NoticeWriteRequest validate(NoticeWriteRequest body) {
        String title = body.title() == null ? "" : body.title().strip();
        String content = body.content() == null ? "" : body.content().strip();
        if (title.isBlank() || title.length() > 150 || content.isBlank() || content.length() > 5000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "제목은 1~150자, 본문은 1~5000자로 입력하세요.");
        }
        return new NoticeWriteRequest(title, content);
    }

    public record NoticeSummary(int id, String title) {}

    public record NoticePage(List<NoticeSummary> items, int page, int totalPages, long total) {}

    public record NoticeDetail(int id, String title, String content, LocalDateTime createdAt) {}

    public record NoticeWriteRequest(String title, String content) {}
}
