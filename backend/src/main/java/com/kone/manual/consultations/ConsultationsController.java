package com.kone.manual.consultations;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/** 상담 이력의 목록·작성·수정·상세 조회와 선택 항목 관리를 담당합니다. */
@RestController
@RequestMapping("/api/consultations")
public class ConsultationsController {
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> REQUESTER_CATEGORIES = Set.of("학교", "학부모", "학생", "튜터");
    private static final Set<String> OPERATING_SYSTEMS = Set.of("안드로이드", "아이패드", "웨일", "크롬", "윈도우");
    private static final Set<String> OPTION_TYPES = Set.of("BUSINESS", "INQUIRY_TYPE");
    private static final String SELECT_FIELDS = """
            SELECT c.id, c.title, c.created_at, c.school_name, c.requester_category,
                   c.requester_name, u.username AS receiver_username, c.contact_phone,
                   c.os_name, c.business_name, c.inquiry_type, c.inquiry_content, c.action_content
            FROM consultations c
            JOIN users u ON u.id = c.author_id
            """;
    private static final RowMapper<Consultation> CONSULTATION_MAPPER = (row, index) -> new Consultation(
            row.getInt("id"), row.getString("title"), row.getObject("created_at", LocalDateTime.class),
            row.getString("school_name"), row.getString("requester_category"), row.getString("requester_name"),
            row.getString("receiver_username"), row.getString("contact_phone"), row.getString("os_name"),
            row.getString("business_name"), row.getString("inquiry_type"), row.getString("inquiry_content"),
            row.getString("action_content"));

    private final JdbcTemplate jdbc;

    public ConsultationsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ConsultationPage list(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "페이지 또는 페이지 크기가 올바르지 않습니다.");
        }
        String keyword = q == null ? "" : q.trim();
        String filter = """
                WHERE (? = '' OR c.school_name LIKE CONCAT('%', ?, '%')
                    OR c.requester_name LIKE CONCAT('%', ?, '%')
                    OR c.contact_phone LIKE CONCAT('%', ?, '%')
                    OR c.inquiry_type LIKE CONCAT('%', ?, '%')
                    OR c.inquiry_content LIKE CONCAT('%', ?, '%')
                    OR c.action_content LIKE CONCAT('%', ?, '%'))
                """;
        Object[] filterArgs = {keyword, keyword, keyword, keyword, keyword, keyword, keyword};
        Long totalValue = jdbc.queryForObject("SELECT COUNT(*) FROM consultations c " + filter, Long.class,
                filterArgs);
        long total = totalValue == null ? 0 : totalValue;
        int totalPages = (int) ((total + size - 1) / size);
        if (totalPages == 0) {
            return new ConsultationPage(List.of(), 1, 0, total);
        }

        int currentPage = Math.min(page, totalPages);
        long offset = (long) (currentPage - 1) * size;
        Object[] queryArgs = new Object[filterArgs.length + 2];
        System.arraycopy(filterArgs, 0, queryArgs, 0, filterArgs.length);
        queryArgs[filterArgs.length] = size;
        queryArgs[filterArgs.length + 1] = offset;
        List<Consultation> items = jdbc.query(SELECT_FIELDS + filter
                        + " ORDER BY c.created_at DESC, c.id DESC LIMIT ? OFFSET ?", CONSULTATION_MAPPER, queryArgs);
        return new ConsultationPage(items, currentPage, totalPages, total);
    }

    @GetMapping("/{consultationId}")
    @Transactional(readOnly = true)
    public Consultation detail(@PathVariable int consultationId) {
        return findConsultation(consultationId);
    }

    @PostMapping
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public Consultation create(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody ConsultationRequest request
    ) {
        validateRequest(request);
        if (!isBlank(request.businessName())) validateOption("BUSINESS", request.businessName().trim());
        if (!isBlank(request.inquiryType())) validateOption("INQUIRY_TYPE", request.inquiryType().trim());
        Integer authorId = jdbc.queryForObject(
                "SELECT id FROM users WHERE username = ? AND is_active = TRUE",
                Integer.class, userDetails.getUsername());
        String title = buildTitle(request.schoolName(), request.inquiryType());
        jdbc.update("""
                INSERT INTO consultations (
                    title, author_id, school_name, requester_category, requester_name, contact_phone,
                    os_name, business_name, inquiry_type, inquiry_content, action_content
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, title, authorId, request.schoolName().trim(), clean(request.requesterCategory()),
                clean(request.requesterName()), request.contactPhone().trim(), clean(request.osName()),
                clean(request.businessName()), clean(request.inquiryType()), request.inquiryContent().trim(),
                request.actionContent().trim());
        Integer id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return findConsultation(id);
    }

    @PutMapping("/{consultationId}")
    @Transactional
    public Consultation update(@PathVariable int consultationId, @RequestBody ConsultationRequest request) {
        findConsultation(consultationId);
        validateRequest(request);
        if (!isBlank(request.businessName())) validateOption("BUSINESS", request.businessName().trim());
        if (!isBlank(request.inquiryType())) validateOption("INQUIRY_TYPE", request.inquiryType().trim());
        jdbc.update("""
                UPDATE consultations
                SET title = ?, school_name = ?, requester_category = ?, requester_name = ?,
                    contact_phone = ?, os_name = ?, business_name = ?, inquiry_type = ?,
                    inquiry_content = ?, action_content = ?
                WHERE id = ?
                """, buildTitle(request.schoolName(), request.inquiryType()), request.schoolName().trim(),
                clean(request.requesterCategory()), clean(request.requesterName()), request.contactPhone().trim(),
                clean(request.osName()), clean(request.businessName()), clean(request.inquiryType()),
                request.inquiryContent().trim(), request.actionContent().trim(), consultationId);
        return findConsultation(consultationId);
    }

    @GetMapping("/options")
    @Transactional(readOnly = true)
    public List<ConsultationOption> options(@RequestParam("type") String type) {
        validateOptionType(type);
        return jdbc.query("""
                SELECT id, option_type, option_name, sort_order
                FROM consultation_options
                WHERE option_type = ? AND is_active = TRUE
                ORDER BY sort_order, id
                """, (row, index) -> new ConsultationOption(row.getInt("id"), row.getString("option_type"),
                row.getString("option_name"), row.getInt("sort_order")), type);
    }

    @PostMapping("/options")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public ConsultationOption addOption(@RequestBody ConsultationOptionRequest request) {
        validateOptionType(request.type());
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty() || name.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "선택 항목은 1~100자로 입력하세요.");
        }
        Integer nextOrder = jdbc.queryForObject(
                "SELECT COALESCE(MAX(sort_order), 0) + 1 FROM consultation_options WHERE option_type = ?",
                Integer.class, request.type());
        try {
            jdbc.update("""
                    INSERT INTO consultation_options (option_type, option_name, sort_order)
                    VALUES (?, ?, ?)
                    """, request.type(), name, nextOrder);
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 등록된 선택 항목입니다.");
        }
        return jdbc.queryForObject("""
                SELECT id, option_type, option_name, sort_order
                FROM consultation_options WHERE option_type = ? AND option_name = ?
                """, (row, index) -> new ConsultationOption(row.getInt("id"), row.getString("option_type"),
                row.getString("option_name"), row.getInt("sort_order")), request.type(), name);
    }

    private Consultation findConsultation(int consultationId) {
        List<Consultation> results = jdbc.query(SELECT_FIELDS + " WHERE c.id = ?", CONSULTATION_MAPPER,
                consultationId);
        if (results.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "상담 이력을 찾을 수 없습니다.");
        }
        return results.get(0);
    }

    private void validateRequest(ConsultationRequest request) {
        if (request == null || isBlank(request.schoolName()) || request.schoolName().trim().length() > 150
                || isBlank(request.contactPhone()) || request.contactPhone().trim().length() > 30
                || isBlank(request.inquiryContent()) || isBlank(request.actionContent())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "상담 필수 항목을 확인해주세요.");
        }
        if ((!isBlank(request.requesterCategory())
                && !REQUESTER_CATEGORIES.contains(request.requesterCategory().trim()))
                || (!isBlank(request.osName()) && !OPERATING_SYSTEMS.contains(request.osName().trim()))
                || length(request.requesterCategory()) > 20
                || length(request.requesterName()) > 100
                || length(request.osName()) > 30
                || length(request.businessName()) > 150
                || length(request.inquiryType()) > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "입력 항목의 형식이나 길이를 확인해주세요.");
        }
        if (request.actionContent().length() > 10000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "조치 내용은 10,000자 이내로 입력하세요.");
        }
    }

    private void validateOption(String type, String name) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM consultation_options
                WHERE option_type = ? AND option_name = ? AND is_active = TRUE
                """, Integer.class, type, name);
        if (count == null || count == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "목록에 있는 사업명과 문의유형을 선택하세요.");
        }
    }

    private void validateOptionType(String type) {
        if (type == null || !OPTION_TYPES.contains(type)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "선택 항목 종류가 올바르지 않습니다.");
        }
    }

    private String buildTitle(String schoolName, String inquiryType) {
        String title = isBlank(inquiryType) ? schoolName.trim() : schoolName.trim() + " · " + inquiryType.trim();
        return title.length() <= 200 ? title : title.substring(0, 200);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private int length(String value) {
        return value == null ? 0 : value.length();
    }

    public record ConsultationRequest(
            String schoolName,
            String requesterCategory,
            String requesterName,
            String contactPhone,
            String osName,
            String businessName,
            String inquiryType,
            String inquiryContent,
            String actionContent
    ) {}

    public record Consultation(
            int id,
            String title,
            LocalDateTime createdAt,
            String schoolName,
            String requesterCategory,
            String requesterName,
            String receiverUsername,
            String contactPhone,
            String osName,
            String businessName,
            String inquiryType,
            String inquiryContent,
            String actionContent
    ) {}

    public record ConsultationPage(List<Consultation> items, int page, int totalPages, long total) {}

    public record ConsultationOption(int id, String type, String name, int sortOrder) {}

    public record ConsultationOptionRequest(String type, String name) {}
}
