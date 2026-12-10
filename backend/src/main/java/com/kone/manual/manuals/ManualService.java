package com.kone.manual.manuals;

import com.kone.manual.manuals.ManualDtos.ManualDetail;
import com.kone.manual.manuals.ManualDtos.ManualFile;
import com.kone.manual.manuals.ManualDtos.ManualListItem;
import com.kone.manual.manuals.ManualDtos.ManualVersionItem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** 매뉴얼 메타데이터와 PDF 파일의 조회·등록·개정을 처리합니다. */
@Service
public class ManualService {
    private static final int PAGE_SIZE = 10;
    private static final String PDF_CONTENT_TYPE = "application/pdf";
    private static final byte[] PDF_HEADER = "%PDF-".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

    private final JdbcTemplate jdbcTemplate;
    private final ManualFileStorage fileStorage;
    private final ManualSearchService manualSearchService;
    private final boolean writeEnabled;
    private final long maxFileSizeBytes;

    public ManualService(
            JdbcTemplate jdbcTemplate,
            ManualFileStorage fileStorage,
            ManualSearchService manualSearchService,
            @Value("${kmanual.manuals.write-enabled:false}") boolean writeEnabled,
            @Value("${kmanual.manuals.max-file-size-bytes:31457280}") long maxFileSizeBytes
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.fileStorage = fileStorage;
        this.manualSearchService = manualSearchService;
        this.writeEnabled = writeEnabled;
        this.maxFileSizeBytes = maxFileSizeBytes;
    }

    public List<ManualListItem> list(String query) {
        String normalizedQuery = query == null ? "" : query.trim();
        String searchPattern = "%" + normalizedQuery + "%";
        String sql = """
                SELECT m.id, m.title, m.created_at,
                       v.id AS latest_version_id,
                       v.version_number AS latest_version_number,
                       v.original_file_name AS latest_file_name
                FROM manuals m
                LEFT JOIN manual_versions v
                  ON v.manual_id = m.id
                 AND v.storage_key IS NOT NULL
                 AND v.version_number = (
                     SELECT MAX(v2.version_number)
                     FROM manual_versions v2
                     WHERE v2.manual_id = m.id AND v2.storage_key IS NOT NULL
                 )
                WHERE m.deleted_at IS NULL
                  AND (? = '' OR m.title LIKE ? OR COALESCE(v.original_file_name, '') LIKE ?)
                ORDER BY m.created_at DESC, m.id DESC
                """;

        return jdbcTemplate.query(sql, (resultSet, rowNumber) -> new ManualListItem(
                resultSet.getInt("id"),
                resultSet.getString("title"),
                toLocalDateTime(resultSet.getTimestamp("created_at")),
                toInteger(resultSet.getObject("latest_version_id")),
                toInteger(resultSet.getObject("latest_version_number")),
                resultSet.getString("latest_file_name")
        ), normalizedQuery, searchPattern, searchPattern);
    }

    public ManualPage page(String query, int requestedPage) {
        if (requestedPage < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "페이지는 1 이상이어야 합니다.");
        }
        String normalizedQuery = query == null ? "" : query.trim();
        String pattern = "%" + normalizedQuery + "%";
        String where = "FROM manuals m LEFT JOIN manual_versions v "
                + "ON v.manual_id = m.id AND v.storage_key IS NOT NULL "
                + "AND v.version_number = (SELECT MAX(v2.version_number) FROM manual_versions v2 "
                + "WHERE v2.manual_id = m.id AND v2.storage_key IS NOT NULL) "
                + "WHERE m.deleted_at IS NULL AND (? = '' OR CAST(m.id AS CHAR) LIKE ? "
                + "OR m.title LIKE ? OR COALESCE(v.original_file_name, '') LIKE ? "
                + "OR DATE_FORMAT(m.created_at, '%Y-%m-%d') LIKE ?)";
        long total = Objects.requireNonNullElse(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) " + where, Long.class, normalizedQuery, pattern, pattern, pattern, pattern), 0L);
        int totalPages = (int) ((total + PAGE_SIZE - 1) / PAGE_SIZE);
        if (totalPages == 0) return new ManualPage(List.of(), 1, 0, 0);

        int currentPage = Math.min(requestedPage, totalPages);
        long offset = (long) (currentPage - 1) * PAGE_SIZE;
        String select = "SELECT m.id, m.title, m.created_at, v.id AS latest_version_id, "
                + "v.version_number AS latest_version_number, v.original_file_name AS latest_file_name "
                + where + " ORDER BY m.created_at DESC, m.id DESC LIMIT ? OFFSET ?";
        List<ManualListItem> items = jdbcTemplate.query(select, (resultSet, rowNumber) -> new ManualListItem(
                resultSet.getInt("id"), resultSet.getString("title"),
                toLocalDateTime(resultSet.getTimestamp("created_at")),
                toInteger(resultSet.getObject("latest_version_id")),
                toInteger(resultSet.getObject("latest_version_number")),
                resultSet.getString("latest_file_name")
        ), normalizedQuery, pattern, pattern, pattern, pattern, PAGE_SIZE, offset);
        return new ManualPage(items, currentPage, totalPages, total);
    }

    public record ManualPage(List<ManualListItem> items, int page, int totalPages, long total) {}

    public ManualDetail getManual(int manualId) {
        List<ManualDetail> manuals = jdbcTemplate.query("""
                SELECT id, title, created_at
                FROM manuals
                WHERE id = ? AND deleted_at IS NULL
                """, (resultSet, rowNumber) -> new ManualDetail(
                resultSet.getInt("id"),
                resultSet.getString("title"),
                toLocalDateTime(resultSet.getTimestamp("created_at")),
                List.of()
        ), manualId);

        if (manuals.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "매뉴얼을 찾을 수 없습니다.");
        }

        List<ManualVersionItem> versions = jdbcTemplate.query("""
                SELECT id, version_number, original_file_name, file_size_bytes, created_at
                FROM manual_versions
                WHERE manual_id = ? AND storage_key IS NOT NULL
                ORDER BY version_number DESC
                """, (resultSet, rowNumber) -> new ManualVersionItem(
                resultSet.getInt("id"),
                resultSet.getInt("version_number"),
                resultSet.getString("original_file_name"),
                resultSet.getLong("file_size_bytes"),
                toLocalDateTime(resultSet.getTimestamp("created_at"))
        ), manualId);

        ManualDetail manual = manuals.getFirst();
        return new ManualDetail(manual.id(), manual.title(), manual.registeredAt(), versions);
    }

    public Resource getVersionFile(int manualId, int versionId) {
        List<String> storageKeys = jdbcTemplate.query("""
                SELECT storage_key
                FROM manual_versions
                WHERE manual_id = ? AND id = ? AND storage_key IS NOT NULL
                """, (resultSet, rowNumber) -> resultSet.getString("storage_key"), manualId, versionId);

        if (storageKeys.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "매뉴얼 파일을 찾을 수 없습니다.");
        }

        try {
            return fileStorage.load(storageKeys.getFirst());
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "매뉴얼 파일을 찾을 수 없습니다.", exception);
        }
    }

    public String getVersionFileName(int manualId, int versionId) {
        List<String> fileNames = jdbcTemplate.query("""
                SELECT original_file_name
                FROM manual_versions
                WHERE manual_id = ? AND id = ? AND storage_key IS NOT NULL
                """, (resultSet, rowNumber) -> resultSet.getString("original_file_name"), manualId, versionId);

        if (fileNames.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "매뉴얼 파일을 찾을 수 없습니다.");
        }
        return fileNames.getFirst();
    }

    @Transactional
    public ManualDetail createManual(String title, MultipartFile file) {
        ensureWritesEnabled();
        String normalizedTitle = validateTitle(title);
        String originalFileName = validatePdf(file);
        int manualId = insertManual(normalizedTitle);
        String storageKey = storeFile(manualId, 1, file);

        try {
            manualSearchService.indexPdf(storageKey);
            jdbcTemplate.update("""
                    INSERT INTO manual_versions
                        (manual_id, version_number, original_file_name, storage_key, file_size_bytes, content_type)
                    VALUES (?, 1, ?, ?, ?, ?)
                    """, manualId, originalFileName, storageKey, file.getSize(), PDF_CONTENT_TYPE);
        } catch (RuntimeException exception) {
            deleteStoredFile(storageKey);
            throw exception;
        }

        return getManual(manualId);
    }

    @Transactional
    public ManualDetail addVersion(int manualId, MultipartFile file) {
        ensureWritesEnabled();
        lockActiveManual(manualId);
        String originalFileName = validatePdf(file);
        int nextVersionNumber = nextVersionNumber(manualId);
        String storageKey = storeFile(manualId, nextVersionNumber, file);

        try {
            manualSearchService.indexPdf(storageKey);
            jdbcTemplate.update("""
                    INSERT INTO manual_versions
                        (manual_id, version_number, original_file_name, storage_key, file_size_bytes, content_type)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, manualId, nextVersionNumber, originalFileName, storageKey,
                    file.getSize(), PDF_CONTENT_TYPE);
        } catch (RuntimeException exception) {
            deleteStoredFile(storageKey);
            throw exception;
        }

        return getManual(manualId);
    }

    @Transactional
    public void mergeVersion(int manualId, int sourceManualId, int sourceVersionId) {
        ensureWritesEnabled();
        if (manualId == sourceManualId) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "다른 매뉴얼을 선택하세요.");
        }

        // 두 매뉴얼을 같은 순서로 잠가 동시 개정과 중복 합치기를 막습니다.
        lockActiveManual(Math.min(manualId, sourceManualId));
        lockActiveManual(Math.max(manualId, sourceManualId));
        ManualDetail source = getManual(sourceManualId);
        if (source.versions().isEmpty() || source.versions().getFirst().id() != sourceVersionId) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "원본의 최신 버전이 바뀌었습니다. 다시 검색해 주세요.");
        }
        getVersionFile(sourceManualId, sourceVersionId);

        // 원본 버전과 저장 키를 보존해 기존 PDF 참조를 계속 사용할 수 있게 합니다.
        jdbcTemplate.update("""
                INSERT INTO manual_versions
                    (manual_id, version_number, original_file_name, storage_key, file_size_bytes, content_type)
                SELECT ?, ?, original_file_name, storage_key, file_size_bytes, content_type
                FROM manual_versions
                WHERE id = ? AND manual_id = ?
                """, manualId, nextVersionNumber(manualId), sourceVersionId, sourceManualId);
        deleteManual(sourceManualId);
    }

    @Transactional
    public void deleteManual(int manualId) {
        ensureWritesEnabled();
        int updated = jdbcTemplate.update("""
                UPDATE manuals
                SET deleted_at = CURRENT_TIMESTAMP
                WHERE id = ? AND deleted_at IS NULL
                """, manualId);
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "매뉴얼을 찾을 수 없습니다.");
        }
    }

    public boolean canManage() {
        return writeEnabled;
    }

    private int insertManual(String title) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO manuals (title) VALUES (?)", Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, title);
            return statement;
        }, keyHolder);

        Number generatedId = keyHolder.getKey();
        if (generatedId == null) {
            throw new IllegalStateException("매뉴얼 ID를 생성하지 못했습니다.");
        }
        return generatedId.intValue();
    }

    private void lockActiveManual(int manualId) {
        List<Integer> ids = jdbcTemplate.queryForList("""
                SELECT id
                FROM manuals
                WHERE id = ? AND deleted_at IS NULL
                FOR UPDATE
                """, Integer.class, manualId);
        if (ids.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "매뉴얼을 찾을 수 없습니다.");
        }
    }

    private int nextVersionNumber(int manualId) {
        Integer latestVersionNumber = jdbcTemplate.queryForObject("""
                SELECT COALESCE(MAX(version_number), 0)
                FROM manual_versions
                WHERE manual_id = ?
                """, Integer.class, manualId);
        return Objects.requireNonNullElse(latestVersionNumber, 0) + 1;
    }

    private void ensureWritesEnabled() {
        if (!writeEnabled) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "로컬 매뉴얼 업로드를 사용하려면 MANUAL_WRITE_ENABLED=true로 설정하세요.");
        }
    }

    private String validateTitle(String title) {
        String normalized = title == null ? "" : title.trim();
        if (normalized.isEmpty() || normalized.length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "매뉴얼 제목은 1~200자로 입력하세요.");
        }
        return normalized;
    }

    private String validatePdf(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PDF 파일을 선택하세요.");
        }
        if (file.getSize() > maxFileSizeBytes) {
            long maxSizeMiB = (maxFileSizeBytes + 1_048_575) / 1_048_576;
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "PDF 파일은 최대 %dMB까지 등록할 수 있습니다.".formatted(maxSizeMiB));
        }

        String originalFileName = normalizeFileName(file.getOriginalFilename());
        if (!originalFileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PDF 파일만 등록할 수 있습니다.");
        }

        try (var inputStream = file.getInputStream()) {
            byte[] header = inputStream.readNBytes(PDF_HEADER.length);
            if (!java.util.Arrays.equals(header, PDF_HEADER)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "올바른 PDF 파일이 아닙니다.");
            }
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PDF 파일을 읽지 못했습니다.", exception);
        }
        return originalFileName;
    }

    private String normalizeFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "파일명을 확인할 수 없습니다.");
        }
        String normalized = fileName.replace('\\', '/');
        String baseName = normalized.substring(normalized.lastIndexOf('/') + 1).trim();
        if (baseName.isEmpty() || baseName.length() > 255 || baseName.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "올바른 PDF 파일명이 아닙니다.");
        }
        return baseName;
    }

    private String storeFile(int manualId, int versionNumber, MultipartFile file) {
        try {
            return fileStorage.store(manualId, versionNumber, file);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "PDF 파일을 저장하지 못했습니다.", exception);
        }
    }

    private void deleteStoredFile(String storageKey) {
        try {
            fileStorage.delete(storageKey);
        } catch (IOException ignored) {
            // DB 쓰기가 실패했더라도 저장소 정리 실패가 원래 오류를 가리지 않게 합니다.
        }
    }

    private static LocalDateTime toLocalDateTime(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toLocalDateTime();
    }

    private static Integer toInteger(Object value) {
        return value == null ? null : ((Number) value).intValue();
    }
}
