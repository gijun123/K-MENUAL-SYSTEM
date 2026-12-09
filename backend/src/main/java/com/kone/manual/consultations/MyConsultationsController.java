package com.kone.manual.consultations;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

/** 로그인 사용자가 작성한 상담 이력의 요약을 제공합니다. */
@RestController
@RequestMapping("/api/consultations")
public class MyConsultationsController {
    private static final int PAGE_SIZE = 20;
    private static final String OWN_CONSULTATIONS = """
            FROM consultations c
            JOIN users u ON u.id = c.author_id
            WHERE u.username = ?
            """;
    private static final String SUMMARY_QUERY = "SELECT c.id, c.title, c.school_name, c.inquiry_type, "
            + "LEFT(c.inquiry_content, 120) AS inquiry_content_excerpt "
            + OWN_CONSULTATIONS + "ORDER BY c.id DESC";
    private static final RowMapper<ConsultationSummary> SUMMARY_MAPPER =
            (row, index) -> new ConsultationSummary(row.getInt("id"), row.getString("title"),
                    row.getString("school_name"), row.getString("inquiry_type"),
                    row.getString("inquiry_content_excerpt"));

    private final JdbcTemplate jdbcTemplate;

    public MyConsultationsController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping(value = "/mine", params = "!page")
    public List<ConsultationSummary> listMine(@AuthenticationPrincipal UserDetails userDetails) {
        return jdbcTemplate.query(SUMMARY_QUERY, SUMMARY_MAPPER, userDetails.getUsername());
    }

    @Transactional(readOnly = true)
    @GetMapping(value = "/mine", params = "page")
    public ConsultationPage pageMine(@AuthenticationPrincipal UserDetails userDetails, @RequestParam("page") int page) {
        if (page < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "페이지는 1 이상이어야 합니다.");
        }
        String username = userDetails.getUsername();
        long total = Objects.requireNonNullElse(
                jdbcTemplate.queryForObject("SELECT COUNT(*) " + OWN_CONSULTATIONS, Long.class, username), 0L);
        int totalPages = (int) ((total + PAGE_SIZE - 1) / PAGE_SIZE);
        if (totalPages == 0) {
            return new ConsultationPage(List.of(), 1, 0, 0);
        }

        // 삭제 등으로 요청 페이지가 사라졌다면 남아 있는 마지막 페이지를 반환합니다.
        int currentPage = Math.min(page, totalPages);
        long offset = (long) (currentPage - 1) * PAGE_SIZE;
        var items = jdbcTemplate.query(SUMMARY_QUERY + " LIMIT ? OFFSET ?", SUMMARY_MAPPER,
                username, PAGE_SIZE, offset);
        return new ConsultationPage(items, currentPage, totalPages, total);
    }

    public record ConsultationSummary(int id, String title, String schoolName, String inquiryType,
                                      String inquiryContentExcerpt) {
    }

    public record ConsultationPage(List<ConsultationSummary> items, int page, int totalPages, long total) {
    }
}
