package com.custom.quickanki.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.text.InputType
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlin.math.hypot

/**
 * 负责遍历当前可见无障碍窗口节点，过滤无关系统 UI、密码框与短文本，
 * 提供“坐标精准取段”与“全屏有效英文段落列表提取”两种能力。
 */
class NodeExtractor(
    private val service: AccessibilityService
) {

    private data class CandidateNode(
        val text: String,
        val bounds: Rect,
        val depth: Int
    ) {
        val area: Long
            get() = bounds.width().toLong() * bounds.height().toLong()
    }

    /**
     * 根据手指松手时的屏幕绝对坐标 (x, y)，匹配包含有效英文句子且面积最紧凑的文本节点。
     */
    fun extractParagraphAt(x: Int, y: Int): String? {
        val candidates = collectAllCandidates()
        if (candidates.isEmpty()) return null

        // 1. 优先命中坐标严格落在节点矩形内的候选，按面积从小到大、层级从深到浅排序
        val exactHits = candidates.filter { it.bounds.contains(x, y) }
        if (exactHits.isNotEmpty()) {
            return exactHits
                .sortedWith(
                    compareBy<CandidateNode> { it.area }
                        .thenByDescending { it.depth }
                        .thenByDescending { it.text.length }
                )
                .first()
                .text
        }

        // 2. 容错回退：若手指略微落在行间距或边缘留白处，匹配一定半径内最近的紧凑节点
        val hitSlopPx = (28f * service.resources.displayMetrics.density)
        val nearest = candidates
            .map { candidate -> candidate to distanceToRect(x, y, candidate.bounds) }
            .filter { (_, distance) -> distance <= hitSlopPx }
            .minWithOrNull(
                compareBy<Pair<CandidateNode, Float>> { it.second }
                    .thenBy { it.first.area }
                    .thenByDescending { it.first.depth }
            )

        return nearest?.first?.text
    }

    /**
     * 提取当前屏幕所有包含有效英文句子的段落，按阅读顺序排列并去重。
     */
    fun extractAllValidParagraphs(): List<String> {
        val candidates = collectAllCandidates()
        if (candidates.isEmpty()) return emptyList()

        // 按屏幕视觉阅读顺序（自上而下，行内自左而右）排序
        val ordered = candidates.sortedWith(
            compareBy<CandidateNode> { it.bounds.top / 24 }
                .thenBy { it.bounds.left }
                .thenBy { it.area }
        )

        val uniqueTexts = LinkedHashSet<String>()
        for (candidate in ordered) {
            uniqueTexts.add(candidate.text)
        }

        // 过滤明显由子节点拼接而成的冗余父容器文本（避免列表出现重复长块）
        val resultList = uniqueTexts.toList()
        return resultList.filter { text ->
            val coveredByShorterChildren = resultList.count { other ->
                other != text && other.length >= 16 && text.contains(other)
            }
            coveredByShorterChildren < 2
        }
    }

    private fun collectAllCandidates(): List<CandidateNode> {
        val roots = gatherTargetWindowRoots()
        if (roots.isEmpty()) return emptyList()

        val safeViewport = computeSafeViewportRect()
        val candidates = ArrayList<CandidateNode>(32)

        for (root in roots) {
            traverseNode(
                node = root,
                depth = 0,
                safeViewport = safeViewport,
                output = candidates
            )
        }
        return candidates
    }

    private fun gatherTargetWindowRoots(): List<AccessibilityNodeInfo> {
        val roots = ArrayList<AccessibilityNodeInfo>()
        val seenWindowIds = HashSet<Int>()

        val windows = runCatching { service.windows }.getOrNull().orEmpty()
        // 按窗口层级从高到低遍历，确保优先抓取前台应用内容
        val appWindows = windows
            .filter { window ->
                window.type == AccessibilityWindowInfo.TYPE_APPLICATION
            }
            .sortedByDescending { it.layer }

        for (window in appWindows) {
            val root = runCatching { window.root }.getOrNull() ?: continue
            val pkg = root.packageName?.toString().orEmpty()
            if (isExcludedPackage(pkg)) continue
            if (seenWindowIds.add(window.id)) {
                roots.add(root)
            }
        }

        // 兜底：若 windows 列表未能返回有效根节点，则回退使用 rootInActiveWindow
        if (roots.isEmpty()) {
            val activeRoot = runCatching { service.rootInActiveWindow }.getOrNull()
            if (activeRoot != null) {
                val pkg = activeRoot.packageName?.toString().orEmpty()
                if (!isExcludedPackage(pkg)) {
                    roots.add(activeRoot)
                }
            }
        }

        return roots
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo,
        depth: Int,
        safeViewport: Rect,
        output: MutableList<CandidateNode>
    ) {
        if (depth > MAX_TRAVERSAL_DEPTH) return
        if (!node.isVisibleToUser) return
        if (isPasswordNode(node)) return

        val pkg = node.packageName?.toString().orEmpty()
        if (isExcludedPackage(pkg)) return

        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (!rect.isEmpty && Rect.intersects(rect, safeViewport)) {
            val rawText = extractNodeText(node)
            if (rawText != null) {
                val cleaned = normalizeText(rawText)
                if (isValidEnglishParagraph(cleaned, node.className?.toString())) {
                    output.add(
                        CandidateNode(
                            text = cleaned,
                            bounds = Rect(rect),
                            depth = depth
                        )
                    )
                }
            }
        }

        val childCount = node.childCount
        for (i in 0 until childCount) {
            val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
            traverseNode(child, depth + 1, safeViewport, output)
        }
    }

    private fun extractNodeText(node: AccessibilityNodeInfo): String? {
        val directText = node.text?.toString()
        if (!directText.isNullOrBlank()) {
            return directText
        }
        // 仅在叶子节点尝试读取 contentDescription（适配部分 Compose / WebView 文本节点）
        if (node.childCount == 0) {
            val desc = node.contentDescription?.toString()
            if (!desc.isNullOrBlank()) {
                return desc
            }
        }
        return null
    }

    private fun isPasswordNode(node: AccessibilityNodeInfo): Boolean {
        if (node.isPassword) return true
        val inputType = node.inputType
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        if (inputClass == InputType.TYPE_CLASS_TEXT) {
            if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            ) {
                return true
            }
        } else if (inputClass == InputType.TYPE_CLASS_NUMBER &&
            variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        ) {
            return true
        }
        return false
    }

    private fun isExcludedPackage(packageName: String): Boolean {
        if (packageName.isEmpty()) return false
        if (packageName == service.packageName) return true
        return packageName == SYSTEM_UI_PACKAGE ||
            packageName.startsWith("com.android.launcher") ||
            packageName == "android"
    }

    private fun computeSafeViewportRect(): Rect {
        val windowManager = service.getSystemService(WindowManager::class.java)
        val metrics = windowManager.currentWindowMetrics
        val bounds = Rect(metrics.bounds)
        val systemBars = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars()
        )
        return Rect(
            bounds.left + systemBars.left,
            bounds.top + systemBars.top,
            (bounds.right - systemBars.right).coerceAtLeast(bounds.left),
            (bounds.bottom - systemBars.bottom).coerceAtLeast(bounds.top)
        )
    }

    private fun normalizeText(raw: String): String {
        return raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace('\u00A0', ' ')
            .lines()
            .joinToString("\n") { line ->
                line.trim().replace(MULTI_SPACE_REGEX, " ")
            }
            .replace(MULTI_NEWLINE_REGEX, "\n\n")
            .trim()
    }

    private fun isValidEnglishParagraph(text: String, className: String?): Boolean {
        if (text.length < MIN_TEXT_LENGTH) return false
        if (PURE_URL_REGEX.matches(text)) return false

        val words = ENGLISH_WORD_REGEX.findAll(text).map { it.value }.toList()
        if (words.size < MIN_ENGLISH_WORDS) return false

        // 至少包含一个长度 >= 2 的英文单词，避免 "A / B" 或 "1a 2b" 类碎片
        if (words.none { it.length >= 2 }) return false

        // 统计英文字母总数，过滤纯符号或几乎全数字的 UI 标签
        val letterCount = text.count { it in 'a'..'z' || it in 'A'..'Z' }
        if (letterCount < MIN_ENGLISH_LETTERS) return false

        // 对显式按钮/开关/标签控件提高词数门槛，过滤 "Sign in"、"Learn more" 等短按钮文本
        val isShortUiControl = className != null && (
            className.endsWith(".Button") ||
                className.endsWith(".ImageButton") ||
                className.endsWith(".Switch") ||
                className.endsWith(".ToggleButton") ||
                className.endsWith(".CheckBox") ||
                className.endsWith(".RadioButton") ||
                className.endsWith(".TabWidget")
            )
        if (isShortUiControl && words.size < MIN_WORDS_FOR_BUTTON_CONTROL) {
            return false
        }

        return true
    }

    private fun distanceToRect(x: Int, y: Int, rect: Rect): Float {
        val dx = when {
            x < rect.left -> (rect.left - x).toFloat()
            x > rect.right -> (x - rect.right).toFloat()
            else -> 0f
        }
        val dy = when {
            y < rect.top -> (rect.top - y).toFloat()
            y > rect.bottom -> (y - rect.bottom).toFloat()
            else -> 0f
        }
        return hypot(dx, dy)
    }

    companion object {
        private const val MAX_TRAVERSAL_DEPTH = 64
        private const val MIN_TEXT_LENGTH = 5
        private const val MIN_ENGLISH_WORDS = 2
        private const val MIN_ENGLISH_LETTERS = 5
        private const val MIN_WORDS_FOR_BUTTON_CONTROL = 4
        private const val SYSTEM_UI_PACKAGE = "com.android.systemui"

        private val ENGLISH_WORD_REGEX = Regex("\\b[A-Za-z]+(?:['’-][A-Za-z]+)*\\b")
        private val MULTI_SPACE_REGEX = Regex("[ \\t]+")
        private val MULTI_NEWLINE_REGEX = Regex("\\n{3,}")
        private val PURE_URL_REGEX = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)
    }
}
