package com.techenglish.app.feature.dictionary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.techenglish.app.Graph
import com.techenglish.app.core.network.VocabAddRequest
import com.techenglish.app.feature.vocabulary.VocabularyRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.IOException

/** 查词页状态：输入、在线联想候选、在线详情词条。 */
class DictionaryViewModel : ViewModel() {

    data class State(
        val query: String = "",
        val suggestions: List<YoudaoRepository.Suggestion> = emptyList(),
        val entry: YoudaoRepository.Entry? = null,
        val loading: Boolean = false,
        val notFound: Boolean = false,
        val error: String? = null,
        val wordbookBusy: Boolean = false,
        val wordbookMessage: String? = null,
        val wordbookError: Boolean = false,
    )

    private val repository = YoudaoRepository(Graph.db.syncDao())
    private val vocabularyRepository = VocabularyRepository(Graph.apiClient)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var debounceJob: Job? = null

    fun onQueryChange(query: String) {
        _state.value = _state.value.copy(query = query, error = null, notFound = false)
        if (query.isBlank()) {
            _state.value = _state.value.copy(suggestions = emptyList())
            return
        }
        // 160ms debounce，后一次覆盖前一次（请求序号防竞态走 job 取消）。
        debounceJob?.cancel()
        debounceJob = viewModelScope.launch {
            delay(160)
            val suggestions = runCatching { repository.suggestions(query) }.getOrDefault(emptyList())
            if (_state.value.query == query) {
                _state.value = _state.value.copy(suggestions = suggestions)
            }
        }
    }

    /** 点击联想候选：按词头精确查询线上词典。 */
    fun openSuggestion(word: String) {
        lookupWord(word)
    }

    /** Enter 精确查询。 */
    fun lookupExact() {
        lookupWord(_state.value.query)
    }

    /** 直接按词头在线查询，成功后将词条写入本地 SQLite。 */
    fun lookupWord(word: String) {
        val cleaned = word.trim()
        if (cleaned.isEmpty()) return
        debounceJob?.cancel()
        _state.value = _state.value.copy(
            query = cleaned,
            suggestions = emptyList(),
            wordbookBusy = false,
            wordbookMessage = null,
            wordbookError = false,
        )
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, notFound = false, error = null)
            try {
                val entry = repository.lookup(cleaned)
                _state.value = _state.value.copy(
                    loading = false,
                    entry = entry,
                    notFound = entry == null,
                )
            } catch (e: IOException) {
                _state.value = _state.value.copy(
                    loading = false,
                    notFound = false,
                    error = "无法连接有道词典，请检查网络后重试",
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    loading = false,
                    notFound = false,
                    error = "查询失败：${e.message ?: "未知错误"}",
                )
            }
        }
    }

    fun clearEntry() {
        _state.value = _state.value.copy(
            entry = null,
            notFound = false,
            error = null,
            wordbookBusy = false,
            wordbookMessage = null,
            wordbookError = false,
        )
    }

    /** 把当前查到的单词加入生词本（需登录；已在生词本中会给出提示）。 */
    fun addCurrentToWordbook() {
        val entry = _state.value.entry ?: return
        if (_state.value.wordbookBusy) return
        _state.value = _state.value.copy(
            wordbookBusy = true,
            wordbookMessage = null,
            wordbookError = false,
        )
        viewModelScope.launch {
            try {
                val response = vocabularyRepository.batchAdd(
                    listOf(VocabAddRequest(lemma = entry.word, origin = "dictionary")),
                )
                val added = response.added > 0
                _state.value = _state.value.copy(
                    wordbookBusy = false,
                    wordbookMessage = if (added) {
                        "已把「${entry.word}」加入生词本"
                    } else {
                        "这个词已经在生词本里了"
                    },
                    wordbookError = false,
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    wordbookBusy = false,
                    wordbookMessage = e.message ?: "加入生词本失败",
                    wordbookError = true,
                )
            }
        }
    }
}
