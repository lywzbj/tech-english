-- 初中词法基础 12 个知识节点按 Markdown 章节细分出子知识节点。
-- 原节点保留完整讲义和原有笔记/练习关联，子节点承载各章节的独立讲义。
-- 只对已经存在原节点的数据库生效；空库由 ConceptTreeSeeder 按种子 JSON 直接创建。
-- 每个 INSERT 都带 NOT EXISTS 保护，重复执行不会生成重复节点。

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '先给名词分个类',
    '名词表示人、事物、地点、概念等。按“能不能数”先分成两大类，再往下细分：

| 类别 | 说明 | 例子 |
|---|---|---|
| 专有名词 | 特定的人、地点、机构、品牌，首字母大写 | Tom, Beijing, Google, Monday |
| 可数名词 | 能一个一个数，有单数和复数 | a book, two books, a server |
| 不可数名词 | 不能直接按个数计，通常没有复数 | water, information, software |

可数名词还可以再分：

- **个体名词**：a student, a computer, an idea
- **集体名词**：a family, a team, a class（看作整体时用单数，强调成员时可用复数）

不可数名词常见的有两类：

- **物质名词**：water, milk, bread, rice, paper
- **抽象名词**：information, advice, homework, news, time

> 记忆提示：不能直接说 `one information`、`two advices`，要借助量词，如 `a piece of information`、`two pieces of advice`。',
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '按专有名词、可数与不可数、个体与集体、物质与抽象给名词分类，建立后续判断的基础。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '名词' OR p.name = '名词：可数性、复数与所有格')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '先给名词分个类' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '可数名词与不可数名词',
    '## 1. 可数名词的用法

单数可数名词前面通常要有冠词或限定词，不能“裸奔”：

- 正：I bought **a** laptop.
- 误：I bought laptop.

复数可数名词可以单独使用，表示泛指：

- **Servers** need regular maintenance.
- I have **two** monitors.

## 2. 不可数名词的用法

不可数名词没有复数形式，前面一般不用 `a/an`，也不能直接用数词修饰：

- 正：I need **some** information.
- 误：I need an information. / I need two informations.

要计数时用“量词 + of”：

| 量词 | 搭配示例 |
|---|---|
| a piece of | a piece of news / advice / paper |
| a bottle of | a bottle of water |
| a cup of | a cup of coffee |
| a slice of | a slice of bread |
| a sheet of | a sheet of paper |
| an item of | an item of furniture |

## 3. 既可数又不可数的名词

同一个词在不同含义下，可数性可能不同：

| 名词 | 不可数含义 | 可数含义 |
|---|---|---|
| chicken | 鸡肉 | 小鸡 |
| paper | 纸 | 论文、报纸 |
| glass | 玻璃 | 玻璃杯 |
| time | 时间 | 次数 |
| work | 工作 | 作品 |
| hair | 头发（整体） | 几根头发 |

例句：

- I had **chicken** for lunch.（鸡肉，不可数）
- There are **three chickens** on the farm.（小鸡，可数）
- **Time** is limited.（时间，不可数）
- I tried **three times**.（次数，可数）

## 4. 修饰可数与不可数名词的词

| 只修饰可数 | 只修饰不可数 | 两者都可 |
|---|---|---|
| many, a few, few | much, a little, little | a lot of, lots of, some, any |
| a number of | an amount of | plenty of |

- **many** books / **much** water
- **a few** students（还有几个，肯定）
- **few** students（几乎没有，否定）
- **a little** money（还有一点，肯定）
- **little** money（几乎没有，否定）',
    p.path || p.id || '/',
    p.depth + 1,
    20,
    '区分可数与不可数名词的用法、既可数又不可数的词，以及各自常见的修饰词。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '名词' OR p.name = '名词：可数性、复数与所有格')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '可数名词与不可数名词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '名词的复数',
    '## 1. 规则变化

| 规则 | 变化方式 | 例子 |
|---|---|---|
| 一般情况 | 加 `-s` | book → books, server → servers |
| 以 s, x, ch, sh,z,sh,ss 结尾 | 加 `-es` | bus → buses, box → boxes, watch → watches |
| 以辅音字母 + y 结尾 | 大多数变 y 为 i 再加 `-es`；以‘元音字母+y’结尾的名词直接加`-s` | city → cities, baby → babies |
| 以元音字母 + y 结尾 | 直接加 `-s` | boy → boys, day → days |
| 以 f / fe 结尾 | 大多数变 f/fe 为 v 再加 `-es`，有例外直接加`s` | leaf → leaves, knife → knives,chief -> chiefs,roof -> roofs,belief -> beliefs |
| 以辅音 + o 结尾 | 部分加 `-es`,photo,piano例外 | potato → potatoes, tomato → tomatoes, hero → heroes |
| 以元音 + o 结尾 | 一般加 `-s` | radio → radios, zoo → zoos |

注意例外：`photo → photos`、`piano → pianos`、`kilo → kilos` 只加 `-s`。

## 2. 不规则变化

| 单数 | 复数 |
|---|---|
| man | men |
| woman | women |
| child | children |
| foot | feet |
| tooth | teeth |
| mouse | mice |
| goose | geese |
| sheep | sheep |
| deer | deer |
| fish | fish（同种鱼）/ fishes（不同种类的鱼） |


## 3. 表示`某国人`的词变复数
- Chinese，Japanese 等单复数形式相同
- Englishman,Frenchman 是把字母a变为字母e；
- American，Australian，Canadian，German等是在词尾直接加-s


## 4. 复合名词的复数

- 以 `man` / `woman` 结尾：两部分都变复数  
  a woman doctor → two **women doctors**
- 主体词在中间或前面：只变主体词  
  a passer-by → two **passers-by**  
  a brother-in-law → two **brothers-in-law**
- 没有主体词的复合词：在词尾加 `-s`  
  a grown-up → two **grown-ups**

## 5. 通常只用复数的名词

`trousers`、`glasses`（眼镜）、`scissors`、`clothes`、`shorts` 等通常以复数形式出现。计数时用 `a pair of`：

- **a pair of glasses** 一副眼镜
- **two pairs of trousers** 两条裤子

## 6. 可数名词与不可数名词的修饰语
- a few, few, many,several, a number of, a great/good many, a couple of 和many a 等只能修饰可数名词
- a little, little,much, a good/great deal of, a bit of 和 a large amount of 等只能修饰不可数名词
- some, a lot of, lots of, plenty of,  all 等既能修饰可数名词复数，也能修饰不可数名词',
    p.path || p.id || '/',
    p.depth + 1,
    30,
    '梳理名词复数的规则变化、不规则变化、某国人复数、复合名词复数及常用复数形式。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '名词' OR p.name = '名词：可数性、复数与所有格')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '名词的复数' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '名词所有格',
    '## 1. `''s` 所有格

主要用于有生命的名词，也可用于时间、距离、国家、城市等：

| 情况 | 规则 | 例子 |
|---|---|---|
| 单数名词 | 加 `''s` | Tom''s laptop, the server''s fan |
| 以 s 结尾的复数名词 | 只加 `''` | the students'' books |
| 不以 s 结尾的复数名词 | 加 `''s` | the children''s room |
| 并列名词共享 | 最后一个加 `''s` | Tom and Mary''s project（共同的项目） |
| 并列名词各自拥有 | 每个都加 `''s` | Tom''s and Mary''s projects（各自的项目） |

时间、距离、价格等也常用 `''s`：

- **today''s** meeting
- **ten minutes''** walk
- **a dollar''s** worth of candy

## 2. `of` 所有格

主要用于无生命的名词，表示“……的”：

- the name **of the file**
- the cover **of the book**
- the result **of the test**

有生命的名词也可以用 `of`，但通常更强调所属关系或用于较长定语：

- the house **of my grandparents**

## 3. 双重所有格

`of + -''s所有格/名词性物主代词`构成双重所有格。双重所有格表示部分概念，of前的名词通常有限定词，如a，an，one，some，many，any，no等；
of 后用`-''s`所有格的名词必须是明确限定的，指人的名词。

`a / an / this / that / some + 名词 + of + 名词性物主代词 / ''s`，表示“其中之一”或带有感情色彩：

- a friend **of mine** 我的一位朋友
- a photo **of Tom''s** 汤姆的一张照片（他拥有的照片之一）
- that idea **of yours** 你的那个主意

对比：

- a photo **of Tom**：照片上的人是汤姆
- a photo **of Tom''s**：汤姆拥有的一张照片

## 4. 用 `''s` 还是 `of`？

- 有生命的名词：优先 `''s`（Tom''s book）
- 无生命的名词：优先 `of`（the leg of the table）
- 时间、距离、国家、城市：常用 `''s`（China''s economy, today''s news）
- 名词后有较长定语：常用 `of`（the name of the boy standing there）',
    p.path || p.id || '/',
    p.depth + 1,
    40,
    '讲解 ''s 所有格、of 所有格、双重所有格及两者的选择原则。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '名词' OR p.name = '名词：可数性、复数与所有格')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '名词所有格' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '为什么代词容易错',
    '代词的形式会随着它在句子里的“工作岗位”变化。同一个“我”，作主语是 `I`，作宾语是 `me`，作定语是 `my`，作名词性物主代词是 `mine`，作反身代词是 `myself`。

先记住一句话：**看成分选形式，不要看中文对应哪个词。**',
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '代词会随句中成分变化形式，记住看成分选形式而不是按中文对应。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '代词：人称、物主与反身代词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '为什么代词容易错' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '人称代词：主格与宾格',
    '## 1. 四张基础表

| 人称 | 主格 | 宾格 | 形容词性物主代词 | 名词性物主代词 | 反身代词 |
|---|---|---|---|---|---|
| 第一人称单数 | I | me | my | mine | myself |
| 第二人称单数 | you | you | your | yours | yourself |
| 第三人称单数（男） | he | him | his | his | himself |
| 第三人称单数（女） | she | her | her | hers | herself |
| 第三人称单数（物） | it | it | its | its | itself |
| 第一人称复数 | we | us | our | ours | ourselves |
| 第二人称复数 | you | you | your | yours | yourselves |
| 第三人称复数 | they | them | their | theirs | themselves |

## 2. 主格：作主语

主格放在动词前面，回答“谁 / 什么”做了动作：

- **I** write code every day.
- **She** is our team lead.
- **They** deployed the service last night.

## 3. 宾格：作动词或介词的宾语

宾格放在动词或介词后面，回答动作的对象：

- The manager called **me**.
- I talked to **him** about the bug.
- Please send the file to **us**.

## 4. 并列人称的顺序

出于礼貌，英语通常把 `I / me` 放在后面：

- **You and I** should pair on this task.
- **He and I** are on the same team.
- The award went to **Tom and me**.

判断用主格还是宾格，可以把并列的人去掉再看：

- **Tom and I** went to the meeting. → **I** went to the meeting.
- The teacher praised **Tom and me**. → The teacher praised **me**.

## 5. it 的特殊用法

`it` 除了指代事物，还可以：

- 指天气、时间、日期、距离：**It** is raining. / **It** is 9 o''clock. / **It** is five kilometers to the office.
- 作形式主语：**It** is important to test your code.
- 作形式宾语：I find **it** useful to write comments.',
    p.path || p.id || '/',
    p.depth + 1,
    20,
    '掌握人称代词主格和宾格的用法、并列人称顺序以及 it 的特殊用法。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '代词：人称、物主与反身代词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '人称代词：主格与宾格' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '物主代词：形容词性与名词性',
    '## 1. 形容词性物主代词：后面必须跟名词

`my / your / his / her / its / our / their` 相当于形容词，不能单独使用：

- **my** laptop
- **your** idea
- **their** feedback

误：This is my.  
正：This is **my laptop**. / This is **mine**.

## 2. 名词性物主代词：后面不能再跟名词

`mine / yours / his / hers / its / ours / theirs` 本身就相当于“形容词性物主代词 + 名词”：

- This laptop is **mine**.（= my laptop）
- Your code is cleaner than **hers**.（= her code）
- **Ours** is the blue repository.

注意：`his` 和 `its` 的形容词性与名词性形式相同，需要看后面有没有名词。

- This is **his** book.（形容词性）
- This book is **his**.（名词性）

## 3. `its` 与 `it''s`

这是初中阶段最高频的拼写错误之一：

| 形式 | 含义 | 例句 |
|---|---|---|
| its | 它的（物主代词） | The company changed **its** logo. |
| it''s | it is / it has 的缩写 | **It''s** a good idea. |

记忆方法：`it''s` 有撇号，是因为省略了字母；`its` 表示“它的”，不需要撇号。

## 4. “of + 名词性物主代词”

表示“其中之一的”：

- a friend **of mine**
- a colleague **of hers**
- two projects **of theirs**

不能说 `a friend of me`，因为 `of` 后面要用名词性物主代词。',
    p.path || p.id || '/',
    p.depth + 1,
    30,
    '区分形容词性和名词性物主代词，避开 its/it''s 错误，理解 of + 名词性物主代词。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '代词：人称、物主与反身代词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '物主代词：形容词性与名词性' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '反身代词',
    '## 1. 形式

| 人称 | 单数 | 复数 |
|---|---|---|
| 第一人称 | myself | ourselves |
| 第二人称 | yourself | yourselves |
| 第三人称 | himself / herself / itself | themselves |

## 2. 用法一：宾语和主语是同一人

- I taught **myself** Java.
- She blamed **herself** for the mistake.
- The system restarted **itself**.

## 3. 用法二：加强语气

放在名词或代词后，或放在句末，表示“亲自、本人”：

- I fixed the bug **myself**.
- The CEO **himself** reviewed the plan.

## 4. 常见固定搭配

| 搭配 | 含义 |
|---|---|
| enjoy oneself | 玩得开心 |
| help oneself (to) | 随便吃 / 自取 |
| by oneself | 独自地 |
| teach oneself | 自学 |
| look after oneself | 照顾自己 |
| make oneself at home | 别拘束 |
| say to oneself | 自言自语 |
| come to oneself | 苏醒过来 |

## 5. 反身代词不能单独作主语

误：**Myself** will handle it.  
正：**I myself** will handle it. / **I** will handle it **myself**.',
    p.path || p.id || '/',
    p.depth + 1,
    40,
    '掌握反身代词的八种形式、作宾语和加强语气的用法及常见固定搭配。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '代词：人称、物主与反身代词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '反身代词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '不定代词是什么',
    '不定代词指不明确的人或事物，常见的有：

- `some, any, no`
- `both, either, neither, all, none`
- `each, every`
- `another, other, others`
- `somebody, anybody, nobody, everybody` 等复合不定代词

它们可以作主语、宾语、定语等，但要注意范围和主谓一致。',
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '了解不定代词的常见类别，以及它们作主语、宾语、定语时的范围与主谓一致。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '代词：不定代词与指示代词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '不定代词是什么' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'some 与 any',
    '## 1. 基本分工

| 词 | 常用句式 | 含义 |
|---|---|---|
| some | 肯定句 | 一些 |
| any | 否定句、疑问句 | 任何 / 一些 |

- I have **some** questions.
- I don''t have **any** questions.
- Do you have **any** questions?

## 2. some 也可以用于疑问句

当说话人期待肯定回答，或表示邀请、请求时，疑问句也用 `some`：

- Would you like **some** coffee?（邀请）
- Can I borrow **some** money?（请求，期待同意）
- Are there **some** new features in this release?（预计有）

## 3. any 也可以用于肯定句

表示“任何一个”，强调没有限制：

- **Any** student can join the club.
- You can choose **any** color.

## 4. some / any 的复合形式

`something, anything, nothing, everything` 等遵循同样的肯定 / 否定倾向：

- I have **something** to tell you.
- I don''t have **anything** to say.
- Is there **anything** wrong?',
    p.path || p.id || '/',
    p.depth + 1,
    20,
    '掌握 some 与 any 在肯定、否定、疑问句中的基本分工和复合形式。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '代词：不定代词与指示代词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'some 与 any' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'many / much, few / little',
    '| 词 | 修饰对象 | 含义 | 语气 |
|---|---|---|---|
| many | 可数复数 | 许多 | 中性 |
| much | 不可数 | 许多 | 中性 |
| a few | 可数复数 | 有几个 | 肯定 |
| few | 可数复数 | 几乎没有 | 否定 |
| a little | 不可数 | 有一点 | 肯定 |
| little | 不可数 | 几乎没有 | 否定 |

例句：

- **Many** developers use this library.
- There isn''t **much** time left.
- I have **a few** good books.（还有几本）
- I have **few** good books.（几乎没几本）
- There is **a little** water in the bottle.（还有一点）
- There is **little** water in the bottle.（几乎没了）',
    p.path || p.id || '/',
    p.depth + 1,
    30,
    '区分 many/much、few/little 及其肯定与否定含义，按可数性选择修饰词。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '代词：不定代词与指示代词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'many / much, few / little' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'both / either / neither 与 all / none',
    '## 1. 范围对比

| 词 | 范围 | 含义 | 谓语 |
|---|---|---|---|
| both | 两者 | 两者都 | 复数 |
| either | 两者 | 两者之一 | 单数 |
| neither | 两者 | 两者都不 | 单数（口语也可复数） |
| all | 三者及以上 | 全部 | 复数（指人）/ 单数（指整体） |
| none | 三者及以上 | 都不 | 单数或复数 |

例句：

- **Both** of my parents are teachers.
- **Either** of the answers is correct.
- **Neither** of the two plans works.
- **All** of the students passed.
- **None** of the information is useful.

## 2. 关联结构

- `both ... and ...`：两者都  
  **Both** Tom **and** I are engineers.
- `either ... or ...`：要么……要么……  
  **Either** you **or** he has to go.
- `neither ... nor ...`：既不……也不……  
  **Neither** the server **nor** the clients are ready.

`either ... or ...` 和 `neither ... nor ...` 连接主语时，谓语遵循**就近原则**：

- Neither you nor **he is** right.
- Either the students or **the teacher is** coming.

## 3. each 与 every

| 词 | 范围 | 用法 |
|---|---|---|
| each | 两者或以上，强调个体 | 可作主语、宾语、定语 |
| every | 三者或以上，强调整体中的每一个 | 只能作定语，不能直接接 of |

- **Each** student has a laptop.
- **Every** student has a laptop.
- **Each of** the students has a laptop.
- 误：Every of the students...
- 正：**Every one of** the students...

`each` 和 `every` 作主语或修饰主语时，谓语用单数：

- Each of them **is** ready.
- Every room **has** a camera.',
    p.path || p.id || '/',
    p.depth + 1,
    40,
    '对比两者与三者以上的范围表达，掌握关联结构及 each 与 every 的用法。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '代词：不定代词与指示代词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'both / either / neither 与 all / none' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'another / other / the other / others / the others',
    '这是初中阶段最容易混的一组，先看表格：

| 形式 | 含义 | 后面接什么 | 例子 |
|---|---|---|---|
| another | 另一个（不确定的） | 单数可数名词 | another book |
| other | 其他的 | 复数名词或不可数名词 | other books |
| the other | 两者中的另一个 | 单数名词 | the other hand |
| others | 其他的一些 | 不接名词 | Some like tea; others like coffee. |
| the others | 其余全部 | 不接名词 | Five passed; the others failed. |

## 1. another

`another = an + other`，表示“再一个、另一个”，后面接单数可数名词：

- I need **another** hour.
- Would you like **another** cup of tea?

也可表示“再、又”：

- We need **another** two servers. = We need **two more** servers.

## 2. other

`other` 是形容词，后面接复数名词或不可数名词：

- **Other** students are waiting.
- Do you have **other** information?

## 3. the other

强调“剩下的那一个”，通常用于两者之间：

- One hand is clean; **the other** hand is dirty.
- I have two laptops. One is old; **the other** is new.

## 4. others 与 the others

`others = other + 复数名词`，泛指“其他一些”；`the others` 指“其余全部”：

- Some people like remote work; **others** prefer the office.（泛指其他人）
- Ten students came; **the others** stayed home.（其余全部）

## 5. 记忆口诀

- 单数泛指用 **another**
- 复数泛指用 **other + 复数**
- 两者剩下的用 **the other**
- 泛指复数不接名词用 **others**
- 其余全部用 **the others**',
    p.path || p.id || '/',
    p.depth + 1,
    50,
    '用表格和口诀分清 another、other、the other、others 与 the others 的含义和搭配。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '代词：不定代词与指示代词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'another / other / the other / others / the others' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '复合不定代词',
    '## 1. 构成

| 类别 | some | any | no | every |
|---|---|---|---|---|
| 人 | somebody / someone | anybody / anyone | nobody / no one | everybody / everyone |
| 物 | something | anything | nothing | everything |
| 地点 | somewhere | anywhere | nowhere | everywhere |

## 2. 语法特点

- 作主语时，谓语用**单数**：  
  **Everyone is** here. / **Nothing is** impossible.
- 形容词修饰时，形容词要**后置**：  
  something **important** / nothing **new** / somewhere **quiet**
- `else` 也后置，所有格加在 `else` 上：  
  someone **else** / someone **else''s** book

## 3. 肯定与否定

- 肯定句常用 `some-`：I saw **somebody** in the room.
- 否定句、疑问句常用 `any-`：I didn''t see **anybody**.
- `no-` 本身是否定，谓语用肯定形式：**Nobody knows** the answer.',
    p.path || p.id || '/',
    p.depth + 1,
    60,
    '掌握复合不定代词的构成、语法特点以及肯定与否定语境下的选择。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '代词：不定代词与指示代词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '复合不定代词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '指示代词',
    '## 1. this / that / these / those

| 形式 | 单复数 | 距离 | 例子 |
|---|---|---|---|
| this | 单数 | 近 | this book |
| these | 复数 | 近 | these books |
| that | 单数 | 远 | that building |
| those | 复数 | 远 | those buildings |

## 2. 指代前文或下文

- 指代下文要说的内容，常用 `this`：**This** is what I mean: we need more tests.
- 指代上文已经提到的内容，常用 `that`：He was late. **That** made his manager angry.

## 3. that / those 的特殊用法

避免重复时，用 `that` 代替前面提到的单数名词，用 `those` 代替复数名词：

- The weather in Kunming is warmer than **that** in Beijing.（that = the weather）
- The servers here are faster than **those** in the old office.（those = the servers）',
    p.path || p.id || '/',
    p.depth + 1,
    70,
    '掌握 this/that/these/those 的远近指代、上下文指代及 that/those 的特殊用法。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '代词：不定代词与指示代词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '指示代词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '冠词的整体地图',
    '| 形式 | 名称 | 核心作用 |
|---|---|---|
| a / an | 不定冠词 | 泛指一个，或第一次提到 |
| the | 定冠词 | 特指双方都知道的那个 |
| 零冠词 | 不使用冠词 | 泛指复数 / 不可数，或固定搭配 |

先看名词类型，再选冠词：

| 名词类型 | 泛指 | 特指 |
|---|---|---|
| 可数单数 | a / an + 名词 | the + 名词 |
| 可数复数 | 零冠词 | the + 名词 |
| 不可数 | 零冠词 | the + 名词 |

例句：

- I need **a laptop**.（泛指一台）
- **The laptop** on my desk is new.（特指那一台）
- **Laptops** are useful.（泛指所有笔记本）
- **The laptops** in this room are new.（特指这些）
- **Water** is important.（泛指水）
- **The water** in this bottle is cold.（特指这瓶水）',
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '用整体地图看清 a/an、the 与零冠词的分工，按名词类型选择泛指或特指。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '冠词：a/an/the 与零冠词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '冠词的整体地图' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'a 还是 an：看发音',
    '规则不是“看首字母是不是元音字母”，而是**看单词开头的发音是不是元音音素**。

## 1. 用 an 的情况

- 元音音素开头：an apple, an engineer, an idea, an hour, an honest boy
- 不发音的 h：an hour, an honest man, an heir
- 读作元音的字母：an MBA, an X-ray, an SOS

## 2. 用 a 的情况

- 辅音音素开头：a book, a user, a university, a European country
- 以元音字母开头但读辅音：a university（/juː/）、a useful tool、a one-way street（/w/）
- 读作辅音的字母：a UFO, a USB cable

## 3. 快速判断

把单词读出来，听第一个音：

- `/juː/`、`/w/` 开头 → a
- 元音开头 → an',
    p.path || p.id || '/',
    p.depth + 1,
    20,
    '根据单词开头的音素而不是首字母选择 a 或 an，掌握常见例外。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '冠词：a/an/the 与零冠词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'a 还是 an：看发音' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'a / an 的核心用法',
    '## 1. 第一次提到

- I bought **a** monitor yesterday. **The** monitor is 27 inches.

## 2. 泛指一类中的任何一个

- **A** developer should write tests.（任何一个开发者）
- She is **an** engineer.（职业）

## 3. 表示“一”

- I need **a** minute.
- He gave me **a** hundred dollars.

## 4. 表示“每一”

- The system checks the status **once a minute**.
- I go to the gym **twice a week**.

## 5. 固定搭配

- a lot of
- a few / a little
- have a good time
- in a hurry
- make a decision
- take a break
- as a result
- a number of',
    p.path || p.id || '/',
    p.depth + 1,
    30,
    '掌握 a/an 表示第一次提到、泛指一类、表示“一”“每一”和固定搭配的用法。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '冠词：a/an/the 与零冠词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'a / an 的核心用法' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'the 的核心用法',
    '## 1. 再次提到

- I saw **a** dog. **The** dog was black.

## 2. 双方都知道

- Please close **the** door.（说话双方都知道是哪扇门）
- **The** manager is in a meeting.（我们都清楚指谁）

## 3. 独一无二

- **the** sun, **the** moon, **the** earth, **the** sky, **the** internet

## 4. 最高级、序数词、only

- She is **the** best developer on the team.
- This is **the** first version.
- He is **the** only person who knows the password.

## 5. 乐器、姓氏复数、江河海洋

- play **the** piano / **the** guitar
- **the** Smiths（史密斯一家）
- **the** Yangtze River / **the** Pacific Ocean

## 6. 固定搭配

- in **the** morning / afternoon / evening
- at **the** same time
- on **the** other hand
- **the** more, **the** better
- **the** day before yesterday
- all **the** time',
    p.path || p.id || '/',
    p.depth + 1,
    40,
    '掌握 the 表示再次提到、双方已知、独一无二、最高级、序数词等核心用法。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '冠词：a/an/the 与零冠词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'the 的核心用法' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '零冠词：什么时候什么都不加',
    '## 1. 复数名词或不可数名词表示泛指

- **Books** are expensive.
- **Water** boils at 100°C.
- **Software** changes quickly.

## 2. 三餐、球类、棋类、学科、语言

- have **breakfast** / **lunch** / **dinner**
- play **football** / **basketball** / **chess**
- study **math** / **English**

注意：三餐前有形容词时可以加冠词：a delicious **dinner**。

## 3. 交通方式

- by **bus** / **train** / **car** / **plane**
- on **foot**

## 4. 专有名词

- **China**, **Beijing**, **Tom**, **Monday**, **Christmas**

注意：由普通名词构成的专有名词常加 the：**the** Great Wall, **the** United States。

## 5. 学校、医院等表示“用途”时

| 表达 | 含义 |
|---|---|
| go to school | 去上学（目的） |
| go to the school | 去那所学校（地点） |
| in hospital | 住院 |
| in the hospital | 在医院里（可能是探望） |
| at table | 在吃饭 |
| at the table | 在桌子旁 |',
    p.path || p.id || '/',
    p.depth + 1,
    50,
    '梳理复数或不可数泛指、三餐球类学科语言、交通方式和专有名词前用零冠词的规则。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '冠词：a/an/the 与零冠词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '零冠词：什么时候什么都不加' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '固定搭配对比',
    '| 零冠词 | 加 the |
|---|---|
| go to school 上学 | go to the school 去学校 |
| go to bed 睡觉 | go to the bed 走到床边 |
| in class 上课 | in the class 在班里 |
| at night 在夜里 | in the night 在夜间（特定夜晚） |
| take place 发生 | take the place of 代替 |
| in charge of 负责 | in the charge of 由……负责 |',
    p.path || p.id || '/',
    p.depth + 1,
    60,
    '对比 go to school 与 go to the school 等零冠词和加 the 的固定搭配差异。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '冠词：a/an/the 与零冠词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '固定搭配对比' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '基数词：表示数量',
    '## 1. 基本构成

| 范围 | 构成 | 例子 |
|---|---|---|
| 1–12 | 独立单词 | one, two, three, four, five, six, seven, eight, nine, ten, eleven, twelve |
| 13–19 | 多为 `-teen` | thirteen, fourteen, fifteen, eighteen |
| 20–90 整十 | 多为 `-ty` | twenty, thirty, forty, fifty, eighty |
| 21–99 | 十位 + 连字符 + 个位 | twenty-one, forty-five, ninety-nine |
| 100 | hundred | one hundred |
| 1,000 | thousand | one thousand |
| 1,000,000 | million | one million |

注意拼写易错词：

- **forty**（不是 fourty）
- **fifteen**（不是 fiveteen）
- **eighteen**（只有一个 t）
- **ninth**（去 e）
- **twelfth**（f 变 v）

## 2. hundred / thousand / million 的单复数

前面有具体数字时，用单数：

- two **hundred** students
- five **thousand** dollars
- three **million** users

表示“成百上千、成千上万”时，用复数 + of：

- **hundreds of** people
- **thousands of** servers
- **millions of** records

不能说 `two hundreds students`。

## 3. 大数的读法

从右往左每三位一组：

- 1,234 → one thousand two hundred and thirty-four
- 12,345 → twelve thousand three hundred and forty-five
- 1,000,000 → one million

英式英语常在百位和十位之间加 `and`，美式可省略。',
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '掌握基数词的基本构成、hundred/thousand/million 的单复数和大数读法。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '数词：基数词与序数词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '基数词：表示数量' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '序数词：表示顺序',
    '## 1. 基本变化

| 基数词 | 序数词 | 规律 |
|---|---|---|
| one | first | 特殊 |
| two | second | 特殊 |
| three | third | 特殊 |
| four | fourth | 加 th |
| five | fifth | ve → f + th |
| eight | eighth | 加 h |
| nine | ninth | 去 e 加 th |
| twelve | twelfth | ve → f + th |
| twenty | twentieth | y → i + eth |
| twenty-one | twenty-first | 只变个位 |

## 2. 口诀

**一、二、三特殊记；th 从四起；八加 h，九去 e；f 来把 ve 替；整十 y 变 ie，再加 th；若是几十几，只变个位就可以。**

## 3. 序数词前的冠词

序数词前通常加 `the`：

- **the** first lesson
- **the** second floor
- **the** twentieth century

表示“再一个、又一个”时用 `a/an`：

- I need **a second** chance.（再来一次机会）
- He ate **a third** apple.（又吃了第三个）

## 4. 序数词的其他用法

- 日期：May **1st**（读作 May the first）
- 楼层：the **third** floor
- 名次：He came **first** in the race.（作副词时不加 the）
- 分数分母：one **third**',
    p.path || p.id || '/',
    p.depth + 1,
    20,
    '掌握序数词的变化规则、记忆口诀、前面的冠词及其他常见用法。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '数词：基数词与序数词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '序数词：表示顺序' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '分数、小数、百分数',
    '## 1. 分数

规则：**分子用基数词，分母用序数词；分子大于 1 时，分母加 s。**

| 分数 | 读法 |
|---|---|
| 1/2 | one half / a half |
| 1/3 | one third |
| 2/3 | two thirds |
| 1/4 | one quarter / one fourth |
| 3/4 | three quarters / three fourths |
| 1/5 | one fifth |
| 2/5 | two fifths |

例句：

- **Two thirds** of the students passed the exam.
- **Three quarters** of the code is covered by tests.

注意：分数作主语时，谓语取决于 `of` 后面的名词：

- Two thirds of the **water is** clean.
- Two thirds of the **students are** here.

## 2. 小数

小数点读作 `point`，小数点后逐位读：

- 0.5 → zero point five / point five
- 1.25 → one point two five
- 3.1415 → three point one four one five

## 3. 百分数

百分号读作 `percent`：

- 25% → twenty-five percent
- 100% → one hundred percent',
    p.path || p.id || '/',
    p.depth + 1,
    30,
    '掌握分数、小数和百分数的英语表达规则与常见读法。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '数词：基数词与序数词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '分数、小数、百分数' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '年份、日期与时刻',
    '## 1. 年份

| 年份 | 常见读法 |
|---|---|
| 1998 | nineteen ninety-eight |
| 2008 | two thousand and eight |
| 2024 | twenty twenty-four |
| 1900 | nineteen hundred |

表示“在某个年代”：

- in the **1990s**（读作 the nineteen nineties）
- in the **21st century**

## 2. 日期

- 5 月 1 日：May 1st / May the first
- 在具体某天用 `on`：**on** May 1st
- 只有月份或年份用 `in`：**in** May, **in** 2024

## 3. 时刻

| 时间 | 读法 |
|---|---|
| 7:00 | seven o''clock |
| 7:15 | a quarter past seven / seven fifteen |
| 7:30 | half past seven / seven thirty |
| 7:45 | a quarter to eight / seven forty-five |
| 9:05 | five past nine / nine oh five |',
    p.path || p.id || '/',
    p.depth + 1,
    40,
    '掌握年份、日期和时刻的英语表达方式与常见介词搭配。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '数词：基数词与序数词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '年份、日期与时刻' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '编号与页码',
    '## 1. 编号的两种表达

- 名词 + 基数词：Lesson **One**, Room **302**, Bus **No. 5**
- the + 序数词 + 名词：**the first** lesson, **the third** room

注意：编号中的名词和数词首字母通常大写。

## 2. 页码

- Page **20**（读作 page twenty）
- **the twentieth** page',
    p.path || p.id || '/',
    p.depth + 1,
    50,
    '掌握编号的两种表达方式及页码的读法。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '数词：基数词与序数词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '编号与页码' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '常见数量表达',
    '## 1. another + 数词 + 复数 = 数词 + more + 复数

- **another two hours** = **two more hours** 再两个小时
- **another three servers** = **three more servers** 再三台服务器

## 2. in one''s + 整十复数

表示“在某人几十多岁时”：

- He learned to code **in his thirties**.
- She is **in her twenties**.

## 3. 约数

- **a few** days 几天
- **several** times 几次
- **dozens of** people 几十人
- **tens of thousands of** users 数万用户',
    p.path || p.id || '/',
    p.depth + 1,
    60,
    '掌握 another two / two more、in one''s thirties 和约数的常见数量表达。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '数词：基数词与序数词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '常见数量表达' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '形容词：修饰名词和代词',
    '## 1. 三种主要位置

| 位置 | 作用 | 例子 |
|---|---|---|
| 名词前 | 定语 | a **clean** room |
| 系动词后 | 表语 | The room is **clean**. |
| 宾语后 | 宾语补足语 | We keep the room **clean**. |

例句：

- This is a **useful** tool.（定语）
- The tool is **useful**.（表语）
- We found the tool **useful**.（宾语补足语）

## 2. 形容词作表语时，主语不能是“人”的情况

有些形容词只作表语，不能放在名词前，如 `afraid, alive, asleep, alone, ill, well`：

- The baby is **asleep**.
- 误：an asleep baby
- 正：a **sleeping** baby

`ill` 表示“生病的”时通常作表语；作定语常用 `sick`：

- He is **ill**.
- a **sick** child

## 3. 多个形容词的顺序

多个形容词修饰同一个名词时，大致顺序是：

**限定词 → 观点 → 大小 → 年龄 → 形状 → 颜色 → 来源 → 材料 → 用途 → 名词**

例子：

- a **beautiful small old round brown French wooden writing** desk
- two **nice big new** servers

初中阶段不必背全，记住常用顺序即可：**观点 + 大小 + 年龄 + 颜色 + 来源 + 材料**。

## 4. 以 -ly 结尾的形容词

不是所有 `-ly` 结尾的词都是副词：

| 词 | 词性 | 含义 |
|---|---|---|
| friendly | 形容词 | 友好的 |
| lovely | 形容词 | 可爱的 |
| lonely | 形容词 | 孤独的 |
| likely | 形容词 | 可能的 |
| daily | 形容词 / 副词 | 每天的 / 每天 |

- She is a **friendly** person.
- 误：She speaks to me friendly.
- 正：She speaks to me **in a friendly way**.',
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '掌握形容词作定语、表语、宾补的位置，多个形容词的顺序及以 -ly 结尾的形容词。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '形容词与副词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '形容词：修饰名词和代词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '副词：修饰动词、形容词、副词和句子',
    '## 1. 副词的功能

| 修饰对象 | 例子 |
|---|---|
| 动词 | He runs **quickly**. |
| 形容词 | The code is **very** clean. |
| 副词 | He works **quite** carefully. |
| 整个句子 | **Luckily**, the test passed. |

## 2. 构成方式

| 规则 | 例子 |
|---|---|
| 形容词 + ly | quick → quickly, careful → carefully |
| 以 y 结尾，变 y 为 i 加 ly | happy → happily, easy → easily |
| 以 le 结尾，去 e 加 y | simple → simply, possible → possibly |
| 特殊变化 | true → truly, full → fully, good → well |

注意：`fast`, `hard`, `early`, `late`, `high`, `low`, `near`, `far` 等形容词和副词同形。

## 3. 副词的分类

| 类别 | 常见词 |
|---|---|
| 时间 | now, then, today, yesterday, soon, already |
| 地点 | here, there, everywhere, outside, upstairs |
| 方式 | quickly, carefully, slowly, well |
| 程度 | very, quite, rather, too, so, much |
| 频度 | always, usually, often, sometimes, seldom, never |

## 4. 副词的位置

- **方式副词**：动词后或宾语后  
  He solved the problem **quickly**.
- **频度副词**：实义动词前，be 动词 / 助动词后  
  He **always** arrives early. / He is **always** late. / He has **never** failed.
- **程度副词**：修饰形容词或副词时放在前面  
  The test is **very** hard. / He runs **quite** fast.
- **句子副词**：放句首，用逗号隔开  
  **Unfortunately**, the server crashed.',
    p.path || p.id || '/',
    p.depth + 1,
    20,
    '了解副词的功能、构成方式、分类和位置，避开同形词的用法陷阱。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '形容词与副词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '副词：修饰动词、形容词、副词和句子' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '形容词与副词的转换',
    '## 1. 常见转换

| 形容词 | 副词 | 例句 |
|---|---|---|
| careful | carefully | Drive **carefully**. |
| quick | quickly | He answered **quickly**. |
| happy | happily | They lived **happily**. |
| good | well | She sings **well**. |
| true | truly | I **truly** believe it. |

## 2. 同形词

| 词 | 形容词 | 副词 |
|---|---|---|
| fast | a fast car | run fast |
| hard | hard work | work hard |
| early | an early train | arrive early |
| late | a late reply | arrive late |
| high | a high wall | jump high |

## 3. 加 -ly 后意思变化的词

| 词 | 含义 | 加 -ly 后 | 含义 |
|---|---|---|---|
| hard | 努力地 / 硬的 | hardly | 几乎不 |
| late | 晚地 / 迟的 | lately | 最近 |
| high | 高高地 | highly | 高度地、非常 |
| near | 靠近地 | nearly | 几乎 |
| most | 最 | mostly | 主要地 |

例句：

- He works **hard**.（努力工作）
- He **hardly** works.（几乎不工作）
- He arrived **late**.（迟到了）
- I haven''t seen him **lately**.（最近）',
    p.path || p.id || '/',
    p.depth + 1,
    30,
    '掌握形容词变副词的常见方式、同形词，以及加 -ly 后意思变化的词。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '形容词与副词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '形容词与副词的转换' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '系动词后接形容词',
    '系动词表示状态或变化，后面接形容词作表语，不接副词：

| 类型 | 系动词 | 例子 |
|---|---|---|
| 状态 | be | The room is **clean**. |
| 感官 | look, sound, smell, taste, feel | The code looks **clean**. |
| 变化 | become, get, turn, grow, go | The sky turned **dark**. |
| 保持 | stay, keep, remain | Please stay **calm**. |
| 似乎 | seem, appear | He seems **tired**. |

注意：

- The soup tastes **good**.（不是 well）
- The music sounds **beautiful**.（不是 beautifully）
- He feels **well** today.（well 表示“身体好”，是形容词）',
    p.path || p.id || '/',
    p.depth + 1,
    40,
    '掌握状态、感官、变化、保持、似乎等系动词后接形容词作表语的规则。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '形容词与副词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '系动词后接形容词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '变化规则',
    '## 1. 规则变化

| 形容词 / 副词 | 变化方式 | 比较级 | 最高级 |
|---|---|---|---|
| tall | 一般加 er / est | taller | tallest |
| nice | 以 e 结尾加 r / st | nicer | nicest |
| big | 重读闭音节，双写末尾辅音 | bigger | biggest |
| happy | 辅音 + y，变 y 为 i | happier | happiest |
| careful | 多音节，加 more / most | more careful | most careful |
| slowly | 多音节副词，加 more / most | more slowly | most slowly |

## 2. 双音节词的处理

以 `-y`、`-ow`、`-er`、`-le` 结尾的双音节词，通常加 `er / est`：

- happy → happier → happiest
- narrow → narrower → narrowest
- clever → cleverer → cleverest
- simple → simpler → simplest

其他双音节词通常加 `more / most`：

- useful → more useful → most useful
- careful → more careful → most careful
- boring → more boring → most boring

## 3. 不规则变化

| 原级 | 比较级 | 最高级 |
|---|---|---|
| good / well | better | best |
| bad / badly | worse | worst |
| many / much | more | most |
| little | less | least |
| far | farther / further | farthest / furthest |
| old | older / elder | oldest / eldest |

`farther` 多指距离，`further` 还可表示“进一步的”；`elder` 只用于家人之间的长幼。',
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '掌握比较级和最高级的规则变化、双音节词处理与不规则变化。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '比较级与最高级')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '变化规则' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '比较级句型',
    '## 1. A + 比较级 + than + B

- My laptop is **newer than** yours.
- This server runs **faster than** that one.

比较对象要一致：

- 正：My phone is newer than **Tom''s**.
- 误：My phone is newer than **Tom**.

## 2. 比较级前的修饰词

可用 `much, far, even, a lot, a little, slightly` 等修饰，不能再用 `very`：

- This book is **much more** interesting.
- He runs **a little faster** than me.
- 误：He runs **very faster**.

## 3. 越来越……

`比较级 + and + 比较级`：

- The weather is getting **warmer and warmer**.
- The service is becoming **more and more** popular.

多音节词用 `more and more + 原级`。

## 4. 越……越……

`the + 比较级, the + 比较级`：

- **The more** you practice, **the better** you become.
- **The earlier** you start, **the sooner** you finish.

## 5. less / more

- This task is **less difficult** than that one.
- This task is **more difficult** than that one.

## 6. 比较级表示“两者中较……的”

- He is **the taller** of the two.
- This is **the better** of the two options.',
    p.path || p.id || '/',
    p.depth + 1,
    20,
    '掌握 than 句型、比较级修饰词、越来越/越……越……、less/more 等表达。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '比较级与最高级')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '比较级句型' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '最高级句型',
    '## 1. the + 最高级 + 范围

范围用 `in`（地点、团体）或 `of`（同类群体）：

- She is **the best** developer **on the team**.
- This is **the tallest** building **in the city**.
- He is **the youngest of** the three.

## 2. one of the + 最高级 + 复数名词

- It is **one of the most popular** frameworks.
- She is **one of the best** engineers in the company.

## 3. 最高级前不加 the 的情况

前面有物主代词或名词所有格时：

- This is **my best** friend.
- **Tom''s greatest** achievement

## 4. 最高级作副词时不加 the

- He works **hardest** when the deadline is near.
- She sings **best** in the morning.',
    p.path || p.id || '/',
    p.depth + 1,
    30,
    '掌握 the + 最高级 + 范围、one of the + 最高级以及最高级前不加 the 的情况。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '比较级与最高级')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '最高级句型' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'as ... as 结构',
    '## 1. 肯定：as + 原级 + as

- This server is **as fast as** that one.
- He speaks English **as well as** his manager.

## 2. 否定：not as / so + 原级 + as

- This server is **not as fast as** that one.
- He doesn''t speak English **as well as** his manager.

## 3. 倍数与程度

- This room is **twice as large as** that one.
- This room is **half as large as** that one.
- 误：twice as larger as

## 4. as ... as 中间用原级

- 正：as **tall** as
- 误：as **taller** as',
    p.path || p.id || '/',
    p.depth + 1,
    40,
    '掌握 as...as 肯定与否定结构、倍数和程度表达，以及中间必须用原级。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '比较级与最高级')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'as ... as 结构' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '时间介词：in / on / at',
    '## 1. at：具体时刻、短暂时间点

- at **7 o''clock**
- at **noon** / at **night** / at **midnight**
- at **Christmas** / at **the weekend**（英式）
- at **this moment**

`at` 强调“时间点”。

## 2. on：具体某一天或某天的某段时间

- on **Monday**
- on **May 1st**
- on **New Year''s Day**
- on **the morning of May 1st**
- on **a cold winter morning**

只要落到“具体某一天”，就用 `on`。

## 3. in：月份、季节、年份、世纪、较长时段

- in **May**
- in **summer**
- in **2024**
- in **the 21st century**
- in **the morning / afternoon / evening**
- in **two hours**（两小时后，表将来）

## 4. 对比记忆

| 表达 | 介词 | 原因 |
|---|---|---|
| ______ 7:30 | at | 具体时刻 |
| ______ Monday | on | 具体某天 |
| ______ the morning | in | 一天中的时段 |
| ______ the morning of May 1st | on | 具体某天的时段 |
| ______ May | in | 月份 |
| ______ 2024 | in | 年份 |

## 5. 其他时间介词

| 介词 | 含义 | 例子 |
|---|---|---|
| for | 持续一段时间 | for two hours |
| during | 在……期间 | during the meeting |
| since | 自从（接时间点） | since 2020 |
| until / till | 直到 | until Friday |
| by | 到……为止 | by Friday |
| before / after | 在……之前 / 之后 | before lunch |
| within | 在……之内 | within a week |',
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '按时间点、天、较长时段梳理 in/on/at 的分工，并补充其他时间介词。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '介词：时间、地点与方位')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '时间介词：in / on / at' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '地点介词：in / on / at',
    '## 1. 基本区别

| 介词 | 核心含义 | 例子 |
|---|---|---|
| at | 把地点看作一个点 | at the bus stop, at school, at the door |
| on | 在某个表面上 | on the desk, on the wall, on the floor |
| in | 在某个空间内部 | in the box, in the room, in the city |

## 2. 城市、国家、街道、门牌号

- **in** Beijing / **in** China（城市、国家用 in）
- **on** Main Street（街道用 on）
- **at** 25 Main Street（门牌号用 at）

## 3. 常见地点搭配

- at **home** / at **work** / at **school** / at **the airport**
- on **the bus** / on **the train** / on **the plane**（乘坐大型交通工具）
- in **the car** / in **a taxi**（小型交通工具）',
    p.path || p.id || '/',
    p.depth + 1,
    20,
    '区分 in/on/at 表示地点时的基本差别及城市、国家、街道、门牌号的用法。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '介词：时间、地点与方位')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '地点介词：in / on / at' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '方位介词',
    '## 1. 前后左右

| 介词 | 含义 | 例子 |
|---|---|---|
| in front of | 在……前面（外部） | in front of the building |
| in the front of | 在……前部（内部） | in the front of the classroom |
| behind | 在……后面 | behind the door |
| beside / next to | 在……旁边 | beside the window |
| near | 在……附近 | near the station |

## 2. between 与 among

- **between**：两者之间，或明确的多者之间  
  between you and me  
  between the two servers
- **among**：三者或以上，不强调具体个体  
  among the students

## 3. above / over / on

| 介词 | 含义 | 例子 |
|---|---|---|
| above | 在上方，不一定接触，不一定是正上方 | The clock is above the door. |
| over | 在正上方，或覆盖 | A lamp hangs over the table. |
| on | 在表面并接触 | The book is on the table. |

## 4. below / under / beneath

- **below**：在下方，不一定正下方
- **under**：在正下方，或被覆盖
- **beneath**：较正式，类似 under

## 5. across / through / over

| 介词 | 含义 | 例子 |
|---|---|---|
| across | 从表面横穿 | walk across the street |
| through | 从内部穿过 | walk through the forest |
| over | 从上方越过 | jump over the wall |',
    p.path || p.id || '/',
    p.depth + 1,
    30,
    '掌握前后左右、between/among、above/over/on、below/under 和 across/through/over 的辨析。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '介词：时间、地点与方位')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '方位介词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '移动方向介词',
    '| 介词 | 含义 | 例子 |
|---|---|---|
| to | 朝……去 | go to school |
| into | 进入……内部 | walk into the room |
| out of | 从……出来 | get out of the car |
| onto | 到……表面 | jump onto the stage |
| off | 从……离开 / 脱落 | fall off the bike |
| along | 沿着 | walk along the river |
| around | 环绕 | travel around the world |
| up / down | 向上 / 向下 | go up the stairs |',
    p.path || p.id || '/',
    p.depth + 1,
    40,
    '掌握 to、into、out of、onto、off、along、around、up/down 等移动方向介词。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '介词：时间、地点与方位')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '移动方向介词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '常见介词搭配',
    '## 1. 动词 + 介词

| 搭配 | 含义 |
|---|---|
| depend on | 依靠 |
| listen to | 听 |
| look after | 照顾 |
| look for | 寻找 |
| wait for | 等待 |
| arrive in / at | 到达 |
| belong to | 属于 |
| talk about | 谈论 |
| think about / of | 考虑 / 想起 |
| pay for | 支付 |

## 2. 形容词 + 介词

| 搭配 | 含义 |
|---|---|
| be good at | 擅长 |
| be interested in | 对……感兴趣 |
| be afraid of | 害怕 |
| be proud of | 为……骄傲 |
| be full of | 充满 |
| be famous for | 因……而著名 |
| be different from | 与……不同 |
| be similar to | 与……相似 |

## 3. 其他固定搭配

- **because of** 因为
- **instead of** 代替
- **thanks to** 多亏
- **according to** 根据
- **in order to** 为了
- **as a result of** 由于',
    p.path || p.id || '/',
    p.depth + 1,
    50,
    '积累动词 + 介词、形容词 + 介词及其他常见固定搭配。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '介词：时间、地点与方位')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '常见介词搭配' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '连词的两大类',
    '| 类别 | 作用 | 常见词 |
|---|---|---|
| 并列连词 | 连接地位平等的词、短语或分句 | and, but, or, so, for, nor |
| 从属连词 | 引导从句，使从句从属于主句 | when, if, because, although, so that ... |

并列连词连接的两个部分可以互换位置而意思基本不变；从属连词引导的从句通常不能独立存在。',
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '区分并列连词与从属连词的作用和结构特点。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '连词：并列与从属')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '连词的两大类' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '并列连词',
    '## 1. and：并列、递进

- I opened the laptop **and** started coding.
- She is smart **and** hard-working.

## 2. but：转折

- The task is hard, **but** it is interesting.
- He tried, **but** he failed.

## 3. or：选择、否则

- Tea **or** coffee?
- Hurry up, **or** you will miss the train.

## 4. so：结果

- It was raining, **so** we stayed inside.
- The test failed, **so** we fixed the bug.

## 5. for：原因（书面语）

- He must be ill, **for** he looks pale.

## 6. 关联并列连词

| 结构 | 含义 | 主谓一致 |
|---|---|---|
| both ... and ... | 两者都 | 复数 |
| not only ... but also ... | 不仅……而且…… | 就近原则 |
| either ... or ... | 要么……要么…… | 就近原则 |
| neither ... nor ... | 既不……也不…… | 就近原则 |

例句：

- **Both** Tom **and** Jerry **are** engineers.
- **Not only** the students **but also** the teacher **is** excited.
- **Either** you **or** I **am** on duty.
- **Neither** the server **nor** the clients **are** ready.

## 7. 不能同时使用的连词

英语里一个逻辑关系只用一个连词：

- 误：**Because** it was raining, **so** we stayed home.
- 正：**Because** it was raining, we stayed home.
- 正：It was raining, **so** we stayed home.

- 误：**Although** he is young, **but** he knows a lot.
- 正：**Although** he is young, he knows a lot.
- 正：He is young, **but** he knows a lot.',
    p.path || p.id || '/',
    p.depth + 1,
    20,
    '掌握 and/but/or/so/for 的逻辑关系、关联并列连词及不能同时使用的连词。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '连词：并列与从属')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '并列连词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '从属连词',
    '## 1. 时间状语从句

| 连词 | 含义 | 例子 |
|---|---|---|
| when | 当……时 | When I arrived, the meeting had started. |
| while | 当……时（持续性） | While I was coding, he called me. |
| before | 在……之前 | Wash your hands before you eat. |
| after | 在……之后 | After he finished, he left. |
| as soon as | 一……就…… | I will call you as soon as I arrive. |
| until / till | 直到 | Wait here until I come back. |
| since | 自从 | I have known him since 2020. |

## 2. 条件状语从句

| 连词 | 含义 | 例子 |
|---|---|---|
| if | 如果 | If it rains, we will stay home. |
| unless | 除非 | You will fail unless you work harder. |
| as long as | 只要 | You can go as long as you finish the task. |

## 3. 原因状语从句

| 连词 | 含义 | 语气 |
|---|---|---|
| because | 因为 | 最强，回答 why |
| since | 既然 | 对方已知 |
| as | 由于 | 较弱，常放句首 |
| now that | 既然 | 口语、书面均可 |

- I stayed home **because** I was ill.
- **Since** you are here, let''s start.

## 4. 让步状语从句

| 连词 | 含义 | 例子 |
|---|---|---|
| although / though | 虽然 | Although it was late, he kept working. |
| even though | 即使、尽管 | Even though he was tired, he finished. |
| even if | 即使 | Even if it rains, we will go. |
| while | 然而（对比） | Some like tea, while others like coffee. |

## 5. 目的状语从句

- `so that` / `in order that` + 从句：为了……
- 主句 + `so that` + 主语 + `can / could / may / might` + 动词原形

例句：

- I turned on the light **so that** I could see clearly.
- Speak louder **so that** everyone can hear you.

## 6. 结果状语从句

- `so + 形容词 / 副词 + that ...`
- `such + 名词短语 + that ...`

例句：

- The test was **so** hard **that** nobody passed.
- It was **such** a hard test **that** nobody passed.

## 7. 比较状语从句

- `than`：He runs faster **than** I do.
- `as ... as`：She is as tall **as** her sister.',
    p.path || p.id || '/',
    p.depth + 1,
    30,
    '掌握时间、条件、原因、让步、目的、结果、比较等状语从句的引导词。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '连词：并列与从属')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '从属连词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '主将从现',
    '在**时间状语从句**和**条件状语从句**中，如果主句用一般将来时，从句要用一般现在时表示将来：

- I will call you when I **arrive**.（不是 will arrive）
- If it **rains** tomorrow, we will cancel the trip.（不是 will rain）
- I will tell him as soon as he **comes** back.

主句是祈使句时，从句也用一般现在时：

- **Turn** off the lights before you **leave**.',
    p.path || p.id || '/',
    p.depth + 1,
    40,
    '掌握时间、条件状语从句中主句将来时、从句一般现在时的规则。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '连词：并列与从属')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '主将从现' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '易混辨析',
    '## 1. because 与 because of

- `because` + 句子：I stayed home **because** it was raining.
- `because of` + 名词 / 代词 / 动名词：I stayed home **because of** the rain.

## 2. when / while / as

| 连词 | 侧重点 |
|---|---|
| when | 既可指时间点，也可指时间段 |
| while | 强调“在……期间”，常与进行时连用 |
| as | 强调“随着、一边……一边……” |

- **When** I got home, he was cooking.
- **While** I was cooking, he was watching TV.
- **As** I grew older, I became more careful.

## 3. although 与 though

两者基本同义，`although` 更正式，通常放句首；`though` 更口语，可放句末：

- **Although** it was late, we continued.
- It was late. We continued, **though**.

## 4. if 与 whether

- `if` 引导条件状语从句；引导宾语从句时表示“是否”，但不能直接跟 `or not`。
- `whether` 可跟 `or not`，也可用于介词后。

- I don''t know **if / whether** he will come.
- I don''t know **whether or not** he will come.
- 误：I don''t know if or not he will come.',
    p.path || p.id || '/',
    p.depth + 1,
    50,
    '辨析 because 与 because of、when/while/as、although/though、if/whether。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '连词：并列与从属')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '易混辨析' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '情态动词的共同特点',
    '1. 后面接**动词原形**：He can **swim**.
2. 没有人称和数的变化：He can swim.（不是 cans）
3. 否定直接加 `not`：can''t, mustn''t, shouldn''t
4. 疑问句把情态动词提前：**Can** you help me?
5. 不能单独作谓语：误 He can. 正 He can swim.
6. 大多数情态动词没有进行时和完成时（`must have done` 等属进阶用法）。',
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '了解情态动词后接原形、无人称变化、否定与疑问构成等特点。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '情态动词：can/may/must/should')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '情态动词的共同特点' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'can 与 could',
    '## 1. 表示能力

- I **can** write Java.
- She **could** swim when she was five.
- `be able to` 可以替代 `can`，并且有更多时态形式：  
  I **will be able to** finish it tomorrow.

## 2. 表示许可

- You **can** use my laptop.
- **Could** I borrow your pen?（更委婉）

## 3. 表示请求

- **Can** you open the window?
- **Could** you help me with this bug?（更礼貌）

## 4. 表示推测（主要用于否定和疑问）

- It **can''t** be true.（不可能是真的）
- **Can** he be at home now?（他现在可能在家吗？）

`could` 表示推测时语气更不确定：

- It **could** rain later.',
    p.path || p.id || '/',
    p.depth + 1,
    20,
    '掌握 can/could 表示能力、许可、请求和推测的用法与区别。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '情态动词：can/may/must/should')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'can 与 could' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'may 与 might',
    '## 1. 表示许可

- **May** I come in?
- You **may** leave now.（较正式）

## 2. 表示推测：可能

`may / might` 表示“可能”，把握程度中等，`might` 比 `may` 更不确定：

- He **may** be in the office.
- She **might** know the answer.

## 3. 表示祝愿

- **May** you succeed!
- **May** you have a happy birthday!',
    p.path || p.id || '/',
    p.depth + 1,
    30,
    '掌握 may/might 表示许可、推测和祝愿的用法及语气差别。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '情态动词：can/may/must/should')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'may 与 might' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'must 与 have to',
    '## 1. must：主观义务

说话人认为“必须”：

- I **must** finish this today.
- You **must** wear a helmet.

## 2. have to：客观需要

外部规则、客观情况导致“不得不”：

- I **have to** wear a uniform at work.
- She **has to** get up early.

`have to` 有人称、数和时态变化：has to, had to, will have to。

## 3. mustn''t 与 don''t have to

这是最常考的一组：

| 形式 | 含义 |
|---|---|
| mustn''t | 禁止，不许 |
| don''t have to | 不必，没有义务 |

例句：

- You **mustn''t** smoke here.（禁止吸烟）
- You **don''t have to** come tomorrow.（明天不必来）

## 4. 对 Must ...? 的回答

- Must I finish it now?
- No, you **needn''t**. / No, you **don''t have to**.
- 不能用 `No, you mustn''t.`（那会变成“禁止”）

## 5. must 表示肯定推测

`must` 表示“一定”，把握程度很高：

- He **must** be at home. The light is on.
- She **must** be tired after the long trip.',
    p.path || p.id || '/',
    p.depth + 1,
    40,
    '区分 must 与 have to、mustn''t 与 don''t have to，以及 Must...? 的回答和 must 推测。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '情态动词：can/may/must/should')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'must 与 have to' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'should 与 ought to',
    '## 1. 表示建议

- You **should** take a break.
- You **shouldn''t** stay up late.

`ought to` 与 `should` 意思接近，语气稍正式：

- You **ought to** apologize.

## 2. 表示按常理推测

- He **should** be there by now.（按常理应该到了）

## 3. should have done（拓展）

表示“本应该做而没做”，初中阶段了解即可：

- You **should have told** me earlier.',
    p.path || p.id || '/',
    p.depth + 1,
    50,
    '掌握 should/ought to 表示建议和推测，以及 should have done 的拓展用法。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '情态动词：can/may/must/should')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'should 与 ought to' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    'need 的两种用法',
    '## 1. 情态动词

主要用于否定和疑问：

- You **needn''t** worry.
- **Need** I say more?

## 2. 实义动词

- I **need to** finish this task.
- He **needs to** rest.
- Do you **need to** go now?

注意：`needn''t` 后面直接跟动词原形；`don''t need to` 后面也跟动词原形，但 `need` 是实义动词。',
    p.path || p.id || '/',
    p.depth + 1,
    60,
    '区分 need 作情态动词和实义动词的句式与用法。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '情态动词：can/may/must/should')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = 'need 的两种用法' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '推测的把握程度',
    '| 把握程度 | 情态动词 | 例子 |
|---|---|---|
| 几乎肯定（肯定句） | must | He must be at home. |
| 可能 | may | He may be at home. |
| 可能性较小 | might / could | He might be at home. |
| 几乎肯定不（否定句） | can''t | He can''t be at home. |

注意：肯定推测用 `must`，否定推测用 `can''t`，一般不用 `mustn''t` 表示“不可能”。',
    p.path || p.id || '/',
    p.depth + 1,
    70,
    '按把握程度排列 must、may、might/could、can''t 等表推测的情态动词。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '情态动词：can/may/must/should')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '推测的把握程度' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '动词分类总览',
    '| 类别 | 能否单独作谓语 | 是否有完整词义 | 例子 |
|---|---|---|---|
| 实义动词 | 能 | 有 | run, write, build |
| 系动词 | 能（但不能单独表达完整动作） | 有（表示状态 / 变化） | be, look, become |
| 助动词 | 不能 | 无（或很弱） | be, do, have, will |

判断方法：

1. 这个词能不能单独作谓语？
2. 它后面要不要跟另一个动词？
3. 它有没有实际动作或状态含义？',
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '按能否单独作谓语和是否有完整词义，总览实义动词、系动词和助动词。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '动词分类：系动词、助动词与实义动词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '动词分类总览' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '实义动词',
    '## 1. 什么是实义动词

实义动词有完整词义，能单独作谓语，表示动作或状态。

- I **write** code every day.
- The server **runs** smoothly.
- She **loves** open source.

## 2. 及物动词与不及物动词

| 类型 | 特点 | 例子 |
|---|---|---|
| 及物动词 | 后面必须接宾语 | make, read, build, fix |
| 不及物动词 | 后面不接宾语 | sleep, arrive, happen, rise |
| 兼类动词 | 两种用法都可以 | run, start, stop, open |

例句：

- She **built** a website.（及物）
- The baby is **sleeping**.（不及物）
- The meeting **started** at nine.（不及物）
- We **started** the meeting at nine.（及物）

## 3. 双宾语与复合宾语

有些及物动词可以带两个宾语：

- give **me** **a book**
- send **him** **an email**
- show **us** **the result**

有些动词后接“宾语 + 宾语补足语”：

- make **me** **happy**
- keep **the room** **clean**
- find **the task** **difficult**',
    p.path || p.id || '/',
    p.depth + 1,
    20,
    '掌握实义动词的特点、及物与不及物动词、双宾语和复合宾语。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '动词分类：系动词、助动词与实义动词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '实义动词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '系动词',
    '## 1. 什么是系动词

系动词不表示具体动作，而是连接主语和表语，说明主语的状态、性质或变化。

## 2. 常见系动词

| 类型 | 系动词 | 例子 |
|---|---|---|
| 状态 | be | The room is clean. |
| 感官 | look, sound, smell, taste, feel | The code looks clean. |
| 变化 | become, get, turn, grow, go | The sky turned dark. |
| 保持 | stay, keep, remain | Please stay calm. |
| 似乎 | seem, appear | He seems tired. |

## 3. 系动词后接形容词

系动词后面的表语说明主语，通常用形容词，不用副词：

- The soup tastes **good**.
- 误：The soup tastes **well**.
- The music sounds **beautiful**.
- 误：The music sounds **beautifully**.

## 4. 变化类系动词的区别

- `become`：较正式，强调变成某种状态  
  He **became** a manager.
- `get`：口语常用，强调变化过程  
  It **gets** dark early in winter.
- `turn`：强调颜色或性质的转变  
  The leaves **turned** yellow.
- `go`：常接不好的变化  
  The milk **went** bad.',
    p.path || p.id || '/',
    p.depth + 1,
    30,
    '掌握系动词的特点、常见分类、后接形容词及变化类系动词的区别。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '动词分类：系动词、助动词与实义动词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '系动词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '助动词',
    '## 1. 助动词的作用

助动词本身没有完整词义，主要帮助构成时态、语态、否定和疑问。

| 助动词 | 作用 | 例子 |
|---|---|---|
| be | 进行时、被动语态 | is running, was built |
| do | 否定、疑问、强调 | don''t like, Do you know? |
| have | 完成时 | has finished |
| will / shall | 将来时 | will start |
| would | 过去将来、委婉语气 | would like |

## 2. do / does / did

- 否定：I **don''t** like coffee. / He **doesn''t** like coffee.
- 疑问：**Do** you like coffee? / **Does** he like coffee?
- 强调：I **do** believe you.

注意：`do / does / did` 后面用动词原形：

- 误：She didn''t **went**.
- 正：She didn''t **go**.

## 3. be 的三种身份

| 身份 | 作用 | 例子 |
|---|---|---|
| 系动词 | 表示“是、在” | He **is** a developer. |
| 助动词 | 构成进行时 / 被动 | He **is** coding. / The app **was** built. |
| 实义动词 | 表示“存在” | There **is** a bug. |

## 4. have 的两种身份

| 身份 | 作用 | 例子 |
|---|---|---|
| 实义动词 | 有、吃、经历 | I **have** a laptop. |
| 助动词 | 构成完成时 | I **have** finished. |',
    p.path || p.id || '/',
    p.depth + 1,
    40,
    '掌握助动词的作用、do/does/did 的用法及 be、have 的多重身份。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '动词分类：系动词、助动词与实义动词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '助动词' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '情态动词与助动词的区别',
    '| 对比项 | 助动词 | 情态动词 |
|---|---|---|
| 词义 | 基本没有 | 有（能力、许可、义务等） |
| 人称变化 | do/does/did, be 有变化 | 基本不变 |
| 后接形式 | 动词原形或分词 | 动词原形 |
| 例子 | do, be, have, will | can, may, must, should |',
    p.path || p.id || '/',
    p.depth + 1,
    50,
    '从词义、人称变化、后接形式和例子对比情态动词与助动词。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '动词分类：系动词、助动词与实义动词')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '情态动词与助动词的区别' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '三条构词路径',
    '| 方式 | 做法 | 例子 |
|---|---|---|
| 合成 | 两个或多个词组合成新词 | bed + room → bedroom |
| 派生 | 词根 + 前缀 / 后缀 | happy → unhappy → happiness |
| 转化 | 词形不变，词性改变 | book（书）→ book（预订） |',
    p.path || p.id || '/',
    p.depth + 1,
    10,
    '总览合成、派生、转化三条构词路径及典型例子。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '构词法初步：合成、派生与转化')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '三条构词路径' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '合成法',
    '## 1. 合成名词

| 组合方式 | 例子 |
|---|---|
| 名词 + 名词 | bedroom, keyboard, database, website |
| 形容词 + 名词 | blackboard, software, hardware |
| 动词 + 副词 | breakdown, checkout, setup |
| 介词 + 名词 | underground, afternoon |

写法有三种：

- 连写：bedroom, software, keyboard
- 连字符：e-mail, well-being
- 分开写：ice cream, living room

## 2. 合成形容词

| 结构 | 例子 | 含义 |
|---|---|---|
| 形容词 + 名词 + ed | kind-hearted | 心地善良的 |
| 名词 + 过去分词 | English-speaking | 说英语的 |
| 数词 + 名词 | five-year-old | 五岁的 |
| 副词 + 过去分词 | well-known | 著名的 |
| 形容词 + 现在分词 | hard-working | 勤奋的 |

注意：`five-year-old` 中的 `year` 用单数，因为整个结构作形容词：

- 正：a **five-year-old** boy
- 误：a **five-years-old** boy

## 3. 合成动词与合成副词

- 合成动词：update, download, upload, overcome
- 合成副词：however, therefore, everywhere, anywhere',
    p.path || p.id || '/',
    p.depth + 1,
    20,
    '掌握合成名词、合成形容词、合成动词与合成副词的构成和写法。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '构词法初步：合成、派生与转化')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '合成法' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '派生法：前缀',
    '前缀通常改变词义，不改变词性。

## 1. 否定前缀

| 前缀 | 含义 | 例子 |
|---|---|---|
| un- | 不 | unhappy, unable, unfair |
| in- | 不 | incorrect, invisible |
| im- | 不（用于 m/p/b 前） | impossible, impolite |
| il- | 不（用于 l 前） | illegal, illogical |
| ir- | 不（用于 r 前） | irregular, irrelevant |
| dis- | 不、相反 | disagree, disappear |
| non- | 非 | non-stop, non-fiction |

注意：`possible` 的否定是 `impossible`，不是 `unpossible`。

## 2. 其他常见前缀

| 前缀 | 含义 | 例子 |
|---|---|---|
| re- | 再、重新 | rewrite, restart, rebuild |
| pre- | 在……之前 | preview, preheat |
| post- | 在……之后 | postpone, postwar |
| sub- | 在下面、次级 | subway, subtitle |
| super- | 超级、在上 | superhero, supercomputer |
| over- | 过度、在上 | overwork, overestimate |
| under- | 不足、在下 | underpay, underground |
| mis- | 错误地 | mistake, misunderstand |
| co- | 共同 | cooperate, coworker |
| tele- | 远距离 | telephone, telescope |',
    p.path || p.id || '/',
    p.depth + 1,
    30,
    '掌握常见否定前缀和其他前缀的含义及构词方式。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '构词法初步：合成、派生与转化')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '派生法：前缀' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '派生法：后缀',
    '后缀通常改变词性，有时也改变词义。

## 1. 名词后缀

| 后缀 | 含义 | 例子 |
|---|---|---|
| -er / -or | 做某事的人或物 | teacher, developer, actor |
| -ist | 从事某种活动的人 | artist, scientist |
| -ness | 性质、状态 | happiness, darkness |
| -tion / -sion | 动作、过程 | creation, decision |
| -ment | 行为、结果 | development, movement |
| -ity | 性质、状态 | ability, security |
| -ance / -ence | 性质、状态 | importance, difference |
| -ship | 关系、身份 | friendship, leadership |
| -hood | 时期、身份 | childhood, neighborhood |

## 2. 形容词后缀

| 后缀 | 含义 | 例子 |
|---|---|---|
| -ful | 充满……的 | useful, careful, helpful |
| -less | 没有……的 | useless, careless, homeless |
| -able / -ible | 能……的 | readable, possible |
| -ive | 有……性质的 | active, creative |
| -al | 与……有关的 | natural, personal |
| -ous | 充满……的 | famous, dangerous |
| -y | 有……特征的 | sunny, friendly |
| -ly | 有……特征的（形容词） | friendly, lovely, lonely |

## 3. 副词后缀

- `-ly`：quick → quickly, careful → carefully
- 注意：`friendly`、`lovely`、`lonely` 是形容词，不是副词。

## 4. 动词后缀

| 后缀 | 含义 | 例子 |
|---|---|---|
| -ize / -ise | 使……化 | modernize, organize |
| -en | 使…… | widen, strengthen |
| -fy | 使…… | simplify, beautify |

## 5. 词性转换链

一个词根可以派生出整条家族：

| 词根 | 名词 | 形容词 | 副词 |
|---|---|---|---|
| care | care | careful / careless | carefully / carelessly |
| beauty | beauty | beautiful | beautifully |
| success | success | successful | successfully |
| create | creation / creativity | creative | creatively |',
    p.path || p.id || '/',
    p.depth + 1,
    40,
    '掌握名词、形容词、副词、动词后缀及词性转换链。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '构词法初步：合成、派生与转化')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '派生法：后缀' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '转化法',
    '词形不变，词性改变。

## 1. 名词 → 动词

- **Google** it.（搜索）
- **Email** me the file.（发邮件）
- **Book** a room.（预订）
- **Water** the plants.（浇水）
- **Ship** the code.（发布）
- **Version** the API.（做版本管理）

## 2. 动词 → 名词

- have a **look** 看一看
- have a **try** 试一试
- go for a **run** 去跑步
- a successful **build** 一次成功的构建
- a **review** of the code 代码审查

## 3. 形容词 → 动词

- **calm** down 冷静下来
- **clean** the room 打扫房间
- **warm** the food 加热食物',
    p.path || p.id || '/',
    p.depth + 1,
    50,
    '了解名词与动词、动词与名词、形容词与动词之间的词形不变转化。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '构词法初步：合成、派生与转化')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '转化法' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '拼写规则',
    '加后缀时要注意拼写变化：

| 规则 | 例子 |
|---|---|
| 重读闭音节双写末尾辅音 | run → runner, big → bigger |
| 以 e 结尾去 e | make → making, create → creative |
| 辅音 + y 变 i | happy → happiness, easy → easily |
| 但元音 + y 不变 | stay → stayed, enjoy → enjoyed |
| 以 l 结尾常双写（英式） | travel → travelled |',
    p.path || p.id || '/',
    p.depth + 1,
    60,
    '掌握加后缀时的双写、去 e、变 y 等拼写变化规则。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '构词法初步：合成、派生与转化')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '拼写规则' AND c.deleted = 0
  );

INSERT INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0, p.id, 'KNOWLEDGE',
    '猜词策略',
    '## 1. 拆分法

遇到长词，先拆成“前缀 + 词根 + 后缀”：

- **unreadable** = un-（不）+ read（读）+ -able（能……的）→ 无法阅读的
- **mismanagement** = mis-（错误）+ manage（管理）+ -ment（名词后缀）→ 管理不善
- **interactive** = inter-（相互）+ act（行动）+ -ive（形容词后缀）→ 互动的

## 2. 常见词根

| 词根 | 含义 | 例词 |
|---|---|---|
| port | 搬运 | import, export, transport |
| spect | 看 | inspect, respect, spectator |
| dict | 说 | predict, dictionary, dictate |
| scrib / script | 写 | describe, prescription |
| struct | 建造 | construct, structure |
| vis / vid | 看 | visible, video |

## 3. 猜词步骤

1. 找前缀，判断方向或否定
2. 找词根，判断核心含义
3. 找后缀，判断词性
4. 放回句子，结合上下文确认',
    p.path || p.id || '/',
    p.depth + 1,
    70,
    '学习拆分单词、认识常见词根并按步骤猜测生词含义。'
FROM concept_node p
WHERE p.parent_id = (
    SELECT id FROM concept_node
    WHERE parent_id = (
        SELECT id FROM concept_node
        WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
          AND name = '初中语法'
          AND deleted = 0
        LIMIT 1
    )
      AND name = '词法基础'
      AND deleted = 0
    LIMIT 1
)
  AND p.deleted = 0
  AND (p.name = '构词法初步：合成、派生与转化')
  AND NOT EXISTS (
      SELECT 1 FROM concept_node c
      WHERE c.parent_id = p.id AND c.name = '猜词策略' AND c.deleted = 0
  );
