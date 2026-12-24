-- 概念知识学习/回顾状态：记录每个用户在每个知识点的最近学习日期、
-- 艾宾浩斯复习阶段与下次复习日期，用于「今日学习」页推送回顾。
CREATE TABLE concept_study_state (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    concept_node_id BIGINT NOT NULL,
    first_studied_on DATE NOT NULL,
    last_studied_on DATE NOT NULL,
    review_stage INT NOT NULL DEFAULT 0,
    next_review_on DATE NOT NULL,
    review_count INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_concept_study_state_user_node (user_id, concept_node_id),
    KEY idx_concept_study_state_user_due (user_id, next_review_on),
    CONSTRAINT fk_concept_study_state_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT fk_concept_study_state_node FOREIGN KEY (concept_node_id)
        REFERENCES concept_node (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
