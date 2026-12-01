package com.kone.manual.consultations;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 로그인 사용자가 작성한 상담 이력의 요약을 제공합니다. */
@RestController
@RequestMapping("/api/consultations")
public class MyConsultationsController {
    private final JdbcTemplate jdbcTemplate;

    public MyConsultationsController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/mine")
    public List<ConsultationSummary> listMine(@AuthenticationPrincipal UserDetails userDetails) {
        return jdbcTemplate.query("""
                SELECT c.id, c.title
                FROM consultations c
                JOIN users u ON u.id = c.author_id
                WHERE u.username = ?
                ORDER BY c.id DESC
                """, (resultSet, rowNumber) -> new ConsultationSummary(
                resultSet.getInt("id"),
                resultSet.getString("title")
        ), userDetails.getUsername());
    }

    public record ConsultationSummary(int id, String title) {
    }
}
