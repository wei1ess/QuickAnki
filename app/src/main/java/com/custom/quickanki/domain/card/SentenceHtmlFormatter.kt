package com.custom.quickanki.domain.card

import com.custom.quickanki.domain.model.TextToken

/**
 * 原句 HTML 格式化器：
 * 依据 Token 的精确字符偏移量，安全转义非标签特殊字符并仅对选中词块包裹 <b>...</b> 标签，
 * 确保未选中的中间词、空格与标点保持 100% 原始格式。
 */
object SentenceHtmlFormatter {

    /**
     * 将原句格式化为带 <b>...</b> 加粗标记的安全 HTML 字符串。
     *
     * 示例：
     * - originalSentence = "I picked it up yesterday."
     * - selectedIndices = setOf(1, 3) ("picked", "up")
     * - 返回："I <b>picked</b> it <b>up</b> yesterday."
     */
    fun formatWithBoldTargets(
        originalSentence: String,
        tokens: List<TextToken>,
        selectedIndices: Set<Int>
    ): String {
        if (originalSentence.isEmpty()) return ""
        if (selectedIndices.isEmpty()) return escapeHtml(originalSentence)

        val validTargets = tokens
            .filter { token ->
                token.index in selectedIndices &&
                    token.isWord &&
                    token.startOffset >= 0 &&
                    token.endOffset <= originalSentence.length &&
                    token.startOffset < token.endOffset
            }
            .sortedBy { it.startOffset }

        if (validTargets.isEmpty()) return escapeHtml(originalSentence)

        val result = StringBuilder(originalSentence.length + validTargets.size * 7)
        var cursor = 0

        for (target in validTargets) {
            // 防御性跳过可能重叠的异常区间
            if (target.startOffset < cursor) continue

            if (target.startOffset > cursor) {
                val plainSegment = originalSentence.substring(cursor, target.startOffset)
                result.append(escapeHtml(plainSegment))
            }

            val boldSegment = originalSentence.substring(target.startOffset, target.endOffset)
            result.append("<b>")
            result.append(escapeHtml(boldSegment))
            result.append("</b>")

            cursor = target.endOffset
        }

        if (cursor < originalSentence.length) {
            result.append(escapeHtml(originalSentence.substring(cursor)))
        }

        return result.toString()
    }

    /**
     * 对普通文本进行 HTML 实体转义（仅转义 &, <, >，保留自然标点与引号可读性）。
     */
    fun escapeHtml(text: String): String {
        if (text.isEmpty()) return ""
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
