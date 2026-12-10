package com.kone.manual.manuals;

import org.springframework.core.io.Resource;

import java.time.LocalDateTime;
import java.util.List;

/** 매뉴얼 조회·등록 API가 사용하는 응답 자료형을 정의합니다. */
public final class ManualDtos {
    private ManualDtos() {
    }

    public record ManualListItem(
            int id,
            String title,
            LocalDateTime registeredAt,
            Integer latestVersionId,
            Integer latestVersionNumber,
            String latestFileName
    ) {
    }

    public record ManualVersionItem(
            int id,
            int versionNumber,
            String originalFileName,
            long fileSizeBytes,
            LocalDateTime registeredAt
    ) {
    }

    public record ManualDetail(
            int id,
            String title,
            LocalDateTime registeredAt,
            List<ManualVersionItem> versions
    ) {
    }

    public record ManualFile(Resource resource, String originalFileName) {
    }

    public record ManualCapabilities(boolean canManage) {
    }

    public record ManualPageSearchResult(
            int manualId,
            String title,
            int versionId,
            int versionNumber,
            int pageNumber,
            int relevancePercent,
            String excerpt
    ) {
    }

    public record ManualSearchPage(
            List<ManualPageSearchResult> items,
            int page,
            int totalPages,
            long total
    ) {
    }
}
