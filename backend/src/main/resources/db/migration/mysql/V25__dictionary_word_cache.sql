-- 全局英文单词缓存表：查词 / 加生词本先查本表，未命中走在线词典，异步落库。
-- dictionary_type 区分英中词典（EN_ZH）与英英词典（EN_EN）；
-- definition_source 记录释义来源（如 youdao-online / youdao-offline）。
-- entry_id 保留词典原始词条 id，缓存命中时返回同一 id，保证单词标签等关联稳定。
CREATE TABLE dictionary_word (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted INT NOT NULL DEFAULT 0,
    enable_status INT NOT NULL DEFAULT 0,
    entry_id BIGINT NOT NULL,
    word VARCHAR(120) NOT NULL,
    word_lower VARCHAR(120) NOT NULL,
    dictionary_type VARCHAR(20) NOT NULL,
    definition_source VARCHAR(40) NOT NULL,
    language VARCHAR(20) NULL,
    direction VARCHAR(20) NULL,
    phonetic_uk VARCHAR(80) NULL,
    phonetic_us VARCHAR(80) NULL,
    phonetics_json TEXT NULL,
    senses_json TEXT NULL,
    exam_types_json TEXT NULL,
    word_forms_json TEXT NULL,
    phrases_json TEXT NULL,
    synonyms_json TEXT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_dictionary_word_word_type (word_lower, dictionary_type),
    KEY idx_dictionary_word_entry_id (entry_id),
    KEY idx_dictionary_word_source (definition_source)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
