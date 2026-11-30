-- 试卷模块：exam_paper（用户创建的试卷：名称/标签/时长/总分）+ exam_paper_question（试卷与统一题库 question 的关联，携带每题分值）；
-- exam_attempt / exam_attempt_question（做题流水：一次作答卷 + 逐题得分与 AI 评语）。
-- 题目本体继续存 question 表（domain=EXAM），答案与解析判分前绝不下发（沿用 V11 约定）。
-- 分值用 DECIMAL(6,2) 以支持 1.5 分这类小数分值。
CREATE TABLE exam_paper (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    tag VARCHAR(20) NOT NULL,
    duration_minutes INT NOT NULL,
    total_score DECIMAL(6,2) NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_exam_paper_user (user_id, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE exam_paper_question (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    exam_paper_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    score DECIMAL(6,2) NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_epq_paper_question (exam_paper_id, question_id),
    KEY idx_epq_question (question_id),
    CONSTRAINT fk_epq_paper FOREIGN KEY (exam_paper_id) REFERENCES exam_paper (id),
    CONSTRAINT fk_epq_question FOREIGN KEY (question_id) REFERENCES question (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE exam_attempt (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    exam_paper_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    started_at DATETIME(6) NOT NULL,
    submitted_at DATETIME(6) NULL,
    elapsed_seconds INT NULL,
    overtime INT NOT NULL DEFAULT 0,
    score DECIMAL(6,2) NULL,
    total_score DECIMAL(6,2) NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_exam_attempt_user_paper (user_id, exam_paper_id),
    CONSTRAINT fk_exam_attempt_paper FOREIGN KEY (exam_paper_id) REFERENCES exam_paper (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 逐题判分明细：correct 允许 NULL（AI 未返回判定的主观题以 feedback 说明，按 0 分记）；
-- judged_by = RULE（客观题本地判分）/ AI（主观题模型评分）。
CREATE TABLE exam_attempt_question (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    attempt_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    question_key VARCHAR(80) NOT NULL,
    answer TEXT NULL,
    max_score DECIMAL(6,2) NOT NULL,
    score DECIMAL(6,2) NOT NULL,
    correct BIT(1) NULL,
    judged_by VARCHAR(10) NOT NULL,
    feedback TEXT NULL,
    PRIMARY KEY (id),
    KEY idx_eaq_attempt (attempt_id),
    CONSTRAINT fk_eaq_attempt FOREIGN KEY (attempt_id) REFERENCES exam_attempt (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
