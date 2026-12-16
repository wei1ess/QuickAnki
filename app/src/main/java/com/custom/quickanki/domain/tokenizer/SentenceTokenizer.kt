package com.custom.quickanki.domain.tokenizer

import com.custom.quickanki.domain.model.TextToken
import java.util.Locale

/**
 * 英文分句与偏移量无损分词器：
 * 1. 智能排除常见缩写与小数点后按英文句末标点切分长段落；
 * 2. 拆分单词（含连字符复合词、缩略词）与独立标点，并精确保留原句 startOffset / endOffset。
 */
object SentenceTokenizer {

    private val COMMON_ABBREVIATIONS = setOf(
        // 称谓与职衔
        "mr", "mrs", "ms", "miss", "dr", "prof", "sr", "jr", "st", "rev",
        "gen", "col", "capt", "lt", "sgt", "gov", "sen", "rep", "pres", "hon",
        // 拉丁语、学术与商务缩写
        "e.g", "i.e", "etc", "vs", "fig", "no", "nos", "vol", "vols", "pp",
        "ed", "eds", "al", "inc", "ltd", "corp", "co", "dept", "est", "approx",
        "misc", "tel", "ext", "ref", "p.s", "a.m", "p.m", "cf", "viz", "op",
        // 月份与星期
        "jan", "feb", "mar", "apr", "jun", "jul", "aug", "sep", "sept",
        "oct", "nov", "dec", "mon", "tue", "tues", "wed", "thu", "thur", "thurs",
        "fri", "sat", "sun",
        // 国家与学位常见缩略
        "u.s", "u.s.a", "u.k", "u.n", "e.u", "ph.d", "m.d", "b.a", "m.a",
        "b.s", "m.s", "b.c", "a.d", "d.c"
    )

    // 匹配顺序：
    // 1. 英文单词（支持内部连字符 well-known 与撇号 don't / it's / o'clock）
    // 2. 数字（含小数或千分位如 3.14 / 1,000）
    // 3. 省略号或双破折号
    // 4. 单个非空白标点或符号
    private val TOKEN_REGEX = Regex(
        """([A-Za-z]+(?:['’\-][A-Za-z]+)*)|(\d+(?:[.,]\d+)*)|(\.{3}|…|--|—)|([^\sA-Za-z0-9])"""
    )

    private val DOTTED_ACRONYM_REGEX = Regex("""^(?:[A-Za-z]\.)+[A-Za-z]$""")

    /**
     * 将长段落按英文句末标点智能切分为独立句子列表。
     */
    fun splitIntoSentences(paragraph: String): List<String> {
        val normalized = paragraph
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
        if (normalized.isEmpty()) return emptyList()

        val sentences = ArrayList<String>()
        val lines = normalized.split('\n')

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            splitSingleLine(line, sentences)
        }

        return sentences
    }

    /**
     * 将单个句子拆分为单词块与标点块，严格保留原句字符起止偏移量。
     */
    fun tokenize(sentence: String): List<TextToken> {
        if (sentence.isEmpty()) return emptyList()

        val tokens = ArrayList<TextToken>()
        var tokenIndex = 0

        for (match in TOKEN_REGEX.findAll(sentence)) {
            val rawText = match.value
            val startOffset = match.range.first
            val endOffset = match.range.last + 1
            val isWord = match.groups[1] != null
            val cleanWord = if (isWord) {
                rawText.replace('’', '\'').lowercase(Locale.ROOT)
            } else {
                ""
            }

            tokens.add(
                TextToken(
                    index = tokenIndex++,
                    rawText = rawText,
                    cleanWord = cleanWord,
                    isWord = isWord,
                    startOffset = startOffset,
                    endOffset = endOffset
                )
            )
        }

        return tokens
    }

    private fun splitSingleLine(line: String, output: MutableList<String>) {
        val length = line.length
        var sentenceStart = 0
        var i = 0

        while (i < length) {
            val ch = line[i]
            if (ch == '.' || ch == '!' || ch == '?') {
                // 合并连续句末标点（如 "..."、"!!"、"?!"）
                var endIdx = i
                while (endIdx + 1 < length &&
                    (line[endIdx + 1] == '.' || line[endIdx + 1] == '!' || line[endIdx + 1] == '?')
                ) {
                    endIdx++
                }

                // 若仅为单个句点，需要检查小数点、域名、缩写等不应切分的场景
                val isSinglePeriod = ch == '.' && endIdx == i
                if (isSinglePeriod && isNonSentenceBoundaryPeriod(line, i)) {
                    i++
                    continue
                }

                // 吸收紧随句末标点后的闭合引号或右括号（如 He said "Run!"）
                var closingIdx = endIdx
                while (closingIdx + 1 < length && isClosingQuoteOrBracket(line[closingIdx + 1])) {
                    closingIdx++
                }

                val isAtEnd = closingIdx + 1 >= length
                val nextIsWhitespace = !isAtEnd && line[closingIdx + 1].isWhitespace()

                if (isAtEnd || nextIsWhitespace) {
                    val candidate = line.substring(sentenceStart, closingIdx + 1).trim()
                    if (candidate.isNotEmpty()) {
                        output.add(candidate)
                    }
                    var nextStart = closingIdx + 1
                    while (nextStart < length && line[nextStart].isWhitespace()) {
                        nextStart++
                    }
                    sentenceStart = nextStart
                    i = nextStart
                    continue
                }
            }
            i++
        }

        if (sentenceStart < length) {
            val tail = line.substring(sentenceStart).trim()
            if (tail.isNotEmpty()) {
                output.add(tail)
            }
        }
    }

    private fun isNonSentenceBoundaryPeriod(line: String, dotIndex: Int): Boolean {
        val prevChar = line.getOrNull(dotIndex - 1)
        val nextChar = line.getOrNull(dotIndex + 1)

        // 1. 小数点（如 3.14）或域名/文件名（如 google.com、v1.1.0）
        if (nextChar != null && !nextChar.isWhitespace() && !isClosingQuoteOrBracket(nextChar)) {
            return true
        }
        if (prevChar != null && prevChar.isDigit() && nextChar != null && nextChar.isDigit()) {
            return true
        }

        // 2. 提取句点前的完整词元（包含内部句点如 e.g / U.S / Ph.D）
        var wordStart = dotIndex - 1
        while (wordStart >= 0 && (line[wordStart].isLetter() || line[wordStart] == '.')) {
            wordStart--
        }
        val tokenBeforeDot = line.substring(wordStart + 1, dotIndex)
        if (tokenBeforeDot.isEmpty()) return false

        val normalized = tokenBeforeDot.lowercase(Locale.ROOT).trimStart('.')

        // 匹配常见缩写词典（如 Mr., Dr., e.g., i.e., etc., U.S.）
        if (normalized in COMMON_ABBREVIATIONS) {
            return shouldKeepAbbreviationJoined(line, dotIndex, normalized)
        }

        // 匹配形如 U.S. / A.B. / J.K. 的点分缩写
        if (DOTTED_ACRONYM_REGEX.matches(tokenBeforeDot)) {
            return shouldKeepAbbreviationJoined(line, dotIndex, normalized)
        }

        // 单字母姓名缩写（如 J. Smith 或 John F. Kennedy）
        if (tokenBeforeDot.length == 1 && tokenBeforeDot[0].isUpperCase()) {
            val nextNonSpace = findNextNonWhitespaceChar(line, dotIndex + 1)
            if (nextNonSpace != null && nextNonSpace.isUpperCase()) {
                return true
            }
        }

        return false
    }

    private fun shouldKeepAbbreviationJoined(
        line: String,
        dotIndex: Int,
        normalizedAbbr: String
    ): Boolean {
        // 称谓词与 e.g. / i.e. / vs. / no. / fig. 等几乎不会作为句末结束符
        val neverEndsSentence = normalizedAbbr in setOf(
            "mr", "mrs", "ms", "miss", "dr", "prof", "st", "rev", "gen", "col",
            "capt", "lt", "sgt", "gov", "sen", "rep", "pres", "e.g", "i.e",
            "vs", "fig", "no", "nos", "vol", "pp", "approx", "dept", "tel", "ext", "ref"
        )
        if (neverEndsSentence) return true

        // 对于 U.S. / etc. / Ph.D. 等可能位于句末的缩写，若后面紧跟小写字母或逗号/数字则不切分；
        // 若位于行尾，则允许作为句尾结束。
        val nextNonSpace = findNextNonWhitespaceChar(line, dotIndex + 1) ?: return false
        if (nextNonSpace.isLowerCase() || nextNonSpace.isDigit() || nextNonSpace == ',' || nextNonSpace == ';') {
            return true
        }
        // U.S. / U.K. 后面经常接专有名词（如 "The U.S. Government announced..."）
        if (normalizedAbbr in setOf("u.s", "u.s.a", "u.k", "u.n", "e.u")) {
            return true
        }
        return false
    }

    private fun findNextNonWhitespaceChar(text: String, startIndex: Int): Char? {
        var idx = startIndex
        while (idx < text.length) {
            val c = text[idx]
            if (!c.isWhitespace()) return c
            idx++
        }
        return null
    }

    private fun isClosingQuoteOrBracket(ch: Char): Boolean {
        return ch == '"' || ch == '\'' || ch == '”' || ch == '’' || ch == ')' || ch == ']' || ch == '»'
    }
}
