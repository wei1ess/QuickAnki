package com.custom.quickanki.presentation.model

import com.custom.quickanki.domain.model.TextToken
import com.custom.quickanki.domain.phrase.PhraseSuggestion

/**
 * 单条可独立勾选的词典释义项。
 */
data class DefinitionItem(
    val id: String,
    val partOfSpeech: String,
    val meaning: String,
    val isSelected: Boolean = false
)

/**
 * 统一的多源词典解析结果模型。
 */
data class DictionaryEntry(
    val word: String,
    val usPhonetic: String?,
    val ukPhonetic: String?,
    val audioUrl: String?,
    val definitions: List<DefinitionItem>,
    val source: String
)

/**
 * 音频加载与播放状态。
 */
enum class AudioPlaybackState {
    IDLE,
    LOADING,
    PLAYING,
    ERROR
}

/**
 * 一体式悬浮制卡底栏的完整不可变 UI 状态。
 */
data class LookupUiState(
    val originalSentence: String = "",
    val tokens: List<TextToken> = emptyList(),
    val selectedTokenIndices: Set<Int> = emptySet(),
    val isMultiSelectMode: Boolean = false,
    val queryWord: String = "",
    val lemmaCandidates: List<String> = emptyList(),
    val phraseSuggestion: PhraseSuggestion? = null,
    val dictionaryEntries: List<DictionaryEntry> = emptyList(),
    val mergedDefinitions: List<DefinitionItem> = emptyList(),
    val usPhonetic: String? = null,
    val ukPhonetic: String? = null,
    val audioUrl: String? = null,
    val isLoadingDictionary: Boolean = false,
    val dictionaryError: String? = null,
    val audioState: AudioPlaybackState = AudioPlaybackState.IDLE,
    val userNote: String = "",
    val isNoteExpanded: Boolean = false,
    val isGeneratingAiNote: Boolean = false,
    val aiNoteError: String? = null,
    val existingCardNoteId: Long? = null,
    val isSavingToAnki: Boolean = false
) {
    /** 当前已勾选的所有释义条目 */
    val selectedDefinitions: List<DefinitionItem>
        get() = mergedDefinitions.filter { it.isSelected }

    /** 仅当存在有效查询词、至少勾选一条释义且未处于写入中时允许写入 AnkiDroid */
    val canSaveToAnki: Boolean
        get() = queryWord.isNotBlank() && selectedDefinitions.isNotEmpty() && !isSavingToAnki

    /** 多源词典去重来源名称列表（用于界面角标展示） */
    val sourceLabels: List<String>
        get() = dictionaryEntries.map { it.source }.filter { it.isNotBlank() }.distinct()

    /** 将已勾选释义按词性汇总为写入 Anki 卡片的纯文本/HTML 内容 */
    fun buildSelectedDefinitionsText(): String {
        return selectedDefinitions.joinToString(separator = "<br>") { item ->
            val pos = item.partOfSpeech.trim()
            if (pos.isNotEmpty()) {
                "<b>$pos</b> ${item.meaning.trim()}"
            } else {
                item.meaning.trim()
            }
        }
    }
}
