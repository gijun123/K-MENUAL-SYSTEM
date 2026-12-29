package com.kone.manual.aireport;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.util.*;

/** 통계 근거에서 요약 후보를 만들고 유사도와 변화 크기에 따라 문장을 선정합니다. */
final class ReportSummary {
    private ReportSummary() {}
    record Phrase(String subject, long previous, long current, boolean preserveText) {}
    record Candidate(String id, String kind, String group, List<String> tags, double score,
                     String text, Phrase phrase, Map<String, Object> evidence) {}
    record Review(String id, double probability, String text) {}
    record Result(List<Candidate> candidates, List<String> selected, List<String> selectedIds, List<Review> review) {}

    static Result build(ReportAnalysis.Report report, List<ReportCharts.Comparison> comparisons, boolean schools, Map<String, Double> weights) {
        var stats = report.statistics();
        var current = stats.current();
        long total = current.total();
        if (total == 0 || current.rows() == 0) return new Result(List.of(), List.of(), List.of(), List.of());
        List<Candidate> candidates = new ArrayList<>();
        long magnitude = comparisons.stream().mapToLong(item -> Math.abs(item.change())).sum();
        Map<String, ReportCharts.Comparison> byName = new LinkedHashMap<>();
        comparisons.forEach(item -> byName.put(item.name(), item));
        Map<String, Long> counts = new LinkedHashMap<>();
        current.categories().forEach(item -> counts.put(item.name(), item.count()));
        Set<String> names = new LinkedHashSet<>(counts.keySet()); names.addAll(byName.keySet());
        for (String name : names) {
            if (name.equals("미확인")) continue;
            long count = counts.getOrDefault(name, 0L);
            var before = byName.get(name);
            if (count == 0 && (before == null || before.previous() == 0)) continue;
            Double change = before == null || magnitude == 0 ? null : (double) Math.abs(before.change()) / magnitude;
            double score = score(change, (double) count / total, false);
            String label = safe(name), group = "category:" + name;
            Phrase phrase = before == null ? null : new Phrase(label + " 문의", before.previous(), count, false);
            if (before != null && Math.abs(before.change()) >= 3) {
                add(candidates, group + ":change", "category-change", group, List.of(group), score,
                        delta(label + " 문의", before.previous(), count), phrase,
                        Map.of("previous", before.previous(), "current", count));
            }
            if (count > 0) add(candidates, group + ":share", "category-share", group, List.of(group), score,
                    label + " 문의는 " + fmt(count) + "건으로 전체의 " + fmt(100.0 * count / total) + "%입니다.",
                    phrase, Map.of("count", count, "total", total));
        }
        if (stats.comparable()) {
            long change = stats.change();
            if (Math.abs(change) >= 3) {
                var leaders = comparisons.stream().filter(item -> !item.name().equals("미확인") && item.change() * Long.signum(change) > 0)
                        .sorted(Comparator.comparingLong((ReportCharts.Comparison item) -> Math.abs(item.change())).reversed()
                                .thenComparing(ReportCharts.Comparison::name)).toList();
                String text = delta("전체 문의", stats.previous().total(), total);
                List<String> tags = new ArrayList<>(List.of("overall"));
                if (!leaders.isEmpty()) {
                    var leader = leaders.getFirst(); tags.add("category:" + leader.name());
                    if (leaders.size() == 1 || Math.abs(leader.change()) > Math.abs(leaders.get(1).change()))
                        text += " 같은 방향의 변화가 가장 큰 유형은 " + safe(leader.name()) + "으로, "
                                + fmt(Math.abs(leader.change())) + "건 " + (change > 0 ? "증가" : "감소") + "했습니다.";
                }
                add(candidates, "overall:change", "overall-change", "overall", tags, 1, text,
                        new Phrase("전체 문의", stats.previous().total(), total, true), Map.of("previous", stats.previous().total(), "current", total));
            }
            addAttributes(candidates, stats);
        }
        var school = current.dimensions().getOrDefault("학교명", List.of()).stream()
                .filter(item -> !item.name().equals("미확인") && item.count() > 0).toList();
        if (schools && school.size() >= 3 && school.getFirst().count() >= 5 && (double) school.getFirst().count() / total >= .15) {
            var item = school.getFirst();
            add(candidates, "school:concentration", "school-concentration", "school", List.of("school"),
                    (double) item.count() / total, safe(item.name()) + " 문의는 " + fmt(item.count()) + "건으로 전체의 "
                            + fmt(100.0 * item.count() / total) + "%입니다.", null, Map.of("count", item.count(), "total", total));
        }
        var trend = current.displayTrend().stream().filter(item -> item.count() != null).toList();
        long trendTotal = trend.stream().mapToLong(ReportStatistics.Trend::count).sum();
        long peak = trend.stream().mapToLong(ReportStatistics.Trend::count).max().orElse(0);
        var peaks = trend.stream().filter(item -> item.count() == peak).toList();
        if (trend.size() >= 2 && trendTotal > 0 && peaks.size() == 1) {
            var item = peaks.getFirst();
            add(candidates, "trend:peak", "trend", "trend", List.of("trend"), .75 * peak / trendTotal,
                    safe(item.label()) + " 문의는 " + fmt(peak) + "건으로 관측 구간 중 가장 많았습니다.", null,
                    Map.of("interval", item.label(), "count", peak, "total", trendTotal));
        }
        addTrendChange(candidates, current, trend.size(), trendTotal);
        for (var item : current.keywords()) if (item.count() >= 3 && current.textCount() > 0) {
            List<String> tags = new ArrayList<>(List.of("keyword:" + item.name()));
            if (item.topType() != null && !item.topType().isBlank()) tags.add("category:" + item.topType());
            add(candidates, "keyword:" + item.name(), "keyword", "keyword:" + item.name(), tags,
                    .75 * item.count() / current.textCount(), safe(item.name()) + " 관련 문의는 내용이 있는 상담 중 "
                            + fmt(item.count()) + "건에서 확인됐습니다.", null, Map.of("count", item.count(), "total", current.textCount()));
        }
        candidates.replaceAll(c -> new Candidate(c.id(), c.kind(), c.group(), c.tags(),
                c.score() * weights.getOrDefault(c.kind(), 1.0), c.text(), c.phrase(), c.evidence()));
        candidates.sort(Comparator.comparingDouble(Candidate::score).reversed().thenComparing(Candidate::id));
        return select(report, candidates);
    }

    private record CrossKey(String attribute, String value, String category) {}
    private static void addAttributes(List<Candidate> out, ReportStatistics.Result stats) {
        Map<CrossKey, long[]> cells = new LinkedHashMap<>();
        stats.current().attributeTypes().forEach(item -> cells.computeIfAbsent(new CrossKey(item.attribute(), item.value(), item.category()), k -> new long[2])[0] += item.count());
        stats.previous().attributeTypes().forEach(item -> cells.computeIfAbsent(new CrossKey(item.attribute(), item.value(), item.category()), k -> new long[2])[1] += item.count());
        for (String attribute : List.of("학교급", "요청구분", "OS")) {
            var rows = cells.entrySet().stream().filter(e -> e.getKey().attribute().equals(attribute)).toList();
            Map<String, long[]> totals = new LinkedHashMap<>();
            for (var row : rows) { var sum = totals.computeIfAbsent(row.getKey().value(), k -> new long[2]); sum[0] += row.getValue()[0]; sum[1] += row.getValue()[1]; }
            long magnitude = totals.values().stream().mapToLong(v -> Math.abs(v[0] - v[1])).sum();
            for (var entry : totals.entrySet()) {
                long now = entry.getValue()[0], before = entry.getValue()[1], change = now - before;
                if (entry.getKey().equals("미확인") || Math.abs(change) < 3 || magnitude == 0) continue;
                String group = "attribute:" + attribute + ":" + entry.getKey(), subject = safe(attribute) + " " + safe(entry.getKey()) + " 문의";
                add(out, group, "attribute-change", group, List.of(group), score((double) Math.abs(change) / magnitude, (double) now / stats.current().total(), false),
                        delta(subject, before, now), new Phrase(subject, before, now, false), Map.of("previous", before, "current", now));
            }
            long crossMagnitude = rows.stream().mapToLong(e -> Math.abs(e.getValue()[0] - e.getValue()[1])).sum();
            rows.stream().filter(e -> !e.getKey().value().equals("미확인") && !e.getKey().category().equals("미확인")
                    && Math.abs(e.getValue()[0] - e.getValue()[1]) >= 3)
                    .sorted(Comparator.<Map.Entry<CrossKey, long[]>>comparingLong(e -> Math.abs(e.getValue()[0] - e.getValue()[1])).reversed()
                            .thenComparing(e -> e.getKey().toString())).limit(2).forEach(e -> {
                        var key = e.getKey(); long now = e.getValue()[0], before = e.getValue()[1];
                        String group = "cross:" + key.attribute() + ":" + key.value() + ":" + key.category();
                        String subject = safe(key.attribute()) + " " + safe(key.value()) + "의 " + safe(key.category()) + " 문의";
                        add(out, group, "cross-change", group, List.of(group, "category:" + key.category(), "attribute:" + key.attribute() + ":" + key.value()),
                                score((double) Math.abs(now - before) / crossMagnitude, (double) now / stats.current().total(), false),
                                delta(subject, before, now), new Phrase(subject, before, now, false), Map.of("previous", before, "current", now));
                    });
        }
    }

    private static void addTrendChange(List<Candidate> out, ReportStatistics.Snapshot current, int observed, long total) {
        if (current.unit().equals("daily") || observed < 3) return;
        record Transition(ReportStatistics.Trend before, ReportStatistics.Trend after, long change) {}
        List<Transition> transitions = new ArrayList<>(); var items = current.displayTrend();
        for (int i = 1; i < items.size(); i++) {
            var a = items.get(i - 1); var b = items.get(i);
            if (a.complete() && b.complete() && a.count() != null && b.count() != null && !a.count().equals(b.count()))
                transitions.add(new Transition(a, b, b.count() - a.count()));
        }
        long magnitude = transitions.stream().mapToLong(t -> Math.abs(t.change())).sum();
        transitions.stream().sorted(Comparator.comparingLong((Transition t) -> Math.abs(t.change())).reversed().thenComparing(t -> t.after().label())).findFirst().ifPresent(t -> {
            String id = "trend:change:" + t.before().label() + ":" + t.after().label();
            add(out, id, "trend-change", "trend-change", List.of("trend-change"),
                    score((double) Math.abs(t.change()) / magnitude, (double) t.after().count() / (total == 0 ? 1 : total), true),
                    t.before().label() + " " + fmt(t.before().count()) + "건에서 " + t.after().label() + " " + fmt(t.after().count())
                            + "건으로 " + fmt(Math.abs(t.change())) + "건 " + (t.change() > 0 ? "증가" : "감소") + "했습니다.",
                    null, Map.of("previous", t.before().count(), "current", t.after().count()));
        });
    }

    private record Ranked(Candidate item, double relevance, double probability) {}
    private static Result select(ReportAnalysis.Report report, List<Candidate> candidates) {
        List<Candidate> selected = new ArrayList<>(); List<String> text = new ArrayList<>(); Set<String> groups = new HashSet<>();
        while (selected.size() < 5) {
            List<Ranked> ranked = candidates.stream().filter(c -> !groups.contains(c.group())).map(c -> {
                double similarity = selected.stream().mapToDouble(prior -> overlap(c.tags(), prior.tags())).max().orElse(0);
                return new Ranked(c, selected.isEmpty() ? c.score() : .75 * c.score() - .25 * similarity, 0);
            }).filter(r -> r.relevance() > 0).sorted(Comparator.comparingDouble(Ranked::relevance).reversed().thenComparing(r -> r.item().id())).toList();
            Set<String> distinct = new HashSet<>(); ranked = ranked.stream().filter(r -> distinct.add(r.item().group())).toList();
            if (ranked.isEmpty()) break;
            double max = ranked.getFirst().relevance(); double denominator = ranked.stream().mapToDouble(r -> Math.exp((r.relevance() - max) / .2)).sum();
            Ranked chosen = null;
            for (int i = 0; i < ranked.size(); i++) {
                var r = ranked.get(i); double p = Math.exp((r.relevance() - max) / .2) / denominator;
                if (!profile(report, r.item().phrase(), p).equals("small-low") && (i == 0 && selected.isEmpty() || p >= .05)) { chosen = new Ranked(r.item(), r.relevance(), p); break; }
            }
            if (chosen == null) break;
            selected.add(chosen.item()); groups.add(chosen.item().group()); text.add(expression(report, chosen.item(), chosen.probability()));
        }
        Set<String> distinct = new HashSet<>(); var unique = candidates.stream().filter(c -> distinct.add(c.group())).toList();
        double max = unique.isEmpty() ? 0 : unique.getFirst().score();
        double denom = unique.stream().mapToDouble(c -> Math.exp((c.score() - max) / .2)).sum();
        List<Review> review = new ArrayList<>();
        for (var candidate : unique) {
            double p = Math.exp((candidate.score() - max) / .2) / denom;
            if (!groups.contains(candidate.group()) && profile(report, candidate.phrase(), p).equals("large-low"))
                review.add(new Review(candidate.id(), p, expression(report, candidate, p)));
            if (review.size() == 3) break;
        }
        return new Result(candidates, text, selected.stream().map(Candidate::id).toList(), review);
    }
    private static double overlap(List<String> a, List<String> b) { var intersection = new HashSet<>(a); intersection.retainAll(b); var union = new HashSet<>(a); union.addAll(b); return union.isEmpty() ? 0 : (double) intersection.size() / union.size(); }
    private static String profile(ReportAnalysis.Report report, Phrase p, double probability) {
        if (p == null || p.previous() == 0 || !comparable(report)) return "fallback";
        long delta = Math.abs(p.current() - p.previous()); double relative = (double) delta / p.previous();
        if (delta >= 10 && relative >= .3) return probability >= .2 ? "large-high" : "large-low";
        if (p.previous() < 10) return "fallback";
        if (delta == 0) return "equal";
        if (delta <= 10 && relative <= .1) return probability >= .2 ? "small-high" : "small-low";
        return "fallback";
    }
    private static boolean comparable(ReportAnalysis.Report report) {
        String[] current = report.period().split(" ~ "), previous = report.comparison().split(" ~ ");
        return java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(current[0]), LocalDate.parse(current[1]))
                == java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(previous[0]), LocalDate.parse(previous[1]))
                && report.statistics().current().unobservedWeekdays() + report.statistics().previous().unobservedWeekdays() == 0;
    }
    private static String expression(ReportAnalysis.Report report, Candidate candidate, double probability) {
        var p = candidate.phrase(); if (p == null) return candidate.text();
        String profile = profile(report, p, probability); long change = p.current() - p.previous();
        if (p.preserveText() && !profile.equals("small-high") && comparable(report) && p.previous() >= 10) return candidate.text();
        if (profile.equals("fallback")) return comparable(report) && p.previous() >= 10 && change != 0 ? delta(p.subject(), p.previous(), p.current())
                : p.subject() + "는 비교 기간 " + fmt(p.previous()) + "건, 대상 기간 " + fmt(p.current()) + "건입니다.";
        if (profile.equals("equal")) return p.subject() + "는 두 기간 모두 " + fmt(p.current()) + "건으로 동일합니다.";
        if (profile.equals("small-high")) {
            String direction = change > 0 ? "증가" : "감소";
            return (double) Math.abs(change) / p.previous() > .05 ? p.subject() + "는 " + fmt(p.current()) + "건으로 비교 기간보다 " + fmt(Math.abs(change)) + "건 소폭 " + direction + "해 유사한 수준을 보였습니다."
                    : p.subject() + "는 " + fmt(p.current()) + "건으로 비교 기간 " + fmt(p.previous()) + "건과 유사한 수준을 보였습니다(" + fmt(Math.abs(change)) + "건 " + direction + ").";
        }
        return delta(p.subject(), p.previous(), p.current());
    }
    private static void add(List<Candidate> out, String id, String kind, String group, List<String> tags, double score, String text, Phrase phrase, Map<String, Object> evidence) { if (score > 0) out.add(new Candidate(id, kind, group, tags, score, text, phrase, evidence)); }
    private static double score(Double change, double volume, boolean auxiliary) { return (change == null ? volume : (.45 * change + .35 * volume) / .8) * (auxiliary ? .75 : 1); }
    private static String delta(String subject, long before, long now) { return subject + "는 비교 기간 " + fmt(before) + "건에서 " + fmt(now) + "건으로 " + fmt(Math.abs(now - before)) + "건 " + (now > before ? "증가" : "감소") + "했습니다."; }
    private static String safe(String value) { return value.replaceAll("[\\r\\n|*\\[\\]]", " "); }
    private static String fmt(double value) { var format = NumberFormat.getNumberInstance(Locale.KOREA); format.setMaximumFractionDigits(1); return format.format(value); }
}
