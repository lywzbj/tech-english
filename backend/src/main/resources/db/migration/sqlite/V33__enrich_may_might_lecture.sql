-- 补充初中语法 / 词法基础 / 情态动词 / may 与 might 的讲义要点。
-- 只更新已存在的节点；空库由 ConceptTreeSeeder 按种子 JSON 和 Markdown 创建。

UPDATE concept_node
SET content_md = '## 1. 表示推测：may 与 might

`may / might` 表示“可能”，把握程度中等。`might` 不表示过去时，只表示可能性比 `may` 更小、语气更不确定：

- He **may** be in the office.（他可能在办公室）
- She **might** know the answer.（她也许知道答案）
- It **may** rain tomorrow, but I think it **might** snow.（明天可能下雨，不过我觉得也可能下雪）

注意：`might` 在这里不是 `may` 的过去式，只是可能性更小。

## 2. 表示许可：否定回答用 mustn''t / can''t

`may` 可以表示“许可”，多用于正式场合或第一人称疑问句：

- **May** I come in?
- You **may** leave now.（较正式）
- —May I use your phone? —Yes, you **may**. / No, you **mustn''t**. / No, you **can''t**.

注意：回答 `May I ...?` 时，否定回答用 **mustn''t**（禁止）或 **can''t**（不可以），一般不用 may not：

- （误）—May I smoke here? —No, you may not.
- （正）—May I smoke here? —No, you **mustn''t**. / No, you **can''t**.

## 3. 表示推测：疑问句用 can / could，不用 may / might

`may / might` 表示推测一般不用于疑问句。要问“可能吗”，用 `can / could`：

- （误）May he be at home now?
- （正）**Can** he be at home now?（他现在可能在家吗？）
- （正）**Could** they have missed the train?（他们可能错过火车了吗？）

## 4. may not（可能不）vs. can''t（不可能）

`may not` 表示不太确定的“可能不”，`can''t` 表示很有把握的“不可能”：

- He **may not** know the truth.（他可能不知道真相）
- He **can''t** know the truth.（他不可能知道真相）

注意：`may not` 是“可能不”，不是“禁止”；表示“禁止、不可以”用 `mustn''t` 或 `can''t`。

## 5. may/might have done：对过去的推测

`may / might have done` 表示对过去发生的事情的推测，“可能已经做过”，`might` 可能性更小：

- She **may have left** her keys at home.（她可能把钥匙落在家里了）
- He **might have missed** the last bus.（他可能已经错过了末班车）

疑问句仍用 `can / could`：

- **Could** he **have forgotten** the meeting?（他可能忘了开会吗？）

## 6. may/might as well + 动词原形：不妨

`may / might as well + 动词原形` 表示“不妨、倒不如”：

- It''s late. We **might as well** go home.（很晚了，我们不妨回家吧）
- You **may as well** ask him for help.（你不妨请他帮忙）

## 7. maybe（副词）vs. may be（情态动词 + be）

- `maybe` 是副词，意为“也许、大概”，常放句首，后面接完整句子：
  - **Maybe** he is at home.
- `may be` 是“情态动词 may + 动词 be”，在句中作谓语：
  - He **may be** at home.

对比：

- （误）He maybe at home.
- （正）He **may be** at home.
- （误）May be he is at home.
- （正）**Maybe** he is at home.

## 8. 表示祝愿

- **May** you succeed!
- **May** you have a happy birthday!

## 9. 考点速记

| 知识点 | 关键规则 | 常见考法 |
|---|---|---|
| may / might 表推测 | might 不表过去，只表可能性更小 | 单选、词义辨析 |
| may 表许可 | 否定回答用 mustn''t / can''t，不用 may not | 对话选择 |
| 推测的疑问句 | may / might 一般不用于疑问句，疑问用 can / could | 句型转换、单选 |
| may not vs. can''t | may not 可能不；can''t 不可能 | 单选 |
| may/might have done | 对过去的推测，“可能已经……” | 单选、完成句子 |
| may/might as well | 后接动词原形，“不妨” | 单选、翻译 |
| maybe vs. may be | maybe 是副词；may be 是情态动词 + be | 单选、改错 |

## 10. 易错对比

| 错误 | 正确 | 原因 |
|---|---|---|
| —May I smoke here? —No, you may not. | —May I smoke here? —No, you mustn''t / can''t. | 许可的否定回答用 mustn''t / can''t |
| May he be at home now? | Can he be at home now? | may 表推测一般不用于疑问句 |
| He maybe at home. | He may be at home. | maybe 是副词，may be 作谓语 |
| May be he is at home. | Maybe he is at home. | 句首表“也许”用 maybe |',
    summary = '掌握 may/might 表示许可、推测和祝愿的用法，以及 may not 与 can''t、may/might have done、may/might as well 和 maybe 与 may be 的区别。',
    updated_at = CURRENT_TIMESTAMP
WHERE node_type = 'KNOWLEDGE'
  AND name = 'may 与 might'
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
