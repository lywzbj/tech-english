-- 通用试卷：语法闯关首批落地，后续试卷模块可复用 paper / paper_item。
-- 试卷生成后固定：paper_item 保存题目引用、分值与难度快照，作答只读使用，不再改题。
ALTER TABLE reading_tag ADD COLUMN tag_group VARCHAR(32) NOT NULL DEFAULT 'DOC_TYPE' AFTER source_type;
ALTER TABLE reading_tag ADD COLUMN tag_code VARCHAR(32) NULL AFTER tag_group;
ALTER TABLE reading_tag ADD KEY idx_reading_tag_group (tag_group, sort_order);

INSERT IGNORE INTO reading_tag
    (created_at, updated_at, deleted, enable_status, name, source_type, sort_order, tag_group, tag_code)
VALUES
    (NOW(6), NOW(6), 0, 0, '基础卷', NULL, 10, 'PAPER_DIFFICULTY', 'BASIC'),
    (NOW(6), NOW(6), 0, 0, '进阶卷', NULL, 20, 'PAPER_DIFFICULTY', 'MEDIUM'),
    (NOW(6), NOW(6), 0, 0, '挑战卷', NULL, 30, 'PAPER_DIFFICULTY', 'CHALLENGE');

UPDATE reading_tag SET tag_group = 'PAPER_DIFFICULTY', tag_code = 'BASIC', sort_order = 10
WHERE name = '基础卷';
UPDATE reading_tag SET tag_group = 'PAPER_DIFFICULTY', tag_code = 'MEDIUM', sort_order = 20
WHERE name = '进阶卷';
UPDATE reading_tag SET tag_group = 'PAPER_DIFFICULTY', tag_code = 'CHALLENGE', sort_order = 30
WHERE name = '挑战卷';

CREATE TABLE paper (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    paper_type VARCHAR(32) NOT NULL,
    owner_type VARCHAR(32) NOT NULL,
    owner_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    tier INT NOT NULL,
    difficulty_tag_id BIGINT NOT NULL,
    total_points INT NOT NULL DEFAULT 100,
    target_question_count INT NOT NULL,
    question_count INT NOT NULL DEFAULT 0,
    basic_count INT NOT NULL DEFAULT 0,
    medium_count INT NOT NULL DEFAULT 0,
    complex_count INT NOT NULL DEFAULT 0,
    hard_word_count INT NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL,
    source VARCHAR(10) NOT NULL,
    prompt_version VARCHAR(40) NULL,
    provider VARCHAR(30) NULL,
    model VARCHAR(80) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_paper_owner_tier (paper_type, owner_type, owner_id, tier),
    KEY idx_paper_owner (owner_type, owner_id),
    CONSTRAINT fk_paper_difficulty_tag FOREIGN KEY (difficulty_tag_id) REFERENCES reading_tag (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE paper_item (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    paper_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    seq_no INT NOT NULL,
    points INT NOT NULL DEFAULT 0,
    difficulty VARCHAR(16) NOT NULL,
    hard_words_json TEXT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_paper_item_seq (paper_id, seq_no),
    UNIQUE KEY uk_paper_item_question (paper_id, question_id),
    KEY idx_paper_item_paper (paper_id),
    CONSTRAINT fk_paper_item_paper FOREIGN KEY (paper_id) REFERENCES paper (id),
    CONSTRAINT fk_paper_item_question FOREIGN KEY (question_id) REFERENCES question (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE question_attempt
    ADD COLUMN paper_id BIGINT NULL,
    ADD COLUMN paper_score DECIMAL(5,2) NULL,
    ADD KEY idx_question_attempt_user_paper (user_id, paper_id);

-- 老 seed 题没有难度：按基础题兜底；新组卷会显式写入 1-4 级。
UPDATE question SET difficulty_level = 1
WHERE domain = 'GRAMMAR' AND source = 'SEED' AND difficulty_level IS NULL;
