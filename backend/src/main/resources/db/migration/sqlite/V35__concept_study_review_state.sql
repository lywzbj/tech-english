-- 概念知识学习/回顾状态：记录每个用户在每个知识点的最近学习日期、
-- 艾宾浩斯复习阶段与下次复习日期，用于「今日学习」页推送回顾。
CREATE TABLE concept_study_state (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    concept_node_id BIGINT NOT NULL,
    first_studied_on DATE NOT NULL,
    last_studied_on DATE NOT NULL,
    review_stage INTEGER NOT NULL DEFAULT 0,
    next_review_on DATE NOT NULL,
    review_count INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT fk_concept_study_state_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT fk_concept_study_state_node FOREIGN KEY (concept_node_id)
        REFERENCES concept_node (id) ON DELETE CASCADE
);
CREATE UNIQUE INDEX uk_concept_study_state_user_node
    ON concept_study_state (user_id, concept_node_id);
CREATE INDEX idx_concept_study_state_user_due
    ON concept_study_state (user_id, next_review_on);
