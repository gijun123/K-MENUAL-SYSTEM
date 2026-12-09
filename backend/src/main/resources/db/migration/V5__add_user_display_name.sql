-- 관리자 계정 목록에 표시할 사용자 이름을 추가합니다.
ALTER TABLE users ADD COLUMN display_name VARCHAR(100) NULL;
