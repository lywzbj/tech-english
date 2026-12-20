package com.techenglish.app.feature.dictionary

import com.techenglish.app.core.db.DictionaryWordEntity
import com.techenglish.app.core.db.SyncDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 有道在线词典访问层：App 直接请求有道线上接口查询（jsonapi / suggest），
 * 不再读取本地离线词库文件。查到的词条立即写入本地 SQLite 的 dictionary_word 表
 * （字段与服务端一致），等待同步上传；服务端已有的单词也会在同步时下发到本地。
 */
class YoudaoRepository(private val dao: SyncDao) {

    data class Suggestion(val word: String, val brief: String)

    data class Entry(
        val id: Long,
        val word: String,
        val language: String,
        val direction: String,
        val phoneticUk: String,
        val phoneticUs: String,
        val phonetics: List<String>,
        val senses: List<Sense>,
        val provider: String,
        val examTypes: List<String> = emptyList(),
        val wordForms: List<WordForm> = emptyList(),
        val phrases: List<Phrase> = emptyList(),
        val synonyms: List<Synonym> = emptyList(),
    ) {
        data class Sense(val index: Int, val text: String)
        data class WordForm(val name: String, val value: String)
        data class Phrase(val phrase: String, val translations: List<String>)
        data class Synonym(val pos: String, val translation: String, val words: List<String>)
    }

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /** 输入联想：直接调用有道在线 suggest 接口（不再查本地词库）。 */
    suspend fun suggestions(query: String, limit: Int = 10): List<Suggestion> =
        withContext(Dispatchers.IO) {
            val cleaned = clean(query)
            if (cleaned.isEmpty()) return@withContext emptyList()
            val url = SUGGEST_URL.toHttpUrl().newBuilder()
                .addQueryParameter("num", limit.toString())
                .addQueryParameter("ver", "3.0")
                .addQueryParameter("doctype", "json")
                .addQueryParameter("cache", "false")
                .addQueryParameter("le", "en")
                .addQueryParameter("q", cleaned)
                .build()
            val body = get(url.toString()) ?: return@withContext emptyList()
            val root = runCatching { json.parseToJsonElement(body) }.getOrNull()
                ?: return@withContext emptyList()
            val entries = ((root as? JsonObject)?.get("data") as? JsonObject)
                ?.get("entries") as? JsonArray ?: return@withContext emptyList()
            entries.mapNotNull { item ->
                val obj = item as? JsonObject ?: return@mapNotNull null
                val word = (obj["entry"] as? JsonPrimitive)?.content.orEmpty().trim()
                if (word.isEmpty()) null
                else Suggestion(word, brief((obj["explain"] as? JsonPrimitive)?.content))
            }.take(limit)
        }

    /**
     * 精确查询：直接请求有道 jsonapi。命中后把词条保存到本地 SQLite 并返回；
     * 未收录返回 null，网络/HTTP 错误抛出 IOException 由页面提示。
     */
    suspend fun lookup(word: String): Entry? {
        val cleaned = clean(word)
        if (cleaned.isEmpty()) return null
        val entry = withContext(Dispatchers.IO) {
            val url = JSONAPI_URL.toHttpUrl().newBuilder()
                .addQueryParameter("q", cleaned)
                .addQueryParameter("le", "eng")
                .build()
            val body = get(url.toString()) ?: return@withContext null
            val root = runCatching { json.parseToJsonElement(body) }.getOrNull()
                ?: return@withContext null
            parseEntry(root, cleaned)
        } ?: return null
        saveLocal(entry)
        return entry
    }

    /** 把在线查到的词条写入本地 dictionary_word，uploaded 标记是否需要上传服务端。 */
    private suspend fun saveLocal(entry: Entry) {
        val wordLower = entry.word.lowercase(Locale.ROOT)
        val type = if (entry.direction.equals("en2en", ignoreCase = true)) "EN_EN" else "EN_ZH"
        val existing = dao.dictionaryWord(wordLower, type)
        val now = Instant.now().toString()
        val entity = DictionaryWordEntity(
            id = existing?.id ?: 0L,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            deleted = 0,
            enableStatus = 0,
            entryId = entry.id,
            word = entry.word,
            wordLower = wordLower,
            dictionaryType = type,
            definitionSource = entry.provider,
            language = entry.language.ifBlank { null },
            direction = entry.direction.ifBlank { null },
            phoneticUk = entry.phoneticUk.ifBlank { null },
            phoneticUs = entry.phoneticUs.ifBlank { null },
            phoneticsJson = json.encodeToString(entry.phonetics),
            sensesJson = json.encodeToString(entry.senses.map { SenseJson(it.index, it.text) }),
            examTypesJson = json.encodeToString(entry.examTypes),
            wordFormsJson = json.encodeToString(entry.wordForms.map { WordFormJson(it.name, it.value) }),
            phrasesJson = json.encodeToString(entry.phrases.map { PhraseJson(it.phrase, it.translations) }),
            synonymsJson = json.encodeToString(entry.synonyms.map {
                SynonymJson(it.pos, it.translation, it.words)
            }),
            uploaded = existing?.uploaded ?: 0,
        )
        dao.upsertDictionaryWords(listOf(entity))
    }

    private fun get(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Accept-Encoding", "identity")
            .header("User-Agent", "Mozilla/5.0 (compatible; TechEnglish/0.1)")
            .header("Referer", "https://dict.youdao.com/")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("有道词典接口返回 HTTP ${response.code}")
            }
            return response.body?.string().orEmpty().ifBlank { null }
        }
    }

    private fun parseEntry(root: JsonElement, query: String): Entry? {
        val rootObj = root as? JsonObject ?: return null
        return parseEcEntry(rootObj, query) ?: parseEeEntry(rootObj, query)
    }

    /** 解析英中分区 ec：释义、音标、考试范围、词形变化、短语、同义词。 */
    private fun parseEcEntry(root: JsonObject, query: String): Entry? {
        val ec = root["ec"] as? JsonObject ?: return null
        val wordNode = pickWordNode(ec["word"], query) ?: return null
        var wordHead = cleanText(firstText(returnPhraseI(wordNode)))
        if (wordHead.isEmpty()) wordHead = clean(query)
        if (wordHead.isEmpty()) return null

        val uk = cleanText(firstText(wordNode["ukphone"]))
        val us = cleanText(firstText(wordNode["usphone"]))
        val phonetics = ArrayList<String>(2)
        if (uk.isNotEmpty()) phonetics.add(uk)
        if (us.isNotEmpty() && us != uk) phonetics.add(us)

        val senses = ArrayList<Entry.Sense>()
        parseEcSenses(wordNode, senses)

        return Entry(
            id = syntheticId(wordHead),
            word = wordHead,
            language = "en",
            direction = "en2ch",
            phoneticUk = uk,
            phoneticUs = us,
            phonetics = phonetics,
            senses = senses,
            provider = PROVIDER_NAME,
            examTypes = readExamTypes(ec),
            wordForms = readWordForms(wordNode),
            phrases = readPhrases(root),
            synonyms = readSynonyms(root),
        )
    }

    /** 解析英英分区 ee（在线没有 ec 时的兜底）。 */
    private fun parseEeEntry(root: JsonObject, query: String): Entry? {
        val ee = root["ee"] as? JsonObject ?: return null
        val wordNode = pickWordNode(ee["word"], query) ?: return null
        val returnPhrase = wordNode["return-phrase"]
        var wordHead = cleanText(firstText(returnPhraseI(wordNode)))
        if (wordHead.isEmpty()) wordHead = cleanText(firstText(returnPhrase))
        if (wordHead.isEmpty()) wordHead = clean(query)
        if (wordHead.isEmpty()) return null

        val phone = cleanText(firstText(wordNode["phone"]))
        val phonetics = if (phone.isEmpty()) emptyList() else listOf(phone)
        val senses = ArrayList<Entry.Sense>()
        val trs = wordNode["trs"]
        if (trs is JsonArray) {
            for (trsItem in trs) {
                val trsObj = trsItem as? JsonObject ?: continue
                val pos = cleanText(firstText(trsObj["pos"]))
                val lines = ArrayList<String>()
                val tr = trsObj["tr"]
                if (tr is JsonArray) {
                    for (trItem in tr) {
                        if (trItem is JsonObject) {
                            collectStrings(lines, lI(trItem))
                        } else {
                            collectStrings(lines, trItem)
                        }
                    }
                } else if (tr is JsonObject) {
                    collectStrings(lines, lI(tr))
                }
                for (line in lines) {
                    val text = if (pos.isEmpty() || line.startsWith(pos)) line else "$pos $line"
                    senses.add(Entry.Sense(senses.size, text))
                }
            }
        }
        if (senses.isEmpty()) return null

        val ec = root["ec"] as? JsonObject
        return Entry(
            id = syntheticId(wordHead),
            word = wordHead,
            language = "en",
            direction = "en2en",
            phoneticUk = phone,
            phoneticUs = "",
            phonetics = phonetics,
            senses = senses,
            provider = PROVIDER_NAME,
            examTypes = readExamTypes(ec),
            wordForms = emptyList(),
            phrases = readPhrases(root),
            synonyms = readSynonyms(root),
        )
    }

    /** ec.trs 是数组（每项含 tr），tr 既可能是数组也可能是对象。 */
    private fun parseEcSenses(wordNode: JsonObject, out: MutableList<Entry.Sense>) {
        fun appendTr(tr: JsonElement?) {
            when (tr) {
                is JsonArray -> tr.forEach { trItem ->
                    val trObj = trItem as? JsonObject ?: return@forEach
                    appendLines(out, lI(trObj))
                }
                is JsonObject -> appendLines(out, lI(tr))
                else -> Unit
            }
        }
        when (val trs = wordNode["trs"]) {
            is JsonArray -> trs.forEach { trsItem ->
                val trsObj = trsItem as? JsonObject ?: return@forEach
                appendTr(trsObj["tr"])
            }
            is JsonObject -> appendTr(trs["tr"])
            else -> Unit
        }
    }

    private fun appendLines(out: MutableList<Entry.Sense>, node: JsonElement?) {
        val texts = ArrayList<String>()
        collectStrings(texts, node)
        for (text in texts) {
            out.add(Entry.Sense(out.size, text))
        }
    }

    private fun pickWordNode(words: JsonElement?, query: String): JsonObject? {
        val candidates = when (words) {
            is JsonArray -> words.mapNotNull { it as? JsonObject }
            is JsonObject -> listOf(words)
            else -> emptyList()
        }
        if (candidates.isEmpty()) return null
        for (candidate in candidates) {
            val phrase = cleanText(firstText(returnPhraseI(candidate)))
            if (phrase.isNotEmpty() && phrase.equals(query, ignoreCase = true)) {
                return candidate
            }
        }
        return candidates.first()
    }

    /** 读取对象上 return-phrase.l.i（缺失时返回 null）。 */
    private fun returnPhraseI(obj: JsonObject): JsonElement? {
        return lI(obj["return-phrase"] as? JsonObject)
    }

    /** 读取对象上 l.i（释义/短语行/词头通用结构）。 */
    private fun lI(obj: JsonObject?): JsonElement? {
        val l = obj?.get("l") as? JsonObject
        return l?.get("i")
    }

    private fun readExamTypes(ec: JsonObject?): List<String> {
        val values = LinkedHashSet<String>()
        when (val node = ec?.get("exam_type")) {
            is JsonArray -> node.forEach { item ->
                val value = cleanText(firstText(item))
                if (value.isNotEmpty()) values.add(value)
            }
            is JsonPrimitive -> {
                val value = cleanText(node.content)
                if (value.isNotEmpty()) values.add(value)
            }
            else -> Unit
        }
        return values.toList()
    }

    private fun readWordForms(wordNode: JsonObject): List<Entry.WordForm> {
        val wfs = wordNode["wfs"] as? JsonArray ?: return emptyList()
        val forms = LinkedHashMap<String, String>()
        for (item in wfs) {
            val itemObj = item as? JsonObject ?: continue
            val wf = (itemObj["wf"] as? JsonObject) ?: itemObj
            val name = cleanText(firstText(wf["name"]))
            val value = cleanText(firstText(wf["value"]))
            if (name.isNotEmpty() && value.isNotEmpty()) {
                forms.putIfAbsent(name, value)
            }
        }
        return forms.map { Entry.WordForm(it.key, it.value) }
    }

    private fun readPhrases(root: JsonObject): List<Entry.Phrase> {
        val items = ((root["phrs"] as? JsonObject)?.get("phrs") as? JsonArray) ?: return emptyList()
        val phrases = ArrayList<Entry.Phrase>()
        for (item in items) {
            if (phrases.size >= MAX_PHRASES) break
            val itemObj = item as? JsonObject ?: continue
            val phr = (itemObj["phr"] as? JsonObject) ?: itemObj
            val headword = cleanText(firstText(lI(phr["headword"] as? JsonObject)))
            if (headword.isEmpty()) continue
            val translations = ArrayList<String>()
            val trs = phr["trs"]
            if (trs is JsonArray) {
                for (trsItem in trs) {
                    val trsObj = trsItem as? JsonObject ?: continue
                    when (val tr = trsObj["tr"]) {
                        is JsonArray -> tr.forEach { trItem ->
                            val trObj = trItem as? JsonObject ?: return@forEach
                            collectStrings(translations, lI(trObj))
                        }
                        is JsonObject -> collectStrings(translations, lI(tr))
                        else -> Unit
                    }
                }
            }
            if (translations.isNotEmpty()) {
                phrases.add(Entry.Phrase(headword, translations.toList()))
            }
        }
        return phrases
    }

    private fun readSynonyms(root: JsonObject): List<Entry.Synonym> {
        val items = ((root["syno"] as? JsonObject)?.get("synos") as? JsonArray) ?: return emptyList()
        val synonyms = ArrayList<Entry.Synonym>()
        for (item in items) {
            if (synonyms.size >= MAX_SYNONYM_GROUPS) break
            val itemObj = item as? JsonObject ?: continue
            val syno = (itemObj["syno"] as? JsonObject) ?: itemObj
            val pos = cleanText(firstText(syno["pos"]))
            val translation = cleanText(firstText(syno["tran"]))
            val words = LinkedHashSet<String>()
            when (val ws = syno["ws"]) {
                is JsonArray -> ws.forEach { wordItem ->
                    val word = cleanText(
                        firstText(if (wordItem is JsonObject) wordItem["w"] else wordItem)
                    )
                    if (word.isNotEmpty()) words.add(word)
                }
                is JsonPrimitive -> {
                    val word = cleanText(ws.content)
                    if (word.isNotEmpty()) words.add(word)
                }
                else -> Unit
            }
            if (words.isNotEmpty()) {
                synonyms.add(Entry.Synonym(pos, translation, words.toList()))
            }
        }
        return synonyms
    }

    private fun collectStrings(out: MutableList<String>, node: JsonElement?) {
        when (node) {
            null, is JsonNull -> return
            is JsonArray -> node.forEach { collectStrings(out, it) }
            is JsonObject -> return
            is JsonPrimitive -> {
                val value = cleanText(node.content)
                if (value.isNotEmpty()) out.add(value)
            }
        }
    }

    private fun firstText(node: JsonElement?): String {
        if (node == null || node is JsonNull) return ""
        return when (node) {
            is JsonArray -> if (node.isEmpty()) "" else firstText(node[0])
            is JsonObject -> firstText(node["i"])
            is JsonPrimitive -> node.content
        }
    }

    /** 只去掉在线释义里偶发的加粗标签；保留 <非正式> 这类语域标注。 */
    private fun cleanText(value: String?): String {
        if (value == null) return ""
        var text = BOLD_TAG.replace(value, "")
        text = text.replace("&nbsp;", " ").replace('\u00a0', ' ')
        return WHITESPACE.replace(text, " ").trim()
    }

    private fun clean(value: String?): String {
        if (value == null) return ""
        var cleaned = WHITESPACE.replace(value, " ").trim()
        val codePoints = cleaned.codePointCount(0, cleaned.length)
        if (codePoints > MAX_QUERY_CHARS) {
            cleaned = cleaned.substring(0, cleaned.offsetByCodePoints(0, MAX_QUERY_CHARS))
        }
        return cleaned
    }

    @Serializable
    private data class SenseJson(val index: Int, val text: String)

    @Serializable
    private data class WordFormJson(val name: String, val value: String)

    @Serializable
    private data class PhraseJson(val phrase: String, val translations: List<String>)

    @Serializable
    private data class SynonymJson(val pos: String, val translation: String, val words: List<String>)

    companion object {
        private const val JSONAPI_URL = "https://dict.youdao.com/jsonapi"
        private const val SUGGEST_URL = "https://dict.youdao.com/suggest"
        const val PROVIDER_NAME = "youdao-online"
        private const val MAX_QUERY_CHARS = 120
        private const val MAX_PHRASES = 40
        private const val MAX_SYNONYM_GROUPS = 30
        private const val BRIEF_LENGTH = 72
        private val WHITESPACE = Regex("[\\s\\u00a0\\u200b]+")
        private val BOLD_TAG = Regex("(?i)</?b>")

        /** 与后端 YoudaoOnlineDictionaryProvider 一致的词头稳定负数 id。 */
        fun syntheticId(word: String): Long {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(word.trim().lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8))
            var value = 0L
            for (i in 0 until 6) {
                value = (value shl 8) or (digest[i].toLong() and 0xFFL)
            }
            return -(value + 1)
        }

        private fun brief(value: String?): String {
            if (value == null) return ""
            val text = value.trim()
            if (text.isEmpty()) return ""
            return if (text.codePointCount(0, text.length) <= BRIEF_LENGTH) text
            else text.substring(0, text.offsetByCodePoints(0, BRIEF_LENGTH)) + "…"
        }
    }
}
