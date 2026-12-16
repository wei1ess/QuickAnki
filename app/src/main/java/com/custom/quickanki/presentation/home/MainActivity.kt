package com.custom.quickanki.presentation.home

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.custom.quickanki.R
import com.custom.quickanki.accessibility.QuickAnkiAccessibilityService
import com.custom.quickanki.data.ai.GeminiEtymologyService
import com.custom.quickanki.data.anki.AnkiDroidRepository
import com.custom.quickanki.data.dictionary.DictionaryRepository
import com.custom.quickanki.data.prefs.AnkiFieldMapping
import com.custom.quickanki.data.prefs.AppPreferences
import com.custom.quickanki.data.prefs.AppSettings
import com.custom.quickanki.presentation.dictionary.LookupBottomSheet
import com.custom.quickanki.presentation.dictionary.LookupSessionController
import com.custom.quickanki.ui.theme.QuickAnkiTheme
import com.ichi2.anki.api.AddContentApi
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * QuickAnki 主设置与权限引导界面（纯 Jetpack Compose Material 3）：
 * 1. 权限与真机保活引导（无障碍、AnkiDroid 运行时权限、电池优化、Android 13+ 受限设置与 MIUI/HyperOS 保活）；
 * 2. AnkiDroid 牌组/模板动态读取与 6 槽位字段映射 + 自定义标签 + 悬浮球外观调节；
 * 3. Gemini API Key 配置与内置英文划词沙盒测试（直接体验 LookupBottomSheet 全流程）。
 */
class MainActivity : ComponentActivity() {

    private lateinit var appPreferences: AppPreferences
    private lateinit var dictionaryRepository: DictionaryRepository
    private lateinit var geminiEtymologyService: GeminiEtymologyService
    private lateinit var ankiDroidRepository: AnkiDroidRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        appPreferences = AppPreferences(applicationContext)
        dictionaryRepository = DictionaryRepository(applicationContext)
        geminiEtymologyService = GeminiEtymologyService(appPreferences)
        ankiDroidRepository = AnkiDroidRepository(applicationContext)

        setContent {
            QuickAnkiTheme {
                QuickAnkiHomeScreen(
                    appPreferences = appPreferences,
                    dictionaryRepository = dictionaryRepository,
                    geminiEtymologyService = geminiEtymologyService,
                    ankiDroidRepository = ankiDroidRepository
                )
            }
        }
    }

    override fun onDestroy() {
        dictionaryRepository.stopAndReleasePlayer()
        appPreferences.release()
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickAnkiHomeScreen(
    appPreferences: AppPreferences,
    dictionaryRepository: DictionaryRepository,
    geminiEtymologyService: GeminiEtymologyService,
    ankiDroidRepository: AnkiDroidRepository
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    val settings by appPreferences.settingsFlow.collectAsStateWithLifecycle()
    val serviceRunning by QuickAnkiAccessibilityService.isRunning.collectAsStateWithLifecycle()

    var isAccessibilityEnabled by remember { mutableStateOf(false) }
    var isAnkiInstalled by remember { mutableStateOf(false) }
    var hasAnkiPermission by remember { mutableStateOf(false) }
    var isIgnoringBatteryOpt by remember { mutableStateOf(false) }

    var decks by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var models by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var modelFields by remember { mutableStateOf<List<String>>(emptyList()) }
    var isLoadingAnkiMeta by remember { mutableStateOf(false) }
    var ankiStatusMessage by remember { mutableStateOf<String?>(null) }

    val defaultSandboxText = stringResource(id = R.string.home_sandbox_default_sentence)
    var sandboxText by remember { mutableStateOf(defaultSandboxText) }
    var showSandboxSheet by remember { mutableStateOf(false) }

    val sandboxController = remember(coroutineScope) {
        LookupSessionController(
            context = context,
            scope = coroutineScope,
            appPreferences = appPreferences,
            dictionaryRepository = dictionaryRepository,
            geminiEtymologyService = geminiEtymologyService,
            ankiDroidRepository = ankiDroidRepository,
            onCloseRequested = { showSandboxSheet = false }
        )
    }

    DisposableEffect(sandboxController) {
        onDispose { sandboxController.release() }
    }

    val sandboxUiState by sandboxController.uiState.collectAsStateWithLifecycle()

    fun refreshAnkiMetadata() {
        coroutineScope.launch {
            isLoadingAnkiMeta = true
            ankiStatusMessage = null
            isAnkiInstalled = ankiDroidRepository.isAnkiDroidInstalled()
            hasAnkiPermission = ankiDroidRepository.hasAnkiPermission()

            if (!isAnkiInstalled) {
                decks = emptyMap()
                models = emptyMap()
                modelFields = emptyList()
                ankiStatusMessage = "未检测到 AnkiDroid，请先安装后再刷新。"
                isLoadingAnkiMeta = false
                return@launch
            }
            if (!hasAnkiPermission) {
                decks = emptyMap()
                models = emptyMap()
                modelFields = emptyList()
                ankiStatusMessage = "请先在上方授予 AnkiDroid 数据库读写权限。"
                isLoadingAnkiMeta = false
                return@launch
            }

            val fetchedDecks = ankiDroidRepository.getDecks()
            val fetchedModels = ankiDroidRepository.getModels()
            decks = fetchedDecks
            models = fetchedModels

            // 若当前尚未选定牌组/模板，自动选第一项便于开箱即用
            val activeDeckId = settings.targetDeckId.takeIf { it in fetchedDecks }
                ?: fetchedDecks.keys.firstOrNull()?.also { firstId ->
                    appPreferences.saveDeckSelection(firstId, fetchedDecks[firstId].orEmpty())
                }
                ?: AppPreferences.UNSET_ID

            val activeModelId = settings.targetModelId.takeIf { it in fetchedModels }
                ?: fetchedModels.keys.firstOrNull()?.also { firstId ->
                    appPreferences.saveModelSelection(firstId, fetchedModels[firstId].orEmpty())
                }
                ?: AppPreferences.UNSET_ID

            modelFields = if (activeModelId > 0L) {
                ankiDroidRepository.getFieldList(activeModelId)
            } else {
                emptyList()
            }

            ankiStatusMessage = if (fetchedDecks.isEmpty() || fetchedModels.isEmpty()) {
                "已连接 AnkiDroid，但未读取到牌组或模板，请先打开一次 AnkiDroid 初始化数据库。"
            } else {
                "已同步 ${fetchedDecks.size} 个牌组、${fetchedModels.size} 个笔记模板（当前牌组 ID: $activeDeckId）"
            }
            isLoadingAnkiMeta = false
        }
    }

    fun refreshSystemStatus() {
        isAccessibilityEnabled = serviceRunning || isAccessibilityServiceEnabledInSettings(context)
        isAnkiInstalled = ankiDroidRepository.isAnkiDroidInstalled()
        hasAnkiPermission = ankiDroidRepository.hasAnkiPermission()
        isIgnoringBatteryOpt = isBatteryOptimizationIgnored(context)
    }

    val ankiPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAnkiPermission = granted
        if (granted) {
            refreshAnkiMetadata()
        } else {
            Toast.makeText(context, "需要授予 AnkiDroid 读写权限才能读取牌组与静默建卡", Toast.LENGTH_SHORT).show()
        }
    }

    // 页面返回前台时自动刷新无障碍、权限与电池优化状态
    DisposableEffect(lifecycleOwner, serviceRunning) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshSystemStatus()
                if (ankiDroidRepository.isAnkiDroidInstalled() &&
                    ankiDroidRepository.hasAnkiPermission() &&
                    decks.isEmpty()
                ) {
                    refreshAnkiMetadata()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        refreshSystemStatus()
        if (ankiDroidRepository.isAnkiDroidInstalled() && ankiDroidRepository.hasAnkiPermission()) {
            refreshAnkiMetadata()
        }
    }

    // 切换笔记类型时动态加载该模板下的全部字段
    LaunchedEffect(settings.targetModelId, hasAnkiPermission) {
        if (settings.targetModelId > 0L && hasAnkiPermission) {
            modelFields = ankiDroidRepository.getFieldList(settings.targetModelId)
        }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                LargeTopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = stringResource(id = R.string.app_name),
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(id = R.string.home_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 600.dp)
                        .testTag("home_settings_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // 卡片 1：权限与真机保活引导
                    item(key = "permissions_card") {
                        PermissionsAndKeepAliveCard(
                            isAccessibilityEnabled = isAccessibilityEnabled || serviceRunning,
                            isAnkiInstalled = isAnkiInstalled,
                            hasAnkiPermission = hasAnkiPermission,
                            isIgnoringBatteryOpt = isIgnoringBatteryOpt,
                            onOpenAccessibilitySettings = { openAccessibilitySettings(context) },
                            onRequestAnkiPermission = {
                                ankiPermissionLauncher.launch(AddContentApi.READ_WRITE_PERMISSION)
                            },
                            onOpenBatterySettings = { openBatteryOptimizationSettings(context) },
                            onOpenAppDetails = { openAppInfoSettings(context) },
                            onOpenMiuiAutoStart = { openMiuiAutoStartSettings(context) },
                            onOpenMiuiPowerPolicy = { openMiuiBatteryPolicySettings(context) }
                        )
                    }

                    // 卡片 2：AnkiDroid 牌组与 6 槽位动态字段映射 + 悬浮球微调
                    item(key = "anki_mapping_card") {
                        AnkiMappingAndOverlayCard(
                            settings = settings,
                            decks = decks,
                            models = models,
                            modelFields = modelFields,
                            isLoading = isLoadingAnkiMeta,
                            statusMessage = ankiStatusMessage,
                            onRefresh = { refreshAnkiMetadata() },
                            onSelectDeck = { deckId, deckName ->
                                appPreferences.saveDeckSelection(deckId, deckName)
                            },
                            onSelectModel = { modelId, modelName ->
                                val changed = modelId != settings.targetModelId
                                appPreferences.saveModelSelection(
                                    modelId = modelId,
                                    modelName = modelName,
                                    resetMapping = changed
                                )
                            },
                            onUpdateMapping = { updatedMapping ->
                                appPreferences.saveFieldMapping(updatedMapping)
                            },
                            onDefaultTagsChange = { newTags ->
                                appPreferences.defaultTags = newTags
                            },
                            onBallSizeChange = { sizeDp ->
                                appPreferences.floatingBallSizeDp = sizeDp
                            },
                            onBallAlphaChange = { alpha ->
                                appPreferences.floatingBallAlpha = alpha
                            }
                        )
                    }

                    // 卡片 3：AI 词源配置与内置划词沙盒测试
                    item(key = "ai_sandbox_card") {
                        AiConfigAndSandboxCard(
                            geminiApiKey = settings.geminiApiKey,
                            onGeminiApiKeyChange = { key -> appPreferences.geminiApiKey = key },
                            sandboxText = sandboxText,
                            onSandboxTextChange = { sandboxText = it },
                            onLaunchSandbox = {
                                val cleaned = sandboxText.trim()
                                if (cleaned.isNotEmpty()) {
                                    sandboxController.openParagraph(cleaned)
                                    showSandboxSheet = true
                                }
                            }
                        )
                    }

                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }

        // 内置沙盒测试：直接复用阶段 4 的 LookupBottomSheet 全链路测试
        if (showSandboxSheet) {
            BackHandler {
                sandboxController.release()
                showSandboxSheet = false
            }
            LookupBottomSheet(
                uiState = sandboxUiState,
                onDismiss = {
                    sandboxController.release()
                    showSandboxSheet = false
                },
                onSingleWordClick = sandboxController::onSingleWordClick,
                onToggleMultiSelectMode = sandboxController::onToggleMultiSelectMode,
                onMultiSelectIndicesChanged = sandboxController::onMultiSelectIndicesChanged,
                onApplyPhraseSuggestion = sandboxController::onApplyPhraseSuggestion,
                onSelectLemmaCandidate = sandboxController::onSelectLemmaCandidate,
                onQueryWordChange = sandboxController::onQueryWordChange,
                onSubmitQuery = sandboxController::onSubmitQuery,
                onPlayAudio = sandboxController::onPlayAudio,
                onToggleDefinition = sandboxController::onToggleDefinition,
                onToggleNoteExpanded = sandboxController::onToggleNoteExpanded,
                onUserNoteChange = sandboxController::onUserNoteChange,
                onGenerateAiNote = sandboxController::onGenerateAiNote,
                onAppendToExistingCard = sandboxController::onAppendToExistingCard,
                onEditExistingCardInAnki = sandboxController::onEditExistingCardInAnki,
                onWriteToAnki = sandboxController::onWriteToAnki
            )
        }
    }
}

@Composable
private fun PermissionsAndKeepAliveCard(
    isAccessibilityEnabled: Boolean,
    isAnkiInstalled: Boolean,
    hasAnkiPermission: Boolean,
    isIgnoringBatteryOpt: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestAnkiPermission: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAppDetails: () -> Unit,
    onOpenMiuiAutoStart: () -> Unit,
    onOpenMiuiPowerPolicy: () -> Unit
) {
    var showRestrictedGuide by remember { mutableStateOf(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("permissions_keepalive_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionHeader(
                icon = Icons.Filled.AccessibilityNew,
                title = stringResource(id = R.string.home_section_permissions_title)
            )

            PermissionStatusRow(
                label = stringResource(id = R.string.home_accessibility_label),
                isGranted = isAccessibilityEnabled,
                statusText = stringResource(
                    id = if (isAccessibilityEnabled) R.string.home_status_enabled else R.string.home_status_disabled
                ),
                actionLabel = stringResource(id = R.string.home_accessibility_action),
                actionTag = "open_accessibility_settings_button",
                onAction = onOpenAccessibilitySettings
            )

            PermissionStatusRow(
                label = stringResource(id = R.string.home_anki_permission_label),
                isGranted = isAnkiInstalled && hasAnkiPermission,
                statusText = when {
                    !isAnkiInstalled -> stringResource(id = R.string.home_anki_not_installed)
                    hasAnkiPermission -> stringResource(id = R.string.home_status_enabled)
                    else -> stringResource(id = R.string.home_status_disabled)
                },
                actionLabel = stringResource(id = R.string.home_anki_permission_action),
                actionTag = "request_anki_permission_button",
                actionEnabled = isAnkiInstalled && !hasAnkiPermission,
                onAction = onRequestAnkiPermission
            )

            PermissionStatusRow(
                label = stringResource(id = R.string.home_battery_label),
                isGranted = isIgnoringBatteryOpt,
                statusText = stringResource(
                    id = if (isIgnoringBatteryOpt) R.string.home_status_enabled else R.string.home_status_disabled
                ),
                actionLabel = stringResource(id = R.string.home_battery_action),
                actionTag = "open_battery_settings_button",
                onAction = onOpenBatterySettings
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Android 13+ 受限设置引导
            Surface(
                onClick = { showRestrictedGuide = !showRestrictedGuide },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("restricted_settings_guide_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(id = R.string.home_restricted_settings_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    AnimatedVisibility(visible = showRestrictedGuide) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(id = R.string.home_restricted_settings_steps),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onOpenAppDetails,
                                modifier = Modifier.testTag("open_app_details_button"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = stringResource(id = R.string.home_open_app_info),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }

            // 小米 MIUI / HyperOS 保活快捷入口
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.BatteryChargingFull,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(id = R.string.home_miui_keepalive_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onOpenMiuiAutoStart,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("miui_autostart_button")
                    ) {
                        Text(
                            text = stringResource(id = R.string.home_miui_autostart),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    FilledTonalButton(
                        onClick = onOpenMiuiPowerPolicy,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("miui_battery_policy_button")
                    ) {
                        Text(
                            text = stringResource(id = R.string.home_miui_battery_unlimited),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    label: String,
    isGranted: Boolean,
    statusText: String,
    actionLabel: String,
    actionTag: String,
    actionEnabled: Boolean = true,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (isGranted) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = if (isGranted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.error
            },
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = if (isGranted) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        OutlinedButton(
            onClick = onAction,
            enabled = actionEnabled,
            modifier = Modifier.testTag(actionTag),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@Composable
private fun AnkiMappingAndOverlayCard(
    settings: AppSettings,
    decks: Map<Long, String>,
    models: Map<Long, String>,
    modelFields: List<String>,
    isLoading: Boolean,
    statusMessage: String?,
    onRefresh: () -> Unit,
    onSelectDeck: (Long, String) -> Unit,
    onSelectModel: (Long, String) -> Unit,
    onUpdateMapping: (AnkiFieldMapping) -> Unit,
    onDefaultTagsChange: (String) -> Unit,
    onBallSizeChange: (Float) -> Unit,
    onBallAlphaChange: (Float) -> Unit
) {
    val unmappedLabel = stringResource(id = R.string.home_anki_unmapped)
    val mapping = settings.fieldMapping

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("anki_mapping_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(
                    icon = Icons.Filled.Storage,
                    title = stringResource(id = R.string.home_section_anki_title),
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = onRefresh,
                    enabled = !isLoading,
                    modifier = Modifier.testTag("refresh_anki_metadata_button"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(id = R.string.home_anki_refresh),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 目标牌组下拉框
            val deckOptions = decks.entries.toList()
            val selectedDeckLabel = decks[settings.targetDeckId]
                ?: settings.targetDeckName.ifBlank { "未选择牌组" }
            SimpleDropdownSelector(
                label = stringResource(id = R.string.home_anki_deck_label),
                selectedLabel = selectedDeckLabel,
                options = deckOptions.map { it.value },
                enabled = deckOptions.isNotEmpty(),
                testTag = "deck_dropdown",
                onOptionSelected = { idx ->
                    val entry = deckOptions[idx]
                    onSelectDeck(entry.key, entry.value)
                }
            )

            // 笔记类型下拉框
            val modelOptions = models.entries.toList()
            val selectedModelLabel = models[settings.targetModelId]
                ?: settings.targetModelName.ifBlank { "未选择笔记类型" }
            SimpleDropdownSelector(
                label = stringResource(id = R.string.home_anki_model_label),
                selectedLabel = selectedModelLabel,
                options = modelOptions.map { it.value },
                enabled = modelOptions.isNotEmpty(),
                testTag = "model_dropdown",
                onOptionSelected = { idx ->
                    val entry = modelOptions[idx]
                    onSelectModel(entry.key, entry.value)
                }
            )

            // 6 个动态字段映射槽位（均支持留空不映射）
            val fieldChoices = remember(modelFields, unmappedLabel) {
                listOf(unmappedLabel) + modelFields
            }

            fun resolveChoice(current: String): String =
                if (current.isBlank()) unmappedLabel else current

            fun mapIndexToField(index: Int): String =
                if (index == 0) "" else fieldChoices.getOrElse(index) { "" }

            SimpleDropdownSelector(
                label = stringResource(id = R.string.home_slot_word),
                selectedLabel = resolveChoice(mapping.wordField),
                options = fieldChoices,
                enabled = modelFields.isNotEmpty(),
                testTag = "slot_word_dropdown",
                onOptionSelected = { onUpdateMapping(mapping.copy(wordField = mapIndexToField(it))) }
            )

            SimpleDropdownSelector(
                label = stringResource(id = R.string.home_slot_phonetic),
                selectedLabel = resolveChoice(mapping.phoneticField),
                options = fieldChoices,
                enabled = modelFields.isNotEmpty(),
                testTag = "slot_phonetic_dropdown",
                onOptionSelected = { onUpdateMapping(mapping.copy(phoneticField = mapIndexToField(it))) }
            )

            SimpleDropdownSelector(
                label = stringResource(id = R.string.home_slot_definition),
                selectedLabel = resolveChoice(mapping.definitionField),
                options = fieldChoices,
                enabled = modelFields.isNotEmpty(),
                testTag = "slot_definition_dropdown",
                onOptionSelected = { onUpdateMapping(mapping.copy(definitionField = mapIndexToField(it))) }
            )

            SimpleDropdownSelector(
                label = stringResource(id = R.string.home_slot_sentence),
                selectedLabel = resolveChoice(mapping.sentenceField),
                options = fieldChoices,
                enabled = modelFields.isNotEmpty(),
                testTag = "slot_sentence_dropdown",
                onOptionSelected = { onUpdateMapping(mapping.copy(sentenceField = mapIndexToField(it))) }
            )

            SimpleDropdownSelector(
                label = stringResource(id = R.string.home_slot_audio),
                selectedLabel = resolveChoice(mapping.audioField),
                options = fieldChoices,
                enabled = modelFields.isNotEmpty(),
                testTag = "slot_audio_dropdown",
                onOptionSelected = { onUpdateMapping(mapping.copy(audioField = mapIndexToField(it))) }
            )

            SimpleDropdownSelector(
                label = stringResource(id = R.string.home_slot_note),
                selectedLabel = resolveChoice(mapping.noteField),
                options = fieldChoices,
                enabled = modelFields.isNotEmpty(),
                testTag = "slot_note_dropdown",
                onOptionSelected = { onUpdateMapping(mapping.copy(noteField = mapIndexToField(it))) }
            )

            // 默认卡片标签
            var tagsInput by remember(settings.defaultTags) { mutableStateOf(settings.defaultTags) }
            OutlinedTextField(
                value = tagsInput,
                onValueChange = {
                    tagsInput = it
                    onDefaultTagsChange(it)
                },
                label = { Text(text = stringResource(id = R.string.home_default_tags_label)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("default_tags_input"),
                shape = RoundedCornerShape(14.dp)
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // 悬浮球尺寸与透明度调节
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(
                        id = R.string.home_ball_size_label,
                        settings.floatingBallSizeDp.roundToInt()
                    ),
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Slider(
                value = settings.floatingBallSizeDp,
                onValueChange = onBallSizeChange,
                valueRange = AppPreferences.MIN_BALL_SIZE_DP..AppPreferences.MAX_BALL_SIZE_DP,
                modifier = Modifier.testTag("ball_size_slider")
            )

            Text(
                text = stringResource(
                    id = R.string.home_ball_alpha_label,
                    (settings.floatingBallAlpha * 100f).roundToInt()
                ),
                style = MaterialTheme.typography.labelLarge
            )
            Slider(
                value = settings.floatingBallAlpha,
                onValueChange = onBallAlphaChange,
                valueRange = AppPreferences.MIN_BALL_ALPHA..AppPreferences.MAX_BALL_ALPHA,
                modifier = Modifier.testTag("ball_alpha_slider")
            )
        }
    }
}

@Composable
private fun AiConfigAndSandboxCard(
    geminiApiKey: String,
    onGeminiApiKeyChange: (String) -> Unit,
    sandboxText: String,
    onSandboxTextChange: (String) -> Unit,
    onLaunchSandbox: () -> Unit
) {
    var keyInput by remember(geminiApiKey) { mutableStateOf(geminiApiKey) }
    var showApiKey by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_sandbox_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionHeader(
                icon = Icons.Filled.AutoAwesome,
                title = stringResource(id = R.string.home_section_ai_sandbox_title)
            )

            OutlinedTextField(
                value = keyInput,
                onValueChange = {
                    keyInput = it
                    onGeminiApiKeyChange(it)
                },
                label = { Text(text = stringResource(id = R.string.home_gemini_key_label)) },
                placeholder = { Text(text = stringResource(id = R.string.home_gemini_key_placeholder)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Key,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = { showApiKey = !showApiKey },
                        modifier = Modifier.testTag("toggle_api_key_visibility_button")
                    ) {
                        Icon(
                            imageVector = if (showApiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = stringResource(id = R.string.home_gemini_key_toggle_cd),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                },
                visualTransformation = if (showApiKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gemini_api_key_input"),
                shape = RoundedCornerShape(14.dp)
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            OutlinedTextField(
                value = sandboxText,
                onValueChange = onSandboxTextChange,
                label = { Text(text = stringResource(id = R.string.home_sandbox_label)) },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sandbox_sentence_input"),
                shape = RoundedCornerShape(14.dp)
            )

            Button(
                onClick = onLaunchSandbox,
                enabled = sandboxText.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("launch_sandbox_button"),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 14.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(id = R.string.home_sandbox_launch_button),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimpleDropdownSelector(
    label: String,
    selectedLabel: String,
    options: List<String>,
    enabled: Boolean,
    testTag: String,
    onOptionSelected: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded && enabled,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(text = label) },
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded && enabled)
            },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
            shape = RoundedCornerShape(14.dp),
            singleLine = true
        )

        ExposedDropdownMenu(
            expanded = expanded && enabled,
            onDismissRequest = { expanded = false }
        ) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = { Text(text = option) },
                    onClick = {
                        expanded = false
                        onOptionSelected(index)
                    }
                )
            }
        }
    }
}

private fun isAccessibilityServiceEnabledInSettings(context: Context): Boolean {
    val manager = context.getSystemService(AccessibilityManager::class.java)
    val enabledServices = manager?.getEnabledAccessibilityServiceList(
        AccessibilityServiceInfo.FEEDBACK_ALL_MASK
    ).orEmpty()

    val targetClass = QuickAnkiAccessibilityService::class.java.name
    val matchedFromManager = enabledServices.any { info ->
        val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
        serviceInfo.packageName == context.packageName && serviceInfo.name == targetClass
    }
    if (matchedFromManager) return true

    val settingValue = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ).orEmpty()
    val expectedId = ComponentName(context, QuickAnkiAccessibilityService::class.java).flattenToString()
    val shortId = ComponentName(context, QuickAnkiAccessibilityService::class.java).flattenToShortString()
    return settingValue.contains(expectedId, ignoreCase = true) ||
        settingValue.contains(shortId, ignoreCase = true)
}

private fun isBatteryOptimizationIgnored(context: Context): Boolean {
    val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}

private fun openAccessibilitySettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure {
        Toast.makeText(context, "无法打开无障碍设置，请前往系统设置手动开启", Toast.LENGTH_SHORT).show()
    }
}

private fun openBatteryOptimizationSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure {
        openAppInfoSettings(context)
    }
}

private fun openAppInfoSettings(context: Context) {
    runCatching {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "无法打开应用信息页", Toast.LENGTH_SHORT).show()
    }
}

private fun openMiuiAutoStartSettings(context: Context) {
    val candidates = listOf(
        Intent().setComponent(
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"
            )
        ),
        Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT)
    )
    for (intent in candidates) {
        val launched = runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.isSuccess
        if (launched) return
    }
    Toast.makeText(context, "非小米系统或入口受限，已为您跳转应用详情页", Toast.LENGTH_SHORT).show()
    openAppInfoSettings(context)
}

private fun openMiuiBatteryPolicySettings(context: Context) {
    val miuiPowerIntent = Intent().apply {
        component = ComponentName(
            "com.miui.powerkeeper",
            "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
        )
        putExtra("package_name", context.packageName)
        putExtra("package_label", context.getString(R.string.app_name))
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val launched = runCatching { context.startActivity(miuiPowerIntent) }.isSuccess
    if (!launched) {
        openBatteryOptimizationSettings(context)
    }
}
