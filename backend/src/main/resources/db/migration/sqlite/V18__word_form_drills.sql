-- 词形变化训练：题库全局共享，练习与进度按用户隔离。
-- 与概念习题不同，这里不依赖 AI，题目来自内置题库，逐题即时判分。
CREATE TABLE word_form_item (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    item_key VARCHAR(160) NOT NULL,
    category VARCHAR(30) NOT NULL,
    item_level INTEGER NOT NULL DEFAULT 1,
    lemma VARCHAR(80) NOT NULL,
    hint VARCHAR(80),
    prompt TEXT NOT NULL,
    options_json TEXT NOT NULL DEFAULT '[]',
    answer VARCHAR(120) NOT NULL,
    accepted_json TEXT NOT NULL DEFAULT '[]',
    explanation TEXT,
    example_en TEXT,
    sort_order INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT uk_word_form_item_key UNIQUE (item_key)
);
CREATE INDEX idx_word_form_item_category ON word_form_item (category, item_level);

CREATE TABLE word_form_session (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    mode VARCHAR(20) NOT NULL,
    category VARCHAR(30),
    session_level INTEGER,
    total_questions INTEGER NOT NULL,
    answered_count INTEGER NOT NULL DEFAULT 0,
    correct_count INTEGER NOT NULL DEFAULT 0,
    finished_at TIMESTAMP,
    CONSTRAINT fk_word_form_session_user FOREIGN KEY (user_id) REFERENCES app_user (id)
);
CREATE INDEX idx_word_form_session_user ON word_form_session (user_id, created_at);

CREATE TABLE word_form_session_item (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    session_id BIGINT NOT NULL,
    item_id BIGINT NOT NULL,
    position INTEGER NOT NULL,
    answer VARCHAR(120),
    correct INTEGER,
    answered_at TIMESTAMP,
    CONSTRAINT fk_word_form_session_item_session FOREIGN KEY (session_id)
        REFERENCES word_form_session (id) ON DELETE CASCADE,
    CONSTRAINT fk_word_form_session_item_item FOREIGN KEY (item_id)
        REFERENCES word_form_item (id),
    CONSTRAINT uk_word_form_session_item_position UNIQUE (session_id, position)
);
CREATE INDEX idx_word_form_session_item_session
    ON word_form_session_item (session_id, item_id);

CREATE TABLE word_form_progress (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    user_id BIGINT NOT NULL,
    item_id BIGINT NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    correct_count INTEGER NOT NULL DEFAULT 0,
    consecutive_correct INTEGER NOT NULL DEFAULT 0,
    ever_wrong INTEGER NOT NULL DEFAULT 0,
    last_correct INTEGER,
    last_practiced_at TIMESTAMP,
    CONSTRAINT fk_word_form_progress_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT fk_word_form_progress_item FOREIGN KEY (item_id) REFERENCES word_form_item (id),
    CONSTRAINT uk_word_form_progress_user_item UNIQUE (user_id, item_id)
);
CREATE INDEX idx_word_form_progress_user ON word_form_progress (user_id, item_id);
