-- 概念习题作答草稿：未交卷时自动保存当前作答与题号，下次打开同一套题可以继续。
-- 交卷成功后清空；草稿不计入已交卷做题记录和统计分析。
ALTER TABLE concept_exercise_set ADD COLUMN draft_answers_json LONGTEXT NULL;
ALTER TABLE concept_exercise_set ADD COLUMN draft_question_index INT NULL;
ALTER TABLE concept_exercise_set ADD COLUMN draft_updated_at DATETIME(6) NULL;
