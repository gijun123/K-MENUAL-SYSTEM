package com.kone.manual.manuals;

import java.util.Locale;

/** 검색어와 페이지 본문의 일치 점수를 계산합니다. */
public class ManualSearchScorer {
    private static final int EXACT_PHRASE_SCORE = 40;
    private static final int MATCHING_WORD_SCORE = 15;
    private static final int ALL_WORDS_SCORE = 25;
    private static final int TITLE_MATCH_SCORE = 6;
    private static final int MAX_COUNTED_OCCURRENCES = 5;

    public int score(String query, String pageText, String manualTitle) {
        String normalizedQuery = normalize(query);
        String normalizedPage = normalize(pageText);
        if (normalizedQuery.isEmpty() || normalizedPage.isEmpty()) {
            return 0;
        }

        String normalizedTitle = normalize(manualTitle);
        int score = countOccurrences(normalizedPage, normalizedQuery) > 0 ? EXACT_PHRASE_SCORE : 0;
        int matchedWords = 0;
        String[] words = normalizedQuery.split(" ");
        for (String word : words) {
            int pageOccurrences = countOccurrences(normalizedPage, word);
            if (pageOccurrences > 0) {
                matchedWords++;
                score += pageOccurrences * MATCHING_WORD_SCORE;
            }
            if (!normalizedTitle.isEmpty() && normalizedTitle.contains(word)) {
                score += TITLE_MATCH_SCORE;
            }
        }
        if (matchedWords == words.length) score += ALL_WORDS_SCORE;
        return score;
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private int countOccurrences(String text, String term) {
        int count = 0;
        int fromIndex = 0;
        while (count < MAX_COUNTED_OCCURRENCES && (fromIndex = text.indexOf(term, fromIndex)) >= 0) {
            count++;
            fromIndex += term.length();
        }
        return count;
    }
}
