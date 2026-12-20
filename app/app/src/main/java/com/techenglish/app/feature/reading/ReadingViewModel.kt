package com.techenglish.app.feature.reading

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.techenglish.app.Graph
import com.techenglish.app.core.db.ReadingArticleEntity
import com.techenglish.app.core.db.ReadingNoteEntity
import com.techenglish.app.core.db.ReadingProgressEntity
import com.techenglish.app.core.db.ReadingSessionEntity
import com.techenglish.app.core.db.ReadingTagEntity
import com.techenglish.app.core.network.DictPhraseDto
import com.techenglish.app.core.network.DictSenseDto
import com.techenglish.app.core.network.DictSynonymDto
import com.techenglish.app.core.network.DictWordFormDto
import com.techenglish.app.core.network.VocabAddRequest
import com.techenglish.app.core.network.VocabLookupResponse
import com.techenglish.app.feature.dictionary.YoudaoRepository
import com.techenglish.app.feature.vocabulary.VocabularyRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.Instant
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/** 阅读列表卡片（文章 + 标签 + 本机阅读进度/读完状态）。 */
data class ReadingArticleCard(
    val article: ReadingArticleEntity,
    val tagName: String,
    val tagEnabled: Boolean,
    val read: Boolean,
    val scrollPercent: Int,
)

/** 查词弹层展示的精简词典条目（有道在线 / 服务端词库兜底统一结构）。 */
data class WordDefinition(
    val word: String,
    val phonetic: String = "",
    val senses: List<DictSenseDto> = emptyList(),
    val definitionZh: String? = null,
    val definitionEn: String? = null,
    val exampleEn: String? = null,
    val exampleZh: String? = null,
    val examTypes: List<String> = emptyList(),
    val wordForms: List<DictWordFormDto> = emptyList(),
    val phrases: List<DictPhraseDto> = emptyList(),
    val synonyms: List<DictSynonymDto> = emptyList(),
    val provider: String? = null,
)

/** 查词后自动加入生词本的状态。 */
enum class WordAddStatus { IDLE, NEEDS_LOGIN, ADDING, ADDED, ALREADY, ERROR }

/** 阅读正文选中单词后的查词状态。 */
data class WordLookupState(
    val open: Boolean = false,
    val word: String = "",
    val context: String = "",
    val loading: Boolean = false,
    val definition: WordDefinition? = null,
    val notFound: Boolean = false,
    val lookupError: String? = null,
    val addStatus: WordAddStatus = WordAddStatus.IDLE,
    val addMessage: String? = null,
    val addError: Boolean = false,
)

/**
 * 阅读实验室状态机：列表 → 文章阅读 → 笔记 / 查词收词。
 *
 * 公开内容（文章/标签）由 SyncEngine 落本地 SQLite；阅读进度与完成记录
 * 先写本地并带 dirty/localOnly 标记，登录后由同步引擎与服务端互相同步。
 * 笔记离线即可新建/删除，登录后同步到服务端（服务端 AI 生成的解析也会随拉取展示）。
 * 正文点按英文单词会查词并自动加入生词本（需登录）。
 */
class ReadingViewModel : ViewModel() {

    data class NoteEditorState(
        val open: Boolean = false,
        val noteType: String = "SENTENCE",
        val selectedText: String = "",
        val memo: String = "",
        val error: String? = null,
    )

    data class DetailState(
        val articleId: Long? = null,
        val loading: Boolean = false,
        val article: ReadingArticleEntity? = null,
        val tagName: String = "",
        val notes: List<ReadingNoteEntity> = emptyList(),
        val read: Boolean = false,
        /** 本次打开期间刚点击完成阅读：停止继续写滚动进度。 */
        val completed: Boolean = false,
        val completing: Boolean = false,
        val savedScrollPercent: Int = 0,
        val fontScale: Float = 1f,
        val notesOpen: Boolean = false,
        val noteEditor: NoteEditorState = NoteEditorState(),
        val wordLookup: WordLookupState = WordLookupState(),
        val startedAtMillis: Long = System.currentTimeMillis(),
    )

    private val dao = Graph.db.syncDao()
    private val youdaoRepository = YoudaoRepository(dao)
    private val vocabularyRepository = VocabularyRepository(Graph.apiClient)

    val readingTags: StateFlow<List<ReadingTagEntity>> = dao.readingTags()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val articleCards: StateFlow<List<ReadingArticleCard>> = combine(
        dao.readingArticles(),
        dao.readingTags(),
        dao.readingProgressAll(),
        dao.readingSessions(),
    ) { articles, tags, progress, sessions ->
        val tagById = tags.associateBy { it.id }
        val readIds = sessions.map { it.articleId }.toSet()
        val progressByArticle = progress.associate { it.articleId to it.scrollPercent }
        articles.map { article ->
            val tag = article.tagId?.let { tagById[it] }
            ReadingArticleCard(
                article = article,
                tagName = tag?.name ?: fallbackTagName(article.sourceType),
                tagEnabled = tag?.enabled ?: true,
                read = article.id in readIds,
                scrollPercent = (progressByArticle[article.id] ?: 0).coerceIn(0, 100),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _detail = MutableStateFlow(DetailState())
    val detail: StateFlow<DetailState> = _detail

    private var notesJob: Job? = null
    private var fontScale = 1f
    private val progressMutex = Mutex()
    private val localIds = AtomicLong(-System.currentTimeMillis())
    private var lookupGeneration = 0

    private fun nextLocalId(): Long {
        var id = localIds.decrementAndGet()
        if (id == 0L) id = localIds.decrementAndGet()
        return id
    }

    // ---- 详情 ----

    fun openArticle(articleId: Long) {
        notesJob?.cancel()
        lookupGeneration++
        viewModelScope.launch {
            _detail.value = DetailState(
                articleId = articleId,
                loading = true,
                fontScale = fontScale,
                startedAtMillis = System.currentTimeMillis(),
            )
            val article = dao.readingArticle(articleId)
            if (article == null) {
                _detail.value = DetailState(fontScale = fontScale)
                return@launch
            }
            val progress = dao.readingProgress(articleId)
            val read = dao.readingSessionCount(articleId) > 0
            val tagName = article.tagId
                ?.let { dao.readingTag(it) }
                ?.name
                ?: fallbackTagName(article.sourceType)
            if (_detail.value.articleId != articleId) return@launch
            _detail.value = _detail.value.copy(
                article = article,
                tagName = tagName,
                read = read,
                savedScrollPercent = (progress?.scrollPercent ?: 0).coerceIn(0, 100),
                loading = false,
            )
            notesJob = viewModelScope.launch {
                dao.readingNotesForArticle(articleId).collect { notes ->
                    if (_detail.value.articleId == articleId && _detail.value.article != null) {
                        _detail.value = _detail.value.copy(notes = notes)
                    }
                }
            }
        }
    }

    fun closeArticle() {
        notesJob?.cancel()
        notesJob = null
        lookupGeneration++
        _detail.value = DetailState(fontScale = fontScale)
    }

    fun saveProgress(articleId: Long, percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        viewModelScope.launch {
            progressMutex.withLock {
                val currentState = _detail.value
                if (currentState.articleId == articleId && currentState.completed) return@withLock
                if (dao.readingArticle(articleId) == null) return@withLock
                val current = dao.readingProgress(articleId)
                if (current != null && current.scrollPercent == clamped) return@withLock
                // 首次打开还停在顶部时不必落一条 0% 脏进度，避免制造无意义的同步写。
                if (current == null && clamped == 0) return@withLock
                dao.upsertReadingProgress(
                    ReadingProgressEntity(
                        articleId = articleId,
                        scrollPercent = clamped,
                        updatedAt = Instant.now().toString(),
                        dirty = 1,
                    )
                )
                val latest = _detail.value
                if (latest.articleId == articleId && !latest.completed &&
                    latest.savedScrollPercent != clamped
                ) {
                    _detail.value = latest.copy(savedScrollPercent = clamped)
                }
            }
        }
    }

    fun adjustFontScale(delta: Float) {
        val next = ((fontScale + delta) * 10).roundToInt() / 10f
        fontScale = next.coerceIn(0.85f, 1.3f)
        if (_detail.value.articleId != null) {
            _detail.value = _detail.value.copy(fontScale = fontScale)
        }
    }

    /** 仅记录“已读完”与阅读时长，不做阅读理解题。 */
    fun completeReading() {
        val state = _detail.value
        val articleId = state.articleId ?: return
        if (state.article == null) return
        if (state.completing || state.completed || state.read) return
        _detail.value = state.copy(completing = true)
        viewModelScope.launch {
            val nowMillis = System.currentTimeMillis()
            val minutes = (((nowMillis - state.startedAtMillis) / 60_000L).toInt()).coerceIn(1, 240)
            val finished = Instant.ofEpochMilli(nowMillis)
            val started = finished.minusSeconds(minutes * 60L)
            val session = ReadingSessionEntity(
                id = nextLocalId(),
                articleId = articleId,
                startedAt = started.toString(),
                finishedAt = finished.toString(),
                minutes = minutes,
                questionsCorrect = 0,
                questionsTotal = 0,
                updatedAt = finished.toString(),
                localOnly = 1,
                answersJson = null,
            )
            Graph.db.withTransaction {
                dao.upsertReadingSessions(listOf(session))
                dao.upsertReadingProgress(
                    ReadingProgressEntity(
                        articleId = articleId,
                        scrollPercent = 0,
                        updatedAt = finished.toString(),
                        dirty = 1,
                    )
                )
            }
            if (_detail.value.articleId == articleId) {
                _detail.value = _detail.value.copy(
                    completing = false,
                    completed = true,
                    read = true,
                    savedScrollPercent = 0,
                )
            }
        }
    }

    // ---- 查词并自动加入生词本 ----

    fun lookupWord(
        rawWord: String,
        context: String,
        articleTitle: String,
        authenticated: Boolean,
    ) {
        val word = ReadingText.normalizeLookupWord(rawWord)
        if (word.isEmpty()) return
        val generation = ++lookupGeneration
        val normalizedContext = ReadingText.normalizeExcerpt(context)
        _detail.value = _detail.value.copy(
            wordLookup = WordLookupState(
                open = true,
                word = word,
                context = normalizedContext,
                loading = true,
                addStatus = if (authenticated) WordAddStatus.ADDING else WordAddStatus.NEEDS_LOGIN,
            )
        )
        if (authenticated) {
            addWordToVocab(word, normalizedContext, articleTitle, generation)
        }
        viewModelScope.launch {
            var definition: WordDefinition? = null
            var error: String? = null
            try {
                definition = youdaoRepository.lookup(word)?.toWordDefinition()
            } catch (e: IOException) {
                error = "无法连接有道词典，请检查网络后重试"
            } catch (e: Exception) {
                error = "查词失败：${e.message ?: "未知错误"}"
            }
            // 有道在线查不到/不可达时，登录状态下用服务端词库兜底释义。
            if (definition == null && authenticated) {
                val fallback = runCatching { vocabularyRepository.lookup(word) }
                    .getOrNull()
                    ?.toWordDefinition()
                if (fallback != null) {
                    definition = fallback
                    error = null
                }
            }
            updateLookupIfCurrent(generation) { current ->
                current.copy(
                    loading = false,
                    definition = definition,
                    lookupError = if (definition == null) error else null,
                    notFound = definition == null && error == null,
                )
            }
        }
    }

    /** 登录成功后把登录前选中的单词补加入生词本。 */
    fun retryAddLookupToVocab() {
        val state = _detail.value
        val article = state.article ?: return
        val lookup = state.wordLookup
        if (!lookup.open) return
        if (lookup.addStatus != WordAddStatus.NEEDS_LOGIN &&
            lookup.addStatus != WordAddStatus.ERROR
        ) return
        addWordToVocab(lookup.word, lookup.context, article.title, lookupGeneration)
    }

    fun closeWordLookup() {
        lookupGeneration++
        _detail.value = _detail.value.copy(wordLookup = WordLookupState())
    }

    private fun addWordToVocab(
        word: String,
        context: String,
        articleTitle: String,
        generation: Int,
    ) {
        updateLookupIfCurrent(generation) {
            it.copy(addStatus = WordAddStatus.ADDING, addMessage = null, addError = false)
        }
        viewModelScope.launch {
            try {
                val response = vocabularyRepository.batchAdd(
                    listOf(
                        VocabAddRequest(
                            lemma = word,
                            contextSentence = context.ifBlank { null },
                            origin = "reading",
                            sourceDoc = articleTitle.trim().ifBlank { null },
                        )
                    )
                )
                val added = response.added > 0
                updateLookupIfCurrent(generation) {
                    it.copy(
                        addStatus = if (added) WordAddStatus.ADDED else WordAddStatus.ALREADY,
                        addMessage = if (added) "已加入生词本" else "这个词已经在生词本里了",
                        addError = false,
                    )
                }
            } catch (e: Exception) {
                updateLookupIfCurrent(generation) {
                    it.copy(
                        addStatus = WordAddStatus.ERROR,
                        addMessage = e.message ?: "加入生词本失败",
                        addError = true,
                    )
                }
            }
        }
    }

    private fun updateLookupIfCurrent(
        generation: Int,
        transform: (WordLookupState) -> WordLookupState,
    ) {
        val state = _detail.value
        if (state.articleId == null || !state.wordLookup.open) return
        if (generation != lookupGeneration) return
        _detail.value = state.copy(wordLookup = transform(state.wordLookup))
    }

    private fun YoudaoRepository.Entry.toWordDefinition(): WordDefinition {
        val phonetic = buildList {
            if (phoneticUk.isNotBlank()) add("英 /$phoneticUk/")
            if (phoneticUs.isNotBlank() && phoneticUs != phoneticUk) add("美 /$phoneticUs/")
            if (isEmpty() && phonetics.isNotEmpty()) add(phonetics.first())
        }.joinToString("  ")
        return WordDefinition(
            word = word,
            phonetic = phonetic,
            senses = senses.map { DictSenseDto(it.index, it.text) },
            examTypes = examTypes,
            wordForms = wordForms.map { DictWordFormDto(it.name, it.value) },
            phrases = phrases.map { DictPhraseDto(it.phrase, it.translations) },
            synonyms = synonyms.map { DictSynonymDto(it.pos, it.translation, it.words) },
            provider = provider,
        )
    }

    private fun VocabLookupResponse.toWordDefinition(): WordDefinition = WordDefinition(
        word = lemma,
        phonetic = phonetic.orEmpty(),
        senses = senses,
        definitionZh = definitionZh,
        definitionEn = definitionEn,
        exampleEn = exampleEn,
        exampleZh = exampleZh,
        examTypes = examTypes,
        wordForms = wordForms,
        phrases = phrases,
        synonyms = synonyms,
        provider = provider,
    )

    // ---- 笔记 ----

    fun openNotes() {
        _detail.value = _detail.value.copy(notesOpen = true)
    }

    fun closeNotes() {
        _detail.value = _detail.value.copy(notesOpen = false)
    }

    fun openNoteEditor() {
        _detail.value = _detail.value.copy(noteEditor = NoteEditorState(open = true))
    }

    fun closeNoteEditor() {
        _detail.value = _detail.value.copy(noteEditor = NoteEditorState())
    }

    fun updateNoteType(type: String) {
        _detail.value = _detail.value.copy(
            noteEditor = _detail.value.noteEditor.copy(noteType = type, error = null),
        )
    }

    fun updateNoteText(text: String) {
        _detail.value = _detail.value.copy(
            noteEditor = _detail.value.noteEditor.copy(selectedText = text, error = null),
        )
    }

    fun updateNoteMemo(memo: String) {
        _detail.value = _detail.value.copy(
            noteEditor = _detail.value.noteEditor.copy(memo = memo, error = null),
        )
    }

    fun saveNote() {
        val state = _detail.value
        val articleId = state.articleId ?: return
        val editor = state.noteEditor
        val text = ReadingText.normalizeExcerpt(editor.selectedText)
        if (text.isBlank()) {
            _detail.value = state.copy(
                noteEditor = editor.copy(error = "请填写原文摘录"),
            )
            return
        }
        if (text.length > 800) {
            _detail.value = state.copy(
                noteEditor = editor.copy(error = "原文摘录最多 800 字符"),
            )
            return
        }
        val memo = editor.memo.trim().take(1000).ifBlank { null }
        val type = editor.noteType.takeIf { it in NOTE_TYPES } ?: "SENTENCE"
        val duplicate = state.notes.any { note ->
            note.deleted == 0 && note.noteType == type &&
                ReadingText.normalizeExcerpt(note.selectedText) == text
        }
        if (duplicate) {
            _detail.value = state.copy(
                noteEditor = editor.copy(error = "这段内容已记过笔记"),
            )
            return
        }
        val now = Instant.now().toString()
        val entity = ReadingNoteEntity(
            id = nextLocalId(),
            articleId = articleId,
            noteType = type,
            selectedText = text,
            memo = memo,
            createdAt = now,
            updatedAt = now,
            deleted = 0,
            dirty = 1,
        )
        viewModelScope.launch {
            dao.upsertReadingNote(entity)
            if (_detail.value.articleId == articleId) {
                _detail.value = _detail.value.copy(
                    noteEditor = NoteEditorState(),
                    notes = (_detail.value.notes.filter { it.id != entity.id } + entity)
                        .sortedWith(compareBy<ReadingNoteEntity> { it.createdAt }.thenBy { it.id }),
                )
            }
        }
    }

    fun deleteNote(note: ReadingNoteEntity) {
        viewModelScope.launch {
            if (note.id < 0) {
                dao.deleteReadingNote(note.id)
            } else {
                val current = dao.readingNote(note.id) ?: return@launch
                dao.upsertReadingNote(
                    current.copy(
                        deleted = 1,
                        dirty = 1,
                        updatedAt = Instant.now().toString(),
                    )
                )
            }
            if (_detail.value.articleId == note.articleId) {
                _detail.value = _detail.value.copy(
                    notes = _detail.value.notes.filter { it.id != note.id },
                )
            }
        }
    }

    companion object {
        val NOTE_TYPES = listOf("SENTENCE", "PHRASE", "COLLOCATION", "GRAMMAR")

        fun noteTypeLabel(type: String): String = when (type) {
            "PHRASE" -> "短语"
            "COLLOCATION" -> "固定搭配"
            "SENTENCE" -> "句子解析"
            "GRAMMAR" -> "语法点"
            else -> type
        }

        fun fallbackTagName(sourceType: String): String = when (sourceType) {
            "IELTS" -> "雅思学术"
            "TECH" -> "技术文档"
            else -> "我的导入"
        }
    }
}
