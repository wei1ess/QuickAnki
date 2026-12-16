package com.custom.quickanki.presentation.dictionary

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.custom.quickanki.data.ai.GeminiEtymologyService
import com.custom.quickanki.data.anki.AnkiDroidRepository
import com.custom.quickanki.data.dictionary.DictionaryRepository
import com.custom.quickanki.data.prefs.AppPreferences
import com.custom.quickanki.domain.card.SentenceHtmlFormatter
import com.custom.quickanki.domain.lemmatizer.EnglishLemmatizer
import com.custom.quickanki.domain.model.TextToken
import com.custom.quickanki.domain.phrase.PhrasalVerbDetector
import com.custom.quickanki.domain.phrase.PhraseSuggestion
import com.custom.quickanki.domain.tokenizer.SentenceTokenizer
import com.custom.quickanki.presentation.model.AudioPlaybackState
import com.custom.quickanki.presentation.model.DefinitionItem
import com.custom.quickanki.presentation.model.DictionaryEntry
import com.custom.quickanki.presentation.model.LookupUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 悬浮制卡底栏全链路业务协调器（供无障碍全局悬浮窗与主页沙盒共用）：
 * 串联分词 -> 词形还原 -> 短语探测 -> 并发词典查询 -> Anki 查重 -> 美音缓存试听
 * -> Gemini 词源生成 -> 静默建卡/追加原卡。
 */
class LookupSessionController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val appPreferences: AppPreferences,
    private val dictionaryRepository: DictionaryRepository,
    private val geminiEtymologyService: GeminiEtymologyService,
    private val ankiDroidRepository: AnkiDroidRepository,
    private val onCloseRequested: () -> Unit
) {

    private val _uiState = MutableStateFlow(LookupUiState())
    val uiState: StateFlow<LookupUiState> = _uiState.asStateFlow()

    private var lookupJob: Job? = null
    private var audioJob: Job? = null
    private var aiJob: Job? = null
    private var saveJob: Job? = null

    /**
     * 打开一段提取到的英文文本并初始化可交互分词状态。
     */
    fun openParagraph(paragraph: String) {
        cancelRunningTasks()
        dictionaryRepository.stopAndReleasePlayer()

        val cleaned = paragraph.trim()
        val sentence = if (cleaned.length <= 260) {
            cleaned
        } else {
            SentenceTokenizer.splitIntoSentences(cleaned).firstOrNull() ?: cleaned
        }
        val tokens = SentenceTokenizer.tokenize(sentence)

        _uiState.value = LookupUiState(
            originalSentence = sentence,
            tokens = tokens
        )
    }

    fun onSingleWordClick(token: TextToken) {
        if (!token.isWord) return
        val tokens = _uiState.value.tokens
        val lemmas = EnglishLemmatizer.lemmatize(token.cleanWord)
        val primaryQuery = lemmas.firstOrNull() ?: token.cleanWord
        val suggestion = PhrasalVerbDetector.detectSuggestedPhrase(tokens, token.index)

        _uiState.update { state ->
            state.copy(
                selectedTokenIndices = setOf(token.index),
                isMultiSelectMode = false,
                queryWord = primaryQuery,
                lemmaCandidates = lemmas,
                phraseSuggestion = suggestion,
                aiNoteError = null
            )
        }
        triggerLookupAndDuplicateCheck(primaryQuery)
    }

    fun onToggleMultiSelectMode(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(
                isMultiSelectMode = enabled,
                phraseSuggestion = if (enabled) null else state.phraseSuggestion
            )
        }
    }

    fun onMultiSelectIndicesChanged(selectedIndices: Set<Int>, builtQuery: String) {
        val lemmas = if (selectedIndices.size == 1) {
            val onlyToken = _uiState.value.tokens.firstOrNull { it.index == selectedIndices.first() }
            if (onlyToken != null) EnglishLemmatizer.lemmatize(onlyToken.cleanWord) else emptyList()
        } else {
            emptyList()
        }

        _uiState.update { state ->
            state.copy(
                selectedTokenIndices = selectedIndices,
                queryWord = builtQuery,
                lemmaCandidates = lemmas,
                phraseSuggestion = null,
                aiNoteError = null
            )
        }

        if (builtQuery.isNotBlank()) {
            triggerLookupAndDuplicateCheck(builtQuery)
        } else {
            lookupJob?.cancel()
            _uiState.update { state ->
                state.copy(
                    dictionaryEntries = emptyList(),
                    mergedDefinitions = emptyList(),
                    usPhonetic = null,
                    ukPhonetic = null,
                    audioUrl = null,
                    isLoadingDictionary = false,
                    dictionaryError = null,
                    existingCardNoteId = null
                )
            }
        }
    }

    fun onApplyPhraseSuggestion(suggestion: PhraseSuggestion) {
        _uiState.update { state ->
            state.copy(
                selectedTokenIndices = suggestion.matchedTokenIndices.toSet(),
                isMultiSelectMode = true,
                queryWord = suggestion.canonicalPhrase,
                lemmaCandidates = emptyList(),
                phraseSuggestion = suggestion,
                aiNoteError = null
            )
        }
        triggerLookupAndDuplicateCheck(suggestion.canonicalPhrase)
    }

    fun onSelectLemmaCandidate(candidate: String) {
        _uiState.update { state ->
            state.copy(
                queryWord = candidate,
                aiNoteError = null
            )
        }
        triggerLookupAndDuplicateCheck(candidate)
    }

    fun onQueryWordChange(newValue: String) {
        _uiState.update { state ->
            state.copy(queryWord = newValue)
        }
    }

    fun onSubmitQuery(query: String) {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return
        _uiState.update { state ->
            state.copy(
                queryWord = cleaned,
                aiNoteError = null
            )
        }
        triggerLookupAndDuplicateCheck(cleaned)
    }

    fun onToggleDefinition(definitionId: String) {
        _uiState.update { state ->
            state.copy(
                mergedDefinitions = state.mergedDefinitions.map { item ->
                    if (item.id == definitionId) {
                        item.copy(isSelected = !item.isSelected)
                    } else {
                        item
                    }
                }
            )
        }
    }

    fun onToggleNoteExpanded(expanded: Boolean) {
        _uiState.update { state ->
            state.copy(isNoteExpanded = expanded)
        }
    }

    fun onUserNoteChange(note: String) {
        _uiState.update { state ->
            state.copy(userNote = note, aiNoteError = null)
        }
    }

    fun onPlayAudio() {
        val current = _uiState.value
        val targetWord = current.queryWord.trim()
        if (targetWord.isEmpty()) return

        audioJob?.cancel()
        audioJob = scope.launch {
            _uiState.update { it.copy(audioState = AudioPlaybackState.LOADING) }
            val audioFile = dictionaryRepository.resolveAndCacheUsAudio(
                word = targetWord,
                preferredAudioUrl = current.audioUrl
            )
            if (audioFile == null) {
                _uiState.update { it.copy(audioState = AudioPlaybackState.ERROR) }
                showToast("暂未找到该词条的美式发音")
                return@launch
            }

            dictionaryRepository.playAudioFile(
                file = audioFile,
                onStarted = {
                    _uiState.update { it.copy(audioState = AudioPlaybackState.PLAYING) }
                },
                onCompleted = {
                    _uiState.update { it.copy(audioState = AudioPlaybackState.IDLE) }
                },
                onError = {
                    _uiState.update { it.copy(audioState = AudioPlaybackState.ERROR) }
                    showToast("发音播放失败")
                }
            )
        }
    }

    fun onGenerateAiNote() {
        val current = _uiState.value
        val targetWord = current.queryWord.trim()
        if (targetWord.isEmpty() || current.isGeneratingAiNote) return

        aiJob?.cancel()
        aiJob = scope.launch {
            _uiState.update {
                it.copy(
                    isNoteExpanded = true,
                    isGeneratingAiNote = true,
                    aiNoteError = null
                )
            }
            val result = geminiEtymologyService.generateEtymologyNote(
                targetWord = targetWord,
                contextSentence = current.originalSentence
            )
            result.onSuccess { generated ->
                _uiState.update { state ->
                    val mergedNote = if (state.userNote.isBlank()) {
                        generated
                    } else {
                        "${state.userNote.trim()}\n$generated"
                    }
                    state.copy(
                        userNote = mergedNote,
                        isGeneratingAiNote = false,
                        aiNoteError = null
                    )
                }
            }.onFailure { err ->
                _uiState.update { state ->
                    state.copy(
                        isGeneratingAiNote = false,
                        aiNoteError = err.message ?: "AI 词源生成失败"
                    )
                }
            }
        }
    }

    fun onWriteToAnki() {
        val current = _uiState.value
        if (!current.canSaveToAnki) return

        saveJob?.cancel()
        saveJob = scope.launch {
            _uiState.update { it.copy(isSavingToAnki = true) }

            val settings = appPreferences.readSnapshot()
            val mapping = settings.fieldMapping

            // 若用户绑定了【真人发音】槽位，先走独立回退链缓存美音并通过 FileProvider 导入 Anki 媒体库
            val soundTag = if (mapping.audioField.isNotBlank()) {
                val audioFile = dictionaryRepository.resolveAndCacheUsAudio(
                    word = current.queryWord,
                    preferredAudioUrl = current.audioUrl
                )
                if (audioFile != null) {
                    ankiDroidRepository.importAudioToAnki(audioFile)
                } else {
                    null
                }
            } else {
                null
            }

            val boldSentenceHtml = SentenceHtmlFormatter.formatWithBoldTargets(
                originalSentence = current.originalSentence,
                tokens = current.tokens,
                selectedIndices = current.selectedTokenIndices
            )

            val result = ankiDroidRepository.addNewCard(
                deckId = settings.targetDeckId,
                modelId = settings.targetModelId,
                mapping = mapping,
                word = current.queryWord,
                usPhonetic = current.usPhonetic,
                definitionsHtml = current.buildSelectedDefinitionsText(),
                boldSentenceHtml = boldSentenceHtml,
                soundTag = soundTag,
                userNote = current.userNote,
                tags = settings.parsedTags()
            )

            _uiState.update { it.copy(isSavingToAnki = false) }

            result.onSuccess {
                showToast("已静默写入 AnkiDroid：${current.queryWord}")
                onCloseRequested()
            }.onFailure { err ->
                showToast(err.message ?: "写入 AnkiDroid 失败")
            }
        }
    }

    fun onAppendToExistingCard(noteId: Long) {
        val current = _uiState.value
        if (current.isSavingToAnki) return

        saveJob?.cancel()
        saveJob = scope.launch {
            _uiState.update { it.copy(isSavingToAnki = true) }

            val settings = appPreferences.readSnapshot()
            val boldSentenceHtml = SentenceHtmlFormatter.formatWithBoldTargets(
                originalSentence = current.originalSentence,
                tokens = current.tokens,
                selectedIndices = current.selectedTokenIndices
            )

            val result = ankiDroidRepository.appendToExistingCard(
                noteId = noteId,
                modelId = settings.targetModelId,
                mapping = settings.fieldMapping,
                boldSentenceHtml = boldSentenceHtml,
                userNote = current.userNote,
                additionalDefinitionsHtml = current.buildSelectedDefinitionsText()
            )

            _uiState.update { it.copy(isSavingToAnki = false) }

            result.onSuccess {
                showToast("已用 <hr> 追加新例句/笔记到原卡")
                onCloseRequested()
            }.onFailure { err ->
                showToast(err.message ?: "追加到原卡失败")
            }
        }
    }

    fun onEditExistingCardInAnki(noteId: Long) {
        runCatching {
            val intent = ankiDroidRepository.buildEditNoteIntent(noteId)
            context.startActivity(intent)
            onCloseRequested()
        }.onFailure {
            showToast("无法打开 AnkiDroid 编辑页面，请确认已安装 AnkiDroid")
        }
    }

    fun release() {
        cancelRunningTasks()
        dictionaryRepository.stopAndReleasePlayer()
    }

    private fun triggerLookupAndDuplicateCheck(query: String) {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return

        lookupJob?.cancel()
        lookupJob = scope.launch {
            _uiState.update { state ->
                state.copy(
                    isLoadingDictionary = true,
                    dictionaryError = null,
                    existingCardNoteId = null
                )
            }

            val settings = appPreferences.readSnapshot()

            val entriesDeferred = async {
                runCatching { dictionaryRepository.lookupWord(cleaned) }
            }
            val duplicateDeferred = async {
                ankiDroidRepository.findDuplicateNoteId(
                    modelId = settings.targetModelId,
                    wordFieldName = settings.fieldMapping.wordField,
                    targetWord = cleaned
                )
            }

            val entriesResult = entriesDeferred.await()
            val duplicateNoteId = duplicateDeferred.await()

            entriesResult.onSuccess { entries ->
                val merged = mergeDictionaryEntries(entries)
                _uiState.update { state ->
                    state.copy(
                        dictionaryEntries = entries,
                        mergedDefinitions = merged.definitions,
                        usPhonetic = merged.usPhonetic,
                        ukPhonetic = merged.ukPhonetic,
                        audioUrl = merged.audioUrl,
                        isLoadingDictionary = false,
                        dictionaryError = null,
                        existingCardNoteId = duplicateNoteId
                    )
                }
            }.onFailure { err ->
                _uiState.update { state ->
                    state.copy(
                        dictionaryEntries = emptyList(),
                        mergedDefinitions = emptyList(),
                        isLoadingDictionary = false,
                        dictionaryError = err.message ?: "词典查询失败，请检查网络连接",
                        existingCardNoteId = duplicateNoteId
                    )
                }
            }
        }
    }

    private data class MergedResult(
        val usPhonetic: String?,
        val ukPhonetic: String?,
        val audioUrl: String?,
        val definitions: List<DefinitionItem>
    )

    private fun mergeDictionaryEntries(entries: List<DictionaryEntry>): MergedResult {
        val usPhonetic = entries.firstNotNullOfOrNull { it.usPhonetic?.takeIf(String::isNotBlank) }
        val ukPhonetic = entries.firstNotNullOfOrNull { it.ukPhonetic?.takeIf(String::isNotBlank) }

        // 优先 FreeDict 美音直链，其次有道美音直链
        val preferredAudio = entries
            .sortedByDescending { it.source == DictionaryRepository.SOURCE_FREE_DICT }
            .firstNotNullOfOrNull { it.audioUrl?.takeIf(String::isNotBlank) }

        val seen = HashSet<String>()
        val allDefs = ArrayList<DefinitionItem>()
        for (entry in entries) {
            for (def in entry.definitions) {
                val key = "${def.partOfSpeech.lowercase()}|${def.meaning.lowercase()}"
                if (seen.add(key)) {
                    allDefs.add(def)
                }
            }
        }

        // 默认自动勾选首条释义提升制卡流畅度，用户可随时点选增删
        val finalDefs = if (allDefs.isNotEmpty()) {
            allDefs.mapIndexed { idx, item ->
                if (idx == 0) item.copy(isSelected = true) else item
            }
        } else {
            allDefs
        }

        return MergedResult(
            usPhonetic = usPhonetic,
            ukPhonetic = ukPhonetic,
            audioUrl = preferredAudio,
            definitions = finalDefs
        )
    }

    private fun cancelRunningTasks() {
        lookupJob?.cancel()
        audioJob?.cancel()
        aiJob?.cancel()
        saveJob?.cancel()
    }

    private fun showToast(message: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
