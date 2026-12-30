package com.kone.manual.aireport;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** 공통 분석 결과를 미리보기와 출력에 사용할 보고서 본문으로 구성합니다. */
final class ReportDocument {
    private static final String UNKNOWN = "미확인";
    private ReportDocument() {}

    static String render(ReportAnalysis.Report report, boolean schools, List<ReportCharts.Comparison> comparison,
                         List<ReportCharts.Chart> charts) {
        var c = report.statistics().current();
        var p = report.statistics().comparable() ? report.statistics().previous() : null;
        Set<String> chartKeys = charts.stream().map(ReportCharts.Chart::key).collect(Collectors.toSet());
        String[] dates = report.period().split(" ~ ");
        LocalDate start = LocalDate.parse(dates[0]), end = LocalDate.parse(dates[1]);
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        long months = ChronoUnit.MONTHS.between(start, end.plusDays(1));
        String basis = start.getDayOfMonth() == 1 && end.plusDays(1).getDayOfMonth() == 1 && months > 0
                ? "직전 " + months + "개월(달력 기준)" : days <= 31
                ? ((days + 6) / 7) + "주 전 같은 요일 구성의 " + days + "일" : "직전 동일 기간 " + days + "일";
        List<String> lines = new ArrayList<>();
        Collections.addAll(lines, "# 상담 운영 보고서 초안", "", "**자료 출처**  " + clean(report.source()),
                "**적용 조건**  " + clean(report.conditions()));
        if (report.note() != null && !report.note().isBlank()) lines.add("**자료 상태**  " + clean(report.note()));
        Collections.addAll(lines, "**대상 기간**  " + report.period(), "**비교 기간**  " + report.comparison() + " (" + basis + ")",
                "**작성일**  " + LocalDate.now(ZoneId.of("Asia/Seoul")), "", "## 1. 사업 운영 요약");
        List<String> headings = new ArrayList<>(List.of("전체 상담 건수", "비교 기간 대비 증감률"));
        List<String> values = new ArrayList<>(List.of(c.rows() > 0 || c.missingMonths().isEmpty() ? fmt(c.total()) + "건" : "자료 미확인", pct(report.statistics().rate())));
        if (schools) {
            headings.add("문의 학교 수");
            long count = known(c.dimensions().getOrDefault("학교명", List.of())).size();
            values.add(count > 0 ? fmt(count) + "개교" : "자료 미확인");
        }
        table(lines, headings, List.of(values)); lines.add("");
        if (p == null) lines.add("- 전기 대비 증감 산출 불가");
        else {
            long change = report.statistics().change();
            String movement = change == 0 ? "변화 없음" : fmt(Math.abs(change)) + "건 " + (change > 0 ? "증가" : "감소");
            lines.add("- 비교 기간 " + report.comparison() + " " + fmt(p.total()) + "건 대비 " + movement
                    + (report.statistics().rate() == null ? " (기준값 0건)" : " (증감률 " + fmt(report.statistics().rate()) + "%)"));
        }
        known(c.categories()).stream().findFirst().ifPresent(item -> lines.add("- 확인된 문의유형 중 " + cell(item.name()) + "이 "
                + fmt(item.count()) + "건(" + pct(item.share()) + ")입니다. 분모는 대상 기간 전체 " + fmt(c.total()) + "건입니다."));
        if (p != null) {
            Collections.addAll(lines, "", "### 기간 총 상담 건수 비교");
            table(lines, List.of("구분", "기간", "상담 건수"), List.of(List.of("비교 기간", report.comparison(), fmt(p.total())),
                    List.of("대상 기간", report.period(), fmt(c.total()))));
            long change = report.statistics().change();
            comment(lines, change == 0 ? "두 기간의 상담 건수는 같습니다." : "비교 기간 대비 상담 건수는 " + fmt(Math.abs(change))
                    + "건 " + (change > 0 ? "증가했습니다." : "감소했습니다."));
        }
        Collections.addAll(lines, "", "## 2. 문의 발생 추이");
        table(lines, List.of(switch (c.unit()) { case "daily" -> "일자"; case "weekly" -> "기간"; default -> "월"; }, "문의 건수"),
                c.displayTrend().stream().map(t -> List.of(t.label(), t.count() == null ? "자료 미확인" : fmt(t.count()))).toList());
        chart(lines, chartKeys, "trend");
        var observed = c.displayTrend().stream().filter(t -> t.count() != null).toList();
        if (!observed.isEmpty() && c.total() > 0) {
            long max = observed.stream().mapToLong(ReportStatistics.Trend::count).max().orElse(0);
            var peaks = observed.stream().filter(t -> t.count() == max).map(ReportStatistics.Trend::label).toList();
            comment(lines, "문의가 가장 많은 기간은 " + labels(peaks, "개") + "이며 각 " + fmt(max) + "건입니다.");
        }
        Collections.addAll(lines, "", "## 3. 유형 및 속성별 현황");
        Map<String, List<ReportStatistics.Count>> dimensions = new LinkedHashMap<>();
        dimensions.put("문의유형", c.categories()); dimensions.putAll(c.dimensions());
        for (var entry : dimensions.entrySet()) {
            String name = entry.getKey(); var items = entry.getValue();
            if (name.equals("학교명") || name.equals("사업명")) continue;
            Collections.addAll(lines, "", "### " + name);
            if (items.isEmpty()) { lines.add("- 대상 기간 자료가 없어 집계할 수 없습니다."); continue; }
            distributionTable(lines, items);
            chart(lines, chartKeys, name.equals("문의유형") ? "category" : name.equals("OS") ? "os" : "");
            distributionComment(lines, items);
            items.stream().filter(i -> i.name().equals(UNKNOWN) && i.share() != null && i.share() >= 20).findFirst()
                    .ifPresent(i -> lines.add("- " + cell(name) + " 미확인 비율은 " + pct(i.share()) + "입니다."));
        }
        if (p != null && !p.categories().isEmpty() && !c.categories().isEmpty()) {
            Collections.addAll(lines, "", "### 문의유형 기간 비교");
            table(lines, List.of("문의유형", "비교 건수", "대상 건수", "증감 건수", "증감률"), comparison.stream()
                    .map(i -> List.of(i.name(), fmt(i.previous()), fmt(i.current()), fmt(i.change()), pct(i.rate() == null ? null : i.rate() * 100))).toList());
            chart(lines, chartKeys, "comparison-category");
            comparison.stream().filter(i -> !i.name().equals(UNKNOWN) && i.change() != 0)
                    .max(Comparator.comparingLong(i -> Math.abs(i.change()))).ifPresentOrElse(i -> comment(lines,
                            cell(i.name()) + " 문의는 " + fmt(i.previous()) + "건에서 " + fmt(i.current()) + "건으로 "
                                    + fmt(Math.abs(i.change())) + "건 " + (i.change() > 0 ? "증가" : "감소") + "해 유형 중 변화 규모가 가장 컸습니다."),
                            () -> comment(lines, "확인된 문의유형의 건수 변화가 없습니다."));
        }
        if (!c.osTypes().isEmpty()) osTable(lines, c);
        Collections.addAll(lines, "", "## 4. 문의내용 키워드");
        if (c.textCount() == 0) lines.add("- 분석할 문의내용이 없습니다.");
        else keywords(lines, c, p, chartKeys);
        if (schools && !c.dimensions().getOrDefault("학교명", List.of()).isEmpty()) {
            Collections.addAll(lines, "", "### 부록 학교별 상세");
            var items = c.dimensions().get("학교명");
            table(lines, List.of("학교명", "건수", "전체 대비"), items.stream().map(i -> List.of(i.name(), fmt(i.count()), pct(i.share()))).toList());
            chart(lines, chartKeys, "school"); distributionComment(lines, items);
        }
        if (!c.days().isEmpty()) daily(lines, c.days(), chartKeys);
        return String.join("\n", lines) + "\n";
    }
    private static void osTable(List<String> lines, ReportStatistics.Snapshot c) {
        Collections.addAll(lines, "", "### OS별 문의유형");
        List<List<String>> rows = new ArrayList<>();
        if (c.categories().size() <= 5 && c.osTypes().size() <= 12) {
            List<String> headings = new ArrayList<>(List.of("OS")); c.categories().forEach(i -> headings.add(i.name()));
            c.osTypes().forEach((os, counts) -> { List<String> row = new ArrayList<>(List.of(os)); c.categories().forEach(i -> row.add(fmt(counts.getOrDefault(i.name(), 0L)))); rows.add(row); });
            table(lines, headings, rows);
        } else {
            c.osTypes().forEach((os, counts) -> counts.forEach((name, count) -> rows.add(List.of(os, name, fmt(count)))));
            table(lines, List.of("OS", "문의유형", "건수"), rows);
        }
        known(c.dimensions().getOrDefault("OS", List.of())).stream().findFirst().ifPresent(i -> comment(lines,
                cell(i.name()) + " 관련 문의는 " + fmt(i.count()) + "건으로 전체의 " + pct(i.share()) + "입니다."));
    }
    private static void keywords(List<String> lines, ReportStatistics.Snapshot c, ReportStatistics.Snapshot p, Set<String> keys) {
        if (c.keywords().isEmpty()) lines.add("- 일치하는 키워드가 없습니다.");
        else {
            table(lines, List.of("키워드", "상담 건수", "분석 대상 대비", "주요 문의유형"), c.keywords().stream()
                    .map(i -> List.of(i.name(), fmt(i.count()), pct(i.share()), String.valueOf(i.topType()) + " " + fmt(i.topTypeCount()) + "건")).toList());
            chart(lines, keys, "keyword");
            comment(lines, "관련 표현은 " + c.keywords().stream().limit(2).map(i -> cell(i.name()) + " " + fmt(i.count()) + "건").collect(Collectors.joining(", "))
                    + "에서 확인됐습니다. 키워드는 한 상담에 여러 개 집계될 수 있습니다.");
        }
        if (p == null || p.textCount() == 0) return;
        Map<String, Long> current = new LinkedHashMap<>(), previous = new LinkedHashMap<>();
        c.keywords().forEach(i -> current.put(i.name(), i.count())); p.keywords().forEach(i -> previous.put(i.name(), i.count()));
        Set<String> names = new LinkedHashSet<>(current.keySet()); names.addAll(previous.keySet());
        Collections.addAll(lines, "", "### 비교 기간 키워드");
        if (!names.isEmpty()) table(lines, List.of("키워드", "대상 건수", "대상 비율", "비교 건수", "비교 비율"), names.stream().map(name -> {
            long now = current.getOrDefault(name, 0L), before = previous.getOrDefault(name, 0L);
            return List.of(name, fmt(now), pct(100.0 * now / c.textCount()), fmt(before), pct(100.0 * before / p.textCount()));
        }).toList());
        c.keywords().stream().filter(i -> i.count() > previous.getOrDefault(i.name(), 0L))
                .max(Comparator.comparingLong(i -> i.count() - previous.getOrDefault(i.name(), 0L)))
                .ifPresentOrElse(i -> comment(lines, cell(i.name()) + " 관련 상담이 비교 기간보다 " + fmt(i.count() - previous.getOrDefault(i.name(), 0L)) + "건 늘었습니다."),
                        () -> { if (!names.isEmpty()) comment(lines, "비교 가능한 키워드 중 건수가 증가한 항목은 없습니다."); });
    }
    private static void daily(List<String> lines, Map<String, Long> days, Set<String> keys) {
        Collections.addAll(lines, "", "### 부록 일별 상담 건수");
        long peak = days.values().stream().mapToLong(Long::longValue).max().orElse(0), total = days.values().stream().mapToLong(Long::longValue).sum();
        var peaks = days.entrySet().stream().filter(e -> e.getValue() == peak).map(Map.Entry::getKey).toList();
        if (days.size() <= 31) table(lines, List.of("일자", "건수"), days.entrySet().stream().map(e -> List.of(e.getKey(), fmt(e.getValue()))).toList());
        chart(lines, keys, "daily");
        comment(lines, "기록이 확인된 " + fmt(days.size()) + "일의 상담은 총 " + fmt(total) + "건으로 일평균 " + fmt((double) total / days.size())
                + "건입니다. 가장 많은 날은 " + labels(peaks, "일") + "로 " + fmt(peak) + "건입니다.");
    }
    private static List<ReportStatistics.Count> known(List<ReportStatistics.Count> items) { return items.stream().filter(i -> !i.name().equals(UNKNOWN) && i.count() > 0).toList(); }
    private static void distributionTable(List<String> lines, List<ReportStatistics.Count> items) { table(lines, List.of("항목", "건수", "전체 대비"), items.stream().map(i -> List.of(i.name(), fmt(i.count()), pct(i.share()))).toList()); }
    private static void distributionComment(List<String> lines, List<ReportStatistics.Count> items) {
        var ranked = known(items); if (ranked.isEmpty()) return; var first = ranked.getFirst();
        String text = cell(first.name()) + " 항목이 " + fmt(first.count()) + "건(" + pct(first.share()) + ")으로 가장 많습니다.";
        if (ranked.size() > 1 && first.share() != null) { var second = ranked.get(1); text += second.count() == first.count() ? " " + cell(second.name()) + "도 같은 건수입니다."
                : " 다음은 " + cell(second.name()) + " " + fmt(second.count()) + "건(" + pct(second.share()) + ")입니다."; }
        comment(lines, text);
    }
    private static void table(List<String> lines, List<String> headings, List<List<String>> rows) {
        lines.add("| " + String.join(" | ", headings) + " |"); lines.add("| " + headings.stream().map(x -> "---").collect(Collectors.joining(" | ")) + " |");
        rows.forEach(row -> lines.add("| " + row.stream().map(ReportDocument::cell).collect(Collectors.joining(" | ")) + " |"));
    }
    private static void chart(List<String> lines, Set<String> keys, String key) { if (keys.contains(key)) lines.add("[[chart:" + key + "]]"); }
    private static void comment(List<String> lines, String text) { Collections.addAll(lines, "", text); }
    private static String labels(List<String> values, String unit) { return String.join(", ", values.stream().limit(3).toList()) + (values.size() > 3 ? " 외 " + (values.size() - 3) + unit : ""); }
    private static String fmt(double value) { var f = NumberFormat.getNumberInstance(Locale.KOREA); f.setMaximumFractionDigits(1); return f.format(value); }
    private static String pct(Double value) { return value == null ? "산출 불가" : fmt(value) + "%"; }
    private static String cell(String value) { return String.valueOf(value).replaceAll("[|\\r\\n*]", " "); }
    private static String clean(String value) { return String.valueOf(value).replaceAll("[\\r\\n*\\[\\]|]", " "); }
}
