-- 补充初中语法 20 个知识点并挂到对应父节点下。
-- 宾语从句、定语从句入门、状语从句：时间、条件与原因补充摘要以保持 KNOWLEDGE 类型，
-- 新节点继续承载细分知识点。只对已存在对应父节点的数据库生效；空库由种子 JSON 直接创建。
-- 每个 INSERT 都带 NOT EXISTS 保护，重复执行不会生成重复节点。

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '代词：疑问代词与疑问副词',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    130,
    '区分 who/what/which/whose 等疑问代词与 when/where/why/how 等疑问副词，掌握它们在疑问句中的句法作用。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '词法基础' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '代词：疑问代词与疑问副词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '动词的基本形式与不规则动词',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    60,
    '掌握动词原形、第三人称单数、现在分词、过去式和过去分词，以及常见不规则动词变化。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '词法基础' AND deleted = 0
    LIMIT 1)
      AND name = '动词分类：系动词、助动词与实义动词' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '动词的基本形式与不规则动词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '短语动词',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    70,
    '理解动词加副词或介词构成的短语动词，区分及物、不及物与可拆分的结构。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '词法基础' AND deleted = 0
    LIMIT 1)
      AND name = '动词分类：系动词、助动词与实义动词' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '短语动词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '及物/不及物、双宾语与宾补',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    80,
    '区分及物与不及物动词，掌握双宾语和宾语补足语的常见结构。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '词法基础' AND deleted = 0
    LIMIT 1)
      AND name = '动词分类：系动词、助动词与实义动词' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '及物/不及物、双宾语与宾补' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '感官动词与使役动词',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    90,
    '掌握 see/hear 等感官动词和 make/let/have 等使役动词后接宾语补足语的形式。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '词法基础' AND deleted = 0
    LIMIT 1)
      AND name = '动词分类：系动词、助动词与实义动词' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '感官动词与使役动词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '时态综合与时间状语',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    80,
    '综合运用初中常见时态，根据时间状语和语境判断动作发生的时间与状态。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '时态与语态' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '时态综合与时间状语' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '被动语态：常见时态与情态动词',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    90,
    '掌握一般现在时、一般过去时、一般将来时和情态动词的被动语态结构。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '时态与语态' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '被动语态：常见时态与情态动词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '特殊疑问句与选择疑问句',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    90,
    '掌握特殊疑问句的疑问词选择与语序，以及 or 连接的选择疑问句的答法。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '句子与从句' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '特殊疑问句与选择疑问句' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '反意疑问句',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    100,
    '掌握反意疑问句的陈述部分与附加疑问部分的对应规则和特殊例外。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '句子与从句' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '反意疑问句' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '直接引语与间接引语',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    110,
    '掌握直接引语变间接引语时人称、时态、指示词和语序的变化。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '句子与从句' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '直接引语与间接引语' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'it 的用法',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    120,
    '梳理 it 作代词、形式主语、形式宾语以及强调结构中的用法。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '句子与从句' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'it 的用法' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '主谓一致：语法一致、意义一致、就近一致',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    130,
    '从语法一致、意义一致和就近一致三条原则判断谓语动词的单复数。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '句子与从句' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '主谓一致：语法一致、意义一致、就近一致' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '连接词、语序、时态',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '掌握宾语从句连接词的选择、陈述句语序以及主从句的时态呼应。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '句子与从句' AND deleted = 0
    LIMIT 1)
      AND name = '宾语从句' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '连接词、语序、时态' AND c.deleted = 0
  );

UPDATE concept_node
SET summary = '掌握宾语从句的连接词、陈述语序和时态呼应，为名词性从句打基础。', updated_at = CURRENT_TIMESTAMP
WHERE id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '句子与从句' AND deleted = 0
    LIMIT 1)
      AND name = '宾语从句' AND deleted = 0
    LIMIT 1)
  AND deleted = 0
  AND (summary IS NULL OR TRIM(summary) = '');

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '关系代词',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '掌握 who/whom/which/that/whose 等关系代词在定语从句中的成分与选用。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '句子与从句' AND deleted = 0
    LIMIT 1)
      AND name = '定语从句入门' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '关系代词' AND c.deleted = 0
  );

UPDATE concept_node
SET summary = '认识定语从句的先行词与关系词，掌握关系代词 who/whom/which/that/whose 的用法。', updated_at = CURRENT_TIMESTAMP
WHERE id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '句子与从句' AND deleted = 0
    LIMIT 1)
      AND name = '定语从句入门' AND deleted = 0
    LIMIT 1)
  AND deleted = 0
  AND (summary IS NULL OR TRIM(summary) = '');

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '结果、目的、让步、比较/方式状语从句',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '掌握 so...that/such...that、so that/in order that、although/though、as if 等状语从句连词。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '句子与从句' AND deleted = 0
    LIMIT 1)
      AND name = '状语从句：时间、条件与原因' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '结果、目的、让步、比较/方式状语从句' AND c.deleted = 0
  );

UPDATE concept_node
SET summary = '掌握时间、条件、原因状语从句的连词和主将从现，并拓展结果、目的、让步、比较与方式状语从句。', updated_at = CURRENT_TIMESTAMP
WHERE id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '句子与从句' AND deleted = 0
    LIMIT 1)
      AND name = '状语从句：时间、条件与原因' AND deleted = 0
    LIMIT 1)
  AND deleted = 0
  AND (summary IS NULL OR TRIM(summary) = '');

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '现在分词/过去分词初步',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    50,
    '认识现在分词表示主动进行、过去分词表示被动完成，初步掌握分词作定语和表语。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '非谓语与特殊结构' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '现在分词/过去分词初步' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '不定式与动名词作宾语辨析',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    60,
    '整理只接不定式、只接动名词以及两者皆可的动词搭配。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '非谓语与特殊结构' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '不定式与动名词作宾语辨析' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'used to / be used to',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    70,
    '辨析 used to do、be used to doing 与 be used to do 的结构和含义。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '非谓语与特殊结构' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'used to / be used to' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'too...to / enough to / so...that / such...that',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    80,
    '掌握 too...to、enough to 与 so...that/such...that 结果状语结构的用法与转换。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '非谓语与特殊结构' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'too...to / enough to / so...that / such...that' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'prefer / would rather',
    NULL,
    p.path || p.id || '/',
    p.depth + 1,
    90,
    '掌握 prefer 与 would rather 的常见搭配和表达偏好的句型。'
FROM concept_node p
WHERE p.id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '非谓语与特殊结构' AND deleted = 0
    LIMIT 1)
  AND p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'prefer / would rather' AND c.deleted = 0
  );
