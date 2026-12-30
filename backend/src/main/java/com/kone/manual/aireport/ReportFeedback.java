package com.kone.manual.aireport;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** 보고서 출력 시 최종 문장 상태를 저장하고 종류별 점수 보정값을 계산합니다. */
final class ReportFeedback {
    private static final String SESSION_KEY = ReportFeedback.class.getName();
    private final JdbcTemplate jdbc;
    ReportFeedback(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    record Snapshot(Map<String, String> kinds, List<String> selected, Map<String, String> sentences,
                    String baseReport, Set<String> charts) implements java.io.Serializable {}
    record Request(String token, List<String> excludedIds, List<String> addedIds) {}
    record WordRequest(String token, String reportType, List<String> excludedIds, List<String> addedIds,
                       Map<String, String> charts) {}

    Map<String, Double> weights() {
        Map<String, Double> values = new HashMap<>();
        jdbc.query("SELECT candidate_kind, COUNT(*) total, SUM(CASE WHEN excluded = FALSE THEN 1 ELSE 0 END) accepted FROM report_summary_feedback GROUP BY candidate_kind", row -> {
            long total = row.getLong("total"), accepted = row.getLong("accepted");
            if (total >= 5) values.put(row.getString("candidate_kind"), .65 + .7 * (accepted + 2.0) / (total + 4.0));
        });
        return values;
    }
    void remember(HttpServletRequest request, ReportPreparation.Prepared report) {
        Map<String, String> kinds = new HashMap<>();
        report.summaryCandidates().forEach(candidate -> kinds.put(candidate.id(), candidate.kind()));
        Set<String> allowed = new HashSet<>(report.selectedIds());
        report.review().forEach(candidate -> allowed.add(candidate.id()));
        kinds.keySet().retainAll(allowed);
        Map<String, String> sentences = new HashMap<>();
        for (int i = 0; i < report.selectedIds().size(); i++) sentences.put(report.selectedIds().get(i), report.summary().get(i));
        report.review().forEach(candidate -> sentences.put(candidate.id(), candidate.text()));
        Set<String> charts = new HashSet<>();
        report.charts().forEach(chart -> charts.add(chart.key()));
        var session = request.getSession();
        synchronized (session) {
            @SuppressWarnings("unchecked") Map<String, Snapshot> saved = (Map<String, Snapshot>) session.getAttribute(SESSION_KEY);
            if (saved == null) saved = new LinkedHashMap<>();
            while (saved.size() >= 20) saved.remove(saved.keySet().iterator().next());
            saved.put(report.feedbackToken(), new Snapshot(kinds, List.copyOf(report.selectedIds()), sentences, report.baseReport(), charts));
            session.setAttribute(SESSION_KEY, saved);
        }
    }
    void save(HttpServletRequest request, Request input) {
        if (input == null || input.token() == null || input.excludedIds() == null || input.addedIds() == null
                || input.excludedIds().size() > 20 || input.addedIds().size() > 20) throw invalid();
        Snapshot snapshot = snapshot(request, input.token());
        validate(snapshot, input.excludedIds(), input.addedIds());
        Set<String> shown = new LinkedHashSet<>(snapshot.selected()); shown.addAll(input.addedIds());
        Set<String> excluded = new HashSet<>(input.excludedIds());
        Integer user = jdbc.queryForObject("SELECT id FROM users WHERE username = ? AND is_active = TRUE", Integer.class, request.getUserPrincipal().getName());
        new TransactionTemplate(new DataSourceTransactionManager(Objects.requireNonNull(jdbc.getDataSource())))
                .executeWithoutResult(status -> {
                    for (String id : shown) {
                        jdbc.update("""
                                INSERT INTO report_summary_feedback (report_id, candidate_hash, candidate_kind, user_id, excluded)
                                VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE excluded = VALUES(excluded), updated_at = CURRENT_TIMESTAMP
                                """, input.token(), hash(id), snapshot.kinds().get(id), user, excluded.contains(id));
                    }
                });
    }
    ReportMarkdownWord.Request word(HttpServletRequest request, WordRequest input) {
        if (input == null || input.token() == null || input.excludedIds() == null || input.addedIds() == null
                || input.charts() == null || !("ai".equals(input.reportType()) || "baseline".equals(input.reportType()))) throw invalid();
        Snapshot snapshot = snapshot(request, input.token());
        validate(snapshot, input.excludedIds(), input.addedIds());
        if (!snapshot.charts().equals(input.charts().keySet())) throw invalid();
        String markdown = snapshot.baseReport();
        if ("ai".equals(input.reportType())) {
            List<String> ids = new ArrayList<>(snapshot.selected()); ids.addAll(input.addedIds());
            Set<String> excluded = new HashSet<>(input.excludedIds());
            List<String> lines = ids.stream().filter(id -> !excluded.contains(id)).map(id -> "[[ai]] " + snapshot.sentences().get(id)).toList();
            if (!lines.isEmpty()) {
                String section = "## AI 분석\n" + String.join("\n", lines) + "\n\n";
                int start = markdown.indexOf("\n## ");
                if (start >= 0) markdown = markdown.substring(0, start + 1) + section + markdown.substring(start + 1);
            }
        }
        return new ReportMarkdownWord.Request(markdown, input.charts());
    }
    private static void validate(Snapshot snapshot, List<String> excluded, List<String> added) {
        if (excluded.size() > 20 || added.size() > 20 || new HashSet<>(added).size() != added.size()
                || added.stream().anyMatch(snapshot.selected()::contains)
                || !snapshot.kinds().keySet().containsAll(excluded)
                || !snapshot.kinds().keySet().containsAll(added)
                || excluded.stream().anyMatch(id -> !snapshot.selected().contains(id) && !added.contains(id))) throw invalid();
    }
    private static Snapshot snapshot(HttpServletRequest request, String token) {
        var session = request.getSession(false);
        if (session == null) throw expired();
        synchronized (session) {
            @SuppressWarnings("unchecked") Map<String, Snapshot> reports = (Map<String, Snapshot>) session.getAttribute(SESSION_KEY);
            Snapshot result = reports == null ? null : reports.get(token);
            if (result == null) throw expired();
            return result;
        }
    }
    private static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }
    private static ResponseStatusException invalid() { return new ResponseStatusException(HttpStatus.BAD_REQUEST, "보고서 피드백을 확인하세요."); }
    private static ResponseStatusException expired() { return new ResponseStatusException(HttpStatus.BAD_REQUEST, "보고서 세션이 만료됐습니다. 보고서를 다시 생성해 주세요."); }
}
