-- 概念习题做题记录的个人笔记：每条笔记挂在某次交卷快照的某道题上。
-- 做题记录本身按用户隔离，这里仍显式保存 user_id 并作为查询条件，笔记只属于创建者。
CREATE TABLE concept_exercise_note (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    attempt_id BIGINT NOT NULL,
    question_index INT NOT NULL,
    content VARCHAR(2000) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_concept_exercise_note_user_attempt_question (user_id, attempt_id, question_index),
    KEY idx_concept_exercise_note_user_attempt (user_id, attempt_id, question_index),
    CONSTRAINT fk_concept_exercise_note_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT fk_concept_exercise_note_attempt FOREIGN KEY (attempt_id)
        REFERENCES concept_exercise_attempt (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
