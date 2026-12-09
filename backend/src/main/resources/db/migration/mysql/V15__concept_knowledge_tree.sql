-- 概念知识树：全局共享的目录/知识节点。
-- parent_id 是邻接表；path 是祖先 id 的物化路径（根为 /，顶层为 /1/）。
-- 同一父节点下目录和知识节点共用一个名称空间（utf8mb4_0900_ai_ci 大小写不敏感）。
CREATE TABLE concept_node (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    parent_id BIGINT NULL,
    node_type VARCHAR(20) NOT NULL,
    name VARCHAR(120) NOT NULL,
    content_md TEXT,
    path VARCHAR(500) NOT NULL,
    depth INT NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_concept_node_parent_name (parent_id, name),
    KEY idx_concept_node_path (path),
    KEY idx_concept_node_parent (parent_id, sort_order),
    CONSTRAINT fk_concept_node_parent FOREIGN KEY (parent_id) REFERENCES concept_node (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 唯一根节点；树从只有根开始，语法知识点暂不迁移。
INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order
) VALUES (
    UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0, NULL, 'ROOT',
    '根目录', NULL, '/', 0, 0
);
