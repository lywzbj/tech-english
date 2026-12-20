package com.techenglish.app.feature.vocabulary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.techenglish.app.Graph
import com.techenglish.app.core.network.VocabAddRequest
import com.techenglish.app.core.network.VocabCardDto
import com.techenglish.app.core.network.VocabLookupResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * 生词本状态机：列表 / 添加单词查询 / 背单词复习。
 * 所有读写都走服务端生词本接口（登录后可用），复习评分由服务端按 SM-2 计算下次复习时间。
 */
class VocabularyViewModel : ViewModel() {

    data class Notice(val text: String, val error: Boolean = false)

    data class ReviewState(
        val cards: List<VocabCardDto> = emptyList(),
        val index: Int = 0,
        val revealed: Boolean = false,
        val loading: Boolean = false,
        val error: String? = null,
        val reviewing: Boolean = false,
        val completed: Int = 0,
        val initialDue: Long = 0,
        val finished: Boolean = false,
        val detail: VocabLookupResponse? = null,
        val detailLoading: Boolean = false,
        val actionError: String? = null,
    ) {
        val current: VocabCardDto? get() = cards.getOrNull(index)
    }

    data class State(
        val loading: Boolean = false,
        val error: String? = null,
        val total: Int = 0,
        val dueCount: Int = 0,
        val words: List<VocabCardDto> = emptyList(),
        val notice: Notice? = null,
        // 添加单词弹窗
        val addOpen: Boolean = false,
        val lookupWord: String = "",
        val lookupLoading: Boolean = false,
        val lookupError: String? = null,
        val lookupResult: VocabLookupResponse? = null,
        val adding: Boolean = false,
        // 背单词
        val review: ReviewState? = null,
    )

    private val repository = VocabularyRepository(Graph.apiClient)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    /** 账号/服务器切换时递增，丢弃旧会话发起、延迟返回的请求结果。 */
    private var generation = 0
    private var loadRequestId = 0

    fun reset() {
        generation++
        loadRequestId++
        _state.value = State()
    }

    fun load(showLoading: Boolean = true) {
        if (showLoading) {
            _state.value = _state.value.copy(loading = true, error = null)
        }
        val gen = generation
        val requestId = ++loadRequestId
        viewModelScope.launch {
            try {
                val response = repository.list()
                if (gen != generation || requestId != loadRequestId) return@launch
                _state.value = _state.value.copy(
                    loading = false,
                    error = null,
                    total = response.total,
                    dueCount = response.dueCount,
                    words = response.words,
                )
            } catch (e: Exception) {
                if (gen != generation || requestId != loadRequestId) return@launch
                _state.value = _state.value.copy(
                    loading = false,
                    error = e.message ?: "加载生词本失败",
                )
            }
        }
    }

    fun clearNotice() {
        _state.value = _state.value.copy(notice = null)
    }

    // ---- 添加单词 ----

    fun openAdd() {
        _state.value = _state.value.copy(
            addOpen = true,
            lookupWord = "",
            lookupLoading = false,
            lookupError = null,
            lookupResult = null,
            adding = false,
        )
    }

    fun closeAdd() {
        _state.value = _state.value.copy(
            addOpen = false,
            lookupLoading = false,
            lookupError = null,
            lookupResult = null,
            adding = false,
        )
    }

    fun updateLookupWord(value: String) {
        _state.value = _state.value.copy(lookupWord = value, lookupError = null)
    }

    fun lookup() {
        val word = _state.value.lookupWord.trim()
        if (word.isEmpty() || _state.value.lookupLoading) return
        _state.value = _state.value.copy(
            lookupLoading = true,
            lookupError = null,
            lookupResult = null,
        )
        val gen = generation
        viewModelScope.launch {
            try {
                val result = repository.lookup(word)
                if (gen != generation) return@launch
                _state.value = _state.value.copy(
                    lookupLoading = false,
                    lookupResult = result,
                    lookupError = if (result.inDeck) "这个词已经在你的生词本里了" else null,
                )
            } catch (e: Exception) {
                if (gen != generation) return@launch
                _state.value = _state.value.copy(
                    lookupLoading = false,
                    lookupResult = null,
                    lookupError = e.message ?: "词库里暂时没有这个词",
                )
            }
        }
    }

    fun addFromLookup() {
        val result = _state.value.lookupResult ?: return
        if (_state.value.adding || result.inDeck) return
        _state.value = _state.value.copy(adding = true, lookupError = null)
        val gen = generation
        viewModelScope.launch {
            try {
                repository.add(VocabAddRequest(lemma = result.lemma))
                if (gen != generation) return@launch
                _state.value = _state.value.copy(
                    adding = false,
                    addOpen = false,
                    lookupWord = "",
                    lookupResult = null,
                    lookupError = null,
                    notice = Notice("已把「${result.lemma}」加入生词本"),
                )
                load(showLoading = false)
            } catch (e: Exception) {
                if (gen != generation) return@launch
                _state.value = _state.value.copy(
                    adding = false,
                    lookupError = e.message ?: "加入失败",
                )
            }
        }
    }

    // ---- 背单词 ----

    fun startReview() {
        _state.value = _state.value.copy(review = ReviewState(loading = true))
        val gen = generation
        viewModelScope.launch { loadReviewQueue(gen) }
    }

    fun reloadReview() {
        val previous = _state.value.review ?: return
        _state.value = _state.value.copy(
            review = ReviewState(loading = true, initialDue = previous.initialDue),
        )
        val gen = generation
        viewModelScope.launch { loadReviewQueue(gen) }
    }

    fun closeReview() {
        _state.value = _state.value.copy(review = null)
        load(showLoading = false)
    }

    private suspend fun loadReviewQueue(gen: Int) {
        try {
            val due = repository.due(20)
            if (gen != generation) return
            _state.value = _state.value.copy(
                review = ReviewState(
                    cards = due.cards,
                    loading = false,
                    initialDue = due.dueCount.toLong(),
                    finished = due.cards.isEmpty(),
                ),
            )
        } catch (e: Exception) {
            if (gen != generation) return
            _state.value = _state.value.copy(
                review = ReviewState(
                    loading = false,
                    error = e.message ?: "加载复习队列失败",
                ),
            )
        }
    }

    fun reveal() {
        val review = _state.value.review ?: return
        if (review.revealed || review.loading) return
        val card = review.current ?: return
        _state.value = _state.value.copy(
            review = review.copy(revealed = true, detail = null, detailLoading = true),
        )
        val gen = generation
        viewModelScope.launch {
            val detail = runCatching { repository.lookup(card.lemma) }.getOrNull()
            if (gen != generation) return@launch
            val latest = _state.value.review ?: return@launch
            if (latest.current?.userVocabId == card.userVocabId) {
                _state.value = _state.value.copy(
                    review = latest.copy(detail = detail, detailLoading = false),
                )
            }
        }
    }

    fun rate(rating: Int) {
        val review = _state.value.review ?: return
        val card = review.current ?: return
        if (!review.revealed || review.reviewing) return
        _state.value = _state.value.copy(
            review = review.copy(reviewing = true, actionError = null),
        )
        val gen = generation
        viewModelScope.launch {
            try {
                repository.review(card.userVocabId, rating)
                if (gen != generation) return@launch
                val latest = _state.value.review ?: return@launch
                val nextCompleted = latest.completed + 1
                val nextIndex = latest.index + 1
                val finished = nextIndex >= latest.cards.size
                _state.value = _state.value.copy(
                    review = latest.copy(
                        reviewing = false,
                        completed = nextCompleted,
                        index = nextIndex,
                        revealed = false,
                        detail = null,
                        detailLoading = false,
                        finished = finished,
                        actionError = null,
                    ),
                )
            } catch (e: Exception) {
                if (gen != generation) return@launch
                val latest = _state.value.review ?: return@launch
                _state.value = _state.value.copy(
                    review = latest.copy(
                        reviewing = false,
                        actionError = e.message ?: "保存复习结果失败",
                    ),
                )
            }
        }
    }
}
