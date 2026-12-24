-- 概念习题做题记录的个人笔记：每条笔记挂在某次交卷快照的某道题上。
-- 做题记录本身按用户隔离，这里仍显式保存 user_id 并作为查询条件，笔记只属于创建者。
CREATE TABLE concept_exercise_note (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    attempt_id BIGINT NOT NULL,
    question_index INTEGER NOT NULL,
    content VARCHAR(2000) NOT NULL,
    CONSTRAINT fk_concept_exercise_note_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT fk_concept_exercise_note_attempt FOREIGN KEY (attempt_id)
        REFERENCES concept_exercise_attempt (id) ON DELETE CASCADE
);
CREATE UNIQUE INDEX uk_concept_exercise_note_user_attempt_question
    ON concept_exercise_note (user_id, attempt_id, question_index);
CREATE INDEX idx_concept_exercise_note_user_attempt
    ON concept_exercise_note (user_id, attempt_id, question_index);
