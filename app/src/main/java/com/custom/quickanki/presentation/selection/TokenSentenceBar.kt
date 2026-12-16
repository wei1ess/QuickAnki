package com.custom.quickanki.presentation.selection

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.custom.quickanki.R
import com.custom.quickanki.domain.model.TextToken
import com.custom.quickanki.domain.phrase.PhrasalVerbDetector
import com.custom.quickanki.domain.phrase.PhraseSuggestion

/**
 * 交互式原句词块选择区：
 * 1. 顶部查询词微调输入框 + [+ sth] / [+ sb] 快捷插入；
 * 2. FlowRow 原句词块：单点查词、长按或点击「组词」开关进入多选模式（虚线边框提示）点选不连续词块，
 *    实时调用 PhrasalVerbDetector.buildPhraseQuery 拼接短语查询词；
 * 3. 自动短语联想胶囊提示（如 pick ... up -> 一键切换锁定对应词块）；
 * 4. 词形还原多候选切换小标签（如 saw -> see / saw）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TokenSentenceBar(
    tokens: List<TextToken>,
    selectedTokenIndices: Set<Int>,
    isMultiSelectMode: Boolean,
    queryWord: String,
    lemmaCandidates: List<String>,
    phraseSuggestion: PhraseSuggestion?,
    onSingleWordClick: (TextToken) -> Unit,
    onToggleMultiSelectMode: (Boolean) -> Unit,
    onMultiSelectIndicesChanged: (selectedIndices: Set<Int>, builtQuery: String) -> Unit,
    onApplyPhraseSuggestion: (PhraseSuggestion) -> Unit,
    onSelectLemmaCandidate: (String) -> Unit,
    onQueryWordChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("token_sentence_bar")
    ) {
        // 1. 顶部查询词编辑栏 + [+ sth] / [+ sb] 快捷插入按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = queryWord,
                onValueChange = onQueryWordChange,
                modifier = Modifier
                    .weight(1f)
                    .testTag("lookup_query_input"),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Medium
                ),
                placeholder = {
                    Text(
                        text = stringResource(id = R.string.lookup_query_placeholder),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    IconButton(
                        onClick = {
                            val trimmed = queryWord.trim()
                            if (trimmed.isNotEmpty()) onSubmitQuery(trimmed)
                        },
                        modifier = Modifier.testTag("lookup_query_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = stringResource(id = R.string.lookup_query_search_cd),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                },
                trailingIcon = {
                    if (queryWord.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryWordChange("") },
                            modifier = Modifier.testTag("lookup_query_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(id = R.string.lookup_query_clear_cd),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        val trimmed = queryWord.trim()
                        if (trimmed.isNotEmpty()) onSubmitQuery(trimmed)
                    }
                ),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            )

            QuickPlaceholderChip(
                label = stringResource(id = R.string.lookup_insert_sth),
                testTag = "quick_insert_sth_button",
                onClick = {
                    val updated = appendPhrasePlaceholder(queryWord, "sth")
                    onQueryWordChange(updated)
                }
            )

            QuickPlaceholderChip(
                label = stringResource(id = R.string.lookup_insert_sb),
                testTag = "quick_insert_sb_button",
                onClick = {
                    val updated = appendPhrasePlaceholder(queryWord, "sb")
                    onQueryWordChange(updated)
                }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 2. 模式提示行 + 右侧「组词」开关
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(
                    id = if (isMultiSelectMode) {
                        R.string.lookup_hint_multi_mode
                    } else {
                        R.string.lookup_hint_single_mode
                    }
                ),
                style = MaterialTheme.typography.labelSmall,
                color = if (isMultiSelectMode) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(8.dp))

            FilterChip(
                selected = isMultiSelectMode,
                onClick = { onToggleMultiSelectMode(!isMultiSelectMode) },
                modifier = Modifier.testTag("multi_select_mode_chip"),
                label = {
                    Text(
                        text = stringResource(id = R.string.lookup_multi_select_label),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isMultiSelectMode) FontWeight.SemiBold else FontWeight.Medium
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (isMultiSelectMode) Icons.Filled.Check else Icons.Filled.SelectAll,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 3. 原句 FlowRow 词块区
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("token_flow_container"),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                width = 1.dp,
                color = if (isMultiSelectMode) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                }
            )
        ) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tokens.forEach { token ->
                    if (token.isWord) {
                        val isSelected = token.index in selectedTokenIndices
                        WordTokenChip(
                            token = token,
                            isSelected = isSelected,
                            isMultiSelectMode = isMultiSelectMode,
                            onClick = {
                                if (isMultiSelectMode) {
                                    val updatedIndices = if (isSelected) {
                                        selectedTokenIndices - token.index
                                    } else {
                                        selectedTokenIndices + token.index
                                    }
                                    val builtQuery = PhrasalVerbDetector.buildPhraseQuery(
                                        tokens = tokens,
                                        selectedIndices = updatedIndices
                                    )
                                    onMultiSelectIndicesChanged(updatedIndices, builtQuery)
                                } else {
                                    onSingleWordClick(token)
                                }
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (!isMultiSelectMode) {
                                    onToggleMultiSelectMode(true)
                                }
                                val updatedIndices = selectedTokenIndices + token.index
                                val builtQuery = PhrasalVerbDetector.buildPhraseQuery(
                                    tokens = tokens,
                                    selectedIndices = updatedIndices
                                )
                                onMultiSelectIndicesChanged(updatedIndices, builtQuery)
                            }
                        )
                    } else {
                        Box(
                            modifier = Modifier.padding(horizontal = 1.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = token.rawText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // 4. 自动探测可分离短语胶囊提示
        val shouldShowPhrasePill = phraseSuggestion != null &&
            selectedTokenIndices != phraseSuggestion.matchedTokenIndices.toSet()

        AnimatedVisibility(
            visible = shouldShowPhrasePill,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            if (phraseSuggestion != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .testTag("phrase_suggestion_banner"),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                id = R.string.lookup_phrase_detected,
                                if (phraseSuggestion.displayPreview != phraseSuggestion.canonicalPhrase) {
                                    "${phraseSuggestion.canonicalPhrase} (${phraseSuggestion.displayPreview})"
                                } else {
                                    phraseSuggestion.canonicalPhrase
                                }
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { onApplyPhraseSuggestion(phraseSuggestion) },
                            modifier = Modifier.testTag("phrase_suggestion_switch_button")
                        ) {
                            Text(
                                text = stringResource(id = R.string.lookup_phrase_switch),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }
        }

        // 5. 词形还原多候选切换标签（如 saw -> see / saw）
        AnimatedVisibility(
            visible = lemmaCandidates.size > 1,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .horizontalScroll(rememberScrollState())
                    .testTag("lemma_candidates_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.lookup_lemma_candidates_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                lemmaCandidates.forEach { candidate ->
                    val isCurrent = queryWord.trim().equals(candidate, ignoreCase = true)
                    FilterChip(
                        selected = isCurrent,
                        onClick = { onSelectLemmaCandidate(candidate) },
                        modifier = Modifier.testTag("lemma_chip_$candidate"),
                        label = {
                            Text(
                                text = candidate,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WordTokenChip(
    token: TextToken,
    isSelected: Boolean,
    isMultiSelectMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    val primaryColor = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
    val dashedStrokeColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    val normalBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val multiIdleBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f)

    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .then(
                if (isMultiSelectMode && !isSelected) {
                    Modifier.drawBehind {
                        drawRoundRect(
                            color = dashedStrokeColor,
                            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                            style = Stroke(
                                width = 1.25.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(
                                    intervals = floatArrayOf(10f, 7f),
                                    phase = 0f
                                )
                            )
                        )
                    }
                } else {
                    Modifier
                }
            )
            .testTag("word_token_${token.index}"),
        shape = shape,
        color = when {
            isSelected -> primaryContainer
            isMultiSelectMode -> multiIdleBg
            else -> normalBg
        },
        border = when {
            isSelected -> BorderStroke(1.5.dp, primaryColor)
            isMultiSelectMode -> null
            else -> BorderStroke(
                0.75.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
        }
    ) {
        Text(
            text = token.rawText,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (isSelected) {
                onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun QuickPlaceholderChip(
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f)
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
        )
    }
}

private fun appendPhrasePlaceholder(currentQuery: String, placeholder: String): String {
    val trimmed = currentQuery.trim()
    if (trimmed.isEmpty()) return placeholder
    // 避免连续重复拼接同一个占位词（如 "pick up sth sth"）
    val lastWord = trimmed.substringAfterLast(' ').lowercase()
    if (lastWord == placeholder) return trimmed
    return "$trimmed $placeholder"
}
