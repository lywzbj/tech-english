-- 复合题（完形填空 CLOZE / 阅读理解 READING）：一道题 = 一篇共享材料 + 多个小题。
-- material 存短文/文章原文；sub_questions_json 存小题 JSON 数组
-- [{stem,options,answer,explanation,score}]，options 为空数组表示填空型小题。
-- 仅 question_type IN ('CLOZE','READING') 的行使用这两列，其余题型保持 NULL。
ALTER TABLE question ADD COLUMN material TEXT;
ALTER TABLE question ADD COLUMN sub_questions_json TEXT;
