package com.techenglish.app.feature.reading

/** 阅读模块文本处理：摘录规范化与选中单词清洗。 */
object ReadingText {

    private val WHITESPACE = Regex("\\s+")
    private val WORD_PATTERN = Regex("[A-Za-z][A-Za-z'-]*")

    /** 笔记摘录统一压缩空白（与服务端 ReadingNoteService.normalizeText 一致）。 */
    fun normalizeExcerpt(value: String?): String =
        value.orEmpty().trim().replace(WHITESPACE, " ")

    /**
     * 把点选/选中的文本规范化为单个英文单词：
     * 取第一个英文词，去掉首尾连字符/单引号，单字符词（如 a / I）不查词。
     */
    fun normalizeLookupWord(value: String?): String {
        val raw = WORD_PATTERN.findAll(value.orEmpty()).firstOrNull()?.value ?: return ""
        val word = raw.trim('\'', '-')
        return if (word.length < 2) "" else word.take(64)
    }
}
