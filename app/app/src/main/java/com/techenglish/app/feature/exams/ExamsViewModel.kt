package com.techenglish.app.feature.exams

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.techenglish.app.Graph
import com.techenglish.app.core.db.AttemptEntity
import com.techenglish.app.core.db.AttemptQuestionEntity
import com.techenglish.app.core.db.PaperEntity
import com.techenglish.app.core.db.PaperWithStats
import com.techenglish.app.core.db.PracticeProgressEntity
import com.techenglish.app.core.db.PracticeQuestion
import com.techenglish.app.core.network.VocabAddRequest
import com.techenglish.app.core.sync.PracticeProgressJson
import com.techenglish.app.core.sync.SavedPracticeProgress
import com.techenglish.app.feature.vocabulary.VocabularyRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.time.Instant
import java.util.concurrent.atomic.AtomicLong

/** 做题模式：与后端 ExamAttempt.MODE_* 一致。 */
const val EXAM_MODE_PRACTICE = "PRACTICE"
const val EXAM_MODE_EXAM = "EXAM"

/** 练习进度自动保存状态（仅练习模式展示）。 */
enum class PracticeSaveState { IDLE, SAVING, SAVED, ERROR }

/**
 * 试卷模块状态机：列表 → 详情 → 做题（练习 / 考试）→ 成绩回顾。
 *
 * - 练习模式：不限时，答题/切题/标记「不会做」自动落本地 SQLite，退出或重启后可续做；
 *   交卷前必须每题已作答或已标记不会做。
 * - 考试模式：限时倒计时，归零自动交卷；中途退出不留记录（本地丢弃本次作答）。
 *
 * 判分本地完成（ExamGrader），提交后写 Room 并入 pending 推送队列；
 * 联网同步时由 SyncEngine 带上 mode/skipped 推给后端拿 AI 主观题分数与正式 attempt id。
 */
class ExamsViewModel : ViewModel() {

    /** 试卷列表。 */
    val papers: StateFlow<List<PaperWithStats>> = Graph.db.syncDao().papersWithStats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 做题会话（一次性对象，进行中的题目状态都在这里）。 */
    data class Session(
        val paperId: Long,
        val paperName: String,
        val durationMinutes: Int,
        val mode: String,
        val questions: List<PracticeQuestion>,
        val answers: Map<Long, String>,
        val skipped: Set<Long>,
        val focusIndex: Int,
        val startedAtEpochMillis: Long,
        /** 仅考试模式有值；练习模式为 null（不限时）。 */
        val deadlineEpochMillis: Long?,
        val resumed: Boolean = false,
    ) {
        val isPractice: Boolean get() = mode == EXAM_MODE_PRACTICE
        val isExam: Boolean get() = !isPractice
    }

    /** 成绩回顾数据。 */
    data class ResultView(
        val attemptId: Long,
        val paperId: Long,
        val paperName: String,
        val mode: String,
        val score: Double,
        val totalScore: Double,
        val overtime: Boolean,
        val elapsedSeconds: Int?,
        val submittedAt: String?,
        val results: List<ResultItem>,
    ) {
        data class ResultItem(
            val question: PracticeQuestion,
            val yourAnswer: String,
            val graded: ExamGrader.Graded,
            val skipped: Boolean = false,
        )
    }

    /** 做题页「收词」弹窗状态。 */
    data class WordCollectState(
        val open: Boolean = false,
        val questionId: Long? = null,
        val addingWord: String? = null,
        val message: String? = null,
        val error: Boolean = false,
    )

    data class UiState(
        val detailPaperId: Long? = null,
        val detailPaper: PaperEntity? = null,
        val detailQuestionCount: Int = 0,
        val session: Session? = null,
        val result: ResultView? = null,
        val reviewingAttemptId: Long? = null,
        val wordCollect: WordCollectState = WordCollectState(),
        val practiceSave: PracticeSaveState = PracticeSaveState.IDLE,
        val submitMessage: String? = null,
        val submitting: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    private val vocabularyRepository = VocabularyRepository(Graph.apiClient)

    // ---- 做题收词 ----

    fun openWordCollect(questionId: Long) {
        _state.value = _state.value.copy(
            wordCollect = WordCollectState(open = true, questionId = questionId),
        )
    }

    fun closeWordCollect() {
        if (_state.value.wordCollect.addingWord != null) return
        _state.value = _state.value.copy(wordCollect = WordCollectState())
    }

    /** 把当前题目里选中的单词收入生词本（需登录，服务端补齐释义与词性）。 */
    fun collectWord(word: String, context: String) {
        val collect = _state.value.wordCollect
        if (!collect.open || collect.addingWord != null) return
        val session = _state.value.session ?: return
        _state.value = _state.value.copy(
            wordCollect = collect.copy(addingWord = word, message = null, error = false),
        )
        viewModelScope.launch {
            try {
                val response = vocabularyRepository.batchAdd(
                    listOf(
                        VocabAddRequest(
                            lemma = word,
                            contextSentence = context.ifBlank { null },
                            origin = "exam-practice",
                            sourceDoc = session.paperName,
                        ),
                    ),
                )
                val added = response.added > 0
                val latest = _state.value.wordCollect
                if (latest.questionId == collect.questionId) {
                    _state.value = _state.value.copy(
                        wordCollect = latest.copy(
                            addingWord = null,
                            message = if (added) "已把「$word」加入生词本" else "这个词已经在生词本里了",
                            error = false,
                        ),
                    )
                }
            } catch (e: Exception) {
                val latest = _state.value.wordCollect
                if (latest.questionId == collect.questionId) {
                    _state.value = _state.value.copy(
                        wordCollect = latest.copy(
                            addingWord = null,
                            message = e.message ?: "加入生词本失败",
                            error = true,
                        ),
                    )
                }
            }
        }
    }

    /** 本地 attempt id：基于启动时间戳的负值区段，避免与服务器 id 冲突且跨重启不重复。 */
    private val localAttemptIds = AtomicLong(System.currentTimeMillis())

    private var progressJob: Job? = null

    // ---- 详情 / 练习进度 ----

    fun openDetail(paperId: Long?) {
        _state.value = _state.value.copy(
            detailPaperId = paperId,
            detailPaper = null,
            detailQuestionCount = 0,
            result = null,
            submitMessage = null,
        )
        if (paperId == null) return
        viewModelScope.launch {
            val dao = Graph.db.syncDao()
            val paper = dao.paper(paperId)
            val count = dao.paperQuestionCount(paperId)
            if (_state.value.detailPaperId == paperId) {
                _state.value = _state.value.copy(
                    detailPaper = paper,
                    detailQuestionCount = count,
                )
            }
        }
    }

    fun closeDetail() {
        _state.value = _state.value.copy(
            detailPaperId = null,
            detailPaper = null,
            detailQuestionCount = 0,
            submitMessage = null,
        )
    }

    /** 开始做一份试卷：mode = EXAM_MODE_PRACTICE 恢复上次练习，EXAM_MODE_EXAM 开新考试。 */
    fun startSitting(paperId: Long, mode: String) {
        val sittingMode = if (mode == EXAM_MODE_PRACTICE) EXAM_MODE_PRACTICE else EXAM_MODE_EXAM
        viewModelScope.launch {
            val dao = Graph.db.syncDao()
            val paper = dao.paper(paperId) ?: return@launch
            val questions = dao.practiceQuestions(paperId)
            if (questions.isEmpty()) return@launch
            val now = System.currentTimeMillis()
            var answers: Map<Long, String> = emptyMap()
            var skipped: Set<Long> = emptySet()
            var focusIndex = 0
            var resumed = false
            if (sittingMode == EXAM_MODE_PRACTICE) {
                val saved = dao.practiceProgress(paperId)
                val parsed = saved?.let {
                    runCatching { PracticeProgressJson.decodeFromString<SavedPracticeProgress>(it.progressJson) }
                        .getOrNull()
                }
                if (parsed != null) {
                    val validIds = questions.map { it.questionId }.toSet()
                    answers = parsed.answers.mapNotNull { (key, value) ->
                        val id = key.toLongOrNull() ?: return@mapNotNull null
                        if (id in validIds) id to value else null
                    }.toMap()
                    skipped = parsed.skipped.filter { it in validIds }.toSet()
                    focusIndex = parsed.lastIndex.coerceIn(0, questions.lastIndex)
                    resumed = answers.isNotEmpty() || skipped.isNotEmpty() || parsed.lastIndex > 0
                }
            }
            progressJob?.cancel()
            _state.value = _state.value.copy(
                detailPaperId = paperId,
                detailPaper = paper,
                detailQuestionCount = questions.size,
                session = Session(
                    paperId = paperId,
                    paperName = paper.name,
                    durationMinutes = paper.durationMinutes,
                    mode = sittingMode,
                    questions = questions,
                    answers = answers,
                    skipped = skipped,
                    focusIndex = focusIndex,
                    startedAtEpochMillis = now,
                    deadlineEpochMillis = if (sittingMode == EXAM_MODE_EXAM) {
                        now + paper.durationMinutes * 60_000L
                    } else {
                        null
                    },
                    resumed = resumed,
                ),
                result = null,
                reviewingAttemptId = null,
                wordCollect = WordCollectState(),
                practiceSave = if (resumed) PracticeSaveState.SAVED else PracticeSaveState.IDLE,
                submitMessage = null,
                submitting = false,
            )
        }
    }

    fun updateAnswer(questionId: Long, answer: String) {
        val session = _state.value.session ?: return
        if (questionId in session.skipped) return
        _state.value = _state.value.copy(
            session = session.copy(answers = session.answers + (questionId to answer)),
            submitMessage = null,
        )
        schedulePracticeSave()
    }

    /** 练习模式：标记/取消「不会做」；标记时清空该题答案，交卷按错题计。 */
    fun toggleSkip(questionId: Long) {
        val session = _state.value.session ?: return
        if (!session.isPractice) return
        val marking = questionId !in session.skipped
        val skipped = if (marking) session.skipped + questionId else session.skipped - questionId
        val answers = if (marking) session.answers + (questionId to "") else session.answers
        _state.value = _state.value.copy(
            session = session.copy(skipped = skipped, answers = answers),
            submitMessage = null,
        )
        schedulePracticeSave()
    }

    fun focus(index: Int) {
        val session = _state.value.session ?: return
        if (index in session.questions.indices) {
            _state.value = _state.value.copy(
                session = session.copy(focusIndex = index),
                submitMessage = null,
            )
            schedulePracticeSave()
        }
    }

    private fun schedulePracticeSave() {
        val session = _state.value.session ?: return
        if (!session.isPractice) return
        progressJob?.cancel()
        if (_state.value.practiceSave != PracticeSaveState.SAVING) {
            _state.value = _state.value.copy(practiceSave = PracticeSaveState.SAVING)
        }
        progressJob = viewModelScope.launch {
            delay(350)
            persistPracticeProgress()
        }
    }

    private suspend fun persistPracticeProgress(override: Session? = null) {
        val session = override ?: _state.value.session ?: return
        if (!session.isPractice) return
        val payload = SavedPracticeProgress(
            answers = session.answers.mapKeys { it.key.toString() },
            skipped = session.skipped.toList(),
            lastIndex = session.focusIndex,
        )
        val payloadJson = PracticeProgressJson.encodeToString(payload)
        val dao = Graph.db.syncDao()
        val existing = runCatching { dao.practiceProgress(session.paperId) }.getOrNull()
        val saved = if (existing != null && existing.progressJson == payloadJson) {
            // 进度没有实际变化（例如进入后直接退出）：保留原 dirty/updatedAt，避免覆盖服务端更新。
            Result.success(Unit)
        } else if (existing == null && payload.answers.isEmpty() &&
            payload.skipped.isEmpty() && payload.lastIndex == 0
        ) {
            // 从未作答就退出，不生成空的练习备份。
            Result.success(Unit)
        } else {
            runCatching {
                dao.upsertPracticeProgress(
                    PracticeProgressEntity(
                        paperId = session.paperId,
                        progressJson = payloadJson,
                        updatedAt = Instant.now().toString(),
                        dirty = 1,
                    )
                )
            }
        }
        if (override == null && _state.value.session?.paperId == session.paperId) {
            _state.value = _state.value.copy(
                practiceSave = if (saved.isSuccess) PracticeSaveState.SAVED else PracticeSaveState.ERROR,
            )
        }
    }

    /** 退出做题：练习先落盘当前进度（下次可续做）；考试直接丢弃且不留记录。 */
    fun exitPractice() {
        val session = _state.value.session ?: return
        if (_state.value.submitting) return
        progressJob?.cancel()
        viewModelScope.launch {
            if (session.isPractice) persistPracticeProgress(session)
            _state.value = _state.value.copy(
                session = null,
                wordCollect = WordCollectState(),
                practiceSave = PracticeSaveState.IDLE,
                submitMessage = null,
                submitting = false,
            )
        }
    }

    /**
     * 交卷：本地判分 → Room（localOnly=1）→ 成绩页。
     * 手动交卷前检查是否所有题都已作答或标记不会做；考试超时自动交卷跳过该检查。
     */
    fun submit(overtime: Boolean = false) {
        val session = _state.value.session ?: return
        if (_state.value.submitting) return
        val unresolved = session.questions.count { question ->
            !ExamGrader.isResolved(
                question.type,
                question.subQuestionsJson,
                session.answers[question.questionId],
                question.questionId in session.skipped,
            )
        }
        if (!overtime && unresolved > 0) {
            _state.value = _state.value.copy(
                submitMessage = if (session.isPractice) {
                    "还有 $unresolved 题未作答，可作答或标记不会做后再交卷"
                } else {
                    "还有 $unresolved 题未作答，请完成后再交卷"
                },
            )
            return
        }
        progressJob?.cancel()
        _state.value = _state.value.copy(submitting = true, submitMessage = null)
        viewModelScope.launch {
            try {
                val now = Instant.now()
                val attemptId = localAttemptIds.decrementAndGet()
                val isPractice = session.isPractice
                val submittedAt = now.toString()
                val startedAt: Instant
                val elapsedSeconds: Int?
                val overtimeFlag: Boolean
                if (isPractice) {
                    startedAt = Instant.ofEpochMilli(session.startedAtEpochMillis)
                    elapsedSeconds = null
                    overtimeFlag = false
                } else {
                    val deadline = session.deadlineEpochMillis
                        ?: (session.startedAtEpochMillis + session.durationMinutes * 60_000L)
                    val remainingMillis = deadline - System.currentTimeMillis()
                    val elapsed = (session.durationMinutes * 60L - remainingMillis / 1000L)
                        .coerceIn(0L, session.durationMinutes * 60L + 60L)
                    elapsedSeconds = elapsed.toInt()
                    startedAt = now.minusSeconds(elapsed)
                    overtimeFlag = overtime || remainingMillis < 0
                }

                val results = ArrayList<ResultView.ResultItem>()
                val rows = ArrayList<AttemptQuestionEntity>()
                var total = 0.0
                var index = 0
                for (question in session.questions) {
                    val skipped = isPractice && question.questionId in session.skipped
                    val answer = if (skipped) "" else session.answers[question.questionId].orEmpty()
                    val graded = ExamGrader.grade(
                        type = question.type,
                        optionsJson = question.optionsJson,
                        answer = question.answer,
                        given = answer,
                        maxScore = question.score,
                        subQuestionsJson = question.subQuestionsJson,
                        skipped = skipped,
                        wordBankJson = question.wordBankJson,
                    )
                    total += graded.score
                    results.add(
                        ResultView.ResultItem(
                            question = question,
                            yourAnswer = answer,
                            graded = graded,
                            skipped = skipped,
                        )
                    )
                    rows.add(
                        AttemptQuestionEntity(
                            id = attemptId * 1000 + index, // 本地负 id 区段
                            attemptId = attemptId,
                            questionId = question.questionId,
                            questionKey = "",
                            answer = answer,
                            maxScore = question.score,
                            score = graded.score,
                            correct = graded.correct,
                            judgedBy = graded.judgedBy,
                            feedback = if (ExamGrader.isComposite(question.type)) {
                                ExamGrader.encodeBreakdown(graded) ?: graded.feedback
                            } else {
                                graded.feedback
                            },
                            updatedAt = submittedAt,
                            localOnly = 1,
                            skipped = if (skipped) 1 else 0,
                        )
                    )
                    index++
                }
                val roundedTotal = Math.round(total * 100.0) / 100.0
                val totalScore = session.questions.sumOf { it.score }
                Graph.db.syncDao().replaceLocalAttempt(
                    AttemptEntity(
                        id = attemptId,
                        paperId = session.paperId,
                        status = "SUBMITTED",
                        startedAt = startedAt.toString(),
                        submittedAt = submittedAt,
                        elapsedSeconds = elapsedSeconds,
                        overtime = if (overtimeFlag) 1 else 0,
                        score = roundedTotal,
                        totalScore = totalScore,
                        updatedAt = submittedAt,
                        localOnly = 1,
                        mode = session.mode,
                    ),
                    rows,
                )
                if (isPractice) {
                    Graph.db.syncDao().deletePracticeProgress(session.paperId)
                }
                _state.value = _state.value.copy(
                    session = null,
                    wordCollect = WordCollectState(),
                    practiceSave = PracticeSaveState.IDLE,
                    submitMessage = null,
                    submitting = false,
                    result = ResultView(
                        attemptId = attemptId,
                        paperId = session.paperId,
                        paperName = session.paperName,
                        mode = session.mode,
                        score = roundedTotal,
                        totalScore = totalScore,
                        overtime = overtimeFlag,
                        elapsedSeconds = elapsedSeconds,
                        submittedAt = submittedAt,
                        results = results,
                    ),
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    submitting = false,
                    submitMessage = "交卷失败：${e.message ?: "未知错误"}",
                )
            }
        }
    }

    /** 从详情页历史打开一份成绩（本地或服务器同步下来的行）。 */
    fun reviewAttempt(attemptId: Long) {
        viewModelScope.launch {
            val dao = Graph.db.syncDao()
            val attempt = dao.attempt(attemptId) ?: return@launch
            val paper = dao.paper(attempt.paperId) ?: return@launch
            val questions = dao.practiceQuestions(attempt.paperId).associateBy { it.questionId }
            val rows = dao.attemptQuestions(attemptId)
            val results = rows.mapNotNull { row ->
                val question = questions[row.questionId] ?: return@mapNotNull null
                val skipped = row.skipped == 1 ||
                    (row.answer.isNullOrBlank() && row.feedback.orEmpty().contains("不会做"))
                val subResults = if (ExamGrader.isComposite(question.type)) {
                    ExamGrader.decodeBreakdown(
                        question.type, question.wordBankJson, question.subQuestionsJson,
                        row.answer, row.feedback,
                    )
                } else {
                    emptyList()
                }
                val pending = subResults.any { it.pending }
                val feedback = when {
                    subResults.isNotEmpty() && pending ->
                        "客观小题已判，开放题将在联网同步后由 AI 评分。"
                    subResults.isNotEmpty() ->
                        "答对 ${subResults.count { it.correct }}/${subResults.size} 个小题。"
                    else -> row.feedback.orEmpty()
                }
                ResultView.ResultItem(
                    question = question,
                    yourAnswer = row.answer.orEmpty(),
                    graded = ExamGrader.Graded(
                        score = row.score,
                        maxScore = row.maxScore,
                        correct = row.correct,
                        judgedBy = row.judgedBy,
                        feedback = feedback,
                        subResults = subResults,
                        pending = pending,
                    ),
                    skipped = skipped,
                )
            }
            _state.value = _state.value.copy(
                reviewingAttemptId = attemptId,
                result = ResultView(
                    attemptId = attemptId,
                    paperId = attempt.paperId,
                    paperName = paper.name,
                    mode = attempt.mode,
                    score = attempt.score ?: 0.0,
                    totalScore = attempt.totalScore,
                    overtime = attempt.overtime == 1,
                    elapsedSeconds = attempt.elapsedSeconds,
                    submittedAt = attempt.submittedAt,
                    results = results,
                ),
            )
        }
    }

    /** 成绩页「再练一次 / 再考一次」。 */
    fun restartSitting(paperId: Long, mode: String) {
        _state.value = _state.value.copy(result = null, reviewingAttemptId = null)
        startSitting(paperId, mode)
    }

    fun closeResult() {
        _state.value = _state.value.copy(
            result = null,
            reviewingAttemptId = null,
            submitMessage = null,
        )
    }
}
