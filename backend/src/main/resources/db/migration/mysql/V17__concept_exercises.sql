-- 概念知识 AI 习题：每套卷归当前用户所有，题目复用统一题库 question。
-- 套卷删除时（含概念节点级联删除）题目行一并删除；question_attempt 作为历史流水保留。
CREATE TABLE concept_exercise_set (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    concept_node_id BIGINT NOT NULL,
    difficulty VARCHAR(30) NOT NULL,
    total_questions INT NOT NULL,
    max_score INT NOT NULL,
    learner_level VARCHAR(10) NULL,
    attempt_count INT NOT NULL DEFAULT 0,
    best_score INT NULL,
    last_attempt_at DATETIME(6) NULL,
    provider VARCHAR(30) NULL,
    model VARCHAR(80) NULL,
    prompt_version VARCHAR(40) NULL,
    PRIMARY KEY (id),
    KEY idx_concept_exercise_set_user_node (user_id, concept_node_id, created_at),
    CONSTRAINT fk_concept_exercise_set_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT fk_concept_exercise_set_node FOREIGN KEY (concept_node_id)
        REFERENCES concept_node (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE question
    ADD COLUMN concept_set_id BIGINT NULL AFTER quiz_set_id,
    ADD CONSTRAINT fk_question_concept_set FOREIGN KEY (concept_set_id)
        REFERENCES concept_exercise_set (id) ON DELETE CASCADE;
CREATE INDEX idx_question_concept_set ON question (concept_set_id, sort_order);
