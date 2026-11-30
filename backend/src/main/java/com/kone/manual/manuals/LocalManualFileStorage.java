package com.kone.manual.manuals;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** 개발용 PDF를 저장소 루트의 로컬 데이터 폴더에 저장합니다. */
@Component
public class LocalManualFileStorage implements ManualFileStorage {
    private final Path storageRoot;

    public LocalManualFileStorage(
            @Value("${kmanual.manuals.storage-directory}") String storageDirectory
    ) {
        this.storageRoot = Path.of(storageDirectory).toAbsolutePath().normalize();
    }

    @Override
    public String store(int manualId, int versionNumber, MultipartFile file) throws IOException {
        String storageKey = "manuals/%d/%d/%s.pdf".formatted(manualId, versionNumber, UUID.randomUUID());
        Path destination = resolve(storageKey);
        Files.createDirectories(destination.getParent());
        try (var inputStream = file.getInputStream()) {
            Files.copy(inputStream, destination);
        }
        return storageKey;
    }

    @Override
    public Resource load(String storageKey) throws IOException {
        Path file = resolve(storageKey);
        if (!Files.isRegularFile(file)) {
            throw new IOException("매뉴얼 PDF 파일을 찾을 수 없습니다.");
        }
        return new FileSystemResource(file);
    }

    @Override
    public void delete(String storageKey) throws IOException {
        Files.deleteIfExists(resolve(storageKey));
    }

    private Path resolve(String storageKey) throws IOException {
        Path resolved = storageRoot.resolve(storageKey).normalize();
        if (!resolved.startsWith(storageRoot)) {
            throw new IOException("올바르지 않은 파일 저장 키입니다.");
        }
        return resolved;
    }
}
