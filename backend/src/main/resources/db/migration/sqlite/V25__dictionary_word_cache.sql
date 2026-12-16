-- 全局英文单词缓存表：查词 / 加生词本先查本表，未命中走在线词典，异步落库。
-- dictionary_type 区分英中词典（EN_ZH）与英英词典（EN_EN）；
-- definition_source 记录释义来源（如 youdao-online / youdao-offline）。
-- entry_id 保留词典原始词条 id，缓存命中时返回同一 id，保证单词标签等关联稳定。
CREATE TABLE dictionary_word (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    enable_status INTEGER NOT NULL DEFAULT 0,
    entry_id BIGINT NOT NULL,
    word VARCHAR(120) NOT NULL,
    word_lower VARCHAR(120) NOT NULL,
    dictionary_type VARCHAR(20) NOT NULL,
    definition_source VARCHAR(40) NOT NULL,
    language VARCHAR(20),
    direction VARCHAR(20),
    phonetic_uk VARCHAR(80),
    phonetic_us VARCHAR(80),
    phonetics_json TEXT,
    senses_json TEXT,
    exam_types_json TEXT,
    word_forms_json TEXT,
    phrases_json TEXT,
    synonyms_json TEXT
);
CREATE UNIQUE INDEX uk_dictionary_word_word_type ON dictionary_word (word_lower, dictionary_type);
CREATE INDEX idx_dictionary_word_entry_id ON dictionary_word (entry_id);
CREATE INDEX idx_dictionary_word_source ON dictionary_word (definition_source);
