-- 사용하지 않는 상담-매뉴얼 연결을 제거하고 추천 열람·피드백을 기록합니다.
DROP TABLE IF EXISTS consultation_manuals;

-- 추천 항목을 연 횟수를 개별 이벤트로 기록합니다.
CREATE TABLE recommendation_views (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id INT NOT NULL,
    target_type ENUM('MANUAL', 'CONSULTATION') NOT NULL,
    target_id INT NOT NULL,
    viewed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_recommendation_views_target (target_type, target_id, viewed_at),
    KEY idx_recommendation_views_user (user_id, viewed_at),
    CONSTRAINT fk_recommendation_views_user
        FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB;

-- 사용자별 추천 항목 평가는 한 건만 유지하고 재평가 시 현재 선택으로 갱신합니다.
CREATE TABLE recommendation_feedback (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id INT NOT NULL,
    target_type ENUM('MANUAL', 'CONSULTATION') NOT NULL,
    target_id INT NOT NULL,
    feedback ENUM('LIKE', 'DISLIKE') NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_recommendation_feedback_user_target (user_id, target_type, target_id),
    KEY idx_recommendation_feedback_target (target_type, target_id, feedback),
    CONSTRAINT fk_recommendation_feedback_user
        FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB;
