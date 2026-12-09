-- 概念讲义个人笔记：选中原文的批注 + 挂在知识点上的整节笔记。
-- 概念树和讲义全局共享，笔记按用户隔离；text_hash = 规范化选中文本（小写）的 SHA-256。
-- 整节笔记的 text_hash 为 NULL，唯一索引允许多个 NULL，所以同一节点可以写多条整节笔记。
CREATE TABLE concept_note (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    concept_node_id BIGINT NOT NULL,
    note_type VARCHAR(20) NOT NULL,
    text_hash CHAR(64) NULL,
    selected_text TEXT NULL,
    context_text TEXT NULL,
    heading_id VARCHAR(200) NULL,
    heading_text VARCHAR(240) NULL,
    block_index INT NULL,
    content VARCHAR(2000) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_concept_note_user_node_text (user_id, concept_node_id, text_hash),
    KEY idx_concept_note_user_node (user_id, concept_node_id, id),
    CONSTRAINT fk_concept_note_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT fk_concept_note_node FOREIGN KEY (concept_node_id)
        REFERENCES concept_node (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
