package com.kone.manual.aireport;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static com.kone.manual.aireport.ReportAnalysis.*;
import static com.kone.manual.dashboard.StatisticsQueryService.*;
import static org.junit.jupiter.api.Assertions.*;

/** 권한 우회, 기간 경계, 자체 파일 재분석 및 편집 문장 출력의 회귀를 확인합니다. */
class AiReportTest {
    private static final LocalDate START = LocalDate.of(2024, 3, 1);
    private static final LocalDate END = LocalDate.of(2024, 3, 31);

    @Test
    void forcesOwnerEvenWhenUsernameIsForged() {
        var request = new MockHttpServletRequest();
        request.setUserPrincipal(() -> "fixture-a");
        var own = filters(request, START, END, " 유형 ", "사업", "OS", "학교", "fixture-b");
        assertEquals("fixture-a", own.owner());
        assertNull(own.username());
        assertEquals(List.of(START.atStartOfDay(), END.plusDays(1).atStartOfDay(),
                "fixture-a", "유형", "사업", "OS", "학교"), query(own).parameters());
        request.addUserRole("ADMIN");
        var admin = filters(request, START, END, null, null, null, null, "fixture-b");
        assertNull(admin.owner());
        assertEquals("fixture-b", admin.username());
        assertThrows(ResponseStatusException.class, () ->
                filters(request, END, START, null, null, null, null, null));
        assertThrows(ResponseStatusException.class, () ->
                filters(request, START, START.plusDays(366), null, null, null, null, null));
    }

    @Test
    void selectsCalendarMonthsAndMatchingWeekdays() {
        assertEquals(new Period(LocalDate.of(2024, 2, 1), START.minusDays(1)), previous(new Period(START, END)));
        assertEquals(new Period(START.minusDays(14), START.minusDays(5)),
                previous(new Period(START, START.plusDays(9))));
        assertEquals(new Period(START.minusDays(32), START.minusDays(1)),
                previous(new Period(START, START.plusDays(31))));
    }

    private MockMultipartFile csv(String content) {
        return new MockMultipartFile("file", "report.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void readsQuotedExportsAndIgnoresDuplicateTickets() throws Exception {
        var file = csv("\uFEFF접수번호,접수일시,문의 유형,문의 내용\r\n"
                + "1,2024-02-10 09:00,기타,테스트\r\n"
                + "2,2024-03-31 23:59,\"유형, A\",\"충전, \"\"충전\"\"\n로그인\"\r\n"
                + "2,2024-03-31 23:59,\"유형, A\",\"충전, \"\"충전\"\"\n로그인\"\r\n"
                + "3,2024-02-30,기타,테스트");
        var result = ReportFileReader.read(file, null, START, END);
        assertEquals(1, result.total());
        assertNull(result.previous());
        assertTrue(result.note().contains("중복 제외 1"));
        assertTrue(result.note().contains("날짜 오류 1"));
        var words = result.statistics().current().keywords();
        assertEquals(2, words.size());
        assertTrue(words.stream().allMatch(item -> item.count() == 1));
    }

    @Test
    void databaseTreatsEmptyDatesAsZeroAndHandlesZeroBaseline() {
        var period = new Period(START, START.plusDays(20));
        var entries = List.of(new Entry(START.plusDays(7), 2, "충전", "A", "OS", "학교", "A", "교사", java.util.Set.of()));
        var report = analyze(entries, period, "상담 DB", "전체", "", true);
        var stats = report.statistics();
        assertTrue(stats.comparable());
        assertEquals(0L, stats.previous().total());
        assertEquals(2L, stats.change());
        assertNull(stats.rate());
        assertTrue(stats.current().displayTrend().stream().anyMatch(item -> Long.valueOf(0).equals(item.count())));
        var document = ReportDocument.render(report, false, ReportCharts.compare(stats), List.of());
        assertTrue(document.contains("비교 기간 대비 |"));
        assertTrue(document.contains("2건 증가"));
        assertTrue(document.contains("비교 기간 0건 → 대상 기간 2건"));
        assertFalse(document.contains("자료 미확인 |"));

        var empty = analyze(List.of(), period, "상담 DB", "전체", "", true);
        assertEquals(0L, empty.statistics().change());
        assertNull(empty.statistics().rate());
        assertTrue(ReportDocument.render(empty, false, List.of(), List.of()).contains("변화 없음"));

        var prior = List.of(new Entry(previous(period).from(), 2, "충전", "A", "OS", "학교", "A", "교사", java.util.Set.of()));
        var decrease = analyze(prior, period, "상담 DB", "전체", "", true).statistics();
        assertEquals(-2L, decrease.change());
        assertEquals(-100.0, decrease.rate());
        var decreaseReport = analyze(prior, period, "상담 DB", "전체", "", true);
        assertTrue(ReportDocument.render(decreaseReport, false, List.of(), List.of()).contains("-100%"));
    }

    @Test
    void wordIncludesComparisonChartWhenPreviousPeriodHasNoConsultations() throws Exception {
        var period = new Period(START, START.plusDays(20));
        var entries = List.of(new Entry(START, 7, "충전", "A", "OS", "학교", "A", "교사", java.util.Set.of()));
        var report = analyze(entries, period, "상담 DB", "전체", "", true);
        var prepared = ReportPreparation.prepare(report, true, java.util.Map.of(), "fixture-zero", true);
        assertTrue(prepared.charts().stream().anyMatch(chart -> chart.key().equals("comparison-category")));
        assertTrue(prepared.baseReport().contains("[[chart:comparison-category]]"));

        var feedback = new ReportFeedback(new org.springframework.jdbc.core.JdbcTemplate());
        var request = new MockHttpServletRequest();
        feedback.remember(request, prepared);
        byte[] png;
        try (var logo = new org.springframework.core.io.ClassPathResource("report/k-one-logo.png").getInputStream()) {
            png = logo.readAllBytes();
        }
        var charts = new java.util.HashMap<String, String>();
        prepared.charts().forEach(chart -> charts.put(chart.key(), java.util.Base64.getEncoder().encodeToString(png)));
        var input = new ReportFeedback.WordRequest("fixture-zero", "ai", List.of(), List.of(), charts);
        try (var document = new XWPFDocument(new ByteArrayInputStream(ReportMarkdownWord.write(feedback.word(request, input))))) {
            long pictures = document.getParagraphs().stream().flatMap(paragraph -> paragraph.getRuns().stream())
                    .mapToLong(run -> run.getEmbeddedPictures().size()).sum();
            assertEquals(prepared.charts().size() + 1, pictures);
        }
    }

    @Test
    void filesDistinguishExplicitZeroFromMissingDatesAndComparison() throws Exception {
        LocalDate from = LocalDate.of(2024, 3, 4);
        LocalDate to = from.plusDays(1);
        var missing = ReportFileReader.read(csv("날짜,건수\n2024-03-04,0"), null, from, to);
        var trend = missing.statistics().current().displayTrend();
        assertEquals(0L, trend.get(0).count());
        assertNull(trend.get(1).count());
        assertFalse(missing.statistics().comparable());
        assertTrue(ReportDocument.render(missing, false, List.of(), List.of()).contains("비교 자료 없음"));

        var complete = ReportFileReader.read(csv("날짜,건수\n2024-02-26,0\n2024-02-27,0\n"
                + "2024-03-04,2\n2024-03-05,0"), null, from, to);
        assertTrue(complete.statistics().comparable());
        assertEquals(2L, complete.statistics().change());
        assertNull(complete.statistics().rate());
        var withBaseline = ReportFileReader.read(csv("날짜,건수\n2024-02-26,2\n2024-02-27,0\n"
                + "2024-03-04,3\n2024-03-05,1"), null, from, to);
        assertEquals(2L, withBaseline.statistics().change());
        assertEquals(100.0, withBaseline.statistics().rate());
        assertTrue(ReportDocument.render(withBaseline, false, List.of(), List.of()).contains("+100%"));

        var weekly = ReportFileReader.read(csv("날짜,건수\n2024-03-04,0\n2024-03-05,2"), null, from, from.plusDays(14));
        assertNull(weekly.statistics().current().displayTrend().getFirst().count());
    }

    @Test
    void reportShowsConfirmedZeroWithoutConfusingMissingFileData() throws Exception {
        var period = new Period(START, START.plusDays(1));
        var empty = analyze(List.of(), period, "상담 DB", "전체", "", true);
        var emptyText = ReportDocument.render(empty, true, List.of(), List.of());
        assertTrue(emptyText.contains("0개교"));
        assertTrue(emptyText.contains("대상 기간 상담 0건"));
        assertFalse(emptyText.contains("가장 많은 날은"));

        var rows = List.of(new Entry(START, 3, "설정", "A", "OS", "학교", "A", "교사", java.util.Set.of()));
        var report = analyze(rows, period, "상담 DB", "전체", "", true);
        var comparisons = ReportCharts.compare(report.statistics());
        var body = ReportDocument.render(report, true, comparisons, List.of());
        assertTrue(body.contains("| 설정 | 0 | 3 | 3 | 3건 증가 |"));
        assertFalse(body.contains("산출 불가"));

        var incomplete = ReportFileReader.read(csv("날짜,건수\n2024-03-01,0"), null, period.from(), period.to());
        var incompleteText = ReportDocument.render(incomplete, true, List.of(), List.of());
        assertTrue(incompleteText.contains("자료 미확인"));
        assertTrue(incompleteText.contains("확인된 날짜의 상담은 0건이며 다른 날짜는 자료 미확인입니다."));
        assertFalse(incompleteText.contains("0개교"));
        try (var doc = new XWPFDocument(new ByteArrayInputStream(ReportMarkdownWord.write(
                new ReportMarkdownWord.Request(body, java.util.Map.of()))))) {
            assertTrue(doc.getTables().stream().flatMap(table -> table.getRows().stream())
                    .flatMap(row -> row.getTableCells().stream()).anyMatch(cell -> cell.getText().contains("3건 증가")));
        }
    }

    @Test
    void reportOmitsKeywordAnalysisFromTextSummaryChartsAndWord() throws Exception {
        var rows = List.of(new Entry(START, 5, "설정", "A", "OS", "학교", "A", "교사", keywords("충전 로그인")));
        var report = analyze(rows, new Period(START, START), "상담 DB", "전체", "", true);
        var prepared = ReportPreparation.prepare(report, false, java.util.Map.of(), "keyword-test", true);
        assertFalse(prepared.baseReport().contains("키워드"));
        assertTrue(prepared.summaryCandidates().stream().noneMatch(item -> item.kind().equals("keyword")));
        assertTrue(prepared.charts().stream().noneMatch(chart -> chart.key().equals("keyword")));
        var markdown = prepared.baseReport().replaceAll("(?m)^\\[\\[chart:[^]]+]]$", "");
        try (var doc = new XWPFDocument(new ByteArrayInputStream(ReportMarkdownWord.write(
                new ReportMarkdownWord.Request(markdown, java.util.Map.of()))))) {
            assertTrue(doc.getParagraphs().stream().noneMatch(p -> p.getText().contains("키워드")));
        }
    }

    @Test
    void validatesCountsIdsAndHeaders() {
        for (String value : List.of("문의 유형\n충전", "날짜,건수\n2024-03-01,-1",
                "날짜,건수\n2024-03-01,1.2", "날짜,상담ID\n2024-03-01,1\n2024-03-02,1",
                "날짜,date\n2024-03-01,2024-03-01", "날짜,유형\n2024-03-01,\"오류")) {
            assertThrows(IllegalArgumentException.class, () -> ReportFileReader.read(csv(value), null, START, END));
        }
    }

    @Test
    void selectsSheetAndMatchesCsvAggregates() throws Exception {
        var fromCsv = ReportFileReader.read(csv("날짜,문의 유형,건수\n2024-03-02,로그인,7"), null, START, END);
        assertNull(fromCsv.previous());
        assertEquals(7L, fromCsv.total());
        try (var book = new XSSFWorkbook(); var buffer = new ByteArrayOutputStream()) {
            book.createSheet("안내");
            var sheet = book.createSheet("집계");
            var header = sheet.createRow(0);
            header.createCell(0).setCellValue("날짜");
            header.createCell(1).setCellValue("문의 유형");
            header.createCell(2).setCellValue("건수");
            var row = sheet.createRow(1);
            var date = row.createCell(0);
            date.setCellValue(START.plusDays(1));
            var style = book.createCellStyle();
            style.setDataFormat(book.createDataFormat().getFormat("yyyy-mm-dd"));
            date.setCellStyle(style);
            row.createCell(1).setCellValue("로그인");
            row.createCell(2).setCellValue(7);
            book.write(buffer);
            var file = new MockMultipartFile("file", "test.xlsx", null, buffer.toByteArray());
            assertEquals(List.of("안내", "집계"), ReportFileReader.sheets(file));
            assertThrows(IllegalArgumentException.class, () -> ReportFileReader.read(file, "안내", START, END));
            var excel = ReportFileReader.read(file, "집계", START, END);
            assertEquals(fromCsv.statistics(), excel.statistics());
        }
    }

    @Test
    void wordContainsOnlyIncludedSentencesAndEvidence() throws Exception {
        String base = "# 상담 운영 보고서\n## AI 분석\n[[ai]] 포함 문장\n| 항목 | 건수 |\n| --- | --- |\n| 설정 | 1 |\n";
        try (var doc = new XWPFDocument(new ByteArrayInputStream(ReportMarkdownWord.write(new ReportMarkdownWord.Request(base, java.util.Map.of()))))) {
            var text = doc.getParagraphs().stream().map(p -> p.getText()).toList();
            assertTrue(text.contains("포함 문장"));
            assertTrue(text.contains("상담 운영 보고서"));
            assertTrue(text.contains("AI 분석"));
            assertFalse(text.contains("제외 문장"));
            assertTrue(doc.getParagraphs().stream().filter(p -> p.getText().equals("포함 문장"))
                    .flatMap(p -> p.getRuns().stream()).noneMatch(run -> "C52222".equalsIgnoreCase(run.getColor())));
            assertEquals(1, doc.getTables().size());
        }
        String restored = base.replace("[[ai]] 포함 문장", "[[ai]] 포함 문장\n[[ai]] 제외 문장");
        try (var doc = new XWPFDocument(new ByteArrayInputStream(ReportMarkdownWord.write(new ReportMarkdownWord.Request(restored, java.util.Map.of()))))) {
            assertTrue(doc.getParagraphs().stream().anyMatch(p -> p.getText().equals("제외 문장")));
        }
    }

    @Test
    void wordUsesCurrentSummaryExclusionAndRestoration() throws Exception {
        var row = new Entry(START, 8, "설정", "A", "OS", "학교", "A", "교사", java.util.Set.of());
        var report = analyze(List.of(row), new Period(START, START), "상담 DB", "전체", "", true);
        var prepared = ReportPreparation.prepare(report, false, java.util.Map.of(), "summary-fixture", true);
        assertFalse(prepared.selectedIds().isEmpty());
        var feedback = new ReportFeedback(new org.springframework.jdbc.core.JdbcTemplate());
        var request = new MockHttpServletRequest();
        feedback.remember(request, prepared);
        var id = prepared.selectedIds().getFirst();
        var sentence = prepared.summary().getFirst();
        var charts = new java.util.HashMap<String, String>();
        try (var logo = new org.springframework.core.io.ClassPathResource("report/k-one-logo.png").getInputStream()) {
            String png = java.util.Base64.getEncoder().encodeToString(logo.readAllBytes());
            prepared.charts().forEach(chart -> charts.put(chart.key(), png));
        }
        var excluded = feedback.word(request, new ReportFeedback.WordRequest("summary-fixture", "ai", List.of(id), List.of(), charts));
        assertFalse(excluded.markdown().contains(sentence));
        var restored = feedback.word(request, new ReportFeedback.WordRequest("summary-fixture", "ai", List.of(), List.of(), charts));
        assertTrue(restored.markdown().contains("## AI 분석"));
        assertTrue(restored.markdown().contains(sentence));
        try (var doc = new XWPFDocument(new ByteArrayInputStream(ReportMarkdownWord.write(restored)))) {
            assertTrue(doc.getParagraphs().stream().anyMatch(p -> p.getText().equals(sentence)));
        }
    }

    @Test
    void prioritizesLargeChangesAndCountsEachKeywordOncePerConsultation() {
        var rows = new java.util.ArrayList<Entry>();
        rows.add(new Entry(START.minusDays(7), 4, "기타", "A", "OS", "학교", "A", "교사", java.util.Set.of()));
        for (int index = 0; index < 8; index++) {
            rows.add(new Entry(START, 1, "로그인", "A", "OS", "학교", "A", "교사", keywords("로그인 로그인 충전")));
        }
        var report = analyze(rows, new Period(START, START), "합성", "전체", "", false);
        assertEquals(8, report.total());
        assertEquals(4L, report.previous());
        var summary = ReportSummary.build(report, ReportCharts.compare(report.statistics()), true, java.util.Map.of());
        assertTrue(summary.selected().size() <= 5);
        assertTrue(summary.candidates().stream().anyMatch(c -> c.text().contains("8건") && c.text().contains("증가")));
        assertTrue(report.statistics().current().keywords().stream().allMatch(i -> i.count() == 8));
    }

    @Test
    void rejectsEmptyDamagedAndOversizedFiles() {
        for (var file : List.of(csv(""), csv("날짜,유형"), new MockMultipartFile("file", "empty.xlsx", null, new byte[]{1, 2}),
                new MockMultipartFile("file", "test.csv", null, new byte[12 * 1024 * 1024 + 1]))) {
            assertThrows(IllegalArgumentException.class, () -> ReportFileReader.read(file, null, START, END));
        }
    }

    @Test
    void fileResponseCanBeEditedAndPostedToWordEndpoint() throws Exception {
        var report = ReportFileReader.read(csv("날짜,문의 유형,건수\n2024-03-01,설정,30"), null, START, END);
        var prepared = ReportPreparation.prepare(report, true, java.util.Map.of(), "fixture", true);
        var service = org.mockito.Mockito.mock(AiReportService.class);
        var feedback = new ReportFeedback(new org.springframework.jdbc.core.JdbcTemplate());
        var session = new org.springframework.mock.web.MockHttpSession();
        var rememberRequest = new MockHttpServletRequest();
        rememberRequest.setSession(session);
        feedback.remember(rememberRequest, prepared);
        org.mockito.Mockito.when(service.file(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyBoolean())).thenReturn(prepared);
        org.mockito.Mockito.when(service.word(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenAnswer(invocation -> ReportMarkdownWord.write(feedback.word(invocation.getArgument(0), invocation.getArgument(1))));
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders
                .standaloneSetup(new AiReportController(service)).build();
        var json = new tools.jackson.databind.json.JsonMapper();
        var data = csv("날짜,문의 유형,건수\n2024-03-01,설정,30");
        var preview = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .multipart("/api/statistics/report/file").file(data).session(session)
                .param("from", START.toString()).param("to", END.toString()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andReturn().getResponse();
        var result = json.readValue(preview.getContentAsByteArray(), ReportPreparation.Prepared.class);
        assertEquals(30, result.total());
        var draft = new ReportFeedback.WordRequest("fixture", "baseline", List.of(), List.of(), java.util.Map.of());
        var reply = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/statistics/report/word/preview").session(session).contentType("application/json").content(json.writeValueAsBytes(draft)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andReturn().getResponse();
        try (var doc = new XWPFDocument(new ByteArrayInputStream(reply.getContentAsByteArray()))) {
            assertTrue(doc.getParagraphs().stream().noneMatch(p -> result.summary().contains(p.getText())));
            assertTrue(doc.getTables().size() > 0);
        }
    }

    @Test
    void feedbackEndpointExplainsDatabaseAndExpiredSessionFailures() throws Exception {
        var service = org.mockito.Mockito.mock(AiReportService.class);
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(new AiReportController(service)).build();
        var body = "{\"token\":\"fixture\",\"excludedIds\":[],\"addedIds\":[]}";
        org.mockito.Mockito.doThrow(new org.springframework.dao.DataAccessResourceFailureException("synthetic"))
                .when(service).saveFeedback(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/statistics/report/feedback")
                        .contentType("application/json").content(body))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isServiceUnavailable())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message").value(org.hamcrest.Matchers.containsString("DB에 저장하지 못했습니다")));
        org.mockito.Mockito.doThrow(new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "보고서 세션이 만료됐습니다."))
                .when(service).saveFeedback(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/statistics/report/feedback")
                        .contentType("application/json").content(body))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message").value(org.hamcrest.Matchers.containsString("세션이 만료")));
    }
}
