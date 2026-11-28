-- 作答流水区分练习 / Boss 模式：错题结案、轮次统计与重复提交流水审计都需要它。
-- 老数据保持 NULL（语法历史流水一律记为"练习"，阅读流水不使用该列）。
ALTER TABLE question_attempt ADD COLUMN mode VARCHAR(10);
CREATE INDEX idx_question_attempt_user_key ON question_attempt (user_id, domain, topic_id, question_key);
