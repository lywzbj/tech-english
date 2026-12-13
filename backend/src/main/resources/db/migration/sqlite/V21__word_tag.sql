-- 单词标签：全局共享的标签 + 单词与标签的关联。
-- word_id 引用的是只读词库 youdao.db 的 words.id，词库不在主库中，无法加外键，只记录整数。
-- link 上冗余 word_head，标签下的词列表不需要回查词库即可展示。
CREATE TABLE word_tag (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    name VARCHAR(40) NOT NULL,
    CONSTRAINT uk_word_tag_name UNIQUE (name, deleted)
);
CREATE TABLE word_tag_link (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    word_id BIGINT NOT NULL,
    word_head VARCHAR(120) NOT NULL,
    tag_id BIGINT NOT NULL,
    CONSTRAINT uk_word_tag_link UNIQUE (tag_id, word_id, deleted),
    CONSTRAINT fk_word_tag_link_tag FOREIGN KEY (tag_id) REFERENCES word_tag (id) ON DELETE CASCADE
);
CREATE INDEX idx_word_tag_link_word ON word_tag_link (word_id, deleted);
CREATE INDEX idx_word_tag_link_tag ON word_tag_link (tag_id, deleted);
