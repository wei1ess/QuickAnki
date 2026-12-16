package com.custom.quickanki.overlay

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.custom.quickanki.R
import com.custom.quickanki.accessibility.NodeExtractor
import com.custom.quickanki.ui.theme.QuickAnkiTheme
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 基于 TYPE_ACCESSIBILITY_OVERLAY 管理全局半透明悬浮球与段落选择浮层：
 * 1. 拖拽松手：记录松手坐标，临时隐藏悬浮球后抓取落点英文段落，再自动吸边。
 * 2. 短按点击：扫描全屏有效英文段落，弹出极简 Material 3 Compose 列表供用户点选。
 */
class FloatingBallController(
    private val service: AccessibilityService,
    private val nodeExtractor: NodeExtractor,
    private val onParagraphSelected: (String) -> Unit
) {

    private val windowManager: WindowManager =
        service.getSystemService(WindowManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val touchSlop = ViewConfiguration.get(service).scaledTouchSlop
    private val density = service.resources.displayMetrics.density

    private var ballContainer: FrameLayout? = null
    private var ballComposeView: ComposeView? = null
    private var ballLayoutParams: WindowManager.LayoutParams? = null
    private var ballLifecycleOwner: OverlayComposeLifecycleOwner? = null

    private var selectorContainer: FrameLayout? = null
    private var selectorComposeView: ComposeView? = null
    private var selectorLifecycleOwner: OverlayComposeLifecycleOwner? = null

    private var snapAnimator: ValueAnimator? = null
    private var pendingDropTask: Runnable? = null

    private val isDraggingState = mutableStateOf(false)
    private val isDockedRightState = mutableStateOf(true)
    private val ballSizeDpState = mutableStateOf(44f)
    private val ballIdleAlphaState = mutableStateOf(0.72f)
    private val selectorParagraphsState = mutableStateOf<List<String>>(emptyList())

    private var isShown = false

    fun updateAppearance(sizeDp: Float, idleAlpha: Float) {
        val clampedSize = sizeDp.coerceIn(36f, 60f)
        val clampedAlpha = idleAlpha.coerceIn(0.35f, 1.0f)
        ballSizeDpState.value = clampedSize
        ballIdleAlphaState.value = clampedAlpha

        val container = ballContainer ?: return
        val params = ballLayoutParams ?: return
        val touchSizeDp = maxOf(BALL_TOUCH_SIZE_DP, clampedSize + 8f)
        val touchSizePx = (touchSizeDp * density).roundToInt()
        if (params.width != touchSizePx || params.height != touchSizePx) {
            params.width = touchSizePx
            params.height = touchSizePx
            safeUpdateBallLayout(container, params)
            animateSnapToEdge()
        }
    }

    fun show() {
        if (isShown) return
        val (screenWidth, screenHeight) = getScreenSizePx()
        val touchSizeDp = maxOf(BALL_TOUCH_SIZE_DP, ballSizeDpState.value + 8f)
        val ballSizePx = (touchSizeDp * density).roundToInt()
        val edgeMarginPx = (EDGE_MARGIN_DP * density).roundToInt()

        val windowParams = WindowManager.LayoutParams(
            ballSizePx,
            ballSizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenWidth - ballSizePx - edgeMarginPx
            y = (screenHeight * 0.42f).roundToInt()
        }

        val lifecycleOwner = OverlayComposeLifecycleOwner()
        val container = FrameLayout(service).apply {
            layoutParams = FrameLayout.LayoutParams(ballSizePx, ballSizePx)
        }

        val composeView = ComposeView(service).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                QuickAnkiTheme {
                    FloatingBallContent(
                        isDragging = isDraggingState.value,
                        isDockedRight = isDockedRightState.value,
                        ballSizeDp = ballSizeDpState.value,
                        idleAlpha = ballIdleAlphaState.value
                    )
                }
            }
        }

        container.addView(composeView)
        lifecycleOwner.attachToView(container)
        lifecycleOwner.activate()

        attachTouchHandler(container, windowParams)

        runCatching {
            windowManager.addView(container, windowParams)
            ballContainer = container
            ballComposeView = composeView
            ballLayoutParams = windowParams
            ballLifecycleOwner = lifecycleOwner
            isShown = true
        }.onFailure {
            lifecycleOwner.detachFromView(container)
            lifecycleOwner.deactivateAndDestroy()
        }
    }

    fun setBallVisible(visible: Boolean) {
        ballContainer?.visibility = if (visible) View.VISIBLE else View.INVISIBLE
    }

    fun dismissParagraphSelector() {
        val container = selectorContainer ?: return
        val composeView = selectorComposeView
        val lifecycleOwner = selectorLifecycleOwner

        selectorContainer = null
        selectorComposeView = null
        selectorLifecycleOwner = null

        runCatching {
            composeView?.disposeComposition()
            windowManager.removeViewImmediate(container)
        }
        lifecycleOwner?.detachFromView(container)
        lifecycleOwner?.deactivateAndDestroy()

        setBallVisible(true)
    }

    fun destroy() {
        pendingDropTask?.let { mainHandler.removeCallbacks(it) }
        pendingDropTask = null

        snapAnimator?.cancel()
        snapAnimator = null

        dismissParagraphSelector()

        val container = ballContainer
        val composeView = ballComposeView
        val lifecycleOwner = ballLifecycleOwner

        ballContainer = null
        ballComposeView = null
        ballLayoutParams = null
        ballLifecycleOwner = null
        isShown = false

        if (container != null) {
            runCatching {
                composeView?.disposeComposition()
                windowManager.removeViewImmediate(container)
            }
            lifecycleOwner?.detachFromView(container)
        }
        lifecycleOwner?.deactivateAndDestroy()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachTouchHandler(
        container: FrameLayout,
        params: WindowManager.LayoutParams
    ) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var movedBeyondSlop = false

        container.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    movedBeyondSlop = false
                    isDraggingState.value = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!movedBeyondSlop && hypot(dx, dy) > touchSlop) {
                        movedBeyondSlop = true
                        isDraggingState.value = true
                    }
                    if (movedBeyondSlop) {
                        val (screenWidth, screenHeight) = getScreenSizePx()
                        val safeTop = getStatusBarHeightPx()
                        val safeBottom = getNavigationBarHeightPx()
                        val maxX = (screenWidth - params.width).coerceAtLeast(0)
                        val maxY = (screenHeight - safeBottom - params.height)
                            .coerceAtLeast(safeTop)

                        params.x = (startX + dx).roundToInt().coerceIn(0, maxX)
                        params.y = (startY + dy).roundToInt().coerceIn(safeTop, maxY)
                        safeUpdateBallLayout(container, params)
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    val wasDragging = movedBeyondSlop
                    isDraggingState.value = false
                    if (wasDragging) {
                        handleDragDropExtraction(
                            dropX = event.rawX.roundToInt(),
                            dropY = event.rawY.roundToInt()
                        )
                    } else {
                        handleClickExtraction()
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    isDraggingState.value = false
                    animateSnapToEdge()
                    true
                }

                else -> false
            }
        }
    }

    private fun handleDragDropExtraction(dropX: Int, dropY: Int) {
        pendingDropTask?.let { mainHandler.removeCallbacks(it) }
        // 临时隐藏悬浮球，确保落点下方无障碍节点抓取不受自身浮层干扰
        setBallVisible(false)

        val task = Runnable {
            pendingDropTask = null
            val paragraph = nodeExtractor.extractParagraphAt(dropX, dropY)
            setBallVisible(true)
            animateSnapToEdge()

            if (!paragraph.isNullOrBlank()) {
                onParagraphSelected(paragraph)
            } else {
                Toast.makeText(
                    service,
                    R.string.drag_extract_empty_toast,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        pendingDropTask = task
        mainHandler.postDelayed(task, DROP_EXTRACT_DELAY_MS)
    }

    private fun handleClickExtraction() {
        setBallVisible(false)
        val paragraphs = nodeExtractor.extractAllValidParagraphs()
        selectorParagraphsState.value = paragraphs
        showParagraphSelectorOverlay()
    }

    private fun showParagraphSelectorOverlay() {
        if (selectorContainer != null) return

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }

        val lifecycleOwner = OverlayComposeLifecycleOwner()
        val container = object : FrameLayout(service) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK &&
                    event.action == KeyEvent.ACTION_UP
                ) {
                    dismissParagraphSelector()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            isFocusableInTouchMode = true
        }

        val composeView = ComposeView(service).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                QuickAnkiTheme {
                    ParagraphSelectorOverlay(
                        paragraphs = selectorParagraphsState.value,
                        onSelectParagraph = { selected ->
                            dismissParagraphSelector()
                            onParagraphSelected(selected)
                        },
                        onRescan = {
                            rescanFromSelector()
                        },
                        onDismiss = {
                            dismissParagraphSelector()
                        }
                    )
                }
            }
        }

        container.addView(composeView)
        lifecycleOwner.attachToView(container)
        lifecycleOwner.activate()

        runCatching {
            windowManager.addView(container, layoutParams)
            container.requestFocus()
            selectorContainer = container
            selectorComposeView = composeView
            selectorLifecycleOwner = lifecycleOwner
        }.onFailure {
            lifecycleOwner.detachFromView(container)
            lifecycleOwner.deactivateAndDestroy()
            setBallVisible(true)
        }
    }

    private fun rescanFromSelector() {
        selectorContainer?.visibility = View.INVISIBLE
        mainHandler.postDelayed(
            {
                if (selectorContainer == null) return@postDelayed
                selectorParagraphsState.value = nodeExtractor.extractAllValidParagraphs()
                selectorContainer?.visibility = View.VISIBLE
            },
            DROP_EXTRACT_DELAY_MS
        )
    }

    private fun animateSnapToEdge() {
        val container = ballContainer ?: return
        val params = ballLayoutParams ?: return
        val (screenWidth, _) = getScreenSizePx()
        val edgeMarginPx = (EDGE_MARGIN_DP * density).roundToInt()

        val startX = params.x
        val centerX = startX + params.width / 2
        val snapToRight = centerX >= screenWidth / 2
        isDockedRightState.value = snapToRight

        val targetX = if (snapToRight) {
            (screenWidth - params.width - edgeMarginPx).coerceAtLeast(0)
        } else {
            edgeMarginPx
        }

        if (startX == targetX) return

        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofInt(startX, targetX).apply {
            duration = SNAP_ANIMATION_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                val animatedX = animator.animatedValue as Int
                params.x = animatedX
                safeUpdateBallLayout(container, params)
            }
            start()
        }
    }

    private fun safeUpdateBallLayout(
        container: View,
        params: WindowManager.LayoutParams
    ) {
        if (!container.isAttachedToWindow) return
        runCatching {
            windowManager.updateViewLayout(container, params)
        }
    }

    private fun getScreenSizePx(): Pair<Int, Int> {
        val bounds = windowManager.currentWindowMetrics.bounds
        return bounds.width() to bounds.height()
    }

    private fun getStatusBarHeightPx(): Int {
        return windowManager.currentWindowMetrics.windowInsets
            .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
    }

    private fun getNavigationBarHeightPx(): Int {
        return windowManager.currentWindowMetrics.windowInsets
            .getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
    }

    companion object {
        private const val BALL_TOUCH_SIZE_DP = 52f
        private const val EDGE_MARGIN_DP = 6f
        private const val SNAP_ANIMATION_DURATION_MS = 220L
        private const val DROP_EXTRACT_DELAY_MS = 60L
    }
}

@Composable
private fun FloatingBallContent(
    isDragging: Boolean,
    isDockedRight: Boolean,
    ballSizeDp: Float,
    idleAlpha: Float
) {
    val scale by animateFloatAsState(
        targetValue = if (isDragging) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "floating_ball_scale"
    )
    val ballAlpha by animateFloatAsState(
        targetValue = if (isDragging) 0.96f else idleAlpha,
        label = "floating_ball_alpha"
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryAccent = MaterialTheme.colorScheme.secondary
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("floating_ball_root"),
        contentAlignment = if (isDragging) {
            Alignment.Center
        } else if (isDockedRight) {
            Alignment.CenterEnd
        } else {
            Alignment.CenterStart
        }
    ) {
        Surface(
            modifier = Modifier
                .size(ballSizeDp.dp)
                .scale(scale)
                .alpha(ballAlpha),
            shape = CircleShape,
            color = Color.Transparent,
            shadowElevation = if (isDragging) 10.dp else 4.dp,
            border = BorderStroke(
                width = if (isDragging) 2.dp else 1.25.dp,
                color = if (isDragging) {
                    tertiaryAccent
                } else {
                    onPrimaryColor.copy(alpha = 0.55f)
                }
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                primaryColor,
                                primaryColor.copy(alpha = 0.85f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isDragging) Icons.Filled.GpsFixed else Icons.Filled.Bolt,
                    contentDescription = stringResource(id = R.string.floating_ball_cd),
                    tint = if (isDragging) tertiaryAccent else onPrimaryColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun ParagraphSelectorOverlay(
    paragraphs: List<String>,
    onSelectParagraph: (String) -> Unit,
    onRescan: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .statusBarsPadding()
            .testTag("paragraph_selector_scrim"),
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
                .testTag("paragraph_selector_sheet"),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(top = 12.dp, bottom = 16.dp)
            ) {
                // 顶部拖动手柄装饰条
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(width = 36.dp, height = 4.dp)
                        .background(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape
                        )
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 标题栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(id = R.string.paragraph_picker_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (paragraphs.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Badge(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ) {
                                    Text(text = paragraphs.size.toString())
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(id = R.string.paragraph_picker_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = onRescan,
                        modifier = Modifier.testTag("paragraph_picker_rescan_icon_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(id = R.string.paragraph_picker_rescan),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("paragraph_picker_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(id = R.string.paragraph_picker_close_cd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (paragraphs.isEmpty()) {
                    EmptyParagraphState(onRescan = onRescan)
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .testTag("paragraph_picker_list"),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(
                            items = paragraphs,
                            key = { index, item -> "$index-${item.hashCode()}" }
                        ) { index, paragraph ->
                            ParagraphCandidateCard(
                                index = index + 1,
                                text = paragraph,
                                onClick = { onSelectParagraph(paragraph) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParagraphCandidateCard(
    index: Int,
    text: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("paragraph_item_$index"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.padding(top = 2.dp)
            ) {
                Text(
                    text = index.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun EmptyParagraphState(
    onRescan: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Outlined.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            modifier = Modifier.size(44.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(id = R.string.paragraph_picker_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(id = R.string.paragraph_picker_empty_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onRescan,
            modifier = Modifier.testTag("paragraph_picker_rescan_button")
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = stringResource(id = R.string.paragraph_picker_rescan))
        }
    }
}
