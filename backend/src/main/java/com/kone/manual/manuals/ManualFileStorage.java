package com.kone.manual.manuals;

import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/** 매뉴얼 파일 저장소의 공통 작업을 정의합니다. */
public interface ManualFileStorage {
    String store(int manualId, int versionNumber, MultipartFile file) throws IOException;

    Resource load(String storageKey) throws IOException;

    void delete(String storageKey) throws IOException;
}
