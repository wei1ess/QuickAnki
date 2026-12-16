package com.custom.quickanki.presentation.dictionary

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.custom.quickanki.R
import com.custom.quickanki.domain.card.SentenceHtmlFormatter
import com.custom.quickanki.domain.model.TextToken
import com.custom.quickanki.domain.phrase.PhraseSuggestion
import com.custom.quickanki.presentation.model.AudioPlaybackState
import com.custom.quickanki.presentation.model.DefinitionItem
import com.custom.quickanki.presentation.model.LookupUiState
import com.custom.quickanki.presentation.selection.TokenSentenceBar

/**
 * 零 WebView 的极速 Material 3 一体式悬浮制卡底栏，适配直接挂载在
 * TYPE_ACCESSIBILITY_OVERLAY 悬浮窗中，支持点击外部半透明遮罩关闭。
 */
@Composable
fun LookupBottomSheet(
    uiState: LookupUiState,
    onDismiss: () -> Unit,
    onSingleWordClick: (TextToken) -> Unit,
    onToggleMultiSelectMode: (Boolean) -> Unit,
    onMultiSelectIndicesChanged: (selectedIndices: Set<Int>, builtQuery: String) -> Unit,
    onApplyPhraseSuggestion: (PhraseSuggestion) -> Unit,
    onSelectLemmaCandidate: (String) -> Unit,
    onQueryWordChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onPlayAudio: () -> Unit,
    onToggleDefinition: (definitionId: String) -> Unit,
    onToggleNoteExpanded: (Boolean) -> Unit,
    onUserNoteChange: (String) -> Unit,
    onGenerateAiNote: () -> Unit,
    onAppendToExistingCard: (noteId: Long) -> Unit,
    onEditExistingCardInAnki: (noteId: Long) -> Unit,
    onWriteToAnki: () -> Unit,
    modifier: Modifier = Modifier
) {
    val boldHtmlPreview = remember(
        uiState.originalSentence,
        uiState.tokens,
        uiState.selectedTokenIndices
    ) {
        SentenceHtmlFormatter.formatWithBoldTargets(
            originalSentence = uiState.originalSentence,
            tokens = uiState.tokens,
            selectedIndices = uiState.selectedTokenIndices
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .statusBarsPadding()
            .testTag("lookup_bottom_sheet_scrim"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("lookup_bottom_sheet_container"),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // 顶部拖动手柄 + 标题栏
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(width = 36.dp, height = 4.dp)
                        .background(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape
                        )
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(id = R.string.lookup_sheet_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (uiState.sourceLabels.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            uiState.sourceLabels.take(2).forEach { source ->
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = source,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("lookup_sheet_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(id = R.string.lookup_sheet_close_cd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // a) 查重警示条（当 AnkiDroid 牌组已存在该词时显示）
                AnimatedVisibility(
                    visible = uiState.existingCardNoteId != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    val noteId = uiState.existingCardNoteId
                    if (noteId != null) {
                        DuplicateCardWarningBanner(
                            isSaving = uiState.isSavingToAnki,
                            onAppendClick = { onAppendToExistingCard(noteId) },
                            onEditInAnkiClick = { onEditExistingCardInAnki(noteId) },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                }

                // 中间可滚动核心内容区（词块选择 + 音标发音 + 释义勾选 + 折叠笔记与 AI 词源）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TokenSentenceBar(
                        tokens = uiState.tokens,
                        selectedTokenIndices = uiState.selectedTokenIndices,
                        isMultiSelectMode = uiState.isMultiSelectMode,
                        queryWord = uiState.queryWord,
                        lemmaCandidates = uiState.lemmaCandidates,
                        phraseSuggestion = uiState.phraseSuggestion,
                        onSingleWordClick = onSingleWordClick,
                        onToggleMultiSelectMode = onToggleMultiSelectMode,
                        onMultiSelectIndicesChanged = onMultiSelectIndicesChanged,
                        onApplyPhraseSuggestion = onApplyPhraseSuggestion,
                        onSelectLemmaCandidate = onSelectLemmaCandidate,
                        onQueryWordChange = onQueryWordChange,
                        onSubmitQuery = onSubmitQuery
                    )

                    // b) 音标与美式真人发音栏
                    if (uiState.queryWord.isNotBlank()) {
                        PhoneticAndAudioBar(
                            word = uiState.queryWord,
                            usPhonetic = uiState.usPhonetic,
                            ukPhonetic = uiState.ukPhonetic,
                            audioState = uiState.audioState,
                            onPlayAudio = onPlayAudio
                        )
                    }

                    // c) 独立释义勾选列表
                    DefinitionsSection(
                        queryWord = uiState.queryWord,
                        definitions = uiState.mergedDefinitions,
                        isLoading = uiState.isLoadingDictionary,
                        errorMessage = uiState.dictionaryError,
                        onToggleDefinition = onToggleDefinition,
                        onRetry = {
                            val trimmed = uiState.queryWord.trim()
                            if (trimmed.isNotEmpty()) onSubmitQuery(trimmed)
                        }
                    )

                    // d) 折叠式笔记与 AI 词源/辨析区
                    CollapsibleNoteSection(
                        userNote = uiState.userNote,
                        isExpanded = uiState.isNoteExpanded,
                        isGeneratingAiNote = uiState.isGeneratingAiNote,
                        aiNoteError = uiState.aiNoteError,
                        canTriggerAi = uiState.queryWord.isNotBlank() && !uiState.isGeneratingAiNote,
                        onToggleExpanded = onToggleNoteExpanded,
                        onUserNoteChange = onUserNoteChange,
                        onGenerateAiNote = onGenerateAiNote
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )

                // e) 底部固定主操作栏（左侧原句加粗实时预览 + 右侧写入 AnkiDroid 主按钮）
                BottomActionBar(
                    boldHtmlPreview = boldHtmlPreview,
                    selectedCount = uiState.selectedDefinitions.size,
                    canSaveToAnki = uiState.canSaveToAnki,
                    isSavingToAnki = uiState.isSavingToAnki,
                    onWriteToAnki = onWriteToAnki
                )
            }
        }
    }
}

@Composable
private fun DuplicateCardWarningBanner(
    isSaving: Boolean,
    onAppendClick: () -> Unit,
    onEditInAnkiClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("duplicate_card_warning_banner"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(id = R.string.lookup_duplicate_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onAppendClick,
                    enabled = !isSaving,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("duplicate_append_button"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.LibraryAdd,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(id = R.string.lookup_duplicate_append),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onEditInAnkiClick,
                    enabled = !isSaving,
                    modifier = Modifier.testTag("duplicate_edit_in_anki_button"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(id = R.string.lookup_duplicate_edit_in_anki),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneticAndAudioBar(
    word: String,
    usPhonetic: String?,
    ukPhonetic: String?,
    audioState: AudioPlaybackState,
    onPlayAudio: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("phonetic_audio_bar"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = word,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val hasUs = !usPhonetic.isNullOrBlank()
                val hasUk = !ukPhonetic.isNullOrBlank()
                if (hasUs || hasUk) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasUs) {
                            Text(
                                text = "${stringResource(id = R.string.lookup_us_phonetic_prefix)} $usPhonetic",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (hasUk) {
                            Text(
                                text = "${stringResource(id = R.string.lookup_uk_phonetic_prefix)} $ukPhonetic",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            FilledTonalIconButton(
                onClick = onPlayAudio,
                enabled = audioState != AudioPlaybackState.LOADING,
                modifier = Modifier.testTag("play_us_audio_button")
            ) {
                when (audioState) {
                    AudioPlaybackState.LOADING -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    }

                    AudioPlaybackState.PLAYING -> {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = stringResource(id = R.string.lookup_play_audio_cd),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    AudioPlaybackState.IDLE,
                    AudioPlaybackState.ERROR -> {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = stringResource(id = R.string.lookup_play_audio_cd),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DefinitionsSection(
    queryWord: String,
    definitions: List<DefinitionItem>,
    isLoading: Boolean,
    errorMessage: String?,
    onToggleDefinition: (String) -> Unit,
    onRetry: () -> Unit
) {
    when {
        isLoading -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp)
                    .testTag("dictionary_loading_indicator"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(id = R.string.lookup_loading_dict),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        errorMessage != null && definitions.isEmpty() -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dictionary_error_card"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onRetry,
                        modifier = Modifier.testTag("dictionary_retry_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = stringResource(id = R.string.lookup_retry))
                    }
                }
            }
        }

        queryWord.isBlank() -> {
            Text(
                text = stringResource(id = R.string.lookup_empty_prompt),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp)
            )
        }

        definitions.isEmpty() -> {
            Text(
                text = stringResource(id = R.string.lookup_no_definitions),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp)
            )
        }

        else -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("definitions_list"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.lookup_definitions_header),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                definitions.forEach { item ->
                    DefinitionSelectableRow(
                        item = item,
                        onToggle = { onToggleDefinition(item.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DefinitionSelectableRow(
    item: DefinitionItem,
    onToggle: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(
                role = Role.Checkbox,
                onClick = onToggle
            )
            .testTag("definition_row_${item.id}"),
        shape = shape,
        color = if (item.isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (item.isSelected) 1.25.dp else 0.75.dp,
            color = if (item.isSelected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (item.partOfSpeech.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (item.isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    }
                ) {
                    Text(
                        text = item.partOfSpeech.trim(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.isSelected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
            }

            Text(
                text = item.meaning,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )

            Checkbox(
                checked = item.isSelected,
                onCheckedChange = { onToggle() },
                modifier = Modifier.testTag("definition_checkbox_${item.id}")
            )
        }
    }
}

@Composable
private fun CollapsibleNoteSection(
    userNote: String,
    isExpanded: Boolean,
    isGeneratingAiNote: Boolean,
    aiNoteError: String?,
    canTriggerAi: Boolean,
    onToggleExpanded: (Boolean) -> Unit,
    onUserNoteChange: (String) -> Unit,
    onGenerateAiNote: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("collapsible_note_section")
    ) {
        if (!isExpanded) {
            OutlinedButton(
                onClick = { onToggleExpanded(true) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("expand_note_button"),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Icon(
                    imageVector = if (userNote.isNotBlank()) Icons.Filled.EditNote else Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (userNote.isNotBlank()) {
                        "${stringResource(id = R.string.lookup_note_section_title)} · 已填写"
                    } else {
                        stringResource(id = R.string.lookup_note_expand_button)
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(id = R.string.lookup_note_section_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )

                        FilledTonalButton(
                            onClick = onGenerateAiNote,
                            enabled = canTriggerAi,
                            modifier = Modifier.testTag("ai_etymology_button"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            if (isGeneratingAiNote) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(id = R.string.lookup_ai_generating),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(id = R.string.lookup_ai_etymology_button),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }

                        IconButton(
                            onClick = { onToggleExpanded(false) },
                            modifier = Modifier.testTag("collapse_note_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ExpandLess,
                                contentDescription = stringResource(id = R.string.lookup_note_collapse_cd),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (!aiNoteError.isNullOrBlank()) {
                        Text(
                            text = aiNoteError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    OutlinedTextField(
                        value = userNote,
                        onValueChange = onUserNoteChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("user_note_input"),
                        minLines = 3,
                        maxLines = 6,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        placeholder = {
                            Text(
                                text = stringResource(id = R.string.lookup_note_placeholder),
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomActionBar(
    boldHtmlPreview: String,
    selectedCount: Int,
    canSaveToAnki: Boolean,
    isSavingToAnki: Boolean,
    onWriteToAnki: () -> Unit
) {
    val highlightColor = MaterialTheme.colorScheme.primary
    val annotatedPreview = remember(boldHtmlPreview, highlightColor) {
        renderBoldHtmlToAnnotatedString(
            boldHtml = boldHtmlPreview,
            highlightColor = highlightColor
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("lookup_bottom_action_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(id = R.string.lookup_preview_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = annotatedPreview,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("bold_sentence_preview_text")
            )
        }

        Button(
            onClick = onWriteToAnki,
            enabled = canSaveToAnki,
            modifier = Modifier.testTag("write_to_anki_button"),
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (isSavingToAnki) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(id = R.string.lookup_writing_anki_button),
                    style = MaterialTheme.typography.labelLarge
                )
            } else {
                val label = if (selectedCount > 0) {
                    "${stringResource(id = R.string.lookup_write_anki_button)} ($selectedCount)"
                } else {
                    stringResource(id = R.string.lookup_write_anki_button)
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/**
 * 将 SentenceHtmlFormatter 输出的含 <b>...</b> 标签的安全 HTML 字符串
 * 直接渲染为 Jetpack Compose AnnotatedString，零 WebView 开销。
 */
internal fun renderBoldHtmlToAnnotatedString(
    boldHtml: String,
    highlightColor: Color
): AnnotatedString {
    if (boldHtml.isEmpty()) return AnnotatedString("")

    val boldTagRegex = Regex("<b>(.*?)</b>", setOf(RegexOption.DOT_MATCHES_ALL))
    return buildAnnotatedString {
        var cursor = 0
        for (match in boldTagRegex.findAll(boldHtml)) {
            val start = match.range.first
            val end = match.range.last + 1
            if (start > cursor) {
                append(unescapeBasicHtml(boldHtml.substring(cursor, start)))
            }
            val innerText = unescapeBasicHtml(match.groupValues[1])
            withStyle(
                SpanStyle(
                    fontWeight = FontWeight.Bold,
                    color = highlightColor
                )
            ) {
                append(innerText)
            }
            cursor = end
        }
        if (cursor < boldHtml.length) {
            append(unescapeBasicHtml(boldHtml.substring(cursor)))
        }
    }
}

private fun unescapeBasicHtml(text: String): String {
    return text
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
}
