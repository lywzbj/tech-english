-- 概念节点摘要：概念知识页只展示名称和摘要，完整讲义进入独立阅读页。
ALTER TABLE concept_node ADD COLUMN summary VARCHAR(500) NULL AFTER name;
