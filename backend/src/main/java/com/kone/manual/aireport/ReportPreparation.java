package com.kone.manual.aireport;

import java.util.List;
import java.util.Map;

/** DB와 파일의 공통 통계에 동일한 요약과 그래프 선정 결과를 결합합니다. */
final class ReportPreparation {
    private ReportPreparation() {}
    record Prepared(String source, String period, String comparison, String conditions, String note,
                    long total, Long previous, List<String> summary,
                    ReportStatistics.Result statistics, List<ReportSummary.Candidate> summaryCandidates,
                    List<ReportSummary.Review> review, List<ReportCharts.Chart> charts,
                    List<ReportCharts.Comparison> categoryComparison, String baseReport, List<String> selectedIds,
                    String feedbackToken, boolean feedbackAvailable) {}

    static Prepared prepare(ReportAnalysis.Report report, boolean includeSchools, Map<String, Double> weights, String token, boolean feedbackAvailable) {
        var comparisons = ReportCharts.compare(report.statistics());
        var summary = ReportSummary.build(report, comparisons, includeSchools, weights);
        var charts = ReportCharts.select(report.statistics(), comparisons, includeSchools);
        return new Prepared(report.source(), report.period(), report.comparison(), report.conditions(), report.note(),
                report.total(), report.previous(), summary.selected(), report.statistics(),
                summary.candidates(), summary.review(), charts, comparisons, ReportDocument.render(report, includeSchools, comparisons, charts), summary.selectedIds(), token, feedbackAvailable);
    }
}
