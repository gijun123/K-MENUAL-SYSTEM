-- 로컬 상담 추천 및 페이지 이동 테스트용 가상 상담 20건을 추가합니다.
-- Flyway 마이그레이션과 분리하며 실제 운영 DB에는 실행하지 않습니다.
-- 기존 상담의 수정·삭제 없이 같은 제목의 테스트 상담은 다시 추가하지 않습니다.
SET NAMES utf8mb4;
START TRANSACTION;

INSERT INTO consultations (
    title, author_id, created_at, school_name, requester_category, requester_name,
    contact_phone, os_name, business_name, inquiry_type, inquiry_content, action_content
)
WITH sample_rows AS (
    SELECT 1 AS n, '크롬북 와이파이 연결 불가' AS topic, '크롬' AS os_name, 'S/W' AS inquiry_type,
           '크롬북에서 학교 와이파이 연결 시 연결할 수 없다는 메시지가 반복됩니다.' AS inquiry_content,
           '무선 네트워크 목록을 확인하고 기존 연결을 해제한 뒤 다시 연결하도록 안내.' AS action_content
    UNION ALL SELECT 2, '크롬북 와이파이 인증 실패', '크롬', 'S/W',
           '크롬북 와이파이 연결 과정에서 인증 실패 메시지가 표시됩니다.',
           '학교 네트워크 담당자에게 인증 정보와 계정 권한 확인을 요청하도록 안내.'
    UNION ALL SELECT 3, '태블릿 와이파이 자동 연결 안 됨', '안드로이드', '기기점검',
           '갤럭시탭을 재시작한 후 학교 와이파이가 자동으로 연결되지 않습니다.',
           '저장된 네트워크 및 자동 연결 설정 확인 후 테스트 진행.'
    UNION ALL SELECT 4, '아이패드 와이파이 목록 미표시', '아이패드', '기기점검',
           '아이패드에서 와이파이 설정을 열면 주변 네트워크 목록이 나타나지 않습니다.',
           '비행기 모드 및 와이파이 설정을 확인하고 기기 재시작 후 증상 재확인.'
    UNION ALL SELECT 5, '웨일북 와이파이 연결 끊김', '웨일', 'S/W',
           '웨일북 수업 중 와이파이 연결이 몇 분마다 끊어지는 문제가 발생합니다.',
           '같은 장소에서 다른 기기와 연결 상태를 비교하고 네트워크 담당자에게 점검 요청.'
    UNION ALL SELECT 6, '윈도우 와이파이 연결 후 인터넷 불가', '윈도우', 'S/W',
           '윈도우 기기는 와이파이에 연결되지만 웹페이지가 열리지 않습니다.',
           '네트워크 상태와 다른 기기의 인터넷 연결 여부를 비교하여 원인 범위 확인.'
    UNION ALL SELECT 7, '크롬북 와이파이 비밀번호 변경', '크롬', 'S/W',
           '학교 와이파이 비밀번호가 변경된 뒤 크롬북이 연결되지 않습니다.',
           '학교에서 확인한 최신 인증 정보로 저장된 네트워크를 다시 설정하도록 안내.'
    UNION ALL SELECT 8, '갤럭시탭 와이파이 신호 약함', '안드로이드', '기기점검',
           '교실에서 갤럭시탭 와이파이 신호가 약하고 영상 재생이 자주 멈춥니다.',
           '다른 교실과 공유기 인근에서 연결 상태를 확인하고 학교 네트워크 점검 요청.'
    UNION ALL SELECT 9, '아이패드 와이파이 연결 대기', '아이패드', 'S/W',
           '아이패드에서 와이파이 연결을 선택하면 연결 대기 상태가 유지됩니다.',
           '기기 재시작 및 네트워크 재선택 후 상태 확인. 지속 시 관리자에게 문의하도록 안내.'
    UNION ALL SELECT 10, '크롬북 업데이트 후 와이파이 오류', '크롬', 'S/W',
           'ChromeOS 업데이트 후 기존 학교 와이파이 연결이 실패합니다.',
           '업데이트 버전 및 적용된 네트워크 정책을 확인하도록 안내.'
    UNION ALL SELECT 11, '웨일북 와이파이 설정 잠김', '웨일', '디벗관리시스템',
           '웨일북 와이파이 설정을 변경하려고 하면 관리자 정책 알림이 표시됩니다.',
           '학교 관리자가 적용한 네트워크 정책 여부를 확인하고 담당자에게 문의하도록 안내.'
    UNION ALL SELECT 12, '크롬북 와이파이 로그인 화면 연결', '크롬', 'S/W',
           '크롬북 로그인 화면에서 와이파이 연결에 실패하여 학교 계정으로 로그인할 수 없습니다.',
           '로그인 화면의 네트워크 상태를 확인하고 학교 관리자에게 연결 정책 점검 요청.'
    UNION ALL SELECT 13, '크롬북 계정 로그인 오류', '크롬', 'S/W',
           '크롬북에서 학교 계정으로 로그인할 때 계정 확인 메시지가 반복됩니다.',
           '학교 계정 활성화 상태와 입력 정보를 확인하도록 안내.'
    UNION ALL SELECT 14, '크롬북 초기화 절차 문의', '크롬', '초기화',
           '기기 반납 전 크롬북 초기화 및 학교 관리 상태 확인 절차를 문의했습니다.',
           '데이터 백업과 학교 관리자 승인 여부를 먼저 확인하고 공식 초기화 절차를 안내.'
    UNION ALL SELECT 15, '갤럭시탭 부팅 지연', '안드로이드', '기기점검',
           '갤럭시탭 전원을 켜면 태블릿을 시작하는 중이라는 화면이 계속 표시됩니다.',
           '충분한 충전 여부와 재시작 후 상태를 확인하고 증상 지속 시 점검 접수 안내.'
    UNION ALL SELECT 16, '안드로이드 클립보드 정책 제한', '안드로이드', '디벗관리시스템',
           '갤럭시탭에서 보안 정책으로 인해 복사한 텍스트를 붙여넣을 수 없습니다.',
           '기기에 적용된 관리 정책 여부를 학교 관리자에게 확인 요청.'
    UNION ALL SELECT 17, '아이패드 충전 상태 이상', '아이패드', '기기점검',
           '아이패드 충전기를 연결해도 충전 표시가 나타나지 않는다고 문의했습니다.',
           '정상적인 충전기 및 케이블로 비교 점검하고 이상이 지속되면 수리 접수 안내.'
    UNION ALL SELECT 18, '디벗 기기 수거 일정 문의', '안드로이드', '기기수거',
           '학교에서 양품화 대상 디벗 기기의 수거 일정과 준비 항목을 문의했습니다.',
           '담당자가 확정한 수거 일정과 대상 목록을 확인하고 준비 사항 전달.'
    UNION ALL SELECT 19, '웨일북 화면 파손 수리 문의', '웨일', '수리/비용',
           '웨일북 액정 파손으로 수리 접수 방법과 예상 비용을 문의했습니다.',
           '기기 상태 확인 후 공식 수리 접수 및 견적 확인 절차 안내.'
    UNION ALL SELECT 20, '윈도우 양품화 진행 상태 문의', '윈도우', '양품화진행',
           '학교에서 접수한 윈도우 기기의 양품화 진행 현황을 문의했습니다.',
           '접수 번호로 점검 처리 상태를 확인하도록 안내.'
), active_accounts AS (
    SELECT MIN(id) AS id FROM users WHERE is_active = TRUE
)
SELECT CONCAT('[추천테스트] ', LPAD(s.n, 2, '0'), ' · ', s.topic),
       a.id,
       DATE_SUB(UTC_TIMESTAMP() + INTERVAL 9 HOUR, INTERVAL s.n HOUR),
       CONCAT('[테스트] 가상학교 ', LPAD(MOD(s.n - 1, 5) + 1, 2, '0')),
       ELT(MOD(s.n - 1, 4) + 1, '학교', '학부모', '학생', '튜터'),
       CONCAT('가상 문의자 ', LPAD(s.n, 2, '0')),
       '000-0000-0000', s.os_name, '2027학년도 디벗 양품화 사업', s.inquiry_type,
       s.inquiry_content, s.action_content
FROM sample_rows s
CROSS JOIN active_accounts a
WHERE a.id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM consultations c
      WHERE c.title = CONCAT('[추천테스트] ', LPAD(s.n, 2, '0'), ' · ', s.topic)
  )
ORDER BY s.n;

SELECT ROW_COUNT() AS inserted_rows;
COMMIT;

-- 20건 및 와이파이 관련 12건이 존재하는지 확인합니다.
SELECT COUNT(*) AS sample_count,
       SUM(inquiry_content LIKE '%와이파이%') AS wifi_sample_count
FROM consultations
WHERE title LIKE '[추천테스트] %';
