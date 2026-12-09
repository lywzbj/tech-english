-- 概念知识树：全局共享的目录/知识节点。
-- parent_id 是邻接表；path 是祖先 id 的物化路径（根为 /，顶层为 /1/）。
-- 同一父节点下目录和知识节点共用一个名称空间，name 使用 NOCASE 做大小写不敏感判重。
CREATE TABLE concept_node (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    parent_id BIGINT,
    node_type VARCHAR(20) NOT NULL,
    name VARCHAR(120) NOT NULL COLLATE NOCASE,
    content_md TEXT,
    path VARCHAR(500) NOT NULL,
    depth INTEGER NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT fk_concept_node_parent FOREIGN KEY (parent_id) REFERENCES concept_node (id)
);
CREATE UNIQUE INDEX uk_concept_node_parent_name ON concept_node (parent_id, name);
CREATE INDEX idx_concept_node_path ON concept_node (path);
CREATE INDEX idx_concept_node_parent ON concept_node (parent_id, sort_order);

-- 唯一根节点；树从只有根开始，语法知识点暂不迁移。
INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order
) VALUES (
    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, NULL, 'ROOT',
    '根目录', NULL, '/', 0, 0
);
