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
               q.type, q.prompt, q.optionsJson, q.answer, q.explanation, q.material, q.subQuestionsJson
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
               a.overtime, a.score, a.totalScore, a.updatedAt, a.localOnly
        FROM exam_attempt a WHERE a.paperId = :paperId ORDER BY a.startedAt DESC
        """
    )
    fun attemptsForPaper(paperId: Long): Flow<List<AttemptEntity>>

    @Query("SELECT * FROM exam_attempt WHERE id = :id")
    suspend fun attempt(id: Long): AttemptEntity?

    @Query("SELECT * FROM exam_attempt_question WHERE attemptId = :attemptId ORDER BY id")
    suspend fun attemptQuestions(attemptId: Long): List<AttemptQuestionEntity>

    @Query("SELECT * FROM exam_attempt WHERE localOnly = 1")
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

    /** 退出登录/切换服务器时清空本机个人作答缓存。 */
    @Transaction
    suspend fun wipeAttempts() {
        deleteAllAttemptQuestions()
        deleteAllAttempts()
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
        AttemptEntity::class, AttemptQuestionEntity::class, AppUserEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun syncDao(): SyncDao
}
