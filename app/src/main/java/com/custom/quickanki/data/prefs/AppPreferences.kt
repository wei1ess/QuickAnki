package com.custom.quickanki.data.prefs

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 6 个 AnkiDroid 动态字段映射槽位（留空字符串表示该项不写入卡片）。
 */
data class AnkiFieldMapping(
    val wordField: String = "",
    val phoneticField: String = "",
    val definitionField: String = "",
    val sentenceField: String = "",
    val audioField: String = "",
    val noteField: String = ""
)

/**
 * 应用全局配置快照。
 */
data class AppSettings(
    val targetDeckId: Long = AppPreferences.UNSET_ID,
    val targetDeckName: String = "",
    val targetModelId: Long = AppPreferences.UNSET_ID,
    val targetModelName: String = "",
    val fieldMapping: AnkiFieldMapping = AnkiFieldMapping(),
    val defaultTags: String = AppPreferences.DEFAULT_TAGS,
    val geminiApiKey: String = "",
    val floatingBallSizeDp: Float = AppPreferences.DEFAULT_BALL_SIZE_DP,
    val floatingBallAlpha: Float = AppPreferences.DEFAULT_BALL_ALPHA
) {
    /** 将空格分隔的默认标签解析为去重集合 */
    fun parsedTags(): Set<String> {
        return defaultTags
            .split(Regex("\\s+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }
}

/**
 * 基于 SharedPreferences 的轻量级配置持久化仓库（不引入 Room）。
 */
class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settingsFlow = MutableStateFlow(readSnapshot())
    val settingsFlow: StateFlow<AppSettings> = _settingsFlow.asStateFlow()

    private val changeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        _settingsFlow.value = readSnapshot()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(changeListener)
    }

    var targetDeckId: Long
        get() = prefs.getLong(KEY_TARGET_DECK_ID, UNSET_ID)
        set(value) {
            prefs.edit().putLong(KEY_TARGET_DECK_ID, value).apply()
            refreshSnapshot()
        }

    var targetDeckName: String
        get() = prefs.getString(KEY_TARGET_DECK_NAME, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_TARGET_DECK_NAME, value).apply()
            refreshSnapshot()
        }

    var targetModelId: Long
        get() = prefs.getLong(KEY_TARGET_MODEL_ID, UNSET_ID)
        set(value) {
            prefs.edit().putLong(KEY_TARGET_MODEL_ID, value).apply()
            refreshSnapshot()
        }

    var targetModelName: String
        get() = prefs.getString(KEY_TARGET_MODEL_NAME, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_TARGET_MODEL_NAME, value).apply()
            refreshSnapshot()
        }

    var wordField: String
        get() = prefs.getString(KEY_WORD_FIELD, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_WORD_FIELD, value).apply()
            refreshSnapshot()
        }

    var phoneticField: String
        get() = prefs.getString(KEY_PHONETIC_FIELD, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_PHONETIC_FIELD, value).apply()
            refreshSnapshot()
        }

    var definitionField: String
        get() = prefs.getString(KEY_DEFINITION_FIELD, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_DEFINITION_FIELD, value).apply()
            refreshSnapshot()
        }

    var sentenceField: String
        get() = prefs.getString(KEY_SENTENCE_FIELD, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_SENTENCE_FIELD, value).apply()
            refreshSnapshot()
        }

    var audioField: String
        get() = prefs.getString(KEY_AUDIO_FIELD, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_AUDIO_FIELD, value).apply()
            refreshSnapshot()
        }

    var noteField: String
        get() = prefs.getString(KEY_NOTE_FIELD, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_NOTE_FIELD, value).apply()
            refreshSnapshot()
        }

    var defaultTags: String
        get() = prefs.getString(KEY_DEFAULT_TAGS, DEFAULT_TAGS).orEmpty()
        set(value) {
            prefs.edit().putString(KEY_DEFAULT_TAGS, value.trim()).apply()
            refreshSnapshot()
        }

    var geminiApiKey: String
        get() = prefs.getString(KEY_GEMINI_API_KEY, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_GEMINI_API_KEY, value.trim()).apply()
            refreshSnapshot()
        }

    var floatingBallSizeDp: Float
        get() = prefs.getFloat(KEY_BALL_SIZE_DP, DEFAULT_BALL_SIZE_DP)
            .coerceIn(MIN_BALL_SIZE_DP, MAX_BALL_SIZE_DP)
        set(value) {
            prefs.edit()
                .putFloat(KEY_BALL_SIZE_DP, value.coerceIn(MIN_BALL_SIZE_DP, MAX_BALL_SIZE_DP))
                .apply()
            refreshSnapshot()
        }

    var floatingBallAlpha: Float
        get() = prefs.getFloat(KEY_BALL_ALPHA, DEFAULT_BALL_ALPHA)
            .coerceIn(MIN_BALL_ALPHA, MAX_BALL_ALPHA)
        set(value) {
            prefs.edit()
                .putFloat(KEY_BALL_ALPHA, value.coerceIn(MIN_BALL_ALPHA, MAX_BALL_ALPHA))
                .apply()
            refreshSnapshot()
        }

    fun getFieldMapping(): AnkiFieldMapping = AnkiFieldMapping(
        wordField = wordField,
        phoneticField = phoneticField,
        definitionField = definitionField,
        sentenceField = sentenceField,
        audioField = audioField,
        noteField = noteField
    )

    fun saveDeckSelection(deckId: Long, deckName: String) {
        prefs.edit()
            .putLong(KEY_TARGET_DECK_ID, deckId)
            .putString(KEY_TARGET_DECK_NAME, deckName)
            .apply()
        refreshSnapshot()
    }

    fun saveModelSelection(
        modelId: Long,
        modelName: String,
        resetMapping: Boolean = false
    ) {
        prefs.edit().apply {
            putLong(KEY_TARGET_MODEL_ID, modelId)
            putString(KEY_TARGET_MODEL_NAME, modelName)
            if (resetMapping) {
                putString(KEY_WORD_FIELD, "")
                putString(KEY_PHONETIC_FIELD, "")
                putString(KEY_DEFINITION_FIELD, "")
                putString(KEY_SENTENCE_FIELD, "")
                putString(KEY_AUDIO_FIELD, "")
                putString(KEY_NOTE_FIELD, "")
            }
        }.apply()
        refreshSnapshot()
    }

    fun saveFieldMapping(mapping: AnkiFieldMapping) {
        prefs.edit()
            .putString(KEY_WORD_FIELD, mapping.wordField)
            .putString(KEY_PHONETIC_FIELD, mapping.phoneticField)
            .putString(KEY_DEFINITION_FIELD, mapping.definitionField)
            .putString(KEY_SENTENCE_FIELD, mapping.sentenceField)
            .putString(KEY_AUDIO_FIELD, mapping.audioField)
            .putString(KEY_NOTE_FIELD, mapping.noteField)
            .apply()
        refreshSnapshot()
    }

    fun readSnapshot(): AppSettings = AppSettings(
        targetDeckId = targetDeckId,
        targetDeckName = targetDeckName,
        targetModelId = targetModelId,
        targetModelName = targetModelName,
        fieldMapping = getFieldMapping(),
        defaultTags = defaultTags,
        geminiApiKey = geminiApiKey,
        floatingBallSizeDp = floatingBallSizeDp,
        floatingBallAlpha = floatingBallAlpha
    )

    fun release() {
        prefs.unregisterOnSharedPreferenceChangeListener(changeListener)
    }

    private fun refreshSnapshot() {
        _settingsFlow.value = readSnapshot()
    }

    companion object {
        private const val PREFS_NAME = "quickanki_prefs"

        const val UNSET_ID = -1L
        const val DEFAULT_TAGS = "QuickAnki"
        const val DEFAULT_BALL_SIZE_DP = 44f
        const val MIN_BALL_SIZE_DP = 36f
        const val MAX_BALL_SIZE_DP = 60f
        const val DEFAULT_BALL_ALPHA = 0.72f
        const val MIN_BALL_ALPHA = 0.35f
        const val MAX_BALL_ALPHA = 1.0f

        private const val KEY_TARGET_DECK_ID = "target_deck_id"
        private const val KEY_TARGET_DECK_NAME = "target_deck_name"
        private const val KEY_TARGET_MODEL_ID = "target_model_id"
        private const val KEY_TARGET_MODEL_NAME = "target_model_name"
        private const val KEY_WORD_FIELD = "field_word"
        private const val KEY_PHONETIC_FIELD = "field_phonetic"
        private const val KEY_DEFINITION_FIELD = "field_definition"
        private const val KEY_SENTENCE_FIELD = "field_sentence"
        private const val KEY_AUDIO_FIELD = "field_audio"
        private const val KEY_NOTE_FIELD = "field_note"
        private const val KEY_DEFAULT_TAGS = "default_tags"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_BALL_SIZE_DP = "floating_ball_size_dp"
        private const val KEY_BALL_ALPHA = "floating_ball_alpha"
    }
}
