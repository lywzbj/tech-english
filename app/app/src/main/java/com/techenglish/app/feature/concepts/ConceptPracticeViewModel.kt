package com.techenglish.app.feature.concepts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.techenglish.app.Graph
import com.techenglish.app.core.network.ConceptExerciseSetDetail
import com.techenglish.app.core.network.ConceptExerciseSetupResponse
import com.techenglish.app.core.network.ConceptSubmitResponse
import com.techenglish.app.core.network.QuickPracticePrepareResponse
import com.techenglish.app.core.network.QuickPracticeQuestion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private data class QuickPracticeDraft(
    val nodeId: Long,
    val prepared: QuickPracticePrepareResponse,
    val questions: List<QuickPracticeQuestion>,
)

/** 概念随堂速练页面状态机：设置 → 生成 → 作答 → 结果。 */
sealed interface ConceptPracticeState {
    data object Closed : ConceptPracticeState

    data class Setup(
        val nodeId: Long,
        val nodeName: String,
        val loading: Boolean = true,
        val loadingSetId: Long? = null,
        val setup: ConceptExerciseSetupResponse? = null,
        val selectedCount: Int = 10,
        val error: String? = null,
    ) : ConceptPracticeState

    data class Generating(
        val nodeId: Long,
        val nodeName: String,
        val questionCount: Int,
        val phase: String,
        val retrySave: Boolean = false,
        val error: String? = null,
    ) : ConceptPracticeState

    data class Answering(
        val detail: ConceptExerciseSetDetail,
        val answers: Map<Int, String> = emptyMap(),
        val current: Int = 0,
        val submitting: Boolean = false,
        val error: String? = null,
    ) : ConceptPracticeState

    data class Result(
        val detail: ConceptExerciseSetDetail,
        val result: ConceptSubmitResponse,
    ) : ConceptPracticeState
}

/**
 * 概念随堂速练控制器。
 * 生成成功后先保存到账号再进入作答；保存失败时保留本次题目，可只重试保存。
 */
class ConceptPracticeViewModel : ViewModel() {

    private val repository = ConceptPracticeRepository(Graph.apiClient)
    private val _state = MutableStateFlow<ConceptPracticeState>(ConceptPracticeState.Closed)
    val state: StateFlow<ConceptPracticeState> = _state

    /** 当前安装包是否内置了 AI 配置（打包时从 app/ai.properties 注入）。 */
    val aiConfigured: Boolean
        get() = repository.aiConfigured

    private var job: Job? = null
    private var pendingDraft: QuickPracticeDraft? = null
    private var lastSetup: ConceptExerciseSetupResponse? = null

    fun open(nodeId: Long, nodeName: String) {
        job?.cancel()
        pendingDraft = null
        lastSetup = null
        loadSetup(nodeId, nodeName, selectedCount = 10)
    }

    fun close() {
        job?.cancel()
        job = null
        pendingDraft = null
        lastSetup = null
        _state.value = ConceptPracticeState.Closed
    }

    fun retryLoadSetup() {
        val current = _state.value as? ConceptPracticeState.Setup ?: return
        loadSetup(current.nodeId, current.nodeName, current.selectedCount)
    }

    fun selectCount(count: Int) {
        if (count !in COUNT_OPTIONS) return
        val current = _state.value as? ConceptPracticeState.Setup ?: return
        if (current.loading) return
        _state.value = current.copy(selectedCount = count, error = null)
    }

    fun generate() {
        val current = _state.value as? ConceptPracticeState.Setup ?: return
        val setup = current.setup
        if (setup == null) {
            _state.value = current.copy(error = "还没有加载到练习配置，请重试")
            return
        }
        if (!repository.aiConfigured) {
            _state.value = current.copy(
                error = "当前安装包未内置 AI 密钥，请先在 app/ai.properties 配置 AI_API_KEY 后重新打包",
            )
            return
        }
        startGeneration(current.nodeId, current.nodeName, current.selectedCount)
    }

    /** Retry after the AI call failed (discarding any generated draft that failed to save). */
    fun retryGeneration() {
        val current = _state.value as? ConceptPracticeState.Generating ?: return
        startGeneration(current.nodeId, current.nodeName, current.questionCount)
    }

    /** Save again without calling AI again. */
    fun retrySave() {
        val draft = pendingDraft ?: return
        val current = _state.value as? ConceptPracticeState.Generating ?: return
        if (current.retrySave) {
            saveDraft(draft)
        }
    }

    fun cancelGeneration() {
        job?.cancel()
        job = null
        pendingDraft = null
        val current = _state.value as? ConceptPracticeState.Generating ?: return
        val setup = lastSetup
        _state.value = ConceptPracticeState.Setup(
            nodeId = current.nodeId,
            nodeName = current.nodeName,
            loading = false,
            setup = setup,
            selectedCount = current.questionCount,
        )
    }

    fun openSet(setId: Long) {
        val current = _state.value as? ConceptPracticeState.Setup ?: return
        if (current.loadingSetId != null) return
        job?.cancel()
        _state.value = current.copy(loadingSetId = setId, error = null)
        job = viewModelScope.launch {
            try {
                val detail = repository.detail(setId)
                if (detail.questions.isEmpty()) {
                    throw ConceptPracticeException("这套练习没有题目")
                }
                _state.value = ConceptPracticeState.Answering(detail = detail)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val latest = _state.value as? ConceptPracticeState.Setup ?: return@launch
                _state.value = latest.copy(
                    loadingSetId = null,
                    error = e.message ?: "加载练习失败，请重试",
                )
            }
        }
    }

    fun selectAnswer(index: Int, answer: String) {
        val current = _state.value as? ConceptPracticeState.Answering ?: return
        if (current.submitting) return
        _state.value = current.copy(
            answers = current.answers + (index to answer),
            error = null,
        )
    }

    fun goTo(index: Int) {
        val current = _state.value as? ConceptPracticeState.Answering ?: return
        if (index !in current.detail.questions.indices) return
        _state.value = current.copy(current = index)
    }

    fun next() {
        val current = _state.value as? ConceptPracticeState.Answering ?: return
        goTo((current.current + 1).coerceAtMost(current.detail.questions.lastIndex))
    }

    fun previous() {
        val current = _state.value as? ConceptPracticeState.Answering ?: return
        goTo((current.current - 1).coerceAtLeast(0))
    }

    fun submit() {
        val current = _state.value as? ConceptPracticeState.Answering ?: return
        if (current.submitting) return
        _state.value = current.copy(submitting = true, error = null)
        job = viewModelScope.launch {
            try {
                val result = repository.submit(
                    current.detail.id,
                    current.answers.filterValues { it.isNotBlank() },
                )
                _state.value = ConceptPracticeState.Result(current.detail, result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val latest = _state.value as? ConceptPracticeState.Answering ?: return@launch
                _state.value = latest.copy(
                    submitting = false,
                    error = e.message ?: "交卷失败，请重试",
                )
            }
        }
    }

    /** Generate a fresh paper with the same count after finishing a paper. */
    fun practiceAgain() {
        val current = _state.value as? ConceptPracticeState.Result ?: return
        startGeneration(
            current.detail.conceptNodeId,
            current.detail.conceptName,
            current.detail.totalQuestions.coerceIn(5, 20),
        )
    }

    fun backToSetup() {
        job?.cancel()
        pendingDraft = null
        val nodeId: Long
        val nodeName: String
        val count: Int
        when (val current = _state.value) {
            is ConceptPracticeState.Setup -> {
                nodeId = current.nodeId
                nodeName = current.nodeName
                count = current.selectedCount
            }
            is ConceptPracticeState.Generating -> {
                nodeId = current.nodeId
                nodeName = current.nodeName
                count = current.questionCount
            }
            is ConceptPracticeState.Answering -> {
                nodeId = current.detail.conceptNodeId
                nodeName = current.detail.conceptName
                count = current.detail.totalQuestions.coerceIn(5, 20)
            }
            is ConceptPracticeState.Result -> {
                nodeId = current.detail.conceptNodeId
                nodeName = current.detail.conceptName
                count = current.detail.totalQuestions.coerceIn(5, 20)
            }
            ConceptPracticeState.Closed -> return
        }
        loadSetup(nodeId, nodeName, count)
    }

    private fun loadSetup(nodeId: Long, nodeName: String, selectedCount: Int) {
        job?.cancel()
        _state.value = ConceptPracticeState.Setup(
            nodeId = nodeId,
            nodeName = nodeName,
            loading = true,
            selectedCount = selectedCount,
        )
        job = viewModelScope.launch {
            try {
                val setup = repository.setup(nodeId)
                lastSetup = setup
                val current = _state.value as? ConceptPracticeState.Setup ?: return@launch
                _state.value = current.copy(loading = false, setup = setup, error = null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val current = _state.value as? ConceptPracticeState.Setup ?: return@launch
                _state.value = current.copy(
                    loading = false,
                    error = e.message ?: "加载练习配置失败，请重试",
                )
            }
        }
    }

    private fun startGeneration(nodeId: Long, nodeName: String, count: Int) {
        job?.cancel()
        pendingDraft = null
        _state.value = ConceptPracticeState.Generating(
            nodeId = nodeId,
            nodeName = nodeName,
            questionCount = count,
            phase = "AI 正在根据讲义出题…",
        )
        job = viewModelScope.launch {
            try {
                val prepared = repository.prepare(nodeId, count)
                val questions = repository.generateQuestions(prepared)
                val draft = QuickPracticeDraft(nodeId, prepared, questions)
                pendingDraft = draft
                val current = _state.value as? ConceptPracticeState.Generating ?: return@launch
                _state.value = current.copy(phase = "题目已生成，正在保存到账号…")
                val detail = repository.save(nodeId, prepared, questions)
                pendingDraft = null
                _state.value = ConceptPracticeState.Answering(detail = detail)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val current = _state.value as? ConceptPracticeState.Generating ?: return@launch
                _state.value = current.copy(
                    phase = if (pendingDraft != null) "保存失败" else "AI 出题失败",
                    retrySave = pendingDraft != null,
                    error = e.message ?: "生成练习失败，请重试",
                )
            }
        }
    }

    private fun saveDraft(draft: QuickPracticeDraft) {
        val current = _state.value as? ConceptPracticeState.Generating ?: return
        _state.value = current.copy(
            phase = "题目已生成，正在保存到账号…",
            retrySave = false,
            error = null,
        )
        job = viewModelScope.launch {
            try {
                val detail = repository.save(draft.nodeId, draft.prepared, draft.questions)
                pendingDraft = null
                _state.value = ConceptPracticeState.Answering(detail = detail)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val latest = _state.value as? ConceptPracticeState.Generating ?: return@launch
                _state.value = latest.copy(
                    phase = "保存失败",
                    retrySave = true,
                    error = e.message ?: "保存练习失败，请重试",
                )
            }
        }
    }

    companion object {
        val COUNT_OPTIONS = listOf(5, 10, 15, 20)
    }
}
