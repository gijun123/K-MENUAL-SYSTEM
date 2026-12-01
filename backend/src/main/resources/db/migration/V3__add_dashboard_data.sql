-- 이 파일은 대시보드 스키마와 로컬 테스트용 더미 데이터를 정의합니다.
-- [샘플] 접두사로 삽입되는 상담·공지 행은 가상 데이터이며 운영 기록은 아닙니다.
-- 더미 행은 DASHBOARD_SAMPLE_DATA=true로 처음 적용할 때만 추가합니다.

-- 대시보드에 필요한 상담 시각·문의 유형과 사용자 표시 상태를 추가합니다.
ALTER TABLE consultations
    ADD COLUMN created_at DATETIME NULL,
    ADD COLUMN inquiry_type VARCHAR(100) NULL;

-- 기존 상담 시각은 비워 두고 새 상담은 대시보드 집계 기준인 한국 시각으로 저장합니다.
ALTER TABLE consultations
    ALTER COLUMN created_at SET DEFAULT (UTC_TIMESTAMP() + INTERVAL 9 HOUR),
    ADD KEY idx_consultations_created_at (created_at);

ALTER TABLE users
    ADD COLUMN activity_status VARCHAR(20) NOT NULL DEFAULT 'OFFLINE';

-- 대시보드에서 조회할 공지의 제목, 본문, 작성자와 등록 시각을 저장합니다.
CREATE TABLE notice (
    id INT NOT NULL AUTO_INCREMENT,
    title VARCHAR(150) NOT NULL,
    content TEXT NOT NULL,
    author_id INT NULL,
    created_at DATETIME NOT NULL DEFAULT (UTC_TIMESTAMP() + INTERVAL 9 HOUR),
    PRIMARY KEY (id),
    KEY idx_notice_created_at (created_at, id),
    CONSTRAINT fk_notice_author FOREIGN KEY (author_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB;

-- 아래 상담 INSERT는 로컬 대시보드 테스트용 더미 행만 추가합니다.
INSERT INTO consultations (title, author_id, created_at, inquiry_type)
WITH RECURSIVE sequence_numbers AS (
    SELECT 0 AS n
    UNION ALL
    SELECT n + 1 FROM sequence_numbers WHERE n < 23
),
seed_clock AS (
    SELECT UTC_TIMESTAMP() + INTERVAL 9 HOUR AS seoul_now
),
active_accounts AS (
    SELECT id, ROW_NUMBER() OVER (ORDER BY id) AS account_index,
           COUNT(*) OVER () AS account_count
    FROM users
    WHERE is_active = TRUE
),
sample_rows AS (
    SELECT days.n AS days_ago,
           slots.n AS slot,
           MOD(days.n * 3 + slots.n, 15) + 1 AS scenario,
           TIMESTAMP(
               DATE_SUB(DATE(seed_clock.seoul_now), INTERVAL days.n DAY),
               MAKETIME(8 + MOD(slots.n * 7 + days.n * 3, 11),
                        MOD(slots.n * 13 + days.n * 5, 60), 0)
           ) AS registered_at,
           seed_clock.seoul_now
    FROM sequence_numbers days
    CROSS JOIN sequence_numbers slots
    CROSS JOIN seed_clock
    WHERE days.n < 14
      AND slots.n < CASE WHEN days.n = 0 THEN 24 ELSE 7 + MOD(days.n * 7, 16) END
      AND '${dashboardSampleData}' = 'true'
)
SELECT CONCAT('[샘플] ', ELT(samples.scenario,
               '계정 잠금 해제 문의', '비밀번호 초기화 문의', '첫 로그인 방법 문의',
               '기기 전원이 켜지지 않음', '화면 표시 이상 점검', '배터리 충전 상태 점검',
               '무선 네트워크 연결 문의', '기기 연결 재설정 문의', '인쇄 연결 오류 문의',
               '초기 설정 절차 문의', '알림 설정 변경 문의', '업데이트 후 설정 복구 문의',
               '장비 교체 가능 여부 문의', '장비 반납 일정 확인', '점검 접수 절차 문의')),
       accounts.id,
       samples.registered_at,
       CASE
           WHEN samples.scenario <= 3 THEN '계정'
           WHEN samples.scenario <= 6 THEN '기기 점검'
           WHEN samples.scenario <= 9 THEN '연결'
           WHEN samples.scenario <= 12 THEN '설정'
           ELSE '기타'
       END
FROM sample_rows samples
JOIN active_accounts accounts ON accounts.account_index =
    MOD(samples.days_ago + samples.slot, accounts.account_count) + 1
WHERE samples.registered_at <= samples.seoul_now
ORDER BY samples.registered_at, samples.slot;

-- 아래 공지 INSERT는 로컬 테스트용 더미 행 한 건만 추가합니다.
INSERT INTO notice (title, content, author_id)
SELECT '[샘플] 상담 기록 작성 안내',
       '상담 이력에는 문의 유형과 처리 결과를 간단히 남겨 주세요. 이 공지는 대시보드 테스트용입니다.',
       id
FROM users
WHERE is_active = TRUE
  AND role = 'ADMIN'
  AND '${dashboardSampleData}' = 'true'
ORDER BY id
LIMIT 1;
