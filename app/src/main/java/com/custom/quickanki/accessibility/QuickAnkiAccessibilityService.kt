package com.custom.quickanki.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.custom.quickanki.data.ai.GeminiEtymologyService
import com.custom.quickanki.data.anki.AnkiDroidRepository
import com.custom.quickanki.data.dictionary.DictionaryRepository
import com.custom.quickanki.data.prefs.AppPreferences
import com.custom.quickanki.overlay.FloatingBallController
import com.custom.quickanki.overlay.OverlayComposeLifecycleOwner
import com.custom.quickanki.presentation.dictionary.LookupBottomSheet
import com.custom.quickanki.presentation.dictionary.LookupSessionController
import com.custom.quickanki.ui.theme.QuickAnkiTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 全局英文划词与 Anki 静默制卡无障碍服务（全链路串联入口）：
 * 1. 服务连接时挂载 TYPE_ACCESSIBILITY_OVERLAY 半透明悬浮球，并实时响应设置页的悬浮球尺寸/透明度调节；
 * 2. 悬浮球拖拽松手或点选段落后，自动拉起一体式 Compose 悬浮制卡底栏（LookupBottomSheet）；
 * 3. 在服务断开或销毁时彻底释放所有悬浮窗、Compose 生命周期、协程作用域与音频播放器。
 */
class QuickAnkiAccessibilityService : AccessibilityService() {

    private var serviceScope: CoroutineScope? = null
    private var appPreferences: AppPreferences? = null
    private var dictionaryRepository: DictionaryRepository? = null
    private var geminiEtymologyService: GeminiEtymologyService? = null
    private var ankiDroidRepository: AnkiDroidRepository? = null

    private var nodeExtractor: NodeExtractor? = null
    private var floatingBallController: FloatingBallController? = null

    private var lookupSessionController: LookupSessionController? = null
    private var lookupOverlayContainer: FrameLayout? = null
    private var lookupOverlayComposeView: ComposeView? = null
    private var lookupOverlayLifecycleOwner: OverlayComposeLifecycleOwner? = null

    private val windowManager: WindowManager by lazy {
        getSystemService(WindowManager::class.java)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        _isRunning.value = true

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val prefs = AppPreferences(applicationContext)
        val dictRepo = DictionaryRepository(applicationContext)
        val aiService = GeminiEtymologyService(prefs)
        val ankiRepo = AnkiDroidRepository(applicationContext)

        val extractor = NodeExtractor(this)
        val ballController = FloatingBallController(
            service = this,
            nodeExtractor = extractor,
            onParagraphSelected = ::onParagraphSelected
        )

        val sessionController = LookupSessionController(
            context = this,
            scope = scope,
            appPreferences = prefs,
            dictionaryRepository = dictRepo,
            geminiEtymologyService = aiService,
            ankiDroidRepository = ankiRepo,
            onCloseRequested = ::dismissLookupSheetOverlay
        )

        serviceScope = scope
        appPreferences = prefs
        dictionaryRepository = dictRepo
        geminiEtymologyService = aiService
        ankiDroidRepository = ankiRepo
        nodeExtractor = extractor
        floatingBallController = ballController
        lookupSessionController = sessionController

        // 同步悬浮球初始配置并监听设置页实时变更
        val snapshot = prefs.readSnapshot()
        ballController.updateAppearance(
            sizeDp = snapshot.floatingBallSizeDp,
            idleAlpha = snapshot.floatingBallAlpha
        )
        ballController.show()

        scope.launch {
            prefs.settingsFlow.collect { updated ->
                floatingBallController?.updateAppearance(
                    sizeDp = updated.floatingBallSizeDp,
                    idleAlpha = updated.floatingBallAlpha
                )
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank() && pkg != packageName) {
            _lastActivePackage.value = pkg
        }
    }

    override fun onInterrupt() {
        floatingBallController?.dismissParagraphSelector()
        dismissLookupSheetOverlay()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanupResources()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanupResources()
        super.onDestroy()
    }

    /**
     * 段落选中统一入口：关闭段落列表、隐藏悬浮球，并拉起一体式悬浮制卡底栏（LookupBottomSheet）。
     */
    fun onParagraphSelected(paragraph: String) {
        val cleaned = paragraph.trim()
        if (cleaned.isEmpty()) return

        _latestSelectedParagraph.value = cleaned
        val controller = lookupSessionController ?: return
        controller.openParagraph(cleaned)
        showLookupSheetOverlay(controller)
    }

    private fun showLookupSheetOverlay(controller: LookupSessionController) {
        if (lookupOverlayContainer != null) return

        floatingBallController?.setBallVisible(false)

        val windowParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        val lifecycleOwner = OverlayComposeLifecycleOwner()
        val container = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK &&
                    event.action == KeyEvent.ACTION_UP
                ) {
                    dismissLookupSheetOverlay()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            isFocusableInTouchMode = true
        }

        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                val uiState by controller.uiState.collectAsStateWithLifecycle()
                QuickAnkiTheme {
                    LookupBottomSheet(
                        uiState = uiState,
                        onDismiss = ::dismissLookupSheetOverlay,
                        onSingleWordClick = controller::onSingleWordClick,
                        onToggleMultiSelectMode = controller::onToggleMultiSelectMode,
                        onMultiSelectIndicesChanged = controller::onMultiSelectIndicesChanged,
                        onApplyPhraseSuggestion = controller::onApplyPhraseSuggestion,
                        onSelectLemmaCandidate = controller::onSelectLemmaCandidate,
                        onQueryWordChange = controller::onQueryWordChange,
                        onSubmitQuery = controller::onSubmitQuery,
                        onPlayAudio = controller::onPlayAudio,
                        onToggleDefinition = controller::onToggleDefinition,
                        onToggleNoteExpanded = controller::onToggleNoteExpanded,
                        onUserNoteChange = controller::onUserNoteChange,
                        onGenerateAiNote = controller::onGenerateAiNote,
                        onAppendToExistingCard = controller::onAppendToExistingCard,
                        onEditExistingCardInAnki = controller::onEditExistingCardInAnki,
                        onWriteToAnki = controller::onWriteToAnki
                    )
                }
            }
        }

        container.addView(composeView)
        lifecycleOwner.attachToView(container)
        lifecycleOwner.activate()

        runCatching {
            windowManager.addView(container, windowParams)
            container.requestFocus()
            lookupOverlayContainer = container
            lookupOverlayComposeView = composeView
            lookupOverlayLifecycleOwner = lifecycleOwner
        }.onFailure {
            lifecycleOwner.detachFromView(container)
            lifecycleOwner.deactivateAndDestroy()
            floatingBallController?.setBallVisible(true)
        }
    }

    fun dismissLookupSheetOverlay() {
        dictionaryRepository?.stopAndReleasePlayer()

        val container = lookupOverlayContainer
        val composeView = lookupOverlayComposeView
        val lifecycleOwner = lookupOverlayLifecycleOwner

        lookupOverlayContainer = null
        lookupOverlayComposeView = null
        lookupOverlayLifecycleOwner = null

        if (container != null) {
            runCatching {
                composeView?.disposeComposition()
                windowManager.removeViewImmediate(container)
            }
            lifecycleOwner?.detachFromView(container)
            lifecycleOwner?.deactivateAndDestroy()
        }

        floatingBallController?.setBallVisible(true)
    }

    private fun cleanupResources() {
        _isRunning.value = false
        dismissLookupSheetOverlay()
        lookupSessionController?.release()
        lookupSessionController = null

        floatingBallController?.destroy()
        floatingBallController = null
        nodeExtractor = null

        dictionaryRepository?.stopAndReleasePlayer()
        dictionaryRepository = null
        geminiEtymologyService = null
        ankiDroidRepository = null

        appPreferences?.release()
        appPreferences = null

        serviceScope?.cancel()
        serviceScope = null
    }

    companion object {
        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _lastActivePackage = MutableStateFlow<String?>(null)
        val lastActivePackage: StateFlow<String?> = _lastActivePackage.asStateFlow()

        private val _latestSelectedParagraph = MutableStateFlow<String?>(null)
        val latestSelectedParagraph: StateFlow<String?> = _latestSelectedParagraph.asStateFlow()
    }
}
