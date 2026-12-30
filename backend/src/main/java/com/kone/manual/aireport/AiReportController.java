package com.kone.manual.aireport;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.dao.DataAccessException;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 로그인 세션에서 통계보고서 조회, 파일 분석 및 현재 초안 출력을 처리합니다. */
@RestController
@RequestMapping("/api/statistics/report")
public class AiReportController {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AiReportController.class);
    private final AiReportService reports;

    public AiReportController(AiReportService reports) {
        this.reports = reports;
    }

    @GetMapping
    public ReportPreparation.Prepared database(HttpServletRequest request, @RequestParam LocalDate from, @RequestParam LocalDate to,
                           @RequestParam(defaultValue = "true") boolean includeSchools) {
        return reports.database(request, from, to, includeSchools);
    }

    @PostMapping("/sheets")
    public List<String> sheets(@RequestParam MultipartFile file) throws IOException {
        return ReportFileReader.sheets(file);
    }

    @PostMapping("/file")
    public ReportPreparation.Prepared file(HttpServletRequest request, @RequestParam MultipartFile file, @RequestParam(required = false) String sheet,
                       @RequestParam(defaultValue = "true") boolean includeSchools,
                       @RequestParam(required = false) LocalDate from,
                       @RequestParam(required = false) LocalDate to) throws IOException {
        return reports.file(request, file, sheet, from, to, includeSchools);
    }

    @PostMapping("/feedback")
    public ResponseEntity<Void> feedback(HttpServletRequest request, @RequestBody ReportFeedback.Request input) {
        try {
            reports.saveFeedback(request, input);
        } catch (DataAccessException error) {
            // SQL이나 요청 자료는 남기지 않고 DB 진단에 필요한 오류 코드만 기록합니다.
            Throwable cause = error.getMostSpecificCause();
            if (cause instanceof java.sql.SQLException sql) {
                log.error("보고서 요약 선택 저장 실패: SQLState={}, code={}", sql.getSQLState(), sql.getErrorCode());
            } else {
                log.error("보고서 요약 선택 저장 실패: {}", cause.getClass().getSimpleName());
            }
            throw new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "요약 선택 기록을 DB에 저장하지 못했습니다. 서버 로그의 SQL 오류 코드를 확인하세요.");
        }
        return ResponseEntity.noContent().build();
    }

    /** 현재 미리보기의 본문과 그래프를 같은 순서로 Word에 담습니다. */
    @PostMapping("/word/preview")
    public ResponseEntity<byte[]> previewWord(HttpServletRequest request, @RequestBody ReportFeedback.WordRequest document) throws IOException {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=report.docx")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                .body(reports.word(request, document));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> invalid(IllegalArgumentException error) {
        return ResponseEntity.badRequest().body(Map.of("message", error.getMessage()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> statusError(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", java.util.Objects.toString(error.getReason(), "요청을 처리하지 못했습니다.")));
    }

    @ExceptionHandler({IOException.class, org.apache.poi.UnsupportedFileFormatException.class,
            org.apache.poi.ooxml.POIXMLException.class})
    ResponseEntity<Map<String, String>> unreadable() {
        return ResponseEntity.badRequest().body(Map.of("message", "파일 형식과 암호 설정, 손상 여부를 확인하세요."));
    }
}
