package com.kone.manual.aireport;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.kone.manual.aireport.ReportAnalysis.*;
import static org.junit.jupiter.api.Assertions.*;

/** 별도 합성 MySQL에서 요약 피드백 저장과 다음 보고서의 가중치 적용을 검증합니다. */
@EnabledIfEnvironmentVariable(named = "KMANUAL_FEEDBACK_TEST_URL", matches = ".+")
class ReportFeedbackMysqlTest {
    @Test
    void savesRestoresAndAppliesFeedbackWeights() {
        String url = System.getenv("KMANUAL_FEEDBACK_TEST_URL");
        assertTrue(url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/feedback_check"), "격리된 로컬 테스트 DB만 사용할 수 있습니다.");
        var source = new DriverManagerDataSource(url, "fixture_user", "fixture_password");
        var jdbc = new JdbcTemplate(source);
        jdbc.execute("CREATE TABLE users (id INT PRIMARY KEY, username VARCHAR(50), is_active BOOLEAN NOT NULL)");
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V9__add_report_summary_feedback.sql")).execute(source);
        jdbc.update("INSERT INTO users (id, username, is_active) VALUES (1, 'synthetic-user', TRUE)");
        var feedback = new ReportFeedback(jdbc);
        var request = new MockHttpServletRequest();
        request.setUserPrincipal(() -> "synthetic-user");
        var date = LocalDate.of(2024, 3, 1);
        var row = new Entry(date, 8, "설정", "사업", "OS", "학교", "담당", "교사", Set.of());
        var report = analyze(List.of(row), new Period(date, date), "합성", "전체", "", true);
        var baseline = ReportPreparation.prepare(report, false, Map.of(), UUID.randomUUID().toString(), true);
        assertFalse(baseline.selectedIds().isEmpty());
        String id = baseline.selectedIds().getFirst();
        String kind = baseline.summaryCandidates().stream().filter(candidate -> candidate.id().equals(id)).findFirst().orElseThrow().kind();
        var excludedIds = baseline.summaryCandidates().stream().filter(candidate -> candidate.kind().equals(kind))
                .map(ReportSummary.Candidate::id).filter(baseline.selectedIds()::contains).toList();
        ReportFeedback.Request last = null;
        for (int index = 0; index < 5; index++) {
            var prepared = ReportPreparation.prepare(report, false, Map.of(), UUID.randomUUID().toString(), true);
            feedback.remember(request, prepared);
            last = new ReportFeedback.Request(prepared.feedbackToken(), excludedIds, List.of());
            feedback.save(request, last);
        }
        int expected = 5 * excludedIds.size();
        assertEquals(expected, jdbc.queryForObject("SELECT COUNT(*) FROM report_summary_feedback WHERE candidate_kind = ? AND excluded = TRUE", Integer.class, kind));
        double excludedWeight = feedback.weights().get(kind);
        assertTrue(excludedWeight < 1.0);
        var weighted = ReportPreparation.prepare(report, false, feedback.weights(), UUID.randomUUID().toString(), true);
        double originalScore = baseline.summaryCandidates().stream().filter(candidate -> candidate.id().equals(id)).findFirst().orElseThrow().score();
        double weightedScore = weighted.summaryCandidates().stream().filter(candidate -> candidate.id().equals(id)).findFirst().orElseThrow().score();
        assertEquals(originalScore * excludedWeight, weightedScore, 0.000001);

        feedback.save(request, new ReportFeedback.Request(last.token(), List.of(), List.of()));
        assertEquals(expected, jdbc.queryForObject("SELECT COUNT(*) FROM report_summary_feedback WHERE candidate_kind = ?", Integer.class, kind));
        assertEquals(expected - excludedIds.size(), jdbc.queryForObject("SELECT COUNT(*) FROM report_summary_feedback WHERE candidate_kind = ? AND excluded = TRUE", Integer.class, kind));
        assertTrue(feedback.weights().get(kind) > excludedWeight);
    }
}
