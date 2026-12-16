package com.custom.quickanki.data.dictionary

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import com.custom.quickanki.presentation.model.DefinitionItem
import com.custom.quickanki.presentation.model.DictionaryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 多源词典并发解析与独立美式音频缓存/试听仓库：
 * 1. 并发请求有道英汉词典 JSON 接口与 Free Dictionary 英英接口，合并为统一 DictionaryEntry 列表；
 * 2. 内置独立音频回退链（优先美式真人发音，词组缺失时回退核心词发音），缓存至私有 audio_cache/ 目录；
 * 3. 提供安全的本地 MediaPlayer 试听播放与资源释放控制。
 */
class DictionaryRepository(
    private val context: Context,
    private val httpClient: OkHttpClient = defaultHttpClient()
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val audioCacheDir: File by lazy {
        File(context.applicationContext.cacheDir, AUDIO_CACHE_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    private val playerLock = Any()
    private var mediaPlayer: MediaPlayer? = null

    /**
     * 并发查询有道英汉与 Free Dictionary 英英词典，任一源失败不影响另一源返回。
     */
    suspend fun lookupWord(query: String): List<DictionaryEntry> = withContext(Dispatchers.IO) {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return@withContext emptyList()

        coroutineScope {
            val youdaoDeferred = async {
                runCatching { fetchYoudaoEntry(cleaned) }.getOrNull()
            }
            val freeDictDeferred = async {
                runCatching { fetchFreeDictionaryEntry(cleaned) }.getOrNull()
            }

            val results = ArrayList<DictionaryEntry>(2)
            youdaoDeferred.await()?.let { results.add(it) }
            freeDictDeferred.await()?.let { results.add(it) }
            results
        }
    }

    /**
     * 独立美式真人发音下载与本地缓存回退链：
     * 1. 若私有缓存目录已有目标音频，直接复用；
     * 2. 依次尝试优先 URL -> 有道美式发音 -> Free Dictionary 美式音频；
     * 3. 若目标为多词短语且整句音频获取失败，自动提取核心词（首个实词）回退下载。
     */
    suspend fun resolveAndCacheUsAudio(
        word: String,
        preferredAudioUrl: String? = null
    ): File? = withContext(Dispatchers.IO) {
        val cleaned = word.trim()
        if (cleaned.isEmpty()) return@withContext null

        val targetFile = buildCacheFile(cleaned)
        if (isValidAudioFile(targetFile)) {
            return@withContext targetFile
        }

        val candidateUrls = LinkedHashSet<String>()
        if (!preferredAudioUrl.isNullOrBlank() && preferredAudioUrl.startsWith("http")) {
            candidateUrls.add(preferredAudioUrl)
        }

        // 有道美式真人发音（type=2 为美音，同时支持单词与常用短语）
        candidateUrls.add(buildYoudaoUsAudioUrl(cleaned))

        // 若未提供直链且为单词，尝试从 Free Dictionary 提取 -us.mp3 音频直链
        if (preferredAudioUrl.isNullOrBlank() && !cleaned.contains(' ')) {
            runCatching { fetchFreeDictionaryUsAudioUrl(cleaned) }
                .getOrNull()
                ?.takeIf { it.startsWith("http") }
                ?.let { candidateUrls.add(it) }
        }

        for (url in candidateUrls) {
            if (downloadAudioToFile(url, targetFile)) {
                return@withContext targetFile
            }
        }

        // 短语回退链：提取核心词（排除 sth/sb 等占位符与高频虚词）尝试获取核心词美音
        val coreWord = extractCoreWordForAudioFallback(cleaned)
        if (coreWord != null && !coreWord.equals(cleaned, ignoreCase = true)) {
            val fallbackFile = buildCacheFile(coreWord)
            if (isValidAudioFile(fallbackFile)) {
                return@withContext fallbackFile
            }
            val fallbackUrls = LinkedHashSet<String>()
            runCatching { fetchFreeDictionaryUsAudioUrl(coreWord) }
                .getOrNull()
                ?.takeIf { it.startsWith("http") }
                ?.let { fallbackUrls.add(it) }
            fallbackUrls.add(buildYoudaoUsAudioUrl(coreWord))

            for (url in fallbackUrls) {
                if (downloadAudioToFile(url, fallbackFile)) {
                    return@withContext fallbackFile
                }
            }
        }

        null
    }

    /**
     * 使用本地 MediaPlayer 试听已缓存的音频文件。
     */
    fun playAudioFile(
        file: File,
        onStarted: () -> Unit = {},
        onCompleted: () -> Unit = {},
        onError: (Throwable) -> Unit = {}
    ) {
        if (!isValidAudioFile(file)) {
            onError(IllegalStateException("音频文件无效或尚未下载"))
            return
        }

        stopAndReleasePlayer()

        runCatching {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnPreparedListener { mp ->
                    onStarted()
                    mp.start()
                }
                setOnCompletionListener {
                    stopAndReleasePlayer()
                    onCompleted()
                }
                setOnErrorListener { _, what, extra ->
                    stopAndReleasePlayer()
                    onError(IllegalStateException("音频播放失败 (what=$what, extra=$extra)"))
                    true
                }
                prepareAsync()
            }
            synchronized(playerLock) {
                mediaPlayer = player
            }
        }.onFailure { error ->
            stopAndReleasePlayer()
            onError(error)
        }
    }

    /**
     * 立即停止播放并释放 MediaPlayer 底层资源。
     */
    fun stopAndReleasePlayer() {
        val player = synchronized(playerLock) {
            val current = mediaPlayer
            mediaPlayer = null
            current
        } ?: return

        runCatching {
            if (player.isPlaying) {
                player.stop()
            }
        }
        runCatching {
            player.reset()
            player.release()
        }
    }

    private fun fetchYoudaoEntry(query: String): DictionaryEntry? {
        val encoded = encodeQuery(query)
        val url = "https://dict.youdao.com/jsonapi_s?doctype=json&jsonversion=4&q=$encoded"
        val body = executeGetString(url) ?: return null
        val root = json.parseToJsonElement(body).jsonObject

        var usPhonetic: String? = null
        var ukPhonetic: String? = null
        val definitions = ArrayList<DefinitionItem>()
        var defCounter = 0

        // 1. 解析 ec.word[0]（常规英汉词条）
        val ecWord = root["ec"]?.asJsonObjectOrNull()
            ?.get("word")?.asJsonArrayOrNull()
            ?.firstOrNull()?.asJsonObjectOrNull()

        if (ecWord != null) {
            usPhonetic = ecWord["usphone"]?.stringOrNull()?.let { formatPhonetic(it) }
            ukPhonetic = ecWord["ukphone"]?.stringOrNull()?.let { formatPhonetic(it) }

            val trs = ecWord["trs"]?.asJsonArrayOrNull().orEmpty()
            for (trElem in trs) {
                val trObj = trElem.asJsonObjectOrNull() ?: continue
                val pos = trObj["pos"]?.stringOrNull().orEmpty().trim()
                val tran = trObj["tran"]?.stringOrNull()?.trim()
                    ?: trObj["tr"]?.asJsonArrayOrNull()
                        ?.firstOrNull()?.asJsonObjectOrNull()
                        ?.get("l")?.asJsonObjectOrNull()
                        ?.get("i")?.asJsonArrayOrNull()
                        ?.firstOrNull()?.stringOrNull()?.trim()
                    ?: continue

                val (parsedPos, parsedMeaning) = splitLeadingPos(pos, tran)
                if (parsedMeaning.isNotEmpty()) {
                    definitions.add(
                        DefinitionItem(
                            id = "yd_${defCounter++}_${parsedMeaning.hashCode()}",
                            partOfSpeech = parsedPos,
                            meaning = parsedMeaning,
                            isSelected = false
                        )
                    )
                }
            }
        }

        // 2. 若 ec 无结果，尝试解析 web_trans（短语与网络释义兜底）
        if (definitions.isEmpty()) {
            val webTransList = root["web_trans"]?.asJsonObjectOrNull()
                ?.get("web-translation")?.asJsonArrayOrNull().orEmpty()
            val firstMatch = webTransList.firstOrNull()?.asJsonObjectOrNull()
            val transItems = firstMatch?.get("trans")?.asJsonArrayOrNull().orEmpty()
            for (item in transItems.take(4)) {
                val value = item.asJsonObjectOrNull()?.get("value")?.stringOrNull()?.trim()
                if (!value.isNullOrEmpty()) {
                    definitions.add(
                        DefinitionItem(
                            id = "yd_web_${defCounter++}_${value.hashCode()}",
                            partOfSpeech = "phr.",
                            meaning = value,
                            isSelected = false
                        )
                    )
                }
            }
        }

        // 3. 兜底 fanyi（句子/短语直译）
        if (definitions.isEmpty()) {
            val fanyiTran = root["fanyi"]?.asJsonObjectOrNull()
                ?.get("tran")?.stringOrNull()?.trim()
            if (!fanyiTran.isNullOrEmpty()) {
                definitions.add(
                    DefinitionItem(
                        id = "yd_fy_${fanyiTran.hashCode()}",
                        partOfSpeech = "译",
                        meaning = fanyiTran,
                        isSelected = false
                    )
                )
            }
        }

        if (definitions.isEmpty() && usPhonetic == null && ukPhonetic == null) {
            return null
        }

        return DictionaryEntry(
            word = query,
            usPhonetic = usPhonetic,
            ukPhonetic = ukPhonetic,
            audioUrl = buildYoudaoUsAudioUrl(query),
            definitions = definitions.distinctBy { "${it.partOfSpeech}|${it.meaning}" },
            source = SOURCE_YOUDAO
        )
    }

    private fun fetchFreeDictionaryEntry(query: String): DictionaryEntry? {
        val encoded = encodePathSegment(query)
        val url = "https://api.dictionaryapi.dev/api/v2/entries/en/$encoded"
        val body = executeGetString(url) ?: return null
        val element = json.parseToJsonElement(body)
        val entriesArray = element.asJsonArrayOrNull() ?: return null
        val firstEntry = entriesArray.firstOrNull()?.asJsonObjectOrNull() ?: return null

        var usPhonetic: String? = null
        var ukPhonetic: String? = null
        var usAudioUrl: String? = null
        var fallbackAudioUrl: String? = null

        val topPhonetic = firstEntry["phonetic"]?.stringOrNull()?.trim()
        val phoneticsArray = firstEntry["phonetics"]?.asJsonArrayOrNull().orEmpty()

        for (item in phoneticsArray) {
            val obj = item.asJsonObjectOrNull() ?: continue
            val text = obj["text"]?.stringOrNull()?.trim().orEmpty()
            val audio = obj["audio"]?.stringOrNull()?.trim().orEmpty()

            val isUsAudio = audio.contains("-us.", ignoreCase = true) ||
                audio.contains("_us.", ignoreCase = true) ||
                audio.endsWith("us.mp3", ignoreCase = true)
            val isUkAudio = audio.contains("-uk.", ignoreCase = true) ||
                audio.contains("_uk.", ignoreCase = true) ||
                audio.endsWith("uk.mp3", ignoreCase = true)

            if (isUsAudio) {
                if (usAudioUrl == null && audio.startsWith("http")) usAudioUrl = audio
                if (usPhonetic == null && text.isNotEmpty()) usPhonetic = formatPhonetic(text)
            } else if (isUkAudio) {
                if (ukPhonetic == null && text.isNotEmpty()) ukPhonetic = formatPhonetic(text)
            }

            if (fallbackAudioUrl == null && audio.startsWith("http")) {
                fallbackAudioUrl = audio
            }
            if (usPhonetic == null && text.isNotEmpty()) {
                usPhonetic = formatPhonetic(text)
            }
        }

        if (usPhonetic == null && !topPhonetic.isNullOrEmpty()) {
            usPhonetic = formatPhonetic(topPhonetic)
        }

        val definitions = ArrayList<DefinitionItem>()
        var defCounter = 0

        for (entryElement in entriesArray.take(2)) {
            val entryObj = entryElement.asJsonObjectOrNull() ?: continue
            val meanings = entryObj["meanings"]?.asJsonArrayOrNull().orEmpty()
            for (meaningElem in meanings) {
                val meaningObj = meaningElem.asJsonObjectOrNull() ?: continue
                val pos = abbreviatePos(meaningObj["partOfSpeech"]?.stringOrNull().orEmpty())
                val defs = meaningObj["definitions"]?.asJsonArrayOrNull().orEmpty()
                for (defElem in defs.take(2)) {
                    val defText = defElem.asJsonObjectOrNull()
                        ?.get("definition")?.stringOrNull()?.trim()
                    if (!defText.isNullOrEmpty()) {
                        definitions.add(
                            DefinitionItem(
                                id = "fd_${defCounter++}_${defText.hashCode()}",
                                partOfSpeech = pos,
                                meaning = defText,
                                isSelected = false
                            )
                        )
                    }
                }
            }
        }

        if (definitions.isEmpty() && usPhonetic == null && usAudioUrl == null) {
            return null
        }

        return DictionaryEntry(
            word = firstEntry["word"]?.stringOrNull()?.trim().orEmpty().ifEmpty { query },
            usPhonetic = usPhonetic,
            ukPhonetic = ukPhonetic,
            audioUrl = usAudioUrl ?: fallbackAudioUrl,
            definitions = definitions.distinctBy { "${it.partOfSpeech}|${it.meaning}" }.take(6),
            source = SOURCE_FREE_DICT
        )
    }

    private fun fetchFreeDictionaryUsAudioUrl(word: String): String? {
        val entry = fetchFreeDictionaryEntry(word) ?: return null
        return entry.audioUrl
    }

    private fun downloadAudioToFile(url: String, destination: File): Boolean {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        val tempFile = File(audioCacheDir, "${destination.name}.tmp")
        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use false
                val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                if (contentType.contains("text/html") || contentType.contains("application/json")) {
                    return@use false
                }
                val body = response.body ?: return@use false
                FileOutputStream(tempFile).use { output ->
                    body.byteStream().use { input ->
                        input.copyTo(output)
                    }
                }
                if (tempFile.length() < MIN_AUDIO_BYTES) {
                    tempFile.delete()
                    return@use false
                }
                if (destination.exists()) {
                    destination.delete()
                }
                tempFile.renameTo(destination)
            }
        }.getOrElse {
            tempFile.delete()
            false
        }
    }

    private fun executeGetString(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()

        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string()
        }
    }

    private fun buildCacheFile(word: String): File {
        val safeWord = word
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(48)
            .ifEmpty { "word" }
        return File(audioCacheDir, "${safeWord}_us.mp3")
    }

    private fun isValidAudioFile(file: File): Boolean {
        return file.exists() && file.isFile && file.length() >= MIN_AUDIO_BYTES
    }

    private fun buildYoudaoUsAudioUrl(word: String): String {
        val clean = word.replace(Regex("\\b(sth|sb)\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifEmpty { word.trim() }
        return "https://dict.youdao.com/dictvoice?audio=${encodeQuery(clean)}&type=2"
    }

    private fun extractCoreWordForAudioFallback(phrase: String): String? {
        val tokens = phrase
            .lowercase(Locale.ROOT)
            .split(Regex("\\s+"))
            .map { it.trim { ch -> !ch.isLetter() } }
            .filter { it.length >= 2 }
        if (tokens.size <= 1) return null

        val ignored = setOf("sth", "sb", "to", "a", "an", "the", "of", "in", "on", "at", "for")
        return tokens.firstOrNull { it !in ignored } ?: tokens.firstOrNull()
    }

    private fun splitLeadingPos(explicitPos: String, rawMeaning: String): Pair<String, String> {
        if (explicitPos.isNotBlank()) return explicitPos to rawMeaning
        val match = LEADING_POS_REGEX.find(rawMeaning)
        return if (match != null) {
            val pos = match.groupValues[1].trim()
            val rest = rawMeaning.substring(match.range.last + 1).trim()
            pos to rest
        } else {
            "" to rawMeaning
        }
    }

    private fun abbreviatePos(pos: String): String {
        return when (pos.trim().lowercase(Locale.ROOT)) {
            "noun" -> "n."
            "verb" -> "v."
            "adjective" -> "adj."
            "adverb" -> "adv."
            "preposition" -> "prep."
            "conjunction" -> "conj."
            "pronoun" -> "pron."
            "interjection" -> "int."
            else -> pos.trim()
        }
    }

    private fun formatPhonetic(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("/") && trimmed.endsWith("/")) {
            trimmed
        } else {
            "/$trimmed/"
        }
    }

    private fun encodeQuery(text: String): String {
        return URLEncoder.encode(text, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }

    private fun encodePathSegment(text: String): String {
        return URLEncoder.encode(text, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }

    private fun JsonElement.asJsonObjectOrNull(): JsonObject? =
        runCatching { this.jsonObject }.getOrNull()

    private fun JsonElement.asJsonArrayOrNull(): JsonArray? =
        runCatching { this.jsonArray }.getOrNull()

    private fun JsonElement.stringOrNull(): String? =
        runCatching { this.jsonPrimitive.contentOrNull }.getOrNull()

    companion object {
        const val SOURCE_YOUDAO = "有道"
        const val SOURCE_FREE_DICT = "FreeDict"

        private const val AUDIO_CACHE_DIR_NAME = "audio_cache"
        private const val MIN_AUDIO_BYTES = 512L
        private const val USER_AGENT = "QuickAnki/1.0 (Android)"

        private val LEADING_POS_REGEX = Regex("""^([a-zA-Z]{1,5}\.)\s+""")

        fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .writeTimeout(6, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }
    }
}
