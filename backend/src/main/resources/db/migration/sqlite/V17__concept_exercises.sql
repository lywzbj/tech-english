-- 概念知识 AI 习题：每套卷归当前用户所有，题目复用统一题库 question。
-- 套卷删除时（含概念节点级联删除）题目行一并删除；question_attempt 作为历史流水保留。
CREATE TABLE concept_exercise_set (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    concept_node_id BIGINT NOT NULL,
    difficulty VARCHAR(30) NOT NULL,
    total_questions INTEGER NOT NULL,
    max_score INTEGER NOT NULL,
    learner_level VARCHAR(10),
    attempt_count INTEGER NOT NULL DEFAULT 0,
    best_score INTEGER,
    last_attempt_at TIMESTAMP,
    provider VARCHAR(30),
    model VARCHAR(80),
    prompt_version VARCHAR(40),
    CONSTRAINT fk_concept_exercise_set_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT fk_concept_exercise_set_node FOREIGN KEY (concept_node_id)
        REFERENCES concept_node (id) ON DELETE CASCADE
);
CREATE INDEX idx_concept_exercise_set_user_node
    ON concept_exercise_set (user_id, concept_node_id, created_at);

ALTER TABLE question ADD COLUMN concept_set_id BIGINT
    REFERENCES concept_exercise_set (id) ON DELETE CASCADE;
CREATE INDEX idx_question_concept_set ON question (concept_set_id, sort_order);
