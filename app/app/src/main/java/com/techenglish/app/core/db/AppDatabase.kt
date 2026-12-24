package com.techenglish.app.core.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * 本地镜像库（app.db），表结构对齐后端 SQLite 行。同步策略：整行 upsert，
 * deleted=1 的墓碑行直接删本地行；本地做题产生的行带 localOnly 标记。
 */
@Entity(tableName = "concept_node")
data class ConceptNodeEntity(
    @PrimaryKey val id: Long,
    val parentId: Long?,
    val nodeType: String,
    val name: String,
    val summary: String?,
    val contentMd: String?,
    val path: String,
    val depth: Int,
    val sortOrder: Int,
    val updatedAt: String,
)

@Entity(tableName = "exam_paper")
data class PaperEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val tag: String,
    val durationMinutes: Int,
    val totalScore: Double,
    val updatedAt: String,
)

@Entity(tableName = "paper_question")
data class PaperQuestionEntity(
    @PrimaryKey val id: Long,
    val paperId: Long,
    val questionId: Long,
    val score: Double,
    val sortOrder: Int,
    val updatedAt: String,
)

@Entity(tableName = "question")
data class QuestionEntity(
    @PrimaryKey val id: Long,
    val questionKey: String,
    val domain: String,
    val type: String,
    val prompt: String,
    val optionsJson: String,
    val answer: String,
    val explanation: String?,
    val material: String?,
    val subQuestionsJson: String?,
    val wordBankJson: String? = null,
    val sortOrder: Int?,
    val updatedAt: String,
)

@Entity(tableName = "word_tag")
data class WordTagEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val updatedAt: String,
)

@Entity(tableName = "word_tag_link")
data class WordTagLinkEntity(
    @PrimaryKey val id: Long,
    val wordId: Long,
    val wordHead: String,
    val tagId: Long,
    val updatedAt: String,
)

@Entity(tableName = "exam_attempt")
data class AttemptEntity(
    @PrimaryKey val id: Long,
    val paperId: Long,
    val status: String,
    val startedAt: String,
    val submittedAt: String?,
    val elapsedSeconds: Int?,
    val overtime: Int,
    val score: Double?,
    val totalScore: Double,
    val updatedAt: String,
    /** 1 = 手机本地判分、尚未推送；推送后由服务器行覆盖。 */
    val localOnly: Int = 0,
    /** PRACTICE（不限时、可续做）或 EXAM（限时考试）。 */
    val mode: String = "EXAM",
)

@Entity(tableName = "exam_attempt_question")
data class AttemptQuestionEntity(
    @PrimaryKey val id: Long,
    val attemptId: Long,
    val questionId: Long,
    val questionKey: String,
    val answer: String?,
    val maxScore: Double,
    val score: Double,
    val correct: Boolean?,
    val judgedBy: String,
    val feedback: String?,
    val updatedAt: String,
    val localOnly: Int = 0,
    /** 练习模式标记“不会做”：同步给服务端按错题判分，历史记录默认 0。 */
    val skipped: Int = 0,
)

/**
 * 练习模式本地进度（每份试卷最多一条未完成练习）：答案、不会做题号与当前题序。
 * 练习不限时，返回/退出时落库，下次进入自动恢复；提交后删除。
 */
@Entity(tableName = "practice_progress")
data class PracticeProgressEntity(
    @PrimaryKey val paperId: Long,
    val progressJson: String,
    val updatedAt: String,
    /** 1 = 本机有新改动待上传；0 = 已与服务端对齐。 */
    val dirty: Int = 1,
)

/** 阅读文档类型标签（reading_tag 镜像）。 */
@Entity(tableName = "reading_tag")
data class ReadingTagEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val sourceType: String? = null,
    val sortOrder: Int = 0,
    val enabled: Boolean = true,
    val updatedAt: String,
)

/** 阅读文章（reading_article 镜像，含完整 Markdown 正文，离线可读）。 */
@Entity(tableName = "reading_article")
data class ReadingArticleEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val subtitle: String? = null,
    val sourceType: String,
    val tagId: Long? = null,
    val sourceUrl: String? = null,
    val summary: String? = null,
    val contentMd: String,
    val wordCount: Int = 0,
    val cefrLevel: String = "",
    val topicsJson: String = "[]",
    val estimatedMinutes: Int = 0,
    val updatedAt: String,
)

/** 文章阅读理解题（question 表 domain=READING 静态题镜像，含答案供本地判分）。 */
@Entity(tableName = "reading_question")
data class ReadingQuestionEntity(
    @PrimaryKey val id: Long,
    val articleId: Long,
    val type: String,
    val prompt: String,
    val optionsJson: String = "[]",
    val answer: String = "",
    val explanation: String? = null,
    val sortOrder: Int = 0,
    val updatedAt: String,
)

/**
 * 阅读笔记（reading_note 镜像）：服务端行 id 为正，离线新建用负数临时 id；
 * dirty=1 表示本地有改动（新建/删除）待同步；删除用 deleted=1 墓碑保留待推送。
 */
@Entity(tableName = "reading_note")
data class ReadingNoteEntity(
    @PrimaryKey val id: Long,
    val articleId: Long,
    val noteType: String,
    val selectedText: String,
    val contextText: String? = null,
    val headingId: String? = null,
    val headingText: String? = null,
    val memo: String? = null,
    val aiJson: String? = null,
    val promptVersion: String? = null,
    val provider: String? = null,
    val model: String? = null,
    val grammarTopicId: Long? = null,
    val createdAt: String,
    val updatedAt: String,
    val deleted: Int = 0,
    val dirty: Int = 1,
)

/** 阅读进度（reading_progress 镜像，按文章保存滚动百分比）。 */
@Entity(tableName = "reading_progress")
data class ReadingProgressEntity(
    @PrimaryKey val articleId: Long,
    val scrollPercent: Int = 0,
    val updatedAt: String,
    val dirty: Int = 1,
)

/** 阅读完成记录（reading_session 镜像）；本地完成行 localOnly=1，answersJson 供同步重判。 */
@Entity(tableName = "reading_session")
data class ReadingSessionEntity(
    @PrimaryKey val id: Long,
    val articleId: Long,
    val startedAt: String,
    val finishedAt: String? = null,
    val minutes: Int = 0,
    val questionsCorrect: Int = 0,
    val questionsTotal: Int = 0,
    val updatedAt: String,
    val localOnly: Int = 0,
    val answersJson: String? = null,
)

/**
 * 本地单词缓存表（与服务端 dictionary_word 字段对齐）：App 查词直接请求有道在线
 * 接口，成功后落本地；同步时本地未上传的行提交服务端，服务端的词条也会下发给 App。
 * uploaded=1 表示已与服务端对齐，0 表示本地新查得、等待上传。
 */
@Entity(
    tableName = "dictionary_word",
    indices = [Index(value = ["wordLower", "dictionaryType"], unique = true)],
)
data class DictionaryWordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: String,
    val updatedAt: String,
    val deleted: Int = 0,
    val enableStatus: Int = 0,
    val entryId: Long,
    val word: String,
    val wordLower: String,
    val dictionaryType: String,
    val definitionSource: String,
    val language: String? = null,
    val direction: String? = null,
    val phoneticUk: String? = null,
    val phoneticUs: String? = null,
    val phoneticsJson: String? = null,
    val sensesJson: String? = null,
    val examTypesJson: String? = null,
    val wordFormsJson: String? = null,
    val phrasesJson: String? = null,
    val synonymsJson: String? = null,
    val uploaded: Int = 0,
)

/** 本地登录账号（从后端 app_user 迁移，登录在 App 内直接查本地 SQLite 校验）。 */
@Entity(tableName = "app_user")
data class AppUserEntity(
    @PrimaryKey val id: Long,
    val email: String,
    @ColumnInfo(name = "password_hash") val passwordHash: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    val role: String = "USER",
    val enabled: Int = 1,
    val deleted: Int = 0,
)

/** 概念节点 + 小节内题数等视图对象。 */
data class NodeBrief(
    val id: Long,
    val parentId: Long?,
    val nodeType: String,
    val name: String,
    val depth: Int,
    val sortOrder: Int,
)

/** 试卷列表行 + 统计。 */
data class PaperWithStats(
    val id: Long,
    val name: String,
    val tag: String,
    val durationMinutes: Int,
    val totalScore: Double,
    val questionCount: Int,
    val attemptCount: Int,
    val bestScore: Double?,
)

/** 做题页的完整题目卡（含答案，判分用）。 */
data class PracticeQuestion(
    val linkId: Long,
    val questionId: Long,
    val sortOrder: Int,
    val score: Double,
    val type: String,
    val prompt: String,
    val optionsJson: String,
    val answer: String,
    val explanation: String?,
    val material: String?,
    val subQuestionsJson: String?,
    val wordBankJson: String? = null,
)

@Dao
interface SyncDao {

    // ---- 概念树 ----

    @Query("SELECT * FROM concept_node ORDER BY depth, sortOrder, id")
    fun conceptNodes(): Flow<List<ConceptNodeEntity>>

    @Query("SELECT * FROM concept_node WHERE id = :id")
    suspend fun conceptNode(id: Long): ConceptNodeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConceptNodes(nodes: List<ConceptNodeEntity>)

    @Query("DELETE FROM concept_node WHERE id IN (:ids)")
    suspend fun deleteConceptNodes(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM concept_node")
    suspend fun conceptNodeCount(): Int

    @Query("SELECT COUNT(*) FROM exam_paper")
    suspend fun paperCount(): Int

    @Query("SELECT COUNT(*) FROM paper_question WHERE paperId = :paperId")
    suspend fun paperQuestionCount(paperId: Long): Int

    // ---- 试卷 ----

    @Query(
        """
        SELECT p.id, p.name, p.tag, p.durationMinutes, p.totalScore,
            (SELECT COUNT(*) FROM paper_question pq WHERE pq.paperId = p.id) AS questionCount,
            (SELECT COUNT(*) FROM exam_attempt a WHERE a.paperId = p.id AND a.status = 'SUBMITTED') AS attemptCount,
            (SELECT MAX(a.score) FROM exam_attempt a WHERE a.paperId = p.id AND a.status = 'SUBMITTED') AS bestScore
        FROM exam_paper p ORDER BY p.id DESC
        """
    )
    fun papersWithStats(): Flow<List<PaperWithStats>>

    @Query("SELECT * FROM exam_paper WHERE id = :id")
    suspend fun paper(id: Long): PaperEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPapers(papers: List<PaperEntity>)

    @Query("DELETE FROM exam_paper WHERE id IN (:ids)")
    suspend fun deletePapers(ids: List<Long>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPaperQuestions(links: List<PaperQuestionEntity>)

    @Query("DELETE FROM paper_question WHERE id IN (:ids)")
    suspend fun deletePaperQuestions(ids: List<Long>)

    // ---- 题库 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuestions(questions: List<QuestionEntity>)

    @Query("DELETE FROM question WHERE id IN (:ids)")
    suspend fun deleteQuestions(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM question")
    suspend fun questionCount(): Int

    /** 做题页题目卡（含答案：本地判分）。 */
    @Query(
        """
        SELECT pq.id AS linkId, pq.questionId, pq.sortOrder, pq.score,
               q.type, q.prompt, q.optionsJson, q.answer, q.explanation, q.material,
               q.subQuestionsJson, q.wordBankJson
        FROM paper_question pq
        JOIN question q ON q.id = pq.questionId
        WHERE pq.paperId = :paperId
        ORDER BY pq.sortOrder, pq.id
        """
    )
    suspend fun practiceQuestions(paperId: Long): List<PracticeQuestion>

    // ---- 词标签 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWordTags(tags: List<WordTagEntity>)

    @Query("DELETE FROM word_tag WHERE id IN (:ids)")
    suspend fun deleteWordTags(ids: List<Long>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWordTagLinks(links: List<WordTagLinkEntity>)

    @Query("DELETE FROM word_tag_link WHERE id IN (:ids)")
    suspend fun deleteWordTagLinks(ids: List<Long>)

    @Query("SELECT t.name FROM word_tag_link l JOIN word_tag t ON t.id = l.tagId WHERE l.wordId = :wordId")
    fun tagsForWord(wordId: Long): Flow<List<String>>

    // ---- 作答 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttempts(attempts: List<AttemptEntity>)

    @Query("DELETE FROM exam_attempt WHERE id IN (:ids) AND localOnly = 0")
    suspend fun deleteAttempts(ids: List<Long>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttemptQuestions(rows: List<AttemptQuestionEntity>)

    @Query("DELETE FROM exam_attempt_question WHERE id IN (:ids) AND localOnly = 0")
    suspend fun deleteAttemptQuestions(ids: List<Long>)

    @Query(
        """
        SELECT a.id, a.paperId, a.status, a.startedAt, a.submittedAt, a.elapsedSeconds,
               a.overtime, a.score, a.totalScore, a.updatedAt, a.localOnly, a.mode
        FROM exam_attempt a WHERE a.paperId = :paperId ORDER BY a.startedAt DESC
        """
    )
    fun attemptsForPaper(paperId: Long): Flow<List<AttemptEntity>>

    @Query("SELECT * FROM exam_attempt WHERE id = :id")
    suspend fun attempt(id: Long): AttemptEntity?

    @Query("SELECT * FROM exam_attempt_question WHERE attemptId = :attemptId ORDER BY id")
    suspend fun attemptQuestions(attemptId: Long): List<AttemptQuestionEntity>

    @Query("SELECT * FROM exam_attempt WHERE localOnly = 1 AND status = 'SUBMITTED'")
    suspend fun localAttempts(): List<AttemptEntity>

    @Query("DELETE FROM exam_attempt_question WHERE attemptId = :attemptId AND localOnly = 1")
    suspend fun deleteLocalAttemptQuestions(attemptId: Long)

    @Query("DELETE FROM exam_attempt WHERE id = :attemptId AND localOnly = 1")
    suspend fun deleteLocalAttempt(attemptId: Long)

    @Query(
        """
        SELECT * FROM exam_attempt
        WHERE paperId = :paperId AND status = 'SUBMITTED'
        ORDER BY startedAt DESC
        """
    )
    fun submittedAttemptsForPaper(paperId: Long): Flow<List<AttemptEntity>>

    @Query("DELETE FROM exam_attempt_question")
    suspend fun deleteAllAttemptQuestions()

    @Query("DELETE FROM exam_attempt")
    suspend fun deleteAllAttempts()

    // ---- 练习进度 ----

    @Query("SELECT * FROM practice_progress WHERE paperId = :paperId LIMIT 1")
    suspend fun practiceProgress(paperId: Long): PracticeProgressEntity?

    @Query("SELECT * FROM practice_progress WHERE dirty = 1 ORDER BY paperId")
    suspend fun dirtyPracticeProgress(): List<PracticeProgressEntity>

    @Query("SELECT * FROM practice_progress ORDER BY paperId")
    suspend fun allPracticeProgress(): List<PracticeProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPracticeProgress(progress: PracticeProgressEntity)

    @Query("DELETE FROM practice_progress WHERE paperId = :paperId")
    suspend fun deletePracticeProgress(paperId: Long)

    @Query("DELETE FROM practice_progress")
    suspend fun deleteAllPracticeProgress()

    @Query("UPDATE practice_progress SET dirty = 1")
    suspend fun markAllPracticeProgressDirty()

    /** 退出登录/切换服务器时清空本机个人作答缓存。 */
    @Transaction
    suspend fun wipeAttempts() {
        deleteAllAttemptQuestions()
        deleteAllAttempts()
        deleteAllPracticeProgress()
    }

    @Transaction
    suspend fun replaceLocalAttempt(attempt: AttemptEntity, rows: List<AttemptQuestionEntity>) {
        upsertAttempts(listOf(attempt))
        upsertAttemptQuestions(rows)
    }

    // ---- 单词缓存（与服务端 dictionary_word 双向同步） ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDictionaryWords(words: List<DictionaryWordEntity>)

    @Query("DELETE FROM dictionary_word WHERE id IN (:ids)")
    suspend fun deleteDictionaryWords(ids: List<Long>)

    @Query("DELETE FROM dictionary_word WHERE wordLower = :wordLower AND dictionaryType = :dictionaryType")
    suspend fun deleteDictionaryWordByKey(wordLower: String, dictionaryType: String)

    @Query("SELECT * FROM dictionary_word WHERE wordLower = :wordLower AND dictionaryType = :dictionaryType LIMIT 1")
    suspend fun dictionaryWord(wordLower: String, dictionaryType: String): DictionaryWordEntity?

    @Query("SELECT * FROM dictionary_word WHERE uploaded = 0 ORDER BY id")
    suspend fun unsyncedDictionaryWords(): List<DictionaryWordEntity>

    @Query("UPDATE dictionary_word SET uploaded = 1 WHERE id IN (:ids)")
    suspend fun markDictionaryWordsUploaded(ids: List<Long>)

    @Query("UPDATE dictionary_word SET uploaded = 0")
    suspend fun markAllDictionaryWordsUnsynced()

    @Query("SELECT COUNT(*) FROM dictionary_word")
    fun dictionaryWordCount(): Flow<Int>

    // ---- 阅读实验室 ----

    @Query("SELECT * FROM reading_tag ORDER BY sortOrder, id")
    fun readingTags(): Flow<List<ReadingTagEntity>>

    @Query("SELECT * FROM reading_tag WHERE id = :id LIMIT 1")
    suspend fun readingTag(id: Long): ReadingTagEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadingTags(tags: List<ReadingTagEntity>)

    @Query("DELETE FROM reading_tag WHERE id IN (:ids)")
    suspend fun deleteReadingTags(ids: List<Long>)

    @Query("SELECT * FROM reading_article ORDER BY sourceType, id")
    fun readingArticles(): Flow<List<ReadingArticleEntity>>

    @Query("SELECT * FROM reading_article WHERE id = :id")
    suspend fun readingArticle(id: Long): ReadingArticleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadingArticles(articles: List<ReadingArticleEntity>)

    @Query("DELETE FROM reading_article WHERE id IN (:ids)")
    suspend fun deleteReadingArticles(ids: List<Long>)

    @Query("SELECT * FROM reading_question WHERE articleId = :articleId ORDER BY sortOrder, id")
    suspend fun readingQuestions(articleId: Long): List<ReadingQuestionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadingQuestions(questions: List<ReadingQuestionEntity>)

    @Query("DELETE FROM reading_question WHERE id IN (:ids)")
    suspend fun deleteReadingQuestions(ids: List<Long>)

    @Query("SELECT * FROM reading_note WHERE articleId = :articleId AND deleted = 0 ORDER BY createdAt, id")
    fun readingNotesForArticle(articleId: Long): Flow<List<ReadingNoteEntity>>

    @Query("SELECT COUNT(*) FROM reading_note WHERE deleted = 0")
    fun readingNoteCount(): Flow<Int>

    @Query("SELECT * FROM reading_note WHERE id = :id LIMIT 1")
    suspend fun readingNote(id: Long): ReadingNoteEntity?

    @Query("SELECT * FROM reading_note WHERE dirty = 1 ORDER BY id")
    suspend fun dirtyReadingNotes(): List<ReadingNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadingNote(note: ReadingNoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadingNotes(notes: List<ReadingNoteEntity>)

    @Query("DELETE FROM reading_note WHERE id = :id")
    suspend fun deleteReadingNote(id: Long)

    @Query("DELETE FROM reading_note")
    suspend fun deleteAllReadingNotes()

    @Transaction
    suspend fun replaceReadingNote(oldId: Long, note: ReadingNoteEntity) {
        if (oldId != note.id) deleteReadingNote(oldId)
        upsertReadingNote(note)
    }

    @Query("SELECT * FROM reading_progress")
    fun readingProgressAll(): Flow<List<ReadingProgressEntity>>

    @Query("SELECT * FROM reading_progress ORDER BY articleId")
    suspend fun allReadingProgress(): List<ReadingProgressEntity>

    @Query("SELECT * FROM reading_progress WHERE articleId = :articleId LIMIT 1")
    suspend fun readingProgress(articleId: Long): ReadingProgressEntity?

    @Query("SELECT * FROM reading_progress WHERE dirty = 1 ORDER BY articleId")
    suspend fun dirtyReadingProgress(): List<ReadingProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadingProgress(progress: ReadingProgressEntity)

    @Query("DELETE FROM reading_progress WHERE articleId = :articleId")
    suspend fun deleteReadingProgress(articleId: Long)

    @Query("DELETE FROM reading_progress")
    suspend fun deleteAllReadingProgress()

    @Query("UPDATE reading_progress SET dirty = 1")
    suspend fun markAllReadingProgressDirty()

    @Query("SELECT * FROM reading_session")
    fun readingSessions(): Flow<List<ReadingSessionEntity>>

    @Query("SELECT * FROM reading_session WHERE id = :id LIMIT 1")
    suspend fun readingSession(id: Long): ReadingSessionEntity?

    @Query("SELECT COUNT(*) FROM reading_session WHERE articleId = :articleId")
    suspend fun readingSessionCount(articleId: Long): Int

    @Query("SELECT * FROM reading_session WHERE localOnly = 1 ORDER BY id")
    suspend fun localReadingSessions(): List<ReadingSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadingSessions(sessions: List<ReadingSessionEntity>)

    @Query("DELETE FROM reading_session WHERE id IN (:ids) AND localOnly = 0")
    suspend fun deleteReadingSessions(ids: List<Long>)

    @Query("DELETE FROM reading_session WHERE id = :id AND localOnly = 1")
    suspend fun deleteLocalReadingSession(id: Long)

    @Query("DELETE FROM reading_session")
    suspend fun deleteAllReadingSessions()

    @Query("SELECT COUNT(*) FROM reading_article")
    fun readingArticleCount(): Flow<Int>

    /** 切换服务器时清空本机个人阅读数据（文章/题库属于公开内容，不清）。 */
    @Transaction
    suspend fun wipeReadingPersonal() {
        deleteAllReadingNotes()
        deleteAllReadingProgress()
        deleteAllReadingSessions()
    }

    // ---- 本地账号 ----

    @Query("SELECT * FROM app_user WHERE LOWER(email) = LOWER(:email) AND deleted = 0 LIMIT 1")
    suspend fun userByEmail(email: String): AppUserEntity?

    @Query("SELECT * FROM app_user WHERE id = :id LIMIT 1")
    suspend fun userById(id: Long): AppUserEntity?

    @Query("SELECT * FROM app_user WHERE LOWER(email) = LOWER(:email) LIMIT 1")
    suspend fun userByEmailAny(email: String): AppUserEntity?

    @Query("DELETE FROM app_user WHERE id = :id")
    suspend fun deleteUserById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUsers(users: List<AppUserEntity>)
}

@Database(
    entities = [
        ConceptNodeEntity::class, PaperEntity::class, PaperQuestionEntity::class,
        QuestionEntity::class, WordTagEntity::class, WordTagLinkEntity::class,
        DictionaryWordEntity::class,
        AttemptEntity::class, AttemptQuestionEntity::class, PracticeProgressEntity::class,
        ReadingTagEntity::class, ReadingArticleEntity::class, ReadingQuestionEntity::class,
        ReadingNoteEntity::class, ReadingProgressEntity::class, ReadingSessionEntity::class,
        AppUserEntity::class,
    ],
    version = 7,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun syncDao(): SyncDao
}
