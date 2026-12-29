package com.kone.manual.aireport;

import java.util.*;

/** 공통 통계에서 보고서에 표시할 그래프와 비교 항목을 선정합니다. */
final class ReportCharts {
    private ReportCharts() {}
    record Comparison(String name, long previous, long current, long change, Double rate) {}
    record Chart(String key, String type, String title, String unit, List<?> items, Double axisBreakThreshold) {}
    record Day(String date, long count) {}

    static List<Comparison> compare(ReportStatistics.Result stats) {
        if (!stats.comparable()) return List.of();
        Map<String, Long> current = new LinkedHashMap<>(), previous = new LinkedHashMap<>();
        stats.current().categories().forEach(item -> current.put(item.name(), item.count()));
        stats.previous().categories().forEach(item -> previous.put(item.name(), item.count()));
        Set<String> names = new LinkedHashSet<>(current.keySet());
        names.addAll(previous.keySet());
        return names.stream().map(name -> {
            long before = previous.getOrDefault(name, 0L), after = current.getOrDefault(name, 0L);
            long change = after - before;
            return new Comparison(name, before, after, change, before == 0 ? null : (double) change / before);
        }).toList();
    }

    static List<Chart> select(ReportStatistics.Result stats, List<Comparison> comparison, boolean includeSchools) {
        var current = stats.current();
        List<Chart> charts = new ArrayList<>();
        var observed = current.displayTrend().stream().filter(item -> item.count() != null).toList();
        if (observed.size() >= 2 && observed.stream().map(ReportStatistics.Trend::count).distinct().count() >= 2)
            charts.add(new Chart("trend", "trend", null, current.unit(), current.displayTrend(), null));
        var categories = known(current.categories());
        if (categories.size() >= 2)
            charts.add(new Chart("category", "bar", "문의유형별 상담 건수", null,
                    current.categories().stream().filter(item -> item.count() > 0).limit(8).toList(), null));
        var changes = comparison.stream().filter(item -> !item.name().equals("미확인") && Math.abs(item.change()) >= 3
                && (item.rate() == null || Math.abs(item.rate()) >= .2))
                .sorted(Comparator.comparingLong((Comparison item) -> Math.abs(item.change())).reversed()).limit(8).toList();
        if (!changes.isEmpty()) charts.add(new Chart("comparison-category", "comparison", "문의유형별 기간 상담 건수 비교", null, changes, axisBreak(changes)));
        var keywords = current.keywords().stream().filter(item -> item.count() >= 3).toList();
        if (keywords.size() >= 2) charts.add(new Chart("keyword", "bar", "문의내용 키워드별 상담 건수", null, keywords.stream().limit(8).toList(), null));
        var schools = includeSchools ? known(current.dimensions().getOrDefault("학교명", List.of())) : List.<ReportStatistics.Count>of();
        long schoolTotal = schools.stream().mapToLong(ReportStatistics.Count::count).sum();
        long topSchools = schools.stream().limit(3).mapToLong(ReportStatistics.Count::count).sum();
        if (schools.size() >= 5 && schoolTotal >= 10 && (double) topSchools / schoolTotal >= .6)
            charts.add(new Chart("school", "bar", "상위 5개 학교 상담 건수", null, schools.stream().limit(5).toList(), null));
        var os = known(current.dimensions().getOrDefault("OS", List.of()));
        long osTotal = os.stream().mapToLong(ReportStatistics.Count::count).sum();
        if (os.size() >= 2 && osTotal >= 10 && (double) (os.get(0).count() - os.get(1).count()) / osTotal >= .2)
            charts.add(new Chart("os", "bar", "OS별 상담 건수", null, os.stream().limit(8).toList(), null));
        if (!current.unit().equals("daily") && current.days().size() >= 7) {
            var counts = current.days().values().stream().sorted().toList();
            int middle = counts.size() / 2;
            double median = (counts.get(middle) + counts.get((counts.size() - 1) / 2)) / 2.0;
            if (counts.getLast() >= Math.max(10, median * 3))
                charts.add(new Chart("daily", "daily", null, null, current.days().entrySet().stream()
                        .map(entry -> new Day(entry.getKey(), entry.getValue())).toList(), null));
        }
        return charts.stream().limit(4).toList();
    }

    private static List<ReportStatistics.Count> known(List<ReportStatistics.Count> counts) {
        return counts.stream().filter(item -> !item.name().equals("미확인") && item.count() > 0).toList();
    }

    /** 비교값의 차이가 큰 경우 표시 축을 줄일 기준을 서버에서 정합니다. */
    private static Double axisBreak(List<Comparison> items) {
        var values = items.stream().flatMapToLong(item -> java.util.stream.LongStream.of(item.previous(), item.current()))
                .filter(value -> value > 0).sorted().toArray();
        if (values.length < 2 || (double) values[values.length - 1] / values[0] < 8) return null;
        return Math.min(values[0] * 2.0, values[values.length - 1] * .18);
    }
}
