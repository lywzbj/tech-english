-- 概念习题：题目增加细分知识点标签；每次交卷保存一份结果快照。
-- question_attempt 仍是逐题流水，用于统计错题；这里的快照按“一次交卷”聚合，
-- 保证历史记录能还原当时的题目、作答、判分和解析。
ALTER TABLE question
    ADD COLUMN sub_point VARCHAR(120) NULL AFTER concept_set_id;
CREATE INDEX idx_question_concept_sub_point ON question (concept_set_id, sub_point);

CREATE TABLE concept_exercise_attempt (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    set_id BIGINT NOT NULL,
    score INT NOT NULL,
    max_score INT NOT NULL,
    percent INT NOT NULL,
    correct_questions INT NOT NULL,
    total_questions INT NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    warning VARCHAR(500) NULL,
    results_json MEDIUMTEXT NOT NULL,
    PRIMARY KEY (id),
    KEY idx_concept_exercise_attempt_user_set (user_id, set_id, submitted_at),
    CONSTRAINT fk_concept_exercise_attempt_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT fk_concept_exercise_attempt_set FOREIGN KEY (set_id)
        REFERENCES concept_exercise_set (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
