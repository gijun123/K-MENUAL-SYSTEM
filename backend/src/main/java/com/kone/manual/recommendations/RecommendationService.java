package com.kone.manual.recommendations;

import com.kone.manual.manuals.ManualSearchScorer;
import com.kone.manual.manuals.ManualSearchService;
import com.kone.manual.recommendations.RecommendationDtos.Feedback;
import com.kone.manual.recommendations.RecommendationDtos.Target;
import com.kone.manual.recommendations.RecommendationDtos.TargetType;
import com.kone.manual.recommendations.RecommendationDtos.Item;
import com.kone.manual.recommendations.RecommendationDtos.Results;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/** 매뉴얼과 과거 상담의 원점수에 열람 및 평가를 반영하고 추천 결과를 반환합니다. */
@Service
public class RecommendationService {
    private static final int RECOMMENDATION_LIMIT = 5;
    private static final int CONSULTATION_PAGE_SIZE = 10;
    private static final Comparator<Item> RECOMMENDATION_ORDER = Comparator.comparingInt(Item::score).reversed()
            .thenComparing(Comparator.comparingInt(Item::id).reversed());
    private final JdbcTemplate jdbc;
    private final ManualSearchService manuals;
    private final ManualSearchScorer scorer = new ManualSearchScorer();

    public RecommendationService(JdbcTemplate jdbc, ManualSearchService manuals) {
        this.jdbc = jdbc;
        this.manuals = manuals;
    }

    record Signals(long views, long balance, String myFeedback) {
        static final Signals NONE = new Signals(0, 0, null);

        int adjustment() {
            int bonus = views >= 50 ? 5 : views >= 20 ? 4 : views >= 10 ? 3 : views >= 5 ? 2 : views > 0 ? 1 : 0;
            return bonus + (int) Math.clamp(balance * 5, -10L, 10L);
        }
    }

    @Transactional
    public Results search(String username, String input, Integer consultationPage) {
        if (consultationPage != null && consultationPage < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "페이지는 1 이상이어야 합니다.");
        }
        String query = input == null ? "" : input.strip().replaceAll("\\s+", " ");
        if (query.length() < 2) return new Results(List.of(), List.of(), 1, 0, 0);
        if (query.length() > 10000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "추천 검색은 10,000자까지 가능합니다.");
        }

        Map<Target, Signals> signals = loadSignals(userId(username));
        var manualItems = manuals.recommendationMatches(query).stream().map(match -> {
            Signals stats = signals.getOrDefault(new Target(TargetType.MANUAL, match.id()), Signals.NONE);
            return new Item(match.id(), match.title(), null, match.versionId(), match.pageNumber(),
                    match.score() + stats.adjustment(), stats.myFeedback());
        });
        var consultationItems = jdbc.query("""
                SELECT id, title, inquiry_content FROM consultations
                WHERE inquiry_content IS NOT NULL AND inquiry_content <> ''
                """, (rs, row) -> {
            int id = rs.getInt("id");
            String title = rs.getString("title");
            String content = rs.getString("inquiry_content");
            int base = scorer.score(query, content, title);
            // 관련 없는 자료는 조회수나 긍정 평가가 높아도 제외합니다.
            if (base == 0) return null;
            Signals stats = signals.getOrDefault(new Target(TargetType.CONSULTATION, id), Signals.NONE);
            int end = Math.min(100, content.length());
            if (end > 0 && Character.isHighSurrogate(content.charAt(end - 1))) end--;
            String summary = content.substring(0, end).strip();
            return new Item(id, title, summary, null, null, base + stats.adjustment(), stats.myFeedback());
        });
        return rankedResults(manualItems, consultationItems.stream().filter(Objects::nonNull), consultationPage);
    }

    static List<Item> topFive(Stream<Item> items) {
        return items.sorted(RECOMMENDATION_ORDER).limit(RECOMMENDATION_LIMIT).toList();
    }

    static Results rankedResults(Stream<Item> manualItems, Stream<Item> consultationItems, Integer requestedPage) {
        List<Item> recommendedManuals = topFive(manualItems);
        List<Item> rankedConsultations = consultationItems.sorted(RECOMMENDATION_ORDER).toList();
        int total = rankedConsultations.size();

        // 상담 등록은 기존 5건 제한을 유지하고 매뉴얼 추천 검색에서만 전체 과거 상담을 페이지로 제공합니다.
        if (requestedPage == null) {
            return new Results(recommendedManuals, rankedConsultations.stream().limit(RECOMMENDATION_LIMIT).toList(),
                    1, total == 0 ? 0 : 1, total);
        }
        int totalPages = (int) Math.ceil((double) total / CONSULTATION_PAGE_SIZE);
        int page = Math.min(requestedPage, Math.max(1, totalPages));
        int offset = (page - 1) * CONSULTATION_PAGE_SIZE;
        List<Item> items = rankedConsultations.stream().skip(offset).limit(CONSULTATION_PAGE_SIZE).toList();
        return new Results(recommendedManuals, items, page, totalPages, total);
    }

    private Map<Target, Signals> loadSignals(int userId) {
        // 열람과 평가를 각각 집계해 열람 건수만큼 평가가 중복 합산되지 않도록 합니다.
        Map<Target, Signals> signals = new HashMap<>();
        jdbc.query("""
                SELECT target_type, target_id, SUM(view_count) AS total_views,
                       SUM(votes) AS balance, MAX(my_vote) AS my_feedback
                FROM (
                    SELECT target_type, target_id, COUNT(*) AS view_count, 0 AS votes, NULL AS my_vote
                    FROM recommendation_views GROUP BY target_type, target_id
                    UNION ALL
                    SELECT target_type, target_id, 0, SUM(IF(feedback = 'LIKE', 1, -1)),
                           MAX(IF(user_id = ?, feedback, NULL))
                    FROM recommendation_feedback GROUP BY target_type, target_id
                ) AS events GROUP BY target_type, target_id
                """, rs -> {
            Target key = new Target(TargetType.valueOf(rs.getString("target_type")), rs.getInt("target_id"));
            signals.put(key, new Signals(rs.getLong("total_views"), rs.getLong("balance"), rs.getString("my_feedback")));
        }, userId);
        return signals;
    }

    @Transactional
    public void view(String username, Target target) {
        checkTarget(target);
        jdbc.update("INSERT INTO recommendation_views (user_id, target_type, target_id) VALUES (?, ?, ?)",
                userId(username), target.targetType().name(), target.targetId());
    }

    @Transactional
    public void feedback(String username, Target target, Feedback feedback) {
        checkTarget(target);
        int userId = userId(username);
        String type = target.targetType().name();
        if (feedback == null) {
            jdbc.update("DELETE FROM recommendation_feedback WHERE user_id = ? AND target_type = ? AND target_id = ?",
                    userId, type, target.targetId());
            return;
        }
        jdbc.update("""
                INSERT INTO recommendation_feedback (user_id, target_type, target_id, feedback)
                VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE feedback = ?
                """, userId, type, target.targetId(), feedback.name(), feedback.name());
    }

    private int userId(String username) {
        Integer id = jdbc.queryForObject("SELECT MAX(id) FROM users WHERE username = ? AND is_active = TRUE",
                Integer.class, username);
        if (id == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "계정을 확인해주세요.");
        return id;
    }

    private void checkTarget(Target target) {
        if (target.targetType() == null || target.targetId() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "추천 항목을 확인해주세요.");
        }
        String sql = switch (target.targetType()) {
            case MANUAL -> "SELECT EXISTS(SELECT 1 FROM manuals WHERE id = ? AND deleted_at IS NULL)";
            case CONSULTATION -> "SELECT EXISTS(SELECT 1 FROM consultations WHERE id = ?)";
        };
        if (!Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, target.targetId()))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "추천 항목을 찾을 수 없습니다.");
        }
    }
}
