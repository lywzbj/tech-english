-- 概念练习来源：FULL = Web 综合练习，QUICK = App 随堂速练（仅选择/判断）。
ALTER TABLE concept_exercise_set
    ADD COLUMN mode VARCHAR(20) NOT NULL DEFAULT 'FULL' AFTER difficulty;
