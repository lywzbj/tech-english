-- 补充初中语法 / 词法基础 / 情态动词 / can 与 could 的讲义要点。
-- 只更新已存在的节点；空库由 ConceptTreeSeeder 按种子 JSON 和 Markdown 创建。

UPDATE concept_node
SET content_md = '## 1. 表示能力：can、could 与 be able to

| 形式 | 用法 | 例子 |
|---|---|---|
| can | 现在的能力 | I **can** write Java. |
| could | 过去的一般能力 | She **could** swim when she was five. |
| be able to | 可用于各种时态 | I **will be able to** finish it tomorrow. |
| was/were able to | 过去某次具体成功做到 | Everyone **was able to** escape. |

- `be able to` 可以替代 `can`，并且时态形式更多：
  - I **will be able to** finish it tomorrow.
  - He **has been able to** solve such problems.
  - They **will be able to** join the meeting online.
- 过去某次**具体成功做到**，肯定句中只用 **was/were able to**（相当于 managed to），不用 could：
  - The fire spread quickly, but everyone **was able to** escape.（大家都成功逃了出来）
  - She **was able to** finish the report before the deadline.（她按时完成了那次报告）
- `could` 表示过去的一般能力，不强调某一次具体结果：
  - She **could** swim when she was five.

注意：要表达“过去某一次成功做到了”，用 `was/were able to`；只是说“过去一般会/有能力”，用 `could`。

## 2. 表示许可：给予许可用 can

- 给予许可常用 **can**：
  - You **can** use my laptop.
  - —Can I borrow your pen? —Yes, you **can**.
- **could** 主要用于疑问句，表示更委婉的请求或请求许可，不表示过去：
  - **Could** I borrow your pen?（更委婉）
  - **Could** I use your phone?（更礼貌）

注意：回答 `Could I ...?` 时，同意用 **can**，不用 could：
- —Could I use your phone? —Yes, you **can**. / Sure.

## 3. 表示请求：could 更委婉，答语用 can

- **Can** you open the window?（一般请求）
- **Could** you help me with this bug?（更礼貌、更委婉）

`could` 在这里只让语气更委婉，不表示过去时。答语用 **can**，不用 could：
- —Could you open the window? —Yes, I **can**. / Sure. / Of course.
- —Could you help me with this bug? —Sure, I **can**.

（误）—Could you help me? —Yes, I could.
（正）—Could you help me? —Yes, I can. / Sure.

## 4. 表示推测：can 与 could

`can` 表示推测主要用于**否定句**和**疑问句**：
- It **can''t** be true.（不可能是真的）
- **Can** he be at home now?（他现在可能在家吗？）

肯定句中的 `can` 可以表示“理论上的可能”，常译为“有时会 / 可能会”：
- Even a careful developer **can** make this mistake.（再细心的开发者有时也会犯这个错误）
- It **can** be very cold in winter here.（这里冬天有时会很冷）

`could` 表示推测时语气更不确定：
- It **could** rain later.（晚些时候可能会下雨）

注意：肯定句中表示对当前情况的推测，常用 `must / may / might`；`can` 在肯定句中更多表示“有时会”的理论可能，`can''t` 表示“不可能”。

## 5. 考点速记

| 知识点 | 关键规则 | 常见考法 |
|---|---|---|
| could 表委婉请求 | 答语用 can，不用 could | 对话选择 |
| can 表推测 | 主要用于否定/疑问；肯定句中可表“理论可能”（有时会） | 单选、翻译 |
| be able to | 时态更多；过去具体成功做到只用 was/were able to | 单选、改错 |
| can 表许可 | 给予许可用 can，could 主要用于疑问请求 | 单选 |

## 6. 易错对比

| 错误 | 正确 | 原因 |
|---|---|---|
| —Could you help me? —Yes, I could. | —Could you help me? —Yes, I can. | could 表委婉请求，答语用 can |
| —Could I borrow your pen? —Yes, you could. | —Could I borrow your pen? —Yes, you can. | 给予许可用 can |
| He could finish the task yesterday. | He was able to finish the task yesterday. | 过去某次具体成功做到用 was/were able to |',
    summary = '掌握 can/could 表示能力、许可、请求、推测的用法区别，以及 be able to 的时态变化和过去具体成功的用法。',
    updated_at = CURRENT_TIMESTAMP
WHERE node_type = 'KNOWLEDGE'
  AND name = 'can 与 could'
  AND deleted = 0
  AND parent_id = (
      SELECT modal.id
      FROM concept_node modal
      WHERE modal.name = '情态动词：can/may/must/should'
        AND modal.deleted = 0
        AND modal.parent_id = (
            SELECT word.id
            FROM concept_node word
            WHERE word.name = '词法基础'
              AND word.deleted = 0
              AND word.parent_id = (
                  SELECT junior.id
                  FROM concept_node junior
                  WHERE junior.name = '初中语法'
                    AND junior.deleted = 0
                    AND junior.parent_id = (
                        SELECT id FROM concept_node
                        WHERE node_type = 'ROOT' AND deleted = 0
                        LIMIT 1
                    )
                  LIMIT 1
              )
            LIMIT 1
        )
      LIMIT 1
  );
