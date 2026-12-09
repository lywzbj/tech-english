-- 概念讲义个人笔记：选中原文的批注 + 挂在知识点上的整节笔记。
-- 概念树和讲义全局共享，笔记按用户隔离；text_hash = 规范化选中文本（小写）的 SHA-256。
-- 整节笔记的 text_hash 为 NULL，唯一索引允许多个 NULL，所以同一节点可以写多条整节笔记。
CREATE TABLE concept_note (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    concept_node_id BIGINT NOT NULL,
    note_type VARCHAR(20) NOT NULL,
    text_hash CHAR(64),
    selected_text TEXT,
    context_text TEXT,
    heading_id VARCHAR(200),
    heading_text VARCHAR(240),
    block_index INTEGER,
    content VARCHAR(2000) NOT NULL,
    CONSTRAINT fk_concept_note_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT fk_concept_note_node FOREIGN KEY (concept_node_id)
        REFERENCES concept_node (id) ON DELETE CASCADE
);
CREATE UNIQUE INDEX uk_concept_note_user_node_text
    ON concept_note (user_id, concept_node_id, text_hash);
CREATE INDEX idx_concept_note_user_node
    ON concept_note (user_id, concept_node_id, id);
