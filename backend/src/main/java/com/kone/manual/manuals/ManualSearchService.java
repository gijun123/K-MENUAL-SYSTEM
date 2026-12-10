package com.kone.manual.manuals;

import com.kone.manual.manuals.ManualDtos.ManualPageSearchResult;
import com.kone.manual.manuals.ManualDtos.ManualSearchPage;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 기존 및 신규 PDF의 페이지 텍스트 색인과 본문 검색을 담당합니다. */
@Service
public class ManualSearchService {
    private static final int SEARCH_PAGE_SIZE = 10;
    private static final int EXCERPT_LENGTH = 220;

    private final JdbcTemplate jdbcTemplate;
    private final ManualFileStorage fileStorage;
    private final ManualPdfTextExtractor textExtractor;
    private final ManualSearchScorer scorer = new ManualSearchScorer();

    public ManualSearchService(JdbcTemplate jdbcTemplate, ManualFileStorage fileStorage,
                               ManualPdfTextExtractor textExtractor) {
        this.jdbcTemplate = jdbcTemplate;
        this.fileStorage = fileStorage;
        this.textExtractor = textExtractor;
    }

    @Transactional
    public void indexPdf(String storageKey) {
        Integer pageCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM manual_page_text WHERE storage_key = ?", Integer.class, storageKey);
        if (pageCount != null && pageCount > 0) return;

        List<String> pages;
        try {
            Resource pdf = fileStorage.load(storageKey);
            pages = textExtractor.extract(pdf);
        } catch (IOException | IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "PDF 본문을 읽지 못했습니다. 암호화 또는 손상된 PDF인지 확인하세요.", exception);
        }

        for (int index = 0; index < pages.size(); index++) {
            jdbcTemplate.update("""
                    INSERT INTO manual_page_text (storage_key, page_number, page_text)
                    VALUES (?, ?, ?)
                    """, storageKey, index + 1, pages.get(index));
        }
    }

    @Transactional
    public ManualSearchPage search(String query, int requestedPage) {
        if (requestedPage < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "페이지는 1 이상이어야 합니다.");
        }
        String normalizedQuery = query == null ? "" : query.trim();
        if (normalizedQuery.isEmpty()) return new ManualSearchPage(List.of(), 1, 0, 0);

        // 기존 DB에 등록되어 있던 PDF도 첫 본문 검색 때 한 번 색인합니다.
        List<String> missingIndexes = jdbcTemplate.queryForList("""
                SELECT v.storage_key
                FROM manuals m
                JOIN manual_versions v ON v.manual_id = m.id
                WHERE m.deleted_at IS NULL AND v.storage_key IS NOT NULL
                  AND v.version_number = (
                      SELECT MAX(v2.version_number) FROM manual_versions v2
                      WHERE v2.manual_id = m.id AND v2.storage_key IS NOT NULL
                  )
                  AND NOT EXISTS (
                      SELECT 1 FROM manual_page_text p WHERE p.storage_key = v.storage_key
                  )
                """, String.class);
        missingIndexes.forEach(this::indexPdf);

        List<SearchCandidate> candidates = jdbcTemplate.query("""
                SELECT m.id AS manual_id, m.title, v.id AS version_id,
                       v.version_number, p.page_number, p.page_text
                FROM manuals m
                JOIN manual_versions v ON v.manual_id = m.id
                JOIN manual_page_text p ON p.storage_key = v.storage_key
                WHERE m.deleted_at IS NULL AND v.storage_key IS NOT NULL
                  AND v.version_number = (
                      SELECT MAX(v2.version_number) FROM manual_versions v2
                      WHERE v2.manual_id = m.id AND v2.storage_key IS NOT NULL
                  )
                """, (rs, row) -> new SearchCandidate(rs.getInt("manual_id"), rs.getString("title"),
                rs.getInt("version_id"), rs.getInt("version_number"), rs.getInt("page_number"),
                rs.getString("page_text")));

        List<ScoredCandidate> sortedCandidates = candidates.stream()
                .map(candidate -> new ScoredCandidate(candidate,
                        scorer.score(normalizedQuery, candidate.pageText(), candidate.title())))
                .filter(candidate -> candidate.score() > 0)
                .sorted(Comparator.comparingInt(ScoredCandidate::score).reversed()
                        .thenComparingInt(candidate -> candidate.candidate().manualId())
                        .thenComparingInt(candidate -> candidate.candidate().pageNumber()))
                .toList();
        Set<Integer> includedManualIds = new HashSet<>();
        List<ScoredCandidate> ranked = sortedCandidates.stream()
                .filter(candidate -> includedManualIds.add(candidate.candidate().manualId()))
                .toList();
        if (ranked.isEmpty()) return new ManualSearchPage(List.of(), 1, 0, 0);

        int highestScore = ranked.getFirst().score();
        int totalPages = (ranked.size() + SEARCH_PAGE_SIZE - 1) / SEARCH_PAGE_SIZE;
        int currentPage = Math.min(requestedPage, totalPages);
        int offset = (currentPage - 1) * SEARCH_PAGE_SIZE;
        List<ManualPageSearchResult> results = new ArrayList<>(SEARCH_PAGE_SIZE);
        for (ScoredCandidate item : ranked.stream().skip(offset).limit(SEARCH_PAGE_SIZE).toList()) {
            SearchCandidate match = item.candidate();
            int relativeScore = Math.max(1, Math.round(item.score() * 100f / highestScore));
            results.add(new ManualPageSearchResult(match.manualId(), match.title(), match.versionId(),
                    match.versionNumber(), match.pageNumber(), relativeScore,
                    excerpt(match.pageText(), normalizedQuery)));
        }
        return new ManualSearchPage(results, currentPage, totalPages, ranked.size());
    }

    private String excerpt(String pageText, String query) {
        if (pageText == null || pageText.isBlank()) return "본문 텍스트가 없는 페이지입니다.";
        String lowerText = pageText.toLowerCase(Locale.ROOT);
        int position = lowerText.indexOf(query.toLowerCase(Locale.ROOT));
        if (position < 0) {
            for (String word : query.split("\\s+")) {
                position = lowerText.indexOf(word.toLowerCase(Locale.ROOT));
                if (position >= 0) break;
            }
        }
        int start = Math.max(0, (position < 0 ? 0 : position) - EXCERPT_LENGTH / 3);
        int end = Math.min(pageText.length(), start + EXCERPT_LENGTH);
        return (start > 0 ? "…" : "") + pageText.substring(start, end).trim()
                + (end < pageText.length() ? "…" : "");
    }

    private record SearchCandidate(int manualId, String title, int versionId, int versionNumber,
                                   int pageNumber, String pageText) {}
    private record ScoredCandidate(SearchCandidate candidate, int score) {}
}
