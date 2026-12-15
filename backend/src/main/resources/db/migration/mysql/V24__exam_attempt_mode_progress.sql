-- 试卷做题区分练习/考试模式：练习不限时可续做（保存进度），考试限时且中途返回不留快照。
ALTER TABLE exam_attempt ADD COLUMN mode VARCHAR(20) NOT NULL DEFAULT 'EXAM';
ALTER TABLE exam_attempt ADD COLUMN progress_json LONGTEXT;
