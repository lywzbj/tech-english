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
import com.techenglish.app.core.db.QuestionEntity
import com.techenglish.app.core.db.WordTagEntity
import com.techenglish.app.core.db.WordTagLinkEntity
import com.techenglish.app.core.network.ApiClient
import com.techenglish.app.core.network.AnswerItem
import com.techenglish.app.core.network.DictionaryWordRow
import com.techenglish.app.core.network.PullResponse
import com.techenglish.app.core.network.PushAttemptRequest
import com.techenglish.app.core.network.PushWordsRequest
import com.techenglish.app.core.network.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
        data object Saving : Phase
        data class Done(
            val pulled: Int,
            val pushed: Int,
            val error: String? = null,
            val wordsPushed: Int = 0,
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

    private suspend fun runSync(): Phase {
        var pulled = 0
        var pushed = 0
        var wordsPushed = 0
        var error: String? = null
        try {
            // 1) 网络阶段：先拿全所有数据，期间不写 SQLite；任何网络错误都在事务前中止。
            val dao = db.syncDao()
            val contentCursor = sessionStore.contentCursor()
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
                val cursor = sessionStore.syncCursor()
                personal = client.api.syncPull(cursor?.ifBlank { null })
            }

            var pushedIds: List<Long> = emptyList()
            var followUp: PullResponse? = null
            if (authenticated) {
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
                }
                if (followUp != null) {
                    applyContent(followUp)
                    applyAttempts(followUp)
                }
                // 推送成功的本机作答由服务器行替换：删除本地 localOnly 副本。
                for (attemptId in pushedIds) {
                    dao.deleteLocalAttemptQuestions(attemptId)
                    dao.deleteLocalAttempt(attemptId)
                }
            }

            // 3) 只在事务提交后推进游标；写入失败下次会幂等重拉。
            runCatching {
                sessionStore.saveContentCursor(content.serverTime)
                sessionStore.saveContentSynced(true)
                personal?.let { sessionStore.saveSyncCursor(it.serverTime) }
                followUp?.let { sessionStore.saveSyncCursor(it.serverTime) }
            }
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
        }
        val done = Phase.Done(pulled, pushed, error, wordsPushed)
        _phase.value = done
        return done
    }

    private fun countRows(pull: PullResponse): Int =
        pull.conceptNodes.size + pull.papers.size + pull.questions.size +
            pull.attempts.size + pull.wordTags.size + pull.wordTagLinks.size +
            pull.paperQuestions.size + pull.attemptQuestions.size +
            pull.dictionaryWords.size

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
                it.subQuestionsJson, it.sortOrder, it.updatedAt ?: "",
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
                it.updatedAt ?: "", localOnly = 0,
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
                AnswerItem(it.questionId, it.answer ?: "")
            }
            val elapsed = attempt.elapsedSeconds ?: 0
            val response = runCatching {
                client.api.pushAttempt(PushAttemptRequest(attempt.paperId, elapsed, answers))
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

        fun database(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "app.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()
    }
}
