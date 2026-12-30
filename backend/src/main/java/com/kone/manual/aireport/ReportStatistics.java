package com.kone.manual.aireport;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static com.kone.manual.aireport.ReportAnalysis.Entry;
import static com.kone.manual.aireport.ReportAnalysis.Period;

/** DB와 파일의 공통 상담 행을 기간별 통계 근거로 집계합니다. */
final class ReportStatistics {
    private static final String UNKNOWN = "미확인";

    private ReportStatistics() {}

    record Count(String name, long count, Double share) {}
    record Trend(String label, String shortLabel, Long count, boolean complete) {}
    record Cross(String attribute, String value, String category, long count) {}
    record Keyword(String name, long count, Double share, String topType, long topTypeCount) {}
    record Snapshot(long total, int rows, String unit, List<Trend> displayTrend,
                    Map<String, Long> days, Map<String, Long> months, List<String> missingMonths,
                    long unobservedWeekdays, long weekendZeroRows, List<Count> categories,
                    Map<String, List<Count>> dimensions, long textCount, long unmatched,
                    List<Keyword> keywords, Map<String, Map<String, Long>> osTypes,
                    List<Cross> attributeTypes) {}
    record Result(Snapshot current, Snapshot previous, boolean comparable, Long change, Double rate) {}

    static Result calculate(List<Entry> rows, Period currentPeriod, Period previousPeriod, boolean completeCoverage) {
        Snapshot current = summarize(rows, currentPeriod, completeCoverage);
        Snapshot previous = summarize(rows, previousPeriod, completeCoverage);
        boolean comparable = covers(current, currentPeriod) && covers(previous, previousPeriod);
        return new Result(current, previous, comparable, comparable ? current.total() - previous.total() : null,
                comparable && previous.total() > 0
                        ? 100.0 * (current.total() - previous.total()) / previous.total() : null);
    }

    private static boolean covers(Snapshot snapshot, Period period) {
        for (LocalDate date = period.from(); !date.isAfter(period.to()); date = date.plusDays(1)) {
            if (!snapshot.days().containsKey(date.toString())) return false;
        }
        return true;
    }

    private static Snapshot summarize(List<Entry> entries, Period period, boolean completeCoverage) {
        Map<String, Long> days = new TreeMap<>();
        // DB 조회 범위는 누락 없이 확인되므로 상담이 없는 날짜도 0건입니다.
        if (completeCoverage) {
            for (LocalDate date = period.from(); !date.isAfter(period.to()); date = date.plusDays(1)) {
                days.put(date.toString(), 0L);
            }
        }
        Map<String, Long> observedMonths = new TreeMap<>();
        Map<String, Long> categories = new LinkedHashMap<>();
        Map<String, Map<String, Long>> dimensions = new LinkedHashMap<>();
        Map<String, Long> keywords = new LinkedHashMap<>();
        Map<String, Map<String, Long>> keywordTypes = new LinkedHashMap<>();
        Map<String, Map<String, Long>> osTypes = new LinkedHashMap<>();
        Map<List<String>, Long> cross = new LinkedHashMap<>();
        long total = 0;
        long textCount = 0;
        long unmatched = 0;
        long weekendZeroRows = 0;
        int rowCount = 0;
        for (Entry row : entries) {
            if (row.date() == null || !period.contains(row.date())) continue;
            if (row.count() == 0 && weekend(row.date())) {
                weekendZeroRows++;
            }
            rowCount++;
            total += row.count();
            String type = value(row.type());
            add(categories, type, row.count());
            add(days, row.date().toString(), row.count());
            add(observedMonths, YearMonth.from(row.date()).toString(), row.count());
            for (var attribute : row.dimensions().entrySet()) {
                String name = attribute.getKey();
                String attributeValue = value(attribute.getValue());
                add(dimensions.computeIfAbsent(name, ignored -> new LinkedHashMap<>()), attributeValue, row.count());
                if (List.of("학교급", "요청구분", "OS").contains(name)) {
                    cross.merge(List.of(name, attributeValue, type), row.count(), Long::sum);
                }
                if (name.equals("OS")) {
                    add(osTypes.computeIfAbsent(attributeValue, ignored -> new LinkedHashMap<>()), type, row.count());
                }
            }
            if (row.hasText() && row.count() > 0) {
                textCount += row.count();
                if (row.keywords().isEmpty()) unmatched += row.count();
                for (String keyword : row.keywords()) {
                    add(keywords, keyword, row.count());
                    add(keywordTypes.computeIfAbsent(keyword, ignored -> new LinkedHashMap<>()), type, row.count());
                }
            }
        }

        List<String> missingMonths = new ArrayList<>();
        Map<String, Long> months = new LinkedHashMap<>();
        for (YearMonth month = YearMonth.from(period.from()); !month.isAfter(YearMonth.from(period.to()));
             month = month.plusMonths(1)) {
            String key = month.toString();
            Long count = observedMonths.get(key);
            if (completeCoverage && count == null) count = 0L;
            if (!completeCoverage) {
                LocalDate first = month.atDay(1).isBefore(period.from()) ? period.from() : month.atDay(1);
                LocalDate last = month.atEndOfMonth().isAfter(period.to()) ? period.to() : month.atEndOfMonth();
                for (LocalDate date = first; !date.isAfter(last); date = date.plusDays(1)) {
                    if (!days.containsKey(date.toString())) { count = null; break; }
                }
            }
            months.put(key, count);
            if (count == null) missingMonths.add(key);
        }
        long unobserved = 0;
        for (LocalDate date = period.from(); !date.isAfter(period.to()); date = date.plusDays(1)) {
            if (!weekend(date) && !days.containsKey(date.toString())) unobserved++;
        }
        String unit = period.length() <= 14 ? "daily" : period.length() <= 100 ? "weekly" : "monthly";
        Map<String, List<Count>> rankedDimensions = new LinkedHashMap<>();
        long denominator = total;
        dimensions.forEach((name, values) -> rankedDimensions.put(name, rank(values, denominator)));
        long textDenominator = textCount;
        List<Keyword> rankedKeywords = rank(keywords, textDenominator).stream().map(item -> {
            List<Count> types = rank(keywordTypes.get(item.name()), item.count());
            Count top = types.isEmpty() ? null : types.getFirst();
            return new Keyword(item.name(), item.count(), item.share(),
                    top == null ? null : top.name(), top == null ? 0 : top.count());
        }).toList();
        List<Cross> attributeTypes = cross.entrySet().stream()
                .map(entry -> new Cross(entry.getKey().get(0), entry.getKey().get(1),
                        entry.getKey().get(2), entry.getValue())).toList();
        return new Snapshot(total, rowCount, unit, trends(period, unit, days, months), days, months,
                missingMonths, unobserved, weekendZeroRows, rank(categories, total), rankedDimensions,
                textCount, unmatched, rankedKeywords, osTypes, attributeTypes);
    }

    /** 파일에서 확인되지 않은 날짜가 포함된 구간은 0건으로 추정하지 않습니다. */
    private static List<Trend> trends(Period period, String unit, Map<String, Long> days, Map<String, Long> months) {
        List<Trend> result = new ArrayList<>();
        if (unit.equals("monthly")) {
            for (var entry : months.entrySet()) {
                YearMonth month = YearMonth.parse(entry.getKey());
                boolean complete = !period.from().isAfter(month.atDay(1)) && !period.to().isBefore(month.atEndOfMonth());
                result.add(new Trend(entry.getKey(), entry.getKey().substring(2), entry.getValue(), complete));
            }
        } else if (unit.equals("daily")) {
            for (LocalDate date = period.from(); !date.isAfter(period.to()); date = date.plusDays(1)) {
                Long count = days.get(date.toString());
                result.add(new Trend(date.toString(), date.toString().substring(5), count, true));
            }
        } else {
            for (LocalDate start = period.from(); !start.isAfter(period.to()); ) {
                LocalDate end = start.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).minusDays(1);
                if (end.isAfter(period.to())) end = period.to();
                Long count = 0L;
                for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
                    Long daily = days.get(day.toString());
                    if (daily == null) { count = null; break; }
                    count += daily;
                }
                result.add(new Trend(start + " ~ " + end, start.toString().substring(5) + "~" + end.toString().substring(5),
                        count, java.time.temporal.ChronoUnit.DAYS.between(start, end) == 6));
                start = end.plusDays(1);
            }
        }
        return result;
    }

    private static boolean weekend(LocalDate date) {
        return date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    private static String value(String text) {
        String cleaned = text == null ? "" : text.trim();
        return cleaned.isEmpty() || cleaned.equalsIgnoreCase("null") || cleaned.equalsIgnoreCase("undefined")
                ? UNKNOWN : cleaned;
    }

    private static void add(Map<String, Long> counts, String key, long count) {
        counts.merge(key, count, Long::sum);
    }

    private static List<Count> rank(Map<String, Long> counts, long total) {
        var collator = java.text.Collator.getInstance(java.util.Locale.KOREAN);
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey(collator)))
                .map(entry -> new Count(entry.getKey(), entry.getValue(),
                        total == 0 ? null : 100.0 * entry.getValue() / total)).toList();
    }
}
