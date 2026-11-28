-- 通用试卷：语法闯关首批落地，后续试卷模块可复用 paper / paper_item。
-- 试卷生成后固定：paper_item 保存题目引用、分值与难度快照，作答只读使用，不再改题。
ALTER TABLE reading_tag ADD COLUMN tag_group VARCHAR(32) NOT NULL DEFAULT 'DOC_TYPE';
ALTER TABLE reading_tag ADD COLUMN tag_code VARCHAR(32);
CREATE INDEX idx_reading_tag_group ON reading_tag (tag_group, sort_order);

INSERT OR IGNORE INTO reading_tag
    (created_at, updated_at, deleted, enable_status, name, source_type, sort_order, tag_group, tag_code)
VALUES
    (CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, '基础卷', NULL, 10, 'PAPER_DIFFICULTY', 'BASIC'),
    (CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, '进阶卷', NULL, 20, 'PAPER_DIFFICULTY', 'MEDIUM'),
    (CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, '挑战卷', NULL, 30, 'PAPER_DIFFICULTY', 'CHALLENGE');

-- 同名旧标签直接归入试卷难度组，避免唯一键冲突后试卷找不到难度标签。
UPDATE reading_tag SET tag_group = 'PAPER_DIFFICULTY', tag_code = 'BASIC', sort_order = 10
WHERE name = '基础卷';
UPDATE reading_tag SET tag_group = 'PAPER_DIFFICULTY', tag_code = 'MEDIUM', sort_order = 20
WHERE name = '进阶卷';
UPDATE reading_tag SET tag_group = 'PAPER_DIFFICULTY', tag_code = 'CHALLENGE', sort_order = 30
WHERE name = '挑战卷';

CREATE TABLE paper (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    paper_type VARCHAR(32) NOT NULL,
    owner_type VARCHAR(32) NOT NULL,
    owner_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    tier INTEGER NOT NULL,
    difficulty_tag_id BIGINT NOT NULL,
    total_points INTEGER NOT NULL DEFAULT 100,
    target_question_count INTEGER NOT NULL,
    question_count INTEGER NOT NULL DEFAULT 0,
    basic_count INTEGER NOT NULL DEFAULT 0,
    medium_count INTEGER NOT NULL DEFAULT 0,
    complex_count INTEGER NOT NULL DEFAULT 0,
    hard_word_count INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL,
    source VARCHAR(10) NOT NULL,
    prompt_version VARCHAR(40),
    provider VARCHAR(30),
    model VARCHAR(80),
    CONSTRAINT fk_paper_difficulty_tag FOREIGN KEY (difficulty_tag_id) REFERENCES reading_tag (id)
);
CREATE UNIQUE INDEX uk_paper_owner_tier ON paper (paper_type, owner_type, owner_id, tier);
CREATE INDEX idx_paper_owner ON paper (owner_type, owner_id);

CREATE TABLE paper_item (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    paper_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    seq_no INTEGER NOT NULL,
    points INTEGER NOT NULL DEFAULT 0,
    difficulty VARCHAR(16) NOT NULL,
    hard_words_json TEXT,
    CONSTRAINT fk_paper_item_paper FOREIGN KEY (paper_id) REFERENCES paper (id),
    CONSTRAINT fk_paper_item_question FOREIGN KEY (question_id) REFERENCES question (id)
);
CREATE UNIQUE INDEX uk_paper_item_seq ON paper_item (paper_id, seq_no);
CREATE UNIQUE INDEX uk_paper_item_question ON paper_item (paper_id, question_id);
CREATE INDEX idx_paper_item_paper ON paper_item (paper_id);

ALTER TABLE question_attempt ADD COLUMN paper_id BIGINT;
ALTER TABLE question_attempt ADD COLUMN paper_score NUMERIC;
CREATE INDEX idx_question_attempt_user_paper ON question_attempt (user_id, paper_id);

-- 老 seed 题没有难度：按基础题兜底；新组卷会显式写入 1-4 级。
UPDATE question SET difficulty_level = 1
WHERE domain = 'GRAMMAR' AND source = 'SEED' AND difficulty_level IS NULL;
