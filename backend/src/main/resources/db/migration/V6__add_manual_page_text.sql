-- PDF 페이지 텍스트를 검색할 수 있도록 버전 파일별 페이지 색인을 저장합니다.
CREATE TABLE manual_page_text (
    storage_key VARCHAR(512) NOT NULL,
    page_number INT NOT NULL,
    page_text MEDIUMTEXT NOT NULL,
    PRIMARY KEY (storage_key, page_number)
) ENGINE=InnoDB;
