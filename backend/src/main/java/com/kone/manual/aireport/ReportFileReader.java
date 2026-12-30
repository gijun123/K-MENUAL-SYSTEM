package com.kone.manual.aireport;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.zip.ZipInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

import static com.kone.manual.aireport.ReportAnalysis.*;

/** CSV와 선택한 Excel 시트에서 집계에 필요한 열만 읽고 행의 품질을 검증합니다. */
final class ReportFileReader {
    private static final int MAX_ROWS = 100_000;
    private static final int MAX_COLUMNS = 100;
    private static final int MAX_BYTES = 12 * 1024 * 1024;
    private static final Map<String, String> HEADERS = Map.ofEntries(
            Map.entry("date", "접수일시|접수일자|접수일|콜일자|상담일|상담일자|날짜|기간|date|created_at"),
            Map.entry("id", "접수번호|티켓id|상담id|ticketid|id"),
            Map.entry("type", "문의유형|항목|유형|category|inquiry_type"),
            Map.entry("count", "건수|상담건수|count"),
            Map.entry("text", "문의사항|문의내용|상담내용|inquiry_content|text"),
            Map.entry("business", "사업명|사업|사업이름|business_name"),
            Map.entry("os", "os|os명|운영체제|os_name"),
            Map.entry("school", "학교명|학교|school_name"),
            Map.entry("receiver", "접수자|담당자|username"),
            Map.entry("category", "요청구분|requester_category"),
            Map.entry("schoolLevel", "학교급"),
            Map.entry("educationOffice", "교육지원청|지원청"),
            Map.entry("deviceModel", "기기모델|기기종류"));

    private ReportFileReader() {}

    static List<String> sheets(MultipartFile file) throws IOException {
        if (!excel(file)) return List.of();
        try (var book = new XSSFWorkbook(file.getInputStream())) {
            List<String> names = new ArrayList<>();
            for (Sheet sheet : book) names.add(sheet.getSheetName());
            if (names.isEmpty()) throw new IllegalArgumentException("시트가 없습니다.");
            return names;
        }
    }

    static Report read(MultipartFile file, String sheetName, LocalDate from, LocalDate to) throws IOException {
        var reader = new ReportFileReader();
        String source = "CSV";
        if (excel(file)) {
            reader.excelInput = true;
            try (var book = new XSSFWorkbook(file.getInputStream())) {
                if (book.getNumberOfSheets() == 0) throw new IllegalArgumentException("시트가 없습니다.");
                Sheet sheet = sheetName == null ? book.getSheetAt(0) : book.getSheet(sheetName);
                if (sheet == null) throw new IllegalArgumentException("분석할 시트를 선택하세요.");
                source = "Excel · " + sheet.getSheetName();
                DataFormatter formatter = new DataFormatter(Locale.KOREA);
                // 외부 참조나 수식을 평가하지 않고 저장된 결과만 사용합니다.
                formatter.setUseCachedValuesForFormulaCells(true);
                for (Row row : sheet) {
                    if (row.getLastCellNum() > MAX_COLUMNS) throw new IllegalArgumentException("열은 최대 100개입니다.");
                    List<String> values = new ArrayList<>();
                    for (int index = 0; index < row.getLastCellNum(); index++) {
                        Cell cell = row.getCell(index);
                        if (cell != null && cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                            values.add(cell.getLocalDateTimeCellValue().toLocalDate().toString());
                        } else values.add(formatter.formatCellValue(cell));
                    }
                    reader.accept(values);
                }
            }
        } else {
            reader.csv(decode(file.getBytes()));
        }
        if (reader.entries.isEmpty() && (reader.rows == 0 || from == null || to == null))
            throw new IllegalArgumentException("유효한 날짜가 있는 자료가 없습니다. 기간을 지정해 주세요.");
        LocalDate start = from == null ? reader.entries.stream().map(Entry::date).min(LocalDate::compareTo).orElseThrow() : from;
        LocalDate end = to == null ? reader.entries.stream().map(Entry::date).max(LocalDate::compareTo).orElseThrow() : to;
        Period range = new Period(start, end);
        if (range.length() < 1 || range.length() > 366) throw new IllegalArgumentException("시작일과 종료일을 최대 366일로 지정하세요.");
        String note = "입력 " + reader.rows + "행 · 날짜 오류 " + reader.invalid + "행 · 중복 제외 " + reader.duplicates + "행.";
        if (!reader.columns.containsKey("category")) note += " 요청구분 열이 없어 해당 분석을 생략했습니다.";
        if (reader.columns.containsKey("count")) note += " 집계표는 행별 건수를 합산합니다.";
        boolean textAvailable = reader.columns.containsKey("text") && !reader.columns.containsKey("count");
        return analyze(reader.entries, range, source, "선택한 파일만 · 기간 내 전체", note, false, textAvailable);
    }

    private static boolean excel(MultipartFile file) throws IOException {
        if (file.isEmpty() || file.getSize() > MAX_BYTES) throw new IllegalArgumentException("빈 파일이거나 12MB를 초과했습니다.");
        String name = Objects.toString(file.getOriginalFilename(), "").toLowerCase(Locale.ROOT);
        if (name.endsWith(".xlsx")) {
            // POI가 통합 문서를 메모리에 올리기 전에 전체 압축 해제 크기를 제한합니다.
            try (var zip = new ZipInputStream(file.getInputStream())) {
                long expanded = 0;
                int parts = 0;
                byte[] buffer = new byte[8192];
                while (zip.getNextEntry() != null) {
                    if (++parts > 2048) throw new IllegalArgumentException("Excel 내부 항목 수가 너무 많습니다.");
                    int size;
                    while ((size = zip.read(buffer)) != -1) {
                        expanded += size;
                        if (expanded > 64L * 1024 * 1024) throw new IllegalArgumentException("압축 해제 후 64MB 이하인 Excel을 선택하세요.");
                    }
                }
                if (parts == 0) throw new IllegalArgumentException("올바른 XLSX 파일을 선택하세요.");
            }
            return true;
        }
        if (!name.endsWith(".csv")) throw new IllegalArgumentException("CSV 또는 XLSX 파일을 선택하세요.");
        return false;
    }

    private static String decode(byte[] data) throws CharacterCodingException {
        if (data.length >= 2 && data[0] == (byte) 0xff && data[1] == (byte) 0xfe)
            return StandardCharsets.UTF_16LE.newDecoder().decode(ByteBuffer.wrap(data, 2, data.length - 2)).toString();
        if (data.length >= 2 && data[0] == (byte) 0xfe && data[1] == (byte) 0xff)
            return StandardCharsets.UTF_16BE.newDecoder().decode(ByteBuffer.wrap(data, 2, data.length - 2)).toString();
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
        } catch (CharacterCodingException e) {
            return Charset.forName("MS949").newDecoder().decode(ByteBuffer.wrap(data)).toString();
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    private final Map<String, Integer> columns = new HashMap<>();
    private record Fingerprint(LocalDate date, long count, String type, Map<String, String> dimensions, String text) {}
    private final Map<String, Fingerprint> tickets = new HashMap<>();
    private int rows;
    private long invalid;
    private int duplicates;
    private boolean excelInput;

    /** 인용부호 안의 줄바꿈·쉼표와 이중 따옴표를 원문 그대로 처리합니다. */
    private void csv(String text) {
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean closed = false;
        for (int i = text.startsWith("\uFEFF") ? 1 : 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch != '"') field.append(ch);
                else if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    field.append('"');
                    i++;
                } else {
                    quoted = false;
                    closed = true;
                }
            } else if (ch == ',' || ch == '\r' || ch == '\n') {
                fields.add(field.toString());
                field.setLength(0);
                closed = false;
                if (fields.size() > MAX_COLUMNS) throw new IllegalArgumentException("열은 최대 100개입니다.");
                if (ch != ',') {
                    accept(fields);
                    fields.clear();
                    if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                }
            } else if (ch == '"' && field.isEmpty() && !closed) quoted = true;
            else if (closed || ch == '"') throw new IllegalArgumentException("CSV 따옴표 형식을 확인하세요.");
            else field.append(ch);
        }
        if (quoted) throw new IllegalArgumentException("CSV 따옴표가 닫히지 않았습니다.");
        fields.add(field.toString());
        accept(fields);
    }

    private void accept(List<String> values) {
        if (values.size() > MAX_COLUMNS) throw new IllegalArgumentException("열은 최대 100개입니다.");
        if (values.stream().allMatch(String::isBlank)) return;
        if (columns.isEmpty()) {
            for (int i = 0; i < values.size(); i++) {
                String header = values.get(i).replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
                for (var alias : HEADERS.entrySet()) {
                    if (header.matches(alias.getValue()) && columns.put(alias.getKey(), i) != null)
                        throw new IllegalArgumentException("같은 의미의 열이 여러 개입니다. 하나만 남겨 주세요.");
                }
            }
            if (!columns.containsKey("date")) throw new IllegalArgumentException("접수일시 또는 날짜 열이 필요합니다.");
            return;
        }
        if (++rows > MAX_ROWS) throw new IllegalArgumentException("최대 10만 행까지 분석할 수 있습니다.");
        boolean aggregate = columns.containsKey("count");
        String amount = aggregate ? get(values, "count").replace(",", "") : "1";
        if (!amount.matches("[0-9]{1,16}")) throw new IllegalArgumentException("건수는 0 이상의 정수로 입력하세요.");
        long count = Long.parseLong(amount);
        if (count > 9_007_199_254_740_991L) throw new IllegalArgumentException("건수가 허용 범위를 초과했습니다.");
        String rawDate = get(values, "date");
        LocalDate date = null;
        try {
            if (excelInput && rawDate.matches("\\d{5}")) {
                date = DateUtil.getLocalDateTime(Integer.parseInt(rawDate)).toLocalDate();
            } else {
                var match = java.util.regex.Pattern.compile(
                        "^(\\d{4})[-/.]\\s*(\\d{1,2})[-/.]\\s*(\\d{1,2})(?:[ T]\\d{2}:\\d{2}(?::\\d{2}(?:\\.\\d+)?)?Z?)?$")
                        .matcher(rawDate);
                if (!match.matches()) throw new DateTimeParseException("날짜 형식 오류", rawDate, 0);
                date = LocalDate.of(Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2)),
                        Integer.parseInt(match.group(3)));
            }
        } catch (java.time.DateTimeException e) {
            // 날짜를 읽지 못해도 중복 확인 후 오류 건수에 반영합니다.
        }
        String content = aggregate ? "" : get(values, "text");
        Map<String, String> dimensions = new LinkedHashMap<>();
        for (var field : List.of(new String[]{"사업명", "business"}, new String[]{"OS", "os"},
                new String[]{"학교명", "school"}, new String[]{"요청구분", "category"},
                new String[]{"학교급", "schoolLevel"}, new String[]{"교육지원청", "educationOffice"},
                new String[]{"기기모델", "deviceModel"})) {
            if (columns.containsKey(field[1])) dimensions.put(field[0], label(get(values, field[1])));
        }
        String id = get(values, "id");
        if (!aggregate && !id.isEmpty()) {
            // 접수자 등 분석 대상이 아닌 열은 중복 비교에서 제외합니다.
            Fingerprint fingerprint = new Fingerprint(date, count, label(get(values, "type")), dimensions, content);
            Fingerprint original = tickets.putIfAbsent(id, fingerprint);
            if (original != null) {
                if (!original.equals(fingerprint)) throw new IllegalArgumentException("같은 접수번호의 분석 값이 서로 다릅니다.");
                duplicates++;
                return;
            }
        }
        if (date == null) {
            invalid += count;
            return;
        }
        entries.add(new Entry(date, count, label(get(values, "type")), label(get(values, "business")),
                label(get(values, "os")), label(get(values, "school")), label(get(values, "receiver")),
                label(get(values, "category")), keywords(content), dimensions, !content.isBlank(), content));
    }

    private String get(List<String> values, String name) {
        Integer index = columns.get(name);
        if (index == null || index >= values.size()) return "";
        String value = values.get(index).strip();
        return value.equalsIgnoreCase("null") || value.equalsIgnoreCase("undefined") ? "" : value;
    }
}
