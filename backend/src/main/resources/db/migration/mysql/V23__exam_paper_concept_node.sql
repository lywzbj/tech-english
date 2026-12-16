-- 试卷可选关联来源概念知识点；知识点可物理删除，因此仅保存 id、不建外键。
ALTER TABLE exam_paper ADD COLUMN concept_node_id BIGINT;
