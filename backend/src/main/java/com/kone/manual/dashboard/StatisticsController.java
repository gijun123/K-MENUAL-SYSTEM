package com.kone.manual.dashboard;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** 기간·조건별 상담 통계와 Excel 호환 CSV 다운로드를 제공합니다. */
@RestController
@RequestMapping("/api/statistics")
public class StatisticsController {
    private static final int MAX_RANGE_DAYS = 366;
    private static final DateTimeFormatter EXPORT_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private final JdbcTemplate jdbc;

    public StatisticsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public StatisticsData read(
            HttpServletRequest request,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String inquiryType,
            @RequestParam(required = false) String businessName,
            @RequestParam(required = false) String osName,
            @RequestParam(required = false) String schoolName,
            @RequestParam(required = false) String username
    ) {
        return buildData(filters(request, from, to, inquiryType, businessName, osName, schoolName, username));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            HttpServletRequest request,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String inquiryType,
            @RequestParam(required = false) String businessName,
            @RequestParam(required = false) String osName,
            @RequestParam(required = false) String schoolName,
            @RequestParam(required = false) String username
    ) {
        Filters filters = filters(request, from, to, inquiryType, businessName, osName, schoolName, username);
        StringBuilder csv = new StringBuilder("\uFEFF접수번호,접수일시,상담 제목,학교명,문의 유형,사업명,OS,접수자,문의 내용,조치 내용\r\n");
        exportRows(filters).forEach(item -> appendCsvRow(csv, item.csvValues()));
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=consultations-%s-%s.csv".formatted(filters.from(), filters.to()))
                .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/export/xlsx")
    public ResponseEntity<byte[]> exportXlsx(
            HttpServletRequest request,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String inquiryType,
            @RequestParam(required = false) String businessName,
            @RequestParam(required = false) String osName,
            @RequestParam(required = false) String schoolName,
            @RequestParam(required = false) String username
    ) {
        Filters filters = filters(request, from, to, inquiryType, businessName, osName, schoolName, username);
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("상담 원자료");
            String[] headers = {"접수번호", "접수일시", "상담 제목", "학교명", "문의 유형", "사업명", "OS", "접수자", "문의 내용", "조치 내용"};
            int[] widths = {12, 20, 34, 28, 18, 32, 16, 16, 58, 58};
            for (int index = 0; index < widths.length; index++) sheet.setColumnWidth(index, widths[index] * 256);

            CellStyle headerStyle = workbook.createCellStyle();
            headerStyle.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);
            headerStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            var headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            headerStyle.setFont(headerFont);

            CellStyle dataStyle = workbook.createCellStyle();
            dataStyle.setWrapText(true);
            dataStyle.setVerticalAlignment(VerticalAlignment.TOP);
            var header = sheet.createRow(0);
            header.setHeightInPoints(26);
            for (int index = 0; index < headers.length; index++) {
                var cell = header.createCell(index);
                cell.setCellValue(headers[index]);
                cell.setCellStyle(headerStyle);
            }
            List<ExportRow> rows = exportRows(filters);
            for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
                var row = sheet.createRow(rowIndex + 1);
                String[] values = rows.get(rowIndex).csvValues();
                for (int columnIndex = 0; columnIndex < values.length; columnIndex++) {
                    var cell = row.createCell(columnIndex);
                    if (columnIndex == 0) cell.setCellValue(Integer.parseInt(values[columnIndex]));
                    else cell.setCellValue(values[columnIndex]);
                    cell.setCellStyle(dataStyle);
                }
            }
            sheet.createFreezePane(0, 1);
            if (!rows.isEmpty()) sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0, rows.size(), 0, headers.length - 1));
            workbook.write(output);

            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=consultations-%s-%s.xlsx".formatted(filters.from(), filters.to()))
                    .body(output.toByteArray());
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Excel 파일을 생성하지 못했습니다.", exception);
        }
    }

    private List<ExportRow> exportRows(Filters filters) {
        Query query = query(filters);
        return jdbc.query("""
                        SELECT c.id, c.created_at, c.title, c.school_name, c.inquiry_type, c.business_name,
                               c.os_name, u.username, c.inquiry_content, c.action_content
                        FROM consultations c JOIN users u ON u.id = c.author_id
                        """ + query.where() + " ORDER BY c.created_at ASC, c.id ASC",
                (row, index) -> new ExportRow(row.getInt("id"),
                        row.getTimestamp("created_at").toLocalDateTime().format(EXPORT_DATE_FORMAT),
                        row.getString("title"), row.getString("school_name"), row.getString("inquiry_type"),
                        row.getString("business_name"), row.getString("os_name"), row.getString("username"),
                        row.getString("inquiry_content"), row.getString("action_content")),
                query.parameters().toArray());
    }

    private Filters filters(HttpServletRequest request, LocalDate from, LocalDate to,
                            String inquiryType, String businessName, String osName, String schoolName,
                            String username) {
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        LocalDate end = to == null ? today : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (start.isAfter(end) || end.isAfter(today)
                || ChronoUnit.DAYS.between(start, end) >= MAX_RANGE_DAYS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "조회 기간은 오늘까지 최대 1년으로 선택하세요.");
        }
        boolean admin = request.isUserInRole("ADMIN");
        return new Filters(start, end, clean(inquiryType), clean(businessName), clean(osName),
                clean(schoolName), admin ? clean(username) : null,
                admin ? null : request.getUserPrincipal().getName());
    }

    private StatisticsData buildData(Filters filters) {
        Query query = query(filters);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM consultations c JOIN users u ON u.id = c.author_id "
                + query.where(), Long.class, query.parameters().toArray());
        List<Count> daily = jdbc.query("""
                SELECT DATE(c.created_at) AS label, COUNT(*) AS total
                FROM consultations c JOIN users u ON u.id = c.author_id
                """ + query.where() + " GROUP BY DATE(c.created_at) ORDER BY label",
                (row, index) -> new Count(row.getString("label"), row.getLong("total")), query.parameters().toArray());
        List<Count> types = grouped(query, "COALESCE(NULLIF(TRIM(c.inquiry_type), ''), '미지정')");
        List<Count> businesses = grouped(query, "COALESCE(NULLIF(TRIM(c.business_name), ''), '미지정')");
        List<Count> systems = grouped(query, "COALESCE(NULLIF(TRIM(c.os_name), ''), '미지정')");
        List<Count> receivers = grouped(query, "u.username");
        Query optionQuery = query(new Filters(filters.from(), filters.to(), null, null, null, null,
                null, filters.owner()));
        FilterOptions options = new FilterOptions(
                filterValues(optionQuery, "COALESCE(NULLIF(TRIM(c.inquiry_type), ''), '미지정')"),
                filterValues(optionQuery, "COALESCE(NULLIF(TRIM(c.business_name), ''), '미지정')"),
                filterValues(optionQuery, "COALESCE(NULLIF(TRIM(c.os_name), ''), '미지정')"),
                filterValues(optionQuery, "COALESCE(NULLIF(TRIM(c.school_name), ''), '미지정')"),
                filterValues(optionQuery, "u.username"));
        return new StatisticsData(filters.from(), filters.to(), total == null ? 0 : total,
                fillDaily(filters.from(), filters.to(), daily), types, businesses, systems, receivers, options);
    }

    private List<Count> grouped(Query query, String field) {
        return jdbc.query("SELECT " + field + " AS label, COUNT(*) AS total "
                        + "FROM consultations c JOIN users u ON u.id = c.author_id " + query.where()
                        + " GROUP BY " + field + " ORDER BY total DESC, label LIMIT 20",
                (row, index) -> new Count(row.getString("label"), row.getLong("total")), query.parameters().toArray());
    }

    private List<String> filterValues(Query query, String field) {
        return jdbc.query("SELECT DISTINCT " + field + " AS label "
                        + "FROM consultations c JOIN users u ON u.id = c.author_id " + query.where()
                        + " ORDER BY label LIMIT 200",
                (row, index) -> row.getString("label"), query.parameters().toArray());
    }

    private Query query(Filters filters) {
        List<String> conditions = new ArrayList<>();
        List<Object> parameters = new ArrayList<>();
        conditions.add("c.created_at >= ? AND c.created_at < ?");
        parameters.add(filters.from().atStartOfDay());
        parameters.add(filters.to().plusDays(1).atStartOfDay());
        if (filters.owner() != null) {
            conditions.add("u.username = ?");
            parameters.add(filters.owner());
        }
        if (filters.username() != null) {
            conditions.add("u.username = ?");
            parameters.add(filters.username());
        }
        addCondition(conditions, parameters, "c.inquiry_type", filters.inquiryType());
        addCondition(conditions, parameters, "c.business_name", filters.businessName());
        addCondition(conditions, parameters, "c.os_name", filters.osName());
        addCondition(conditions, parameters, "c.school_name", filters.schoolName());
        return new Query(" WHERE " + String.join(" AND ", conditions), parameters);
    }

    private void addCondition(List<String> conditions, List<Object> parameters, String column, String value) {
        if (value != null) {
            conditions.add("COALESCE(NULLIF(TRIM(" + column + "), ''), '미지정') = ?");
            parameters.add(value);
        }
    }

    private List<Count> fillDaily(LocalDate from, LocalDate to, List<Count> daily) {
        var counts = daily.stream().collect(java.util.stream.Collectors.toMap(
                item -> LocalDate.parse(item.label()), Count::count));
        List<Count> result = new ArrayList<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            result.add(new Count(day.toString(), counts.getOrDefault(day, 0L)));
        }
        return result;
    }

    private void appendCsvRow(StringBuilder csv, String... values) {
        for (int index = 0; index < values.length; index++) {
            if (index > 0) csv.append(',');
            csv.append(csvValue(values[index]));
        }
        csv.append("\r\n");
    }

    private String csvValue(String value) {
        String safeValue = value == null ? "" : value;
        if (safeValue.matches("^[=+\\-@\\t\\r].*")) safeValue = "'" + safeValue;
        return "\"" + safeValue.replace("\"", "\"\"") + "\"";
    }

    private String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private record Filters(LocalDate from, LocalDate to, String inquiryType, String businessName,
                           String osName, String schoolName, String username, String owner) {}
    private record ExportRow(int id, String receivedAt, String title, String schoolName, String inquiryType,
                             String businessName, String osName, String username, String inquiryContent,
                             String actionContent) {
        private String[] csvValues() {
            return new String[]{Integer.toString(id), receivedAt, title, schoolName, inquiryType,
                    businessName, osName, username, inquiryContent, actionContent};
        }
    }
    private record Query(String where, List<Object> parameters) {}
    public record Count(String label, long count) {}
    public record FilterOptions(List<String> inquiryTypes, List<String> businesses,
                                List<String> operatingSystems, List<String> schools, List<String> receivers) {}
    public record StatisticsData(LocalDate from, LocalDate to, long total, List<Count> dailyCounts,
                                 List<Count> inquiryTypes, List<Count> businesses,
                                 List<Count> operatingSystems, List<Count> receivers,
                                 FilterOptions filterOptions) {}
}
