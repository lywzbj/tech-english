package com.techenglish.app.core.sync

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.techenglish.app.core.db.AppDatabase
import com.techenglish.app.core.db.AttemptEntity
import com.techenglish.app.core.db.AttemptQuestionEntity
import com.techenglish.app.core.db.ConceptNodeEntity
import com.techenglish.app.core.db.DictionaryWordEntity
import com.techenglish.app.core.db.PaperEntity
import com.techenglish.app.core.db.PaperQuestionEntity
import com.techenglish.app.core.db.PracticeProgressEntity
import com.techenglish.app.core.db.QuestionEntity
import com.techenglish.app.core.db.ReadingArticleEntity
import com.techenglish.app.core.db.ReadingNoteEntity
import com.techenglish.app.core.db.ReadingProgressEntity
import com.techenglish.app.core.db.ReadingQuestionEntity
import com.techenglish.app.core.db.ReadingSessionEntity
import com.techenglish.app.core.db.ReadingTagEntity
import com.techenglish.app.core.db.WordTagEntity
import com.techenglish.app.core.db.WordTagLinkEntity
import com.techenglish.app.core.network.ApiClient
import com.techenglish.app.core.network.AnswerItem
import com.techenglish.app.core.network.DictionaryWordRow
import com.techenglish.app.core.network.PullResponse
import com.techenglish.app.core.network.PushAttemptRequest
import com.techenglish.app.core.network.PushPracticeRequest
import com.techenglish.app.core.network.PushPracticeResponse
import com.techenglish.app.core.network.PushReadingNotesRequest
import com.techenglish.app.core.network.PushReadingProgressRequest
import com.techenglish.app.core.network.PushReadingSessionRequest
import com.techenglish.app.core.network.PushReadingSessionsRequest
import com.techenglish.app.core.network.PushWordsRequest
import com.techenglish.app.core.network.ReadingNotePushRow
import com.techenglish.app.core.network.ReadingNotePushResult
import com.techenglish.app.core.network.ReadingNoteRow
import com.techenglish.app.core.network.ReadingProgressPushRow
import com.techenglish.app.core.network.ReadingProgressRow
import com.techenglish.app.core.network.ReadingSessionRow
import com.techenglish.app.core.network.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.time.Instant
import java.util.Locale

/**
 * 同步引擎：公开内容拉取（概念树 / 试卷 / 题库 / 词标签 / 单词缓存）→ 上传本地
 * 查词得到的单词 → 登录后的个人历史拉取与离线作答推送。
 *
 * 所有 SQLite 写入都放在同一个 Room 事务里（网络阶段不写库），事务内任一步失败
 * 整批回滚，游标也只在事务提交后推进。触发时机：登录后 / 启动已认证 / 手动。
 * 全部串行化（Mutex），避免并发互相覆盖游标。
 */
class SyncEngine(
    private val client: ApiClient,
    private val sessionStore: SessionStore,
    private val db: AppDatabase,
) {
    sealed interface Phase {
        data object Idle : Phase
        data class Pulling(val full: Boolean) : Phase
        data object PushingWords : Phase
        data object Pushing : Phase
        data object PushingPractice : Phase
        data object PushingReading : Phase
        data object Saving : Phase
        data class Done(
            val pulled: Int,
            val pushed: Int,
            val error: String? = null,
            val wordsPushed: Int = 0,
            val practicePushed: Int = 0,
            val readingNotesPushed: Int = 0,
        ) : Phase
    }

    private val _phase = MutableStateFlow<Phase>(Phase.Idle)
    val phase: StateFlow<Phase> = _phase
    private val mutex = Mutex()

    suspend fun syncNow(): Phase = mutex.withLock {
        // 清掉上一次同步的 Done/错误阶段，避免新一轮 loading 短暂显示旧结果。
        _phase.value = Phase.Idle
        withContext(Dispatchers.IO) {
            runSync()
        }
    }

    private data class PushBatch(
        val attemptIds: List<Long>,
        val followUp: PullResponse?,
    )

    private data class PushedPractice(
        val local: PracticeProgressEntity,
        val response: PushPracticeResponse,
    )

    private data class PushedReadingNote(
        val local: ReadingNoteEntity,
        val result: ReadingNotePushResult,
    )

    private data class PushedReadingProgress(
        val local: ReadingProgressEntity,
        val server: ReadingProgressRow,
    )

    private data class PushedReadingSession(
        val local: ReadingSessionEntity,
        val result: com.techenglish.app.core.network.PushReadingSessionResult,
    )

    private suspend fun runSync(): Phase {
        var pulled = 0
        var pushed = 0
        var practicePushed = 0
        var readingNotesPushed = 0
        var wordsPushed = 0
        var error: String? = null
        try {
            // 1) 网络阶段：先拿全所有数据，期间不写 SQLite；任何网络错误都在事务前中止。
            val dao = db.syncDao()
            // 阅读实验室同步是后加入的能力：旧安装已有内容/个人游标，增量拉取不会
            // 返回更新时间早于游标的历史文章、标签与个人阅读数据，首次必须全量拉取。
            val readingBaseline = !sessionStore.readingSynced()
            val contentCursor = if (readingBaseline) null else sessionStore.contentCursor()
            _phase.value = Phase.Pulling(full = contentCursor.isNullOrBlank())
            val content = client.api.syncContent(contentCursor?.ifBlank { null })

            // 本地在线查词得到、尚未上传的单词：服务端没有则插入，返回规范行回写本地。
            val pendingWords = dao.unsyncedDictionaryWords()
            val pendingWordIds = pendingWords.map { it.id }
            var pushedWordRows: List<DictionaryWordRow> = emptyList()
            if (pendingWords.isNotEmpty()) {
                _phase.value = Phase.PushingWords
                val response = client.api.pushWords(PushWordsRequest(pendingWords.map { it.toRow() }))
                pushedWordRows = response.words
                wordsPushed = pendingWords.size
            }

            val authenticated = client.currentToken() != null
            var personal: PullResponse? = null
            if (authenticated) {
                val cursor = if (readingBaseline) null else sessionStore.syncCursor()
                personal = client.api.syncPull(cursor?.ifBlank { null })
            }

            var pushedIds: List<Long> = emptyList()
            var pushedPractice: List<PushedPractice> = emptyList()
            var pushedReadingNotes: List<PushedReadingNote> = emptyList()
            var pushedReadingProgress: List<PushedReadingProgress> = emptyList()
            var pushedReadingSessions: List<PushedReadingSession> = emptyList()
            var followUp: PullResponse? = null
            if (authenticated) {
                pushedReadingNotes = pushLocalReadingNotes(dao.dirtyReadingNotes())
                readingNotesPushed = pushedReadingNotes.size
                pushedReadingProgress = pushLocalReadingProgress(content, dao.dirtyReadingProgress())
                pushedReadingSessions = pushLocalReadingSessions(content, dao.localReadingSessions())
                // 先推练习备份：随后推送本机作答时的 follow-up pull 能把服务端状态一并带回。
                pushedPractice = pushLocalPractice(content, dao.dirtyPracticeProgress())
                practicePushed = pushedPractice.size
                val batch = pushLocalAttempts(personal?.serverTime)
                pushedIds = batch.attemptIds
                followUp = batch.followUp
                pushed = pushedIds.size
            }

            pulled += countRows(content)
            personal?.let { pulled += countRows(it) }
            followUp?.let { pulled += countRows(it) }

            // 2) 落库阶段：所有 SQLite 写入合并到同一个事务，任一步失败整批回滚。
            _phase.value = Phase.Saving
            db.withTransaction {
                applyContent(content)
                applyDictionaryWords(pushedWordRows, uploaded = 1)
                if (pendingWordIds.isNotEmpty()) {
                    dao.markDictionaryWordsUploaded(pendingWordIds)
                }
                if (personal != null) {
                    applyContent(personal)
                    applyAttempts(personal)
                    applyReading(personal)
                }
                if (followUp != null) {
                    applyContent(followUp)
                    applyAttempts(followUp)
                    applyReading(followUp)
                }
                // 推送成功的本机作答由服务器行替换：删除本地 localOnly 副本。
                for (attemptId in pushedIds) {
                    dao.deleteLocalAttemptQuestions(attemptId)
                    dao.deleteLocalAttempt(attemptId)
                }
                applyPushedPractice(pushedPractice)
                applyPushedReadingNotes(pushedReadingNotes)
                applyPushedReadingProgress(pushedReadingProgress)
                applyPushedReadingSessions(pushedReadingSessions)
                // 试卷已被服务端删除时，对应练习备份一并清理。
                for (row in dao.allPracticeProgress()) {
                    if (dao.paper(row.paperId) == null) {
                        dao.deletePracticeProgress(row.paperId)
                    }
                }
                // 阅读文章被服务端删除时，对应本地进度一并清理。
                for (row in dao.allReadingProgress()) {
                    if (dao.readingArticle(row.articleId) == null) {
                        dao.deleteReadingProgress(row.articleId)
                    }
                }
            }

            // 3) 只在事务提交后推进游标；写入失败下次会幂等重拉。
            runCatching {
                sessionStore.saveContentCursor(content.serverTime)
                sessionStore.saveContentSynced(true)
                personal?.let { sessionStore.saveSyncCursor(it.serverTime) }
                followUp?.let { sessionStore.saveSyncCursor(it.serverTime) }
                sessionStore.saveReadingSynced(true)
            }
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
        }
        val done = Phase.Done(
            pulled, pushed, error, wordsPushed, practicePushed, readingNotesPushed,
        )
        _phase.value = done
        return done
    }

    private fun countRows(pull: PullResponse): Int =
        pull.conceptNodes.size + pull.papers.size + pull.questions.size +
            pull.attempts.size + pull.wordTags.size + pull.wordTagLinks.size +
            pull.paperQuestions.size + pull.attemptQuestions.size +
            pull.dictionaryWords.size + pull.readingTags.size + pull.readingArticles.size +
            pull.readingQuestions.size + pull.readingNotes.size + pull.readingProgress.size +
            pull.readingSessions.size

    /** 公开内容落库：墓碑删除 + 整行 upsert。 */
    private suspend fun applyContent(pull: PullResponse) {
        val dao = db.syncDao()
        dao.deleteConceptNodes(pull.conceptNodes.filter { it.deleted == 1 }.map { it.id })
        dao.upsertConceptNodes(pull.conceptNodes.filter { it.deleted == 0 }.map {
            ConceptNodeEntity(
                it.id, it.parentId, it.nodeType, it.name, it.summary, it.contentMd,
                it.path ?: "/", it.depth, it.sortOrder, it.updatedAt ?: "",
            )
        })

        dao.deletePapers(pull.papers.filter { it.deleted == 1 }.map { it.id })
        dao.upsertPapers(pull.papers.filter { it.deleted == 0 }.map {
            PaperEntity(it.id, it.name, it.tag, it.durationMinutes, it.totalScore,
                it.updatedAt ?: "")
        })

        dao.deletePaperQuestions(pull.paperQuestions.filter { it.deleted == 1 }.map { it.id })
        dao.upsertPaperQuestions(pull.paperQuestions.filter { it.deleted == 0 }.map {
            PaperQuestionEntity(it.id, it.examPaperId, it.questionId, it.score,
                it.sortOrder, it.updatedAt ?: "")
        })

        dao.deleteQuestions(pull.questions.filter { it.deleted == 1 }.map { it.id })
        dao.upsertQuestions(pull.questions.filter { it.deleted == 0 }.map {
            QuestionEntity(
                it.id, it.questionKey, it.domain, it.type, it.prompt,
                it.optionsJson ?: "[]", it.answer ?: "", it.explanation, it.material,
                it.subQuestionsJson, it.wordBankJson, it.sortOrder, it.updatedAt ?: "",
            )
        })

        dao.deleteWordTags(pull.wordTags.filter { it.deleted == 1 }.map { it.id })
        dao.upsertWordTags(pull.wordTags.filter { it.deleted == 0 }.map {
            WordTagEntity(it.id, it.name, it.updatedAt ?: "")
        })
        dao.deleteWordTagLinks(pull.wordTagLinks.filter { it.deleted == 1 }.map { it.id })
        dao.upsertWordTagLinks(pull.wordTagLinks.filter { it.deleted == 0 }.map {
            WordTagLinkEntity(it.id, it.wordId, it.wordHead, it.tagId, it.updatedAt ?: "")
        })

        // ---- 阅读实验室公开内容 ----
        dao.deleteReadingTags(pull.readingTags.filter { it.deleted == 1 }.map { it.id })
        dao.upsertReadingTags(pull.readingTags.filter { it.deleted == 0 }.map {
            ReadingTagEntity(
                it.id, it.name, it.sourceType, it.sortOrder, it.enabled, it.updatedAt ?: "",
            )
        })

        dao.deleteReadingArticles(pull.readingArticles.filter { it.deleted == 1 }.map { it.id })
        dao.upsertReadingArticles(pull.readingArticles.filter { it.deleted == 0 }.map {
            ReadingArticleEntity(
                id = it.id, title = it.title, subtitle = it.subtitle,
                sourceType = it.sourceType ?: "CUSTOM", tagId = it.tagId,
                sourceUrl = it.sourceUrl, summary = it.summary, contentMd = it.contentMd,
                wordCount = it.wordCount, cefrLevel = it.cefrLevel,
                topicsJson = it.topicsJson ?: "[]", estimatedMinutes = it.estimatedMinutes,
                updatedAt = it.updatedAt ?: "",
            )
        })

        dao.deleteReadingQuestions(pull.readingQuestions.filter { it.deleted == 1 }.map { it.id })
        dao.upsertReadingQuestions(pull.readingQuestions.filter { it.deleted == 0 }.map {
            ReadingQuestionEntity(
                id = it.id, articleId = it.articleId, type = it.type, prompt = it.prompt,
                optionsJson = it.optionsJson ?: "[]", answer = it.answer,
                explanation = it.explanation, sortOrder = it.sortOrder,
                updatedAt = it.updatedAt ?: "",
            )
        })

        applyDictionaryWords(pull.dictionaryWords, uploaded = 1)
    }

    /** 单词缓存落库：墓碑删除 + 按 (wordLower, dictionaryType) 唯一键整行替换。 */
    private suspend fun applyDictionaryWords(rows: List<DictionaryWordRow>, uploaded: Int) {
        if (rows.isEmpty()) return
        val dao = db.syncDao()
        val deletedRows = rows.filter { it.deleted == 1 }
        val deletedIds = deletedRows.mapNotNull { it.id }
        if (deletedIds.isNotEmpty()) {
            dao.deleteDictionaryWords(deletedIds)
        }
        for (row in deletedRows) {
            val lower = row.wordLower?.ifBlank { null }?.lowercase(Locale.ROOT)
                ?: row.word.trim().lowercase(Locale.ROOT)
            val type = row.dictionaryType?.ifBlank { null } ?: dictionaryTypeOf(row.direction)
            if (lower.isNotBlank()) {
                dao.deleteDictionaryWordByKey(lower, type)
            }
        }
        val live = rows.filter { it.deleted == 0 }.map { it.toDictionaryEntity(uploaded) }
        if (live.isNotEmpty()) {
            dao.upsertDictionaryWords(live)
        }
    }

    private fun DictionaryWordRow.toDictionaryEntity(uploaded: Int): DictionaryWordEntity {
        val safeWord = word.trim()
        val now = Instant.now().toString()
        val lower = wordLower?.ifBlank { null }?.lowercase(Locale.ROOT)
            ?: safeWord.lowercase(Locale.ROOT)
        return DictionaryWordEntity(
            id = id ?: 0L,
            createdAt = updatedAt ?: now,
            updatedAt = updatedAt ?: now,
            deleted = deleted,
            enableStatus = 0,
            entryId = entryId ?: 0L,
            word = safeWord,
            wordLower = lower,
            dictionaryType = dictionaryType?.ifBlank { null } ?: dictionaryTypeOf(direction),
            definitionSource = definitionSource?.ifBlank { null } ?: "unknown",
            language = language,
            direction = direction,
            phoneticUk = phoneticUk,
            phoneticUs = phoneticUs,
            phoneticsJson = phoneticsJson,
            sensesJson = sensesJson,
            examTypesJson = examTypesJson,
            wordFormsJson = wordFormsJson,
            phrasesJson = phrasesJson,
            synonymsJson = synonymsJson,
            uploaded = uploaded,
        )
    }

    private fun DictionaryWordEntity.toRow(): DictionaryWordRow = DictionaryWordRow(
        entryId = entryId,
        word = word,
        wordLower = wordLower,
        dictionaryType = dictionaryType,
        definitionSource = definitionSource,
        language = language,
        direction = direction,
        phoneticUk = phoneticUk,
        phoneticUs = phoneticUs,
        phoneticsJson = phoneticsJson,
        sensesJson = sensesJson,
        examTypesJson = examTypesJson,
        wordFormsJson = wordFormsJson,
        phrasesJson = phrasesJson,
        synonymsJson = synonymsJson,
        updatedAt = updatedAt,
        deleted = deleted,
    )

    private fun dictionaryTypeOf(direction: String?): String =
        if (direction.equals("en2en", ignoreCase = true) ||
            direction.equals("en-en", ignoreCase = true) ||
            direction.equals("ee", ignoreCase = true)
        ) "EN_EN" else "EN_ZH"

    /** 个人历史落库：仅覆盖当前账号的作答记录。 */
    private suspend fun applyAttempts(pull: PullResponse) {
        val dao = db.syncDao()
        dao.deleteAttempts(pull.attempts.filter { it.deleted == 1 }.map { it.id })
        dao.upsertAttempts(pull.attempts.filter { it.deleted == 0 }.map {
            AttemptEntity(
                it.id, it.examPaperId, it.status, it.startedAt, it.submittedAt,
                it.elapsedSeconds, it.overtime, it.score, it.totalScore,
                it.updatedAt ?: "", localOnly = 0, mode = it.mode,
            )
        })

        dao.deleteAttemptQuestions(pull.attemptQuestions.filter { it.deleted == 1 }.map { it.id })
        dao.upsertAttemptQuestions(pull.attemptQuestions.filter { it.deleted == 0 }.map {
            AttemptQuestionEntity(
                it.id, it.attemptId, it.questionId, it.questionKey, it.answer,
                it.maxScore, it.score, it.correct, it.judgedBy ?: "RULE",
                it.feedback, it.updatedAt ?: "", localOnly = 0,
            )
        })

        // 练习备份随 attempt 行互相同步：进行中的练习覆盖本地干净备份；
        // 练习已提交/被删除时清掉本地干净备份；本机有未上传改动时保留，避免覆盖。
        for (row in pull.attempts) {
            if (row.mode != "PRACTICE") continue
            val local = dao.practiceProgress(row.examPaperId)
            when {
                row.deleted == 1 || row.status == "SUBMITTED" -> {
                    if (local != null && local.dirty == 0) {
                        dao.deletePracticeProgress(row.examPaperId)
                    }
                }
                row.status == "IN_PROGRESS" -> {
                    val progress = row.progress ?: continue
                    if (local == null || local.dirty == 0) {
                        dao.upsertPracticeProgress(
                            PracticeProgressEntity(
                                paperId = row.examPaperId,
                                progressJson = PracticeProgressJson.encodeToString(
                                    progress.toSavedPracticeProgress()
                                ),
                                updatedAt = row.updatedAt ?: Instant.now().toString(),
                                dirty = 0,
                            )
                        )
                    }
                }
            }
        }
    }

    // ---- 阅读实验室个人数据同步 ----

    /** 个人阅读数据落库：笔记/进度/完成记录；带 dirty 的本地改动不被服务端覆盖。 */
    private suspend fun applyReading(pull: PullResponse) {
        val dao = db.syncDao()

        for (row in pull.readingNotes) {
            val local = dao.readingNote(row.id)
            if (row.deleted == 1) {
                if (local != null && local.dirty == 0) {
                    dao.deleteReadingNote(local.id)
                }
                continue
            }
            if (local != null && local.dirty == 1) {
                // 本地未上传修改优先；服务端新生成的 AI 解析等只读字段补进来。
                if (local.aiJson == null || row.aiJson != null) {
                    dao.upsertReadingNote(
                        local.copy(
                            aiJson = row.aiJson ?: local.aiJson,
                            promptVersion = row.promptVersion ?: local.promptVersion,
                            provider = row.provider ?: local.provider,
                            model = row.model ?: local.model,
                            grammarTopicId = row.grammarTopicId ?: local.grammarTopicId,
                        )
                    )
                }
            } else {
                dao.upsertReadingNote(row.toNoteEntity(dirty = 0))
            }
        }

        for (row in pull.readingProgress) {
            val local = dao.readingProgress(row.articleId)
            if (row.deleted == 1) {
                if (local != null && local.dirty == 0) {
                    dao.deleteReadingProgress(row.articleId)
                }
                continue
            }
            if (local == null || local.dirty == 0) {
                dao.upsertReadingProgress(
                    ReadingProgressEntity(
                        articleId = row.articleId,
                        scrollPercent = row.scrollPercent,
                        updatedAt = row.updatedAt ?: Instant.now().toString(),
                        dirty = 0,
                    )
                )
            }
        }

        dao.deleteReadingSessions(pull.readingSessions.filter { it.deleted == 1 }.map { it.id })
        val liveSessions = pull.readingSessions.filter { it.deleted == 0 }.map { it.toSessionEntity() }
        if (liveSessions.isNotEmpty()) {
            dao.upsertReadingSessions(liveSessions)
        }
    }

    /** 上传本地阅读笔记（纯网络阶段，不改 SQLite）。 */
    private suspend fun pushLocalReadingNotes(rows: List<ReadingNoteEntity>): List<PushedReadingNote> {
        if (rows.isEmpty()) return emptyList()
        _phase.value = Phase.PushingReading
        val payloads = rows.map { row ->
            ReadingNotePushRow(
                localId = row.id,
                serverId = if (row.id > 0) row.id else null,
                articleId = row.articleId,
                noteType = row.noteType,
                selectedText = row.selectedText,
                contextText = row.contextText,
                headingId = row.headingId,
                headingText = row.headingText,
                memo = row.memo,
                deleted = row.deleted,
            )
        }
        val response = runCatching {
            client.api.pushReadingNotes(PushReadingNotesRequest(payloads))
        }.getOrNull() ?: return emptyList()
        val byLocal = rows.associateBy { it.id }
        return response.results.mapNotNull { result ->
            val local = byLocal[result.localId] ?: return@mapNotNull null
            PushedReadingNote(local, result)
        }
    }

    /** 上传本地阅读进度（纯网络阶段，不改 SQLite）。 */
    private suspend fun pushLocalReadingProgress(
        content: PullResponse,
        rows: List<ReadingProgressEntity>,
    ): List<PushedReadingProgress> {
        if (rows.isEmpty()) return emptyList()
        val dao = db.syncDao()
        val deletedArticleIds = content.readingArticles.filter { it.deleted == 1 }.map { it.id }.toSet()
        val liveContentIds = content.readingArticles.filter { it.deleted == 0 }.map { it.id }.toSet()
        val valid = rows.filter { row ->
            row.articleId !in deletedArticleIds &&
                (row.articleId in liveContentIds || dao.readingArticle(row.articleId) != null)
        }
        if (valid.isEmpty()) return emptyList()
        _phase.value = Phase.PushingReading
        val response = runCatching {
            client.api.pushReadingProgress(
                PushReadingProgressRequest(
                    valid.map { ReadingProgressPushRow(it.articleId, it.scrollPercent) }
                )
            )
        }.getOrNull() ?: return emptyList()
        val byArticle = valid.associateBy { it.articleId }
        return response.progress.mapNotNull { server ->
            val local = byArticle[server.articleId] ?: return@mapNotNull null
            PushedReadingProgress(local, server)
        }
    }

    /** 上传本地完成阅读记录（纯网络阶段，不改 SQLite）。 */
    private suspend fun pushLocalReadingSessions(
        content: PullResponse,
        rows: List<ReadingSessionEntity>,
    ): List<PushedReadingSession> {
        if (rows.isEmpty()) return emptyList()
        val dao = db.syncDao()
        val deletedArticleIds = content.readingArticles.filter { it.deleted == 1 }.map { it.id }.toSet()
        val liveContentIds = content.readingArticles.filter { it.deleted == 0 }.map { it.id }.toSet()
        val valid = rows.filter { row ->
            row.articleId !in deletedArticleIds &&
                (row.articleId in liveContentIds || dao.readingArticle(row.articleId) != null)
        }
        if (valid.isEmpty()) return emptyList()
        _phase.value = Phase.PushingReading
        val payload = valid.map { row ->
            PushReadingSessionRequest(
                localId = row.id,
                articleId = row.articleId,
                minutes = row.minutes,
                answers = decodeReadingAnswers(row.answersJson),
            )
        }
        val response = runCatching {
            client.api.pushReadingSessions(PushReadingSessionsRequest(payload))
        }.getOrNull() ?: return emptyList()
        val byLocal = valid.associateBy { it.id }
        return response.results.mapNotNull { result ->
            val local = byLocal[result.localId] ?: return@mapNotNull null
            PushedReadingSession(local, result)
        }
    }

    /** 用服务端规范行回写推送成功的阅读笔记；期间本地再次改动则跳过。 */
    private suspend fun applyPushedReadingNotes(pushed: List<PushedReadingNote>) {
        if (pushed.isEmpty()) return
        val dao = db.syncDao()
        for (item in pushed) {
            val local = item.local
            val current = dao.readingNote(local.id) ?: continue
            if (current.updatedAt != local.updatedAt || current.deleted != local.deleted ||
                current.selectedText != local.selectedText || current.memo != local.memo
            ) {
                continue
            }
            val result = item.result
            if (result.removed || result.note == null || result.note.deleted == 1) {
                dao.deleteReadingNote(local.id)
                continue
            }
            dao.replaceReadingNote(local.id, result.note.toNoteEntity(dirty = 0))
        }
    }

    /** 回写推送成功的阅读进度并清 dirty；期间本地又滚动过则跳过。 */
    private suspend fun applyPushedReadingProgress(pushed: List<PushedReadingProgress>) {
        if (pushed.isEmpty()) return
        val dao = db.syncDao()
        for (item in pushed) {
            val local = item.local
            val current = dao.readingProgress(local.articleId) ?: continue
            if (current.updatedAt != local.updatedAt ||
                current.scrollPercent != local.scrollPercent
            ) {
                continue
            }
            dao.upsertReadingProgress(
                ReadingProgressEntity(
                    articleId = current.articleId,
                    scrollPercent = item.server.scrollPercent,
                    updatedAt = item.server.updatedAt ?: current.updatedAt,
                    dirty = 0,
                )
            )
        }
    }

    /** 回写推送成功的阅读完成记录：删除本地临时会话，写入服务端规范会话。 */
    private suspend fun applyPushedReadingSessions(pushed: List<PushedReadingSession>) {
        if (pushed.isEmpty()) return
        val dao = db.syncDao()
        for (item in pushed) {
            val local = item.local
            val current = dao.readingSession(local.id) ?: continue
            if (current.localOnly != 1 || current.updatedAt != local.updatedAt) {
                continue
            }
            val session = item.result.session ?: continue
            dao.deleteLocalReadingSession(local.id)
            dao.upsertReadingSessions(listOf(session.toSessionEntity()))
        }
    }

    private fun ReadingNoteRow.toNoteEntity(dirty: Int): ReadingNoteEntity {
        val now = Instant.now().toString()
        return ReadingNoteEntity(
            id = id,
            articleId = articleId,
            noteType = noteType,
            selectedText = selectedText,
            contextText = contextText,
            headingId = headingId,
            headingText = headingText,
            memo = memo,
            aiJson = aiJson,
            promptVersion = promptVersion,
            provider = provider,
            model = model,
            grammarTopicId = grammarTopicId,
            createdAt = createdAt ?: updatedAt ?: now,
            updatedAt = updatedAt ?: createdAt ?: now,
            deleted = deleted,
            dirty = dirty,
        )
    }

    private fun ReadingSessionRow.toSessionEntity(): ReadingSessionEntity {
        val now = Instant.now().toString()
        return ReadingSessionEntity(
            id = id,
            articleId = articleId,
            startedAt = startedAt ?: updatedAt ?: now,
            finishedAt = finishedAt,
            minutes = minutes,
            questionsCorrect = questionsCorrect,
            questionsTotal = questionsTotal,
            updatedAt = updatedAt ?: startedAt ?: now,
            localOnly = 0,
            answersJson = null,
        )
    }

    /** 上传本机有改动的练习备份（纯网络阶段，不改 SQLite）。 */
    private suspend fun pushLocalPractice(
        content: PullResponse,
        rows: List<PracticeProgressEntity>,
    ): List<PushedPractice> {
        if (rows.isEmpty()) return emptyList()
        val dao = db.syncDao()
        val deletedPaperIds = content.papers.filter { it.deleted == 1 }.map { it.id }.toSet()
        val liveContentPaperIds = content.papers.filter { it.deleted == 0 }.map { it.id }.toSet()
        val out = ArrayList<PushedPractice>()
        var phaseSet = false
        for (row in rows) {
            if (row.paperId in deletedPaperIds) continue
            if (row.paperId !in liveContentPaperIds && dao.paper(row.paperId) == null) continue
            val payload = runCatching {
                PracticeProgressJson.decodeFromString<SavedPracticeProgress>(row.progressJson)
            }.getOrNull() ?: continue
            if (!phaseSet) {
                _phase.value = Phase.PushingPractice
                phaseSet = true
            }
            val response = runCatching {
                client.api.pushPractice(
                    PushPracticeRequest(
                        paperId = row.paperId,
                        answers = payload.toAnswerItems(),
                        lastQuestionIndex = payload.lastIndex,
                    )
                )
            }.getOrNull() ?: continue
            out.add(PushedPractice(row, response))
        }
        return out
    }

    /** 用服务端规范行回写本次推送成功的练习备份并清 dirty；期间本机又有改动则跳过。 */
    private suspend fun applyPushedPractice(pushed: List<PushedPractice>) {
        if (pushed.isEmpty()) return
        val dao = db.syncDao()
        for (item in pushed) {
            val local = item.local
            val current = dao.practiceProgress(local.paperId) ?: continue
            if (current.updatedAt != local.updatedAt || current.progressJson != local.progressJson) {
                continue
            }
            val serverPayload = item.response.progress?.toSavedPracticeProgress()
            val json = if (serverPayload != null) {
                PracticeProgressJson.encodeToString(serverPayload)
            } else {
                current.progressJson
            }
            dao.upsertPracticeProgress(
                PracticeProgressEntity(
                    paperId = local.paperId,
                    progressJson = json,
                    updatedAt = item.response.updatedAt ?: current.updatedAt,
                    dirty = 0,
                )
            )
        }
    }

    /**
     * 推送本机离线作答（纯网络阶段，不改 SQLite）。返回本次推送成功的本地 attempt id，
     * 以及推送后拉取到的服务器判分增量（失败时留空，下次同步会继续补齐）。
     */
    private suspend fun pushLocalAttempts(sinceCursor: String?): PushBatch {
        val dao = db.syncDao()
        val locals = dao.localAttempts()
        if (locals.isEmpty()) return PushBatch(emptyList(), null)
        _phase.value = Phase.Pushing
        val pushedIds = ArrayList<Long>()
        for (attempt in locals) {
            val answers = dao.attemptQuestions(attempt.id).map {
                AnswerItem(
                    questionId = it.questionId,
                    answer = it.answer ?: "",
                    skipped = it.skipped == 1,
                )
            }
            val response = runCatching {
                client.api.pushAttempt(
                    PushAttemptRequest(
                        paperId = attempt.paperId,
                        elapsedSeconds = attempt.elapsedSeconds,
                        answers = answers,
                        mode = attempt.mode,
                    )
                )
            }.getOrNull() ?: continue
            pushedIds.add(attempt.id)
        }
        var followUp: PullResponse? = null
        if (pushedIds.isNotEmpty()) {
            // 再拉一次增量，把服务器判分的结果行收进本地。
            followUp = runCatching {
                client.api.syncPull(sinceCursor?.ifBlank { null })
            }.getOrNull()
        }
        return PushBatch(pushedIds, followUp)
    }

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `app_user` (
                        `id` INTEGER NOT NULL,
                        `email` TEXT NOT NULL,
                        `password_hash` TEXT NOT NULL,
                        `display_name` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `deleted` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `dictionary_word` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `createdAt` TEXT NOT NULL,
                        `updatedAt` TEXT NOT NULL,
                        `deleted` INTEGER NOT NULL,
                        `enableStatus` INTEGER NOT NULL,
                        `entryId` INTEGER NOT NULL,
                        `word` TEXT NOT NULL,
                        `wordLower` TEXT NOT NULL,
                        `dictionaryType` TEXT NOT NULL,
                        `definitionSource` TEXT NOT NULL,
                        `language` TEXT,
                        `direction` TEXT,
                        `phoneticUk` TEXT,
                        `phoneticUs` TEXT,
                        `phoneticsJson` TEXT,
                        `sensesJson` TEXT,
                        `examTypesJson` TEXT,
                        `wordFormsJson` TEXT,
                        `phrasesJson` TEXT,
                        `synonymsJson` TEXT,
                        `uploaded` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS " +
                        "`index_dictionary_word_wordLower_dictionaryType` " +
                        "ON `dictionary_word` (`wordLower`, `dictionaryType`)"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `exam_attempt` ADD COLUMN `mode` TEXT NOT NULL DEFAULT 'EXAM'")
                db.execSQL("ALTER TABLE `exam_attempt_question` ADD COLUMN `skipped` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `practice_progress` (
                        `paperId` INTEGER NOT NULL,
                        `progressJson` TEXT NOT NULL,
                        `updatedAt` TEXT NOT NULL,
                        PRIMARY KEY(`paperId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `practice_progress` ADD COLUMN `dirty` INTEGER NOT NULL DEFAULT 1"
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_tag` (
                        `id` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `sourceType` TEXT,
                        `sortOrder` INTEGER NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `updatedAt` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_article` (
                        `id` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `subtitle` TEXT,
                        `sourceType` TEXT NOT NULL,
                        `tagId` INTEGER,
                        `sourceUrl` TEXT,
                        `summary` TEXT,
                        `contentMd` TEXT NOT NULL,
                        `wordCount` INTEGER NOT NULL,
                        `cefrLevel` TEXT NOT NULL,
                        `topicsJson` TEXT NOT NULL,
                        `estimatedMinutes` INTEGER NOT NULL,
                        `updatedAt` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_question` (
                        `id` INTEGER NOT NULL,
                        `articleId` INTEGER NOT NULL,
                        `type` TEXT NOT NULL,
                        `prompt` TEXT NOT NULL,
                        `optionsJson` TEXT NOT NULL,
                        `answer` TEXT NOT NULL,
                        `explanation` TEXT,
                        `sortOrder` INTEGER NOT NULL,
                        `updatedAt` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_note` (
                        `id` INTEGER NOT NULL,
                        `articleId` INTEGER NOT NULL,
                        `noteType` TEXT NOT NULL,
                        `selectedText` TEXT NOT NULL,
                        `contextText` TEXT,
                        `headingId` TEXT,
                        `headingText` TEXT,
                        `memo` TEXT,
                        `aiJson` TEXT,
                        `promptVersion` TEXT,
                        `provider` TEXT,
                        `model` TEXT,
                        `grammarTopicId` INTEGER,
                        `createdAt` TEXT NOT NULL,
                        `updatedAt` TEXT NOT NULL,
                        `deleted` INTEGER NOT NULL,
                        `dirty` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_progress` (
                        `articleId` INTEGER NOT NULL,
                        `scrollPercent` INTEGER NOT NULL,
                        `updatedAt` TEXT NOT NULL,
                        `dirty` INTEGER NOT NULL,
                        PRIMARY KEY(`articleId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_session` (
                        `id` INTEGER NOT NULL,
                        `articleId` INTEGER NOT NULL,
                        `startedAt` TEXT NOT NULL,
                        `finishedAt` TEXT,
                        `minutes` INTEGER NOT NULL,
                        `questionsCorrect` INTEGER NOT NULL,
                        `questionsTotal` INTEGER NOT NULL,
                        `updatedAt` TEXT NOT NULL,
                        `localOnly` INTEGER NOT NULL,
                        `answersJson` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `question` ADD COLUMN `wordBankJson` TEXT")
            }
        }

        fun database(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "app.db")
                .addMigrations(
                    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
                    MIGRATION_6_7,
                )
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()
    }
}
