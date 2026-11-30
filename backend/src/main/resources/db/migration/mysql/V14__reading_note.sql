-- 阅读笔记：短语 / 固定搭配 / 句子 / 语法点。
-- AI 解释（句子结构 / 语法点 / 固定搭配 / 短语）以 JSON 持久化；source 块由服务端注入。
-- text_hash = SHA-256(规范化选中文本)，用于唯一约束防重（长文本无法直接进 MySQL 唯一索引）。
CREATE TABLE reading_note (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    article_id BIGINT NOT NULL,
    note_type VARCHAR(20) NOT NULL,
    text_hash CHAR(64) NOT NULL,
    selected_text TEXT NOT NULL,
    context_text TEXT,
    heading_id VARCHAR(200),
    heading_text VARCHAR(240),
    memo VARCHAR(1000),
    ai_json TEXT,
    prompt_version VARCHAR(40),
    provider VARCHAR(30),
    model VARCHAR(80),
    grammar_topic_id BIGINT,
    PRIMARY KEY (id),
    KEY idx_reading_note_user_article (user_id, article_id),
    UNIQUE KEY uk_reading_note_user_article_text (user_id, article_id, note_type, text_hash),
    CONSTRAINT fk_reading_note_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT fk_reading_note_article FOREIGN KEY (article_id) REFERENCES reading_article (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
