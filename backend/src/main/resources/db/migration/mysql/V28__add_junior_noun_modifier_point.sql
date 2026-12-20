-- 在初中语法 / 词法基础 / 名词下补充知识点：可数名词与不可数名词的修饰语，并写入讲义内容。
-- 兼容历史上父节点名为「名词」或「名词：可数性、复数与所有格」两种数据。
-- 只对已存在对应父节点的数据库生效；空库由种子 JSON 直接创建。
-- 使用 INSERT IGNORE 依赖 (parent_id, name) 唯一索引保证重复执行不生成重复节点。

SET @concept_parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node
    WHERE parent_id = (SELECT id FROM concept_node WHERE node_type = 'ROOT' AND deleted = 0 LIMIT 1)
      AND name = '初中语法' AND deleted = 0
    LIMIT 1)
      AND name = '词法基础' AND deleted = 0
    LIMIT 1)
      AND name IN ('名词', '名词：可数性、复数与所有格') AND deleted = 0
    LIMIT 1);
SET @concept_parent_path = (
    SELECT CONCAT(path, id, '/') FROM concept_node WHERE id = @concept_parent_id
);
SET @concept_parent_depth = (
    SELECT depth FROM concept_node WHERE id = @concept_parent_id
);

INSERT IGNORE INTO concept_node (
    created_at, updated_at, deleted, enable_status, parent_id, node_type,
    name, content_md, path, depth, sort_order, summary
)
SELECT UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0, @concept_parent_id, 'KNOWLEDGE',
    '可数名词与不可数名词的修饰语',
    '## 1. 先看名词类型，再选修饰语

修饰语必须和名词的可数性匹配。判断时先看名词是不是可数，再看可数名词是单数还是复数：

| 名词类型 | 常见修饰语 | 例子 |
|---|---|---|
| 可数名词单数 | a / an, one, each, every, this, that, another | a server, each student |
| 可数名词复数 | many, few, a few, several, a number of, these, those | many books, several ideas |
| 不可数名词 | much, little, a little, a great deal of, a large amount of | much water, a little advice |
| 复数可数或不可数 | some, any, a lot of, lots of, plenty of, enough, no, all, most | some books / some water |

> 判断步骤：先确定名词是可数还是不可数；可数还要看是单数还是复数；最后选择对应的修饰语。

## 2. 只修饰可数名词复数

| 修饰语 | 含义 | 例子 |
|---|---|---|
| many | 许多 | many students |
| few | 几乎没有（否定） | few students |
| a few | 几个（肯定） | a few questions |
| several | 几个、若干 | several servers |
| a number of | 许多 | a number of users |
| a great / good many | 许多 | a great many books |
| a couple of | 两个；几个 | a couple of days |
| hundreds of / thousands of | 成百上千 / 成千上万 | hundreds of people |

- **few** 表示“几乎没有”，带有否定意味；**a few** 表示“有几个”，带有肯定意味。
  - He has **few** friends here, so he feels lonely.（几乎没有朋友）
  - He has **a few** friends here, so he is not lonely.（有几个朋友）
- **a number of + 复数名词**意为“许多”，作主语时谓语用复数；**the number of + 复数名词**意为“……的数量”，作主语时谓语用单数：
  - **A number of** students **are** interested in AI.
  - **The number of** students **is** increasing.
- **many a + 单数可数名词**也表示“许多”，谓语用单数（拓展）：
  - **Many a** student **has** tried this method.
- **these / those / both** 也可以修饰复数可数名词：
  - these books, those servers, both sides

## 3. 只修饰不可数名词

| 修饰语 | 含义 | 例子 |
|---|---|---|
| much | 许多 | much time |
| little | 几乎没有（否定） | little water |
| a little | 一点（肯定） | a little money |
| a great / good deal of | 大量的 | a great deal of information |
| a large amount of | 大量的 | a large amount of data |
| a bit of | 一点 | a bit of advice |

- **little** 表示“几乎没有”，**a little** 表示“有一点”：
  - There is **little** water in the bottle.（几乎没有水了）
  - There is **a little** water in the bottle.（还有一点水）
- **much** 多用于否定句和疑问句；肯定句中常用 **a lot of / plenty of** 等代替：
  - We don''t have **much** time.
  - Do you have **much** homework to do?
  - We have **a lot of** work to do today.
- 不可数名词没有复数形式，不能直接用数词修饰，要借助量词：
  - a piece of news / advice / information
  - a cup of coffee / two cups of coffee
  - a bottle of water
  - a slice of bread
  - an item of furniture
- 这类结构作主语时，谓语与量词或数量保持一致：
  - **A piece of** advice **is** helpful.
  - **Three pieces of** advice **are** helpful.

## 4. 修饰复数可数和不可数名词的词

| 修饰语 | 可数名词复数 | 不可数名词 |
|---|---|---|
| some / any | some books | some water |
| a lot of / lots of | a lot of students | a lot of money |
| plenty of | plenty of rooms | plenty of time |
| enough | enough chairs | enough food |
| no | no tickets | no information |
| all / most | all students | most water |

- **some** 通常用于肯定句，**any** 通常用于否定句和疑问句；表示请求、建议或希望得到肯定回答时，疑问句也可以用 **some**：
  - I have **some** questions.
  - I don''t have **any** questions.
  - Would you like **some** coffee?
- **a lot of / lots of / plenty of** 后面接复数可数名词或不可数名词，谓语动词根据后面的名词判断：
  - **A lot of** students **are** in the library.
  - **A lot of** information **is** useful.
- **enough** 放在名词前，表示“足够的”：
  - enough books, enough time
- **all / most** 修饰名词时，常与 the、my 等限定词连用：
  - all the students, most of the water, most students

## 5. 数量提问与常见搭配

- **how many + 可数名词复数**，**how much + 不可数名词**：
  - **How many** books did you buy?
  - **How much** water do we need?
- **too many + 可数名词复数**，**too much + 不可数名词**：
  - too many emails, too much noise
- 询问价格时用 **how much**：
  - **How much** is this laptop?

## 6. 常见错误

| 错误 | 正确 | 原因 |
|---|---|---|
| much books | many books | books 是可数名词复数 |
| many money | much money | money 是不可数名词 |
| a few water | a little water | water 是不可数名词 |
| little students | few students / a few students | 修饰可数名词复数要用 few / a few |
| a lot of homeworks | a lot of homework | homework 是不可数名词 |
| many informations | much information / many pieces of information | information 是不可数名词 |

## 7. 小结

- **只修饰可数名词复数**：many, few, a few, several, a number of, a great many 等
- **只修饰不可数名词**：much, little, a little, a great deal of, a large amount of, a bit of 等
- **复数可数和不可数都能修饰**：some, any, a lot of, lots of, plenty of, enough 等
- **few / little** 表示“几乎没有”（否定），**a few / a little** 表示“有几个 / 有一点”（肯定）',
    @concept_parent_path,
    @concept_parent_depth + 1,
    50,
    '系统归纳只修饰可数名词、只修饰不可数名词以及两者皆可的修饰语，掌握 few/a few、little/a little 的区别并避开常见搭配错误。'
FROM DUAL
WHERE @concept_parent_id IS NOT NULL;
