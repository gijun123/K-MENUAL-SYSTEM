package com.kone.manual.aireport;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.dao.DataAccessException;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static com.kone.manual.aireport.ReportAnalysis.*;
import static com.kone.manual.dashboard.StatisticsQueryService.*;

/** 권한이 적용된 DB 또는 파일 자료로 공통 보고서를 생성합니다. */
@Service
final class AiReportService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AiReportService.class);
    private final JdbcTemplate jdbc;
    private final ReportFeedback feedback;
    AiReportService(JdbcTemplate jdbc) { this.jdbc = jdbc; this.feedback = new ReportFeedback(jdbc); }
    ReportPreparation.Prepared database(HttpServletRequest request, LocalDate from, LocalDate to, boolean schools) {
        Filters f = filters(request, from, to, null, null, null, null, null);
        Period range = new Period(f.from(), f.to());
        Query query = query(new Filters(previous(range).from(), f.to(), f.inquiryType(), f.businessName(),
                f.osName(), f.schoolName(), f.username(), f.owner()));
        List<Entry> rows = jdbc.query("""
                SELECT c.created_at, c.inquiry_type, c.business_name, c.os_name, c.school_name,
                       u.username, c.requester_category, c.inquiry_content
                FROM consultations c JOIN users u ON u.id = c.author_id
                """ + query.where(), (row, index) -> {
            String content = row.getString("inquiry_content");
            Map<String, String> dimensions = new LinkedHashMap<>();
            dimensions.put("사업명", row.getString("business_name")); dimensions.put("OS", row.getString("os_name"));
            dimensions.put("학교명", row.getString("school_name")); dimensions.put("요청구분", row.getString("requester_category"));
            return new Entry(row.getTimestamp("created_at").toLocalDateTime().toLocalDate(), 1,
                    label(row.getString("inquiry_type")), label(row.getString("business_name")), label(row.getString("os_name")),
                    label(row.getString("school_name")), label(row.getString("username")), label(row.getString("requester_category")),
                    keywords(content), dimensions, content != null && !content.isBlank(), content);
        }, query.parameters().toArray());
        return prepare(request, analyze(rows, range, "상담 DB", conditions(f), "", true), schools);
    }
    ReportPreparation.Prepared file(HttpServletRequest request, MultipartFile file, String sheet, LocalDate from, LocalDate to, boolean schools) throws IOException {
        return prepare(request, ReportFileReader.read(file, sheet, from, to), schools);
    }
    private ReportPreparation.Prepared prepare(HttpServletRequest request, Report report, boolean schools) {
        Map<String, Double> weights;
        boolean feedbackAvailable = true;
        try { weights = feedback.weights(); }
        catch (DataAccessException error) {
            // 피드백 저장소가 일시적으로 이용 불가해도 기본 점수로 보고서를 생성합니다.
            log.warn("보고서 피드백 가중치를 조회하지 못해 기본 점수를 사용합니다.");
            weights = Map.of();
            feedbackAvailable = false;
        }
        var result = ReportPreparation.prepare(report, schools, weights, UUID.randomUUID().toString(), feedbackAvailable);
        feedback.remember(request, result);
        return result;
    }
    void saveFeedback(HttpServletRequest request, ReportFeedback.Request input) { feedback.save(request, input); }
    byte[] word(HttpServletRequest request, ReportFeedback.WordRequest input) throws IOException {
        return ReportMarkdownWord.write(feedback.word(request, input));
    }
}
