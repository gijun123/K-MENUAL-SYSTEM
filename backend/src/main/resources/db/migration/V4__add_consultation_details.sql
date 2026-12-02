-- 상담 목록과 상세 화면에 필요한 상담 요청 정보를 추가합니다.
ALTER TABLE consultations
    ADD COLUMN school_name VARCHAR(150) NULL,
    ADD COLUMN requester_category VARCHAR(20) NULL,
    ADD COLUMN requester_name VARCHAR(100) NULL,
    ADD COLUMN contact_phone VARCHAR(30) NULL,
    ADD COLUMN os_name VARCHAR(30) NULL,
    ADD COLUMN business_name VARCHAR(150) NULL,
    ADD COLUMN inquiry_content TEXT NULL,
    ADD COLUMN action_content TEXT NULL,
    ADD KEY idx_consultations_school_name (school_name);

-- 선택 항목을 추가해도 상담 테이블 구조를 다시 바꾸지 않도록 사업명과 문의유형을 관리합니다.
CREATE TABLE consultation_options (
    id INT NOT NULL AUTO_INCREMENT,
    option_type VARCHAR(30) NOT NULL,
    option_name VARCHAR(100) NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    UNIQUE KEY uk_consultation_options_type_name (option_type, option_name),
    KEY idx_consultation_options_type_active_order (option_type, is_active, sort_order, id)
) ENGINE=InnoDB;

INSERT INTO consultation_options (option_type, option_name, sort_order) VALUES
    ('BUSINESS', '2027학년도 디벗 양품화 사업', 1),
    ('INQUIRY_TYPE', '디벗관리시스템', 1),
    ('INQUIRY_TYPE', '기기수거', 2),
    ('INQUIRY_TYPE', 'S/W', 3),
    ('INQUIRY_TYPE', '기타', 4),
    ('INQUIRY_TYPE', '기기점검', 5),
    ('INQUIRY_TYPE', '수리/비용', 6),
    ('INQUIRY_TYPE', '양품화진행', 7),
    ('INQUIRY_TYPE', '초기화', 8);
