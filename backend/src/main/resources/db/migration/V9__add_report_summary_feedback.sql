-- 보고서별 최종 문장 상태를 기록하고 같은 보고서의 재출력은 갱신합니다.
CREATE TABLE report_summary_feedback (
    id BIGINT NOT NULL AUTO_INCREMENT,
    report_id CHAR(36) NOT NULL,
    candidate_hash CHAR(64) NOT NULL,
    candidate_kind VARCHAR(40) NOT NULL,
    user_id INT NOT NULL,
    excluded BOOLEAN NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_report_feedback_candidate (report_id, candidate_hash),
    KEY idx_report_feedback_kind (candidate_kind, excluded),
    CONSTRAINT fk_report_feedback_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB;
