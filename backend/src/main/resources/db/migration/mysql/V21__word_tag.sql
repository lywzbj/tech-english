-- 单词标签：全局共享的标签 + 单词与标签的关联。
-- word_id 引用的是只读词库 youdao.db 的 words.id，词库不在主库中，无法加外键，只记录整数。
-- link 上冗余 word_head，标签下的词列表不需要回查词库即可展示。
CREATE TABLE word_tag (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    name VARCHAR(40) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_word_tag_name (name, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE word_tag_link (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    word_id BIGINT NOT NULL,
    word_head VARCHAR(120) NOT NULL,
    tag_id BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_word_tag_link (tag_id, word_id, deleted),
    KEY idx_word_tag_link_word (word_id, deleted),
    KEY idx_word_tag_link_tag (tag_id, deleted),
    CONSTRAINT fk_word_tag_link_tag FOREIGN KEY (tag_id) REFERENCES word_tag (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
