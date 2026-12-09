-- 概念习题：题目增加细分知识点标签；每次交卷保存一份结果快照。
-- question_attempt 仍是逐题流水，用于统计错题；这里的快照按“一次交卷”聚合，
-- 保证历史记录能还原当时的题目、作答、判分和解析。
ALTER TABLE question ADD COLUMN sub_point VARCHAR(120);
CREATE INDEX idx_question_concept_sub_point ON question (concept_set_id, sub_point);

CREATE TABLE concept_exercise_attempt (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    set_id BIGINT NOT NULL,
    score INTEGER NOT NULL,
    max_score INTEGER NOT NULL,
    percent INTEGER NOT NULL,
    correct_questions INTEGER NOT NULL,
    total_questions INTEGER NOT NULL,
    submitted_at TIMESTAMP NOT NULL,
    warning VARCHAR(500),
    results_json TEXT NOT NULL,
    CONSTRAINT fk_concept_exercise_attempt_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT fk_concept_exercise_attempt_set FOREIGN KEY (set_id)
        REFERENCES concept_exercise_set (id) ON DELETE CASCADE
);
CREATE INDEX idx_concept_exercise_attempt_user_set
    ON concept_exercise_attempt (user_id, set_id, submitted_at);
