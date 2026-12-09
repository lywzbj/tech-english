-- 词形变化训练：题库全局共享，练习与进度按用户隔离。
-- 与概念习题不同，这里不依赖 AI，题目来自内置题库，逐题即时判分。
CREATE TABLE word_form_item (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    item_key VARCHAR(160) NOT NULL,
    category VARCHAR(30) NOT NULL,
    item_level INT NOT NULL DEFAULT 1,
    lemma VARCHAR(80) NOT NULL,
    hint VARCHAR(80) NULL,
    prompt TEXT NOT NULL,
    options_json TEXT NOT NULL,
    answer VARCHAR(120) NOT NULL,
    accepted_json TEXT NOT NULL,
    explanation TEXT NULL,
    example_en TEXT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_word_form_item_key (item_key),
    KEY idx_word_form_item_category (category, item_level)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE word_form_session (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    mode VARCHAR(20) NOT NULL,
    category VARCHAR(30) NULL,
    session_level INT NULL,
    total_questions INT NOT NULL,
    answered_count INT NOT NULL DEFAULT 0,
    correct_count INT NOT NULL DEFAULT 0,
    finished_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    KEY idx_word_form_session_user (user_id, created_at),
    CONSTRAINT fk_word_form_session_user FOREIGN KEY (user_id) REFERENCES app_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE word_form_session_item (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    session_id BIGINT NOT NULL,
    item_id BIGINT NOT NULL,
    position INT NOT NULL,
    answer VARCHAR(120) NULL,
    correct BIT(1) NULL,
    answered_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_word_form_session_item_position (session_id, position),
    KEY idx_word_form_session_item_session (session_id, item_id),
    CONSTRAINT fk_word_form_session_item_session FOREIGN KEY (session_id)
        REFERENCES word_form_session (id) ON DELETE CASCADE,
    CONSTRAINT fk_word_form_session_item_item FOREIGN KEY (item_id)
        REFERENCES word_form_item (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE word_form_progress (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    item_id BIGINT NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    correct_count INT NOT NULL DEFAULT 0,
    consecutive_correct INT NOT NULL DEFAULT 0,
    ever_wrong BIT(1) NOT NULL DEFAULT b'0',
    last_correct BIT(1) NULL,
    last_practiced_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_word_form_progress_user_item (user_id, item_id),
    KEY idx_word_form_progress_user (user_id, item_id),
    CONSTRAINT fk_word_form_progress_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT fk_word_form_progress_item FOREIGN KEY (item_id) REFERENCES word_form_item (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
