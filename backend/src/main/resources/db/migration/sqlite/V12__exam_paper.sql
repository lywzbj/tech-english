-- 试卷模块：exam_paper（用户创建的试卷：名称/标签/时长/总分）+ exam_paper_question（试卷与统一题库 question 的关联，携带每题分值）；
-- exam_attempt / exam_attempt_question（做题流水：一次作答卷 + 逐题得分与 AI 评语）。
-- 题目本体继续存 question 表（domain=EXAM），答案与解析判分前绝不下发（沿用 V11 约定）。
-- 分值用 DECIMAL(6,2) 以支持 1.5 分这类小数分值。
CREATE TABLE exam_paper (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    tag VARCHAR(20) NOT NULL,
    duration_minutes INTEGER NOT NULL,
    total_score DECIMAL(6,2) NOT NULL DEFAULT 0
);
CREATE INDEX idx_exam_paper_user ON exam_paper (user_id, deleted);

CREATE TABLE exam_paper_question (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    exam_paper_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    score DECIMAL(6,2) NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT fk_epq_paper FOREIGN KEY (exam_paper_id) REFERENCES exam_paper (id),
    CONSTRAINT fk_epq_question FOREIGN KEY (question_id) REFERENCES question (id)
);
CREATE UNIQUE INDEX uk_epq_paper_question ON exam_paper_question (exam_paper_id, question_id);
CREATE INDEX idx_epq_question ON exam_paper_question (question_id);

CREATE TABLE exam_attempt (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    exam_paper_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    started_at TIMESTAMP NOT NULL,
    submitted_at TIMESTAMP,
    elapsed_seconds INTEGER,
    overtime INTEGER NOT NULL DEFAULT 0,
    score DECIMAL(6,2),
    total_score DECIMAL(6,2) NOT NULL DEFAULT 0,
    CONSTRAINT fk_exam_attempt_paper FOREIGN KEY (exam_paper_id) REFERENCES exam_paper (id)
);
CREATE INDEX idx_exam_attempt_user_paper ON exam_attempt (user_id, exam_paper_id);

-- 逐题判分明细：correct 允许 NULL（AI 未返回判定的主观题以 feedback 说明，按 0 分记）；
-- judged_by = RULE（客观题本地判分）/ AI（主观题模型评分）。
CREATE TABLE exam_attempt_question (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    attempt_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    question_key VARCHAR(80) NOT NULL,
    answer TEXT,
    max_score DECIMAL(6,2) NOT NULL,
    score DECIMAL(6,2) NOT NULL,
    correct INTEGER,
    judged_by VARCHAR(10) NOT NULL,
    feedback TEXT,
    CONSTRAINT fk_eaq_attempt FOREIGN KEY (attempt_id) REFERENCES exam_attempt (id)
);
CREATE INDEX idx_eaq_attempt ON exam_attempt_question (attempt_id);
