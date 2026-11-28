-- 四层语法大纲：把内置知识点重排为 句子地基 → 从句结构 → 非谓语与被动 → 语气与条件。
-- 只调整 SEED 行的分组与顺序；新增的 4 个知识点由 ContentSeeder 启动时按 seed 顺序插入。
-- sort_order 留出 2/10/12/14 给新知识点（sentence-patterns / past-perfect / comparatives / adverbial-clauses）。
-- 进度、试卷、题目均不受影响。

UPDATE grammar_topic SET world = '第一层 · 句子地基', world_order = 1, sort_order = 1
WHERE slug = 'sentence-basics' AND source = 'SEED';
UPDATE grammar_topic SET world = '第一层 · 句子地基', world_order = 1, sort_order = 3
WHERE slug = 'subject-verb-agreement' AND source = 'SEED';
UPDATE grammar_topic SET world = '第一层 · 句子地基', world_order = 1, sort_order = 4
WHERE slug = 'articles' AND source = 'SEED';
UPDATE grammar_topic SET world = '第一层 · 句子地基', world_order = 1, sort_order = 5
WHERE slug = 'plural-nouns' AND source = 'SEED';
UPDATE grammar_topic SET world = '第一层 · 句子地基', world_order = 1, sort_order = 6
WHERE slug = 'prepositions' AND source = 'SEED';
UPDATE grammar_topic SET world = '第一层 · 句子地基', world_order = 1, sort_order = 7
WHERE slug = 'present-simple' AND source = 'SEED';
UPDATE grammar_topic SET world = '第一层 · 句子地基', world_order = 1, sort_order = 8
WHERE slug = 'past-simple' AND source = 'SEED';
UPDATE grammar_topic SET world = '第一层 · 句子地基', world_order = 1, sort_order = 9
WHERE slug = 'present-perfect' AND source = 'SEED';
UPDATE grammar_topic SET world = '第一层 · 句子地基', world_order = 1, sort_order = 11
WHERE slug = 'future-forms' AND source = 'SEED';
UPDATE grammar_topic SET world = '第二层 · 从句结构', world_order = 2, sort_order = 13
WHERE slug = 'relative-clauses' AND source = 'SEED';
UPDATE grammar_topic SET world = '第二层 · 从句结构', world_order = 2, sort_order = 15
WHERE slug = 'noun-clauses' AND source = 'SEED';
UPDATE grammar_topic SET world = '第三层 · 非谓语与被动', world_order = 3, sort_order = 16
WHERE slug = 'passive-voice' AND source = 'SEED';
UPDATE grammar_topic SET world = '第三层 · 非谓语与被动', world_order = 3, sort_order = 17
WHERE slug = 'non-finite' AND source = 'SEED';
UPDATE grammar_topic SET world = '第四层 · 语气与条件', world_order = 4, sort_order = 18
WHERE slug = 'modals' AND source = 'SEED';
UPDATE grammar_topic SET world = '第四层 · 语气与条件', world_order = 4, sort_order = 19
WHERE slug = 'conditionals' AND source = 'SEED';

-- 旧前置边（两端都是内置知识点的）全部清掉；ContentSeeder 随后按新大纲重建，
-- 用户知识点发起的边不受影响。
DELETE FROM grammar_topic_edge
WHERE up_topic_id IN (SELECT id FROM grammar_topic WHERE source = 'SEED')
  AND down_topic_id IN (SELECT id FROM grammar_topic WHERE source = 'SEED');
