package com.kone.manual.manuals;

import com.kone.manual.manuals.ManualDtos.ManualCapabilities;
import com.kone.manual.manuals.ManualDtos.ManualDetail;
import com.kone.manual.manuals.ManualDtos.ManualFile;
import com.kone.manual.manuals.ManualDtos.ManualListItem;
import com.kone.manual.manuals.ManualDtos.ManualSearchPage;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** 매뉴얼 목록·상세·PDF·로컬 등록 API를 제공합니다. */
@RestController
@RequestMapping("/api/manuals")
public class ManualController {
    private final ManualService manualService;
    private final ManualSearchService manualSearchService;

    public ManualController(ManualService manualService, ManualSearchService manualSearchService) {
        this.manualService = manualService;
        this.manualSearchService = manualSearchService;
    }

    @GetMapping
    public List<ManualListItem> list(@RequestParam(required = false) String q) {
        return manualService.list(q);
    }

    @GetMapping("/page")
    public ManualService.ManualPage page(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") int page
    ) {
        return manualService.page(q, page);
    }

    @GetMapping("/search")
    public ManualSearchPage search(
            @RequestParam String q,
            @RequestParam(defaultValue = "1") int page
    ) {
        return manualSearchService.search(q, page);
    }

    @GetMapping("/capabilities")
    public ManualCapabilities capabilities(HttpServletRequest request) {
        return new ManualCapabilities(request.isUserInRole("ADMIN"));
    }

    @GetMapping("/{manualId}")
    public ManualDetail detail(@PathVariable int manualId) {
        return manualService.getManual(manualId);
    }

    @GetMapping("/{manualId}/versions/{versionId}/file")
    public ResponseEntity<Resource> file(
            @PathVariable int manualId,
            @PathVariable int versionId
    ) {
        Resource file = manualService.getVersionFile(manualId, versionId);
        String fileName = manualService.getVersionFileName(manualId, versionId);

        HttpHeaders headers = new HttpHeaders();
        // 인증된 PDF를 같은 출처의 상세 화면에서 열 수 있도록 합니다.
        headers.set("X-Frame-Options", "SAMEORIGIN");
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.inline()
                .filename(fileName, StandardCharsets.UTF_8)
                .build());

        return ResponseEntity.ok()
                .headers(headers)
                .body(file);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ManualDetail> create(
            @RequestParam String title,
            @RequestParam MultipartFile file
    ) {
        ManualDetail created = manualService.createManual(title, file);
        return ResponseEntity.status(201).body(created);
    }

    @PostMapping(value = "/{manualId}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ManualDetail addVersion(
            @PathVariable int manualId,
            @RequestParam MultipartFile file
    ) {
        return manualService.addVersion(manualId, file);
    }

    @DeleteMapping("/{manualId}")
    public ResponseEntity<Void> delete(@PathVariable int manualId) {
        manualService.deleteManual(manualId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{manualId}/versions/merge")
    public ResponseEntity<ProblemDetail> mergeVersion(
            @PathVariable int manualId,
            @RequestParam int sourceManualId,
            @RequestParam int sourceVersionId
    ) {
        try {
            manualService.mergeVersion(manualId, sourceManualId, sourceVersionId);
            return ResponseEntity.noContent().build();
        } catch (ResponseStatusException exception) {
            // 합치기 실패 시 파일 누락과 매뉴얼 누락을 화면에서 구분할 수 있게 합니다.
            return ResponseEntity.of(exception.getBody()).build();
        }
    }
}
