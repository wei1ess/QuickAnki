package com.custom.quickanki.data.anki

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.custom.quickanki.data.prefs.AnkiFieldMapping
import com.custom.quickanki.domain.card.SentenceHtmlFormatter
import com.ichi2.anki.api.AddContentApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * 封装官方 AnkiDroid AddContentApi：
 * - 动态读取手机现有牌组、笔记模板与字段列表；
 * - 查重检测与原卡 `<hr>` 追加更新；
 * - 通过 FileProvider 安全授权导入音频至 Anki 媒体库并组装 `[sound:xxx.mp3]`；
 * - 静默写入新卡（笔记中的 `\n` 自动转换为 `<br>`）与构造跳转 AnkiDroid 编辑 Intent。
 */
class AnkiDroidRepository(
    private val context: Context
) {

    private val appContext: Context = context.applicationContext
    private val api: AddContentApi by lazy { AddContentApi(appContext) }

    fun isAnkiDroidInstalled(): Boolean {
        return getAnkiPackageName() != null
    }

    fun getAnkiPackageName(): String? {
        return runCatching {
            AddContentApi.getAnkiDroidPackageName(appContext)
        }.getOrNull()
    }

    fun hasAnkiPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            AddContentApi.READ_WRITE_PERMISSION
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * 读取手机中 AnkiDroid 的所有牌组 (deckId -> deckName)。
     */
    suspend fun getDecks(): Map<Long, String> = withContext(Dispatchers.IO) {
        if (!isAnkiDroidInstalled() || !hasAnkiPermission()) return@withContext emptyMap()
        runCatching { api.deckList.orEmpty() }.getOrDefault(emptyMap())
    }

    /**
     * 读取手机中 AnkiDroid 的所有笔记类型/模板 (modelId -> modelName)。
     */
    suspend fun getModels(): Map<Long, String> = withContext(Dispatchers.IO) {
        if (!isAnkiDroidInstalled() || !hasAnkiPermission()) return@withContext emptyMap()
        runCatching { api.modelList.orEmpty() }.getOrDefault(emptyMap())
    }

    /**
     * 动态读取指定笔记模板的全部字段名列表。
     */
    suspend fun getFieldList(modelId: Long): List<String> = withContext(Dispatchers.IO) {
        if (modelId <= 0L || !isAnkiDroidInstalled() || !hasAnkiPermission()) {
            return@withContext emptyList()
        }
        runCatching { api.getFieldList(modelId)?.toList().orEmpty() }.getOrDefault(emptyList())
    }

    /**
     * 检测指定模板中是否已存在目标单词/短语的重复卡片，若存在则返回首个命中的 noteId。
     */
    suspend fun findDuplicateNoteId(
        modelId: Long,
        wordFieldName: String,
        targetWord: String
    ): Long? = withContext(Dispatchers.IO) {
        val cleanedWord = targetWord.trim()
        if (modelId <= 0L || cleanedWord.isEmpty() || !isAnkiDroidInstalled() || !hasAnkiPermission()) {
            return@withContext null
        }

        runCatching {
            val fields = api.getFieldList(modelId)?.toList().orEmpty()
            val mappedFieldIndex = fields.indexOfFirst { it == wordFieldName }.takeIf { it >= 0 } ?: 0

            val candidatesToSearch = linkedSetOf(
                cleanedWord,
                cleanedWord.lowercase(Locale.ROOT),
                cleanedWord.replaceFirstChar { it.uppercase(Locale.ROOT) }
            )

            for (candidate in candidatesToSearch) {
                val duplicates = api.findDuplicateNotes(modelId, candidate).orEmpty()
                if (duplicates.isNotEmpty()) {
                    val exactMatch = duplicates.firstOrNull { note ->
                        val fieldValue = note.fields.getOrNull(mappedFieldIndex).orEmpty()
                        stripHtmlTags(fieldValue).trim().equals(cleanedWord, ignoreCase = true) ||
                            stripHtmlTags(note.key.orEmpty()).trim().equals(cleanedWord, ignoreCase = true)
                    }
                    return@runCatching (exactMatch ?: duplicates.first()).id
                }
            }
            null
        }.getOrNull()
    }

    /**
     * 通过阶段 1 配置的 FileProvider 生成安全 Uri，授予 AnkiDroid 临时读权限后
     * 调用 AddContentApi.addMediaFromUri() 导入音频至 Anki 媒体库，返回标准 `[sound:filename.mp3]` 标签。
     */
    suspend fun importAudioToAnki(audioFile: File): String? = withContext(Dispatchers.IO) {
        if (!audioFile.exists() || audioFile.length() == 0L) return@withContext null
        val ankiPackage = getAnkiPackageName() ?: return@withContext null
        if (!hasAnkiPermission()) return@withContext null

        val authority = "${appContext.packageName}.fileprovider"
        val contentUri: Uri = runCatching {
            FileProvider.getUriForFile(appContext, authority, audioFile)
        }.getOrNull() ?: return@withContext null

        appContext.grantUriPermission(
            ankiPackage,
            contentUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )

        val preferredName = audioFile.nameWithoutExtension
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .ifEmpty { "quickanki_audio" }

        runCatching {
            val returned = api.addMediaFromUri(contentUri, preferredName, "audio")?.trim()
            if (returned.isNullOrEmpty()) {
                null
            } else if (returned.startsWith("[sound:") && returned.endsWith("]")) {
                returned
            } else {
                "[sound:$returned]"
            }
        }.getOrNull()
    }

    /**
     * 按 6 个动态字段映射槽位静默写入新卡片（不唤起 AnkiDroid 界面），
     * 笔记字段中的 `\n` 自动转义并替换为 `<br>`。
     */
    suspend fun addNewCard(
        deckId: Long,
        modelId: Long,
        mapping: AnkiFieldMapping,
        word: String,
        usPhonetic: String?,
        definitionsHtml: String,
        boldSentenceHtml: String,
        soundTag: String?,
        userNote: String,
        tags: Set<String>
    ): Result<Long> = withContext(Dispatchers.IO) {
        if (!isAnkiDroidInstalled()) {
            return@withContext Result.failure(IllegalStateException("未检测到 AnkiDroid，请先安装 AnkiDroid"))
        }
        if (!hasAnkiPermission()) {
            return@withContext Result.failure(SecurityException("未授予 AnkiDroid 数据库读写权限"))
        }
        if (deckId <= 0L || modelId <= 0L) {
            return@withContext Result.failure(IllegalStateException("请先在主页设置中选择目标牌组与笔记模板"))
        }

        val fieldList = api.getFieldList(modelId)?.toList().orEmpty()
        if (fieldList.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("无法读取所选模板的字段列表，请在主页重新刷新配置"))
        }

        val fieldValues = Array(fieldList.size) { "" }
        val noteHtml = formatNoteToHtml(userNote)

        fun assignSlot(slotFieldName: String, content: String) {
            if (slotFieldName.isBlank() || content.isBlank()) return
            val index = fieldList.indexOf(slotFieldName)
            if (index >= 0) {
                fieldValues[index] = if (fieldValues[index].isBlank()) {
                    content
                } else {
                    "${fieldValues[index]}<br>$content"
                }
            }
        }

        assignSlot(mapping.wordField, SentenceHtmlFormatter.escapeHtml(word.trim()))
        assignSlot(mapping.phoneticField, SentenceHtmlFormatter.escapeHtml(usPhonetic.orEmpty().trim()))
        assignSlot(mapping.definitionField, definitionsHtml.trim())
        assignSlot(mapping.sentenceField, boldSentenceHtml.trim())
        assignSlot(mapping.audioField, soundTag.orEmpty().trim())
        assignSlot(mapping.noteField, noteHtml)

        // Anki 要求首字段非空；若用户未映射首字段，使用单词原型兜底防止写入被拒绝
        if (fieldValues[0].isBlank()) {
            fieldValues[0] = SentenceHtmlFormatter.escapeHtml(word.trim())
        }

        runCatching {
            val noteId = api.addNote(modelId, deckId, fieldValues, tags)
                ?: error("AnkiDroid 拒绝写入该卡片，请检查牌组与模板字段映射")
            noteId
        }
    }

    /**
     * 追加模式：读取已存在卡片的原字段内容，使用 `<hr>` 拼接新加粗例句与新笔记后静默更新原卡。
     */
    suspend fun appendToExistingCard(
        noteId: Long,
        modelId: Long,
        mapping: AnkiFieldMapping,
        boldSentenceHtml: String,
        userNote: String,
        additionalDefinitionsHtml: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isAnkiDroidInstalled()) {
            return@withContext Result.failure(IllegalStateException("未检测到 AnkiDroid"))
        }
        if (!hasAnkiPermission()) {
            return@withContext Result.failure(SecurityException("未授予 AnkiDroid 数据库读写权限"))
        }

        val existingNote = runCatching { api.getNote(noteId) }.getOrNull()
            ?: return@withContext Result.failure(IllegalStateException("未找到原卡片（noteId=$noteId）"))

        val fieldList = api.getFieldList(modelId)?.toList().orEmpty()
        if (fieldList.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("无法读取笔记模板字段"))
        }

        val updatedFields = existingNote.fields.copyOf(fieldList.size)
        for (i in updatedFields.indices) {
            if (updatedFields[i] == null) updatedFields[i] = ""
        }

        var modified = false

        fun appendWithHr(fieldName: String, incomingHtml: String) {
            if (fieldName.isBlank() || incomingHtml.isBlank()) return
            val idx = fieldList.indexOf(fieldName)
            if (idx < 0) return
            val current = updatedFields[idx].orEmpty().trim()
            if (current.contains(incomingHtml)) return
            updatedFields[idx] = if (current.isEmpty()) {
                incomingHtml
            } else {
                "$current<hr>$incomingHtml"
            }
            modified = true
        }

        appendWithHr(mapping.sentenceField, boldSentenceHtml.trim())

        val noteHtml = formatNoteToHtml(userNote)
        if (noteHtml.isNotBlank()) {
            appendWithHr(mapping.noteField, noteHtml)
        }

        if (additionalDefinitionsHtml.isNotBlank() &&
            mapping.sentenceField.isBlank() &&
            mapping.noteField.isBlank()
        ) {
            appendWithHr(mapping.definitionField, additionalDefinitionsHtml.trim())
        }

        if (!modified) {
            return@withContext Result.failure(
                IllegalStateException("未配置【加粗原句】或【笔记/延伸】映射字段，或内容已存在于原卡中")
            )
        }

        runCatching {
            val success = api.updateNoteFields(noteId, updatedFields)
            if (!success) {
                error("更新 AnkiDroid 原卡片失败")
            }
        }
    }

    /**
     * 构造跳转至 AnkiDroid 编辑该卡片的 Intent（含不可直接导出的安全回退策略）。
     */
    fun buildEditNoteIntent(noteId: Long): Intent {
        val ankiPackage = getAnkiPackageName() ?: DEFAULT_ANKI_PACKAGE

        // 优先尝试 AnkiDroid NoteEditor 编辑入口
        val editorIntent = Intent().apply {
            setClassName(ankiPackage, "$ankiPackage.NoteEditor")
            putExtra("CALLER", NOTE_EDITOR_CALLER_DECKPICKER)
            putExtra("NID", noteId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val canOpenEditor = appContext.packageManager
            .resolveActivity(editorIntent, PackageManager.MATCH_DEFAULT_ONLY) != null
        if (canOpenEditor) {
            return editorIntent
        }

        // 回退方案：复制精准检索串 nid:{noteId} 并打开 AnkiDroid 主界面方便立刻定位编辑
        copySearchQueryToClipboard("nid:$noteId")
        return appContext.packageManager.getLaunchIntentForPackage(ankiPackage)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("NID", noteId)
        } ?: Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$ankiPackage")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun copySearchQueryToClipboard(query: String) {
        runCatching {
            val clipboard = appContext.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Anki Note Query", query))
        }
    }

    private fun formatNoteToHtml(rawNote: String): String {
        val trimmed = rawNote.trim()
        if (trimmed.isEmpty()) return ""
        return SentenceHtmlFormatter.escapeHtml(trimmed)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace("\n", "<br>")
    }

    private fun stripHtmlTags(html: String): String {
        return html.replace(HTML_TAG_REGEX, "")
    }

    companion object {
        private const val DEFAULT_ANKI_PACKAGE = "com.ichi2.anki"
        private const val NOTE_EDITOR_CALLER_DECKPICKER = 10
        private val HTML_TAG_REGEX = Regex("<[^>]*>")
    }
}
