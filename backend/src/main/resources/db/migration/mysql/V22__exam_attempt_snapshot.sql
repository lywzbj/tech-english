-- 作答开始时冻结本次题目内容；之后试卷原地改题、删题都不影响这次作答与成绩回看。
ALTER TABLE exam_attempt ADD COLUMN question_snapshot_json LONGTEXT;
