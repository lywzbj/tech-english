package com.techenglish.app.feature.exams

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.techenglish.app.Graph
import com.techenglish.app.core.db.AttemptEntity
import com.techenglish.app.core.db.AttemptQuestionEntity
import com.techenglish.app.core.db.PaperEntity
import com.techenglish.app.core.db.PaperWithStats
import com.techenglish.app.core.db.PracticeQuestion
import com.techenglish.app.core.network.VocabAddRequest
import com.techenglish.app.feature.vocabulary.VocabularyRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.concurrent.atomic.AtomicLong

/**
 * 试卷模块状态机：列表 → 详情 → 做题（倒计时）→ 成绩回顾。
 * 做题判分本地完成（ExamGrader），提交后写 Room 并入 pending 推送队列，
 * 联网时由 SyncEngine 推给后端拿 AI 主观题分数与正式 attempt id。
 */
class ExamsViewModel : ViewModel() {

    /** 试卷列表。 */
    val papers: StateFlow<List<PaperWithStats>> = Graph.db.syncDao().papersWithStats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 做题会话（一次性对象，不进 Room Flow）。 */
    data class Session(
        val paperId: Long,
        val paperName: String,
        val durationMinutes: Int,
        val questions: List<PracticeQuestion>,
        val answers: Map<Long, String>,
        val focusIndex: Int,
        val deadlineEpochMillis: Long,
    )

    /** 成绩回顾数据。 */
    data class ResultView(
        val attemptId: Long,
        val paperName: String,
        val score: Double,
        val totalScore: Double,
        val overtime: Boolean,
        val elapsedSeconds: Int,
        val results: List<ResultItem>,
    ) {
        data class ResultItem(
            val question: PracticeQuestion,
            val yourAnswer: String,
            val graded: ExamGrader.Graded,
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

    /** 本地 attempt id：负数区段避免与服务器 id 冲突。 */
    private val localAttemptIds = AtomicLong(-1L)

    fun openDetail(paperId: Long?) {
        _state.value = _state.value.copy(
            detailPaperId = paperId,
            detailPaper = null,
            detailQuestionCount = 0,
            result = null,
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
        )
    }

    /** 开始做题（本地会话：不落 Room，交卷才落）。 */
    fun startPractice(paperId: Long) {
        viewModelScope.launch {
            val paper = Graph.db.syncDao().paper(paperId) ?: return@launch
            val questions = Graph.db.syncDao().practiceQuestions(paperId)
            if (questions.isEmpty()) return@launch
            _state.value = _state.value.copy(
                session = Session(
                    paperId = paperId,
                    paperName = paper.name,
                    durationMinutes = paper.durationMinutes,
                    questions = questions,
                    answers = emptyMap(),
                    focusIndex = 0,
                    deadlineEpochMillis = System.currentTimeMillis() + paper.durationMinutes * 60_000L,
                ),
                result = null,
                wordCollect = WordCollectState(),
            )
        }
    }

    fun updateAnswer(questionId: Long, answer: String) {
        val session = _state.value.session ?: return
        _state.value = _state.value.copy(
            session = session.copy(answers = session.answers + (questionId to answer)),
        )
    }

    fun focus(index: Int) {
        val session = _state.value.session ?: return
        if (index in session.questions.indices) {
            _state.value = _state.value.copy(session = session.copy(focusIndex = index))
        }
    }

    fun exitPractice() {
        _state.value = _state.value.copy(session = null, wordCollect = WordCollectState())
    }

    /** 交卷：本地判分 → Room（localOnly=1）→ 成绩页。 */
    fun submit(overtime: Boolean = false) {
        val session = _state.value.session ?: return
        viewModelScope.launch {
            val attemptId = localAttemptIds.decrementAndGet()
            // 用时长上限减剩余时间推导 elapsed（倒计时起点就是 startedAt 等价物）。
            val remainingMillis = (session.deadlineEpochMillis - System.currentTimeMillis())
            val elapsedSeconds = (session.durationMinutes * 60L - remainingMillis / 1000L)
                .coerceIn(0L, session.durationMinutes * 60L + 60L)
            val startedAt = Instant.now().minusSeconds(elapsedSeconds)

            val results = ArrayList<ResultView.ResultItem>()
            val rows = ArrayList<AttemptQuestionEntity>()
            var total = 0.0
            var index = 0
            for (question in session.questions) {
                val answer = session.answers[question.questionId].orEmpty()
                val graded = ExamGrader.grade(
                    question.type, question.optionsJson, question.answer, answer, question.score,
                    question.subQuestionsJson,
                )
                total += graded.score
                results.add(ResultView.ResultItem(question, answer, graded))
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
                        feedback = graded.feedback,
                        updatedAt = Instant.now().toString(),
                        localOnly = 1,
                    )
                )
                index++
            }

            Graph.db.syncDao().replaceLocalAttempt(
                AttemptEntity(
                    id = attemptId,
                    paperId = session.paperId,
                    status = "SUBMITTED",
                    startedAt = startedAt.toString(),
                    submittedAt = Instant.now().toString(),
                    elapsedSeconds = elapsedSeconds.toInt(),
                    overtime = if (overtime) 1 else 0,
                    score = Math.round(total * 100.0) / 100.0,
                    totalScore = session.questions.sumOf { it.score },
                    updatedAt = Instant.now().toString(),
                    localOnly = 1,
                ),
                rows,
            )

            _state.value = _state.value.copy(
                session = null,
                result = ResultView(
                    attemptId = attemptId,
                    paperName = session.paperName,
                    score = Math.round(total * 100.0) / 100.0,
                    totalScore = session.questions.sumOf { it.score },
                    overtime = overtime,
                    elapsedSeconds = elapsedSeconds.toInt(),
                    results = results,
                ),
            )
        }
    }

    /** 从详情页历史打开一份成绩（服务器同步下来的行）。 */
    fun reviewAttempt(attemptId: Long) {
        viewModelScope.launch {
            val dao = Graph.db.syncDao()
            val attempt = dao.attempt(attemptId) ?: return@launch
            val paper = dao.paper(attempt.paperId) ?: return@launch
            val questions = dao.practiceQuestions(attempt.paperId).associateBy { it.questionId }
            val rows = dao.attemptQuestions(attemptId)
            val results = rows.mapNotNull { row ->
                val question = questions[row.questionId] ?: return@mapNotNull null
                ResultView.ResultItem(
                    question = question,
                    yourAnswer = row.answer.orEmpty(),
                    graded = ExamGrader.Graded(
                        score = row.score,
                        maxScore = row.maxScore,
                        correct = row.correct,
                        judgedBy = row.judgedBy,
                        feedback = row.feedback.orEmpty(),
                    ),
                )
            }
            _state.value = _state.value.copy(
                reviewingAttemptId = attemptId,
                result = ResultView(
                    attemptId = attemptId,
                    paperName = paper.name,
                    score = attempt.score ?: 0.0,
                    totalScore = attempt.totalScore,
                    overtime = attempt.overtime == 1,
                    elapsedSeconds = attempt.elapsedSeconds ?: 0,
                    results = results,
                ),
            )
        }
    }

    fun closeResult() {
        _state.value = _state.value.copy(result = null, reviewingAttemptId = null)
    }
}
