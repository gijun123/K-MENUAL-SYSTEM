-- 사용자별 다중 로그인 세션을 따로 추적해 브라우저 종료·세션 만료를 정리합니다.
CREATE TABLE user_sessions (
    session_id VARCHAR(128) NOT NULL,
    user_id INT NOT NULL,
    last_seen_at DATETIME NOT NULL,
    PRIMARY KEY (session_id),
    KEY idx_user_sessions_user_seen (user_id, last_seen_at),
    CONSTRAINT fk_user_sessions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB;
