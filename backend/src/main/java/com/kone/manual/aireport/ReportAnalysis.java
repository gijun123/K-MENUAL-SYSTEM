package com.kone.manual.aireport;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;


import static com.kone.manual.dashboard.StatisticsQueryService.Filters;

/** DB와 업로드 자료를 동일한 기간별 통계로 변환합니다. */
final class ReportAnalysis {
    private ReportAnalysis() {}

    record Entry(LocalDate date, long count, String type, String business, String os,
                 String school, String receiver, String category, Set<String> keywords,
                 Map<String, String> dimensions, boolean hasText, String text) {
        Entry(LocalDate date, long count, String type, String business, String os,
              String school, String receiver, String category, Set<String> keywords) {
            this(date, count, type, business, os, school, receiver, category, keywords,
                    Map.of("사업명", business, "OS", os, "학교명", school, "요청구분", category),
                    !keywords.isEmpty(), "");
        }
    }
    record Period(LocalDate from, LocalDate to) {
        long length() { return ChronoUnit.DAYS.between(from, to) + 1; }
        boolean contains(LocalDate day) { return !day.isBefore(from) && !day.isAfter(to); }
        @Override public String toString() { return from + " ~ " + to; }
    }
    record Report(String source, String period, String comparison, String conditions, String note,
                  long total, Long previous, ReportStatistics.Result statistics,
                  boolean completeCoverage, boolean textAvailable) {}

    private static final Map<String, String> TERMS = Map.of(
            "로그인", "로그인|login|signin", "비밀번호", "비밀번호|비번|패스워드|password",
            "충전", "충전", "기기 수거", "수거|회수|기기반납", "수리", "수리|파손|고장",
            "네트워크", "네트워크|와이파이|wifi|wi-fi", "앱 설치", "앱설치|어플설치",
            "디벗관리시스템", "디벗관리시스템", "방문 일정", "방문일정|방문예약", "비용", "비용|수리비|유상");

    static String label(String value) {
        String cleaned = value == null ? "" : value.trim();
        return cleaned.isEmpty() || cleaned.equalsIgnoreCase("null")
                || cleaned.equalsIgnoreCase("undefined") ? "미확인" : cleaned;
    }

    /** 사전 일치는 상담당 같은 키워드를 한 번만 세도록 집합으로 반환합니다. */
    static Set<String> keywords(String content) {
        if (content == null || content.isBlank()) return Set.of();
        String normalized = content.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        Set<String> result = new HashSet<>();
        TERMS.forEach((term, aliases) -> {
            if (Arrays.stream(aliases.split("\\|")).anyMatch(normalized::contains)) result.add(term);
        });
        return result;
    }

    static Period previous(Period range) {
        LocalDate start = range.from();
        LocalDate end = range.to().plusDays(1);
        // 달 전체는 직전 달력 월, 짧은 기간은 같은 요일 구성을 유지합니다.
        if (start.getDayOfMonth() == 1 && end.getDayOfMonth() == 1) {
            return new Period(start.minusMonths(ChronoUnit.MONTHS.between(start, end)), start.minusDays(1));
        }
        long shift = range.length() <= 31 ? ((range.length() + 6) / 7) * 7 : range.length();
        return new Period(start.minusDays(shift), range.to().minusDays(shift));
    }

    static String conditions(Filters f) {
        return f.owner() == null ? "전체 상담" : "본인 상담";
    }

    static Report analyze(List<Entry> rows, Period range, String source, String conditions, String note, boolean completeCoverage) {
        return analyze(rows, range, source, conditions, note, completeCoverage, true);
    }

    static Report analyze(List<Entry> rows, Period range, String source, String conditions, String note,
                          boolean completeCoverage, boolean textAvailable) {
        Period prior = previous(range);
        ReportStatistics.Result statistics = ReportStatistics.calculate(rows, range, prior, completeCoverage);
        Long previous = statistics.comparable() ? statistics.previous().total() : null;
        // 비교에 필요한 관측 자료가 부족하면 0건으로 추정하지 않습니다.
        if (!statistics.comparable()) note += " 확인되지 않은 날짜가 있어 기간 비교를 생략했습니다.";
        return new Report(source, range.toString(), prior.toString(), conditions, note.strip(),
                statistics.current().total(), previous, statistics, completeCoverage, textAvailable);
    }
}
