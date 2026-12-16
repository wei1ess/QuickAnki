package com.custom.quickanki.domain.phrase

import com.custom.quickanki.domain.lemmatizer.EnglishLemmatizer
import com.custom.quickanki.domain.model.TextToken

/**
 * 自动滑动窗口探测到的短语建议结果。
 *
 * @property canonicalPhrase 还原后的标准词典查询短语（如 "pick up"、"take for granted"）
 * @property matchedTokenIndices 命中的原句 Token 索引集合（按原句升序排列，如 listOf(1, 3)）
 * @property displayPreview 用于胶囊提示的简明展示文本（可分离短语自动以 "..." 示意间隔，如 "pick ... up"）
 */
data class PhraseSuggestion(
    val canonicalPhrase: String,
    val matchedTokenIndices: List<Int>,
    val displayPreview: String
)

/**
 * 高频英语可分离动词短语与习语探测器：
 * 1. 内置 140+ 高频可分离短语与多词习语索引库；
 * 2. 支持单点任意组成词时，在前后 1~4 词滑动窗口内自动识别连续或断续短语；
 * 3. 支持将用户手动多选的不连续词块还原首词原型并拼接为标准查询词。
 */
object PhrasalVerbDetector {

    private data class PhraseEntry(
        val canonical: String,
        val parts: List<String>
    )

    private const val MAX_INTERVENING_WORDS = 4

    // 145+ 高频英语可分离动词短语与核心习语
    private val PHRASE_LIST: List<String> = listOf(
        // A - B
        "account for", "add up", "add up to", "agree with", "aim at", "allow for",
        "ask for", "back down", "back out", "back up", "bear in mind", "bear out",
        "blow out", "blow up", "break away", "break down", "break in", "break into",
        "break off", "break out", "break through", "break up", "bring about",
        "bring back", "bring down", "bring forward", "bring in", "bring out",
        "bring up", "brush up", "build up", "burn out", "burst out",
        // C - D
        "call back", "call for", "call in", "call off", "call on", "call out",
        "call up", "calm down", "care about", "care for", "carry away", "carry off",
        "carry on", "carry out", "carry over", "catch on", "catch up", "catch up with",
        "check in", "check out", "cheer up", "clean up", "clear away", "clear out",
        "clear up", "close down", "come about", "come across", "come along",
        "come apart", "come around", "come back", "come by", "come down with",
        "come forward", "come in", "come off", "come on", "come out", "come over",
        "come through", "come up", "come up against", "come up with", "count on",
        "cross out", "cut back", "cut back on", "cut down", "cut down on", "cut in",
        "cut off", "cut out", "deal with", "die down", "die out", "do away with",
        "do over", "do without", "drag on", "draw up", "dress up", "drop by",
        "drop in", "drop off", "drop out",
        // E - G
        "end up", "face up to", "fall apart", "fall back on", "fall behind",
        "fall for", "fall out", "fall through", "figure out", "fill in", "fill out",
        "fill up", "find out", "follow up", "get across", "get ahead", "get along",
        "get along with", "get around", "get away", "get away with", "get back",
        "get by", "get down to", "get into", "get off", "get on", "get out of",
        "get over", "get rid of", "get through", "get together", "get up",
        "get used to", "give away", "give back", "give in", "give off", "give out",
        "give up", "go ahead", "go along with", "go back", "go by", "go down",
        "go for", "go in for", "go off", "go on", "go out", "go over", "go through",
        "go up", "grow up",
        // H - L
        "hand down", "hand in", "hand out", "hand over", "hang around", "hang on",
        "hang out", "hang up", "head for", "hold back", "hold on", "hold out",
        "hold up", "keep away", "keep back", "keep in mind", "keep off", "keep on",
        "keep out", "keep up", "keep up with", "kick off", "knock down", "knock out",
        "lay off", "lay out", "lead to", "leave behind", "leave out", "let down",
        "let in", "let off", "let out", "line up", "live on", "live up to",
        "look after", "look ahead", "look back", "look down on", "look for",
        "look forward to", "look into", "look out", "look over", "look through",
        "look up", "look up to",
        // M - P
        "make for", "make out", "make sense", "make up", "make up for", "miss out",
        "mix up", "move in", "move on", "move out", "narrow down", "open up",
        "opt out", "pass away", "pass down", "pass on", "pass out", "pass over",
        "pay back", "pay off", "phase out", "pick on", "pick out", "pick up",
        "pile up", "play down", "point out", "pull back", "pull down", "pull in",
        "pull off", "pull out", "pull over", "pull through", "pull together",
        "put across", "put aside", "put away", "put back", "put down", "put forward",
        "put in", "put off", "put on", "put out", "put through", "put together",
        "put up", "put up with",
        // R - S
        "reach out", "read out", "rely on", "result in", "rip off", "rule out",
        "run across", "run after", "run away", "run down", "run into", "run out",
        "run out of", "run over", "see off", "see through", "see to", "sell out",
        "send back", "send out", "set aside", "set back", "set off", "set out",
        "set up", "settle down", "settle for", "show off", "show up", "shut down",
        "shut off", "shut up", "sign in", "sign off", "sign up", "sit back",
        "slow down", "sort out", "speak out", "speak up", "speed up", "split up",
        "stand by", "stand for", "stand out", "stand up", "stand up for",
        "stand up to", "start over", "stay away", "stay up", "step down", "step up",
        "stick out", "stick to", "stick with", "stir up", "sum up", "switch off",
        "switch on",
        // T - Z
        "take after", "take apart", "take away", "take back", "take care of",
        "take down", "take for granted", "take in", "take off", "take on",
        "take out", "take over", "take part in", "take place", "take up",
        "talk into", "talk out of", "talk over", "tear apart", "tear down",
        "tear up", "tell apart", "tell off", "think back", "think over",
        "think through", "think up", "throw away", "throw out", "throw up",
        "tidy up", "tie up", "tone down", "touch on", "track down", "try on",
        "try out", "tune in", "turn around", "turn away", "turn back", "turn down",
        "turn in", "turn into", "turn off", "turn on", "turn out", "turn over",
        "turn up", "use up", "wake up", "walk away", "walk out", "warm up",
        "watch out", "wear off", "wear out", "weigh in", "wind up", "wipe out",
        "work on", "work out", "wrap up", "write down", "write off", "zero in on"
    )

    private val PHRASE_ENTRIES: List<PhraseEntry> = PHRASE_LIST
        .distinct()
        .map { phrase -> PhraseEntry(canonical = phrase, parts = phrase.split(' ')) }

    // 按短语首词（通常为动词原型）建立索引，O(1) 定位候选短语
    private val ENTRIES_BY_HEAD: Map<String, List<PhraseEntry>> =
        PHRASE_ENTRIES.groupBy { it.parts.first() }

    // 按短语中任意非首词建立反向索引，确保点击介词/副词（如 up、granted）也能逆向探测
    private val ENTRIES_BY_TAIL_WORD: Map<String, List<PhraseEntry>> = buildMap<String, MutableList<PhraseEntry>> {
        for (entry in PHRASE_ENTRIES) {
            for (i in 1 until entry.parts.size) {
                getOrPut(entry.parts[i]) { ArrayList() }.add(entry)
            }
        }
    }

    private val CANONICAL_SET: Set<String> = PHRASE_ENTRIES.map { it.canonical }.toSet()

    private val CLAUSE_BOUNDARY_PUNCTUATION = setOf(".", "!", "?", ";", ":", "…", "...")

    /**
     * 当用户单点句子中某个单词时，在前后 1~4 词滑动窗口内探测是否构成可分离短语或习语。
     */
    fun detectSuggestedPhrase(
        tokens: List<TextToken>,
        clickedTokenIndex: Int
    ): PhraseSuggestion? {
        val clickedToken = tokens.firstOrNull { it.index == clickedTokenIndex }
        if (clickedToken == null || !clickedToken.isWord) return null

        val wordTokens = tokens.filter { it.isWord }
        val clickedWordPos = wordTokens.indexOfFirst { it.index == clickedTokenIndex }
        if (clickedWordPos < 0) return null

        val clickedLemmas = EnglishLemmatizer.lemmatize(clickedToken.cleanWord)
        val candidates = ArrayList<ScoredMatch>()

        // 1. 场景 A：点击的是短语首词（如 clicked "picked" in "picked it up"）
        for (lemma in clickedLemmas) {
            val entries = ENTRIES_BY_HEAD[lemma] ?: continue
            for (entry in entries) {
                matchPhraseStartingAt(
                    allTokens = tokens,
                    wordTokens = wordTokens,
                    headWordPos = clickedWordPos,
                    entry = entry
                )?.let { matchedWordPositions ->
                    candidates.add(ScoredMatch(entry, matchedWordPositions))
                }
            }
        }

        // 2. 场景 B：点击的是短语后续词（如 clicked "up" in "picked it up" 或 "granted" in "took it for granted"）
        val reverseEntries = ENTRIES_BY_TAIL_WORD[clickedToken.cleanWord].orEmpty()
        if (reverseEntries.isNotEmpty()) {
            // 向前最多回溯 (parts.size - 1) + MAX_INTERVENING_WORDS 个词寻找首词
            val maxLookback = MAX_INTERVENING_WORDS + 3
            val minHeadPos = (clickedWordPos - maxLookback).coerceAtLeast(0)

            for (headPos in minHeadPos until clickedWordPos) {
                val headToken = wordTokens[headPos]
                if (hasClauseBoundaryBetween(tokens, headToken.index, clickedToken.index)) continue

                val headLemmas = EnglishLemmatizer.lemmatize(headToken.cleanWord).toSet()
                for (entry in reverseEntries) {
                    if (entry.parts.first() !in headLemmas) continue
                    val matchedWordPositions = matchPhraseStartingAt(
                        allTokens = tokens,
                        wordTokens = wordTokens,
                        headWordPos = headPos,
                        entry = entry
                    ) ?: continue

                    if (clickedWordPos in matchedWordPositions) {
                        candidates.add(ScoredMatch(entry, matchedWordPositions))
                    }
                }
            }
        }

        if (candidates.isEmpty()) return null

        // 优选策略：优先更长的多词短语（如 come up with > come up），其次优先跨度更紧凑的匹配
        val best = candidates.minWithOrNull(
            compareByDescending<ScoredMatch> { it.entry.parts.size }
                .thenBy { it.span }
                .thenBy { it.firstWordPos }
        ) ?: return null

        val matchedTokenIndices = best.matchedWordPositions.map { pos -> wordTokens[pos].index }
        val displayPreview = buildDisplayPreview(best.entry, best.matchedWordPositions)

        return PhraseSuggestion(
            canonicalPhrase = best.entry.canonical,
            matchedTokenIndices = matchedTokenIndices,
            displayPreview = displayPreview
        )
    }

    /**
     * 将用户手动多选的一个或多个（可不连续）词块按原句顺序提取，
     * 对首词执行词形还原并智能对齐已知短语库后，拼接输出标准查询词。
     */
    fun buildPhraseQuery(
        tokens: List<TextToken>,
        selectedIndices: Set<Int>
    ): String {
        if (selectedIndices.isEmpty()) return ""

        val selectedWords = tokens
            .filter { it.isWord && it.index in selectedIndices }
            .sortedBy { it.index }

        if (selectedWords.isEmpty()) return ""

        val firstWord = selectedWords.first().cleanWord
        val firstLemmas = EnglishLemmatizer.lemmatize(firstWord)

        if (selectedWords.size == 1) {
            return firstLemmas.firstOrNull() ?: firstWord
        }

        val tailWords = selectedWords.drop(1).map { it.cleanWord }

        // 若首词某个候选原型与后续词能精准命中短语库，优先使用该原型（如 "left" + "out" -> "leave out"）
        for (lemma in firstLemmas) {
            val candidatePhrase = (listOf(lemma) + tailWords).joinToString(" ")
            if (candidatePhrase in CANONICAL_SET) {
                return candidatePhrase
            }
        }

        val primaryHead = firstLemmas.firstOrNull() ?: firstWord
        return (listOf(primaryHead) + tailWords).joinToString(" ")
    }

    private data class ScoredMatch(
        val entry: PhraseEntry,
        val matchedWordPositions: List<Int>
    ) {
        val firstWordPos: Int get() = matchedWordPositions.first()
        val span: Int get() = matchedWordPositions.last() - matchedWordPositions.first()
    }

    private fun matchPhraseStartingAt(
        allTokens: List<TextToken>,
        wordTokens: List<TextToken>,
        headWordPos: Int,
        entry: PhraseEntry
    ): List<Int>? {
        val matched = ArrayList<Int>(entry.parts.size)
        matched.add(headWordPos)

        var currentPos = headWordPos
        var remainingGapBudget = MAX_INTERVENING_WORDS

        for (partIdx in 1 until entry.parts.size) {
            val expectedWord = entry.parts[partIdx]
            // 紧随第 1 个词后允许最多插入 4 个宾语词（如 "picked the heavy box up" / "took his kindness for granted"）；
            // 后续固定介词组合（如 "for granted" / "up with" / "forward to"）要求紧邻或最多间隔 1 词
            val maxStepGap = if (partIdx == 1) {
                remainingGapBudget
            } else {
                minOf(1, remainingGapBudget)
            }

            var foundPos = -1
            val searchEnd = minOf(wordTokens.lastIndex, currentPos + 1 + maxStepGap)
            for (pos in (currentPos + 1)..searchEnd) {
                if (hasClauseBoundaryBetween(allTokens, wordTokens[currentPos].index, wordTokens[pos].index)) {
                    break
                }
                if (wordTokens[pos].cleanWord == expectedWord) {
                    foundPos = pos
                    break
                }
            }

            if (foundPos < 0) return null

            val usedGap = foundPos - currentPos - 1
            remainingGapBudget -= usedGap
            matched.add(foundPos)
            currentPos = foundPos
        }

        return matched
    }

    private fun hasClauseBoundaryBetween(
        allTokens: List<TextToken>,
        startTokenIndex: Int,
        endTokenIndex: Int
    ): Boolean {
        if (endTokenIndex <= startTokenIndex + 1) return false
        for (token in allTokens) {
            if (token.index <= startTokenIndex) continue
            if (token.index >= endTokenIndex) break
            if (!token.isWord && token.rawText in CLAUSE_BOUNDARY_PUNCTUATION) {
                return true
            }
        }
        return false
    }

    private fun buildDisplayPreview(
        entry: PhraseEntry,
        matchedWordPositions: List<Int>
    ): String {
        val builder = StringBuilder()
        for (i in entry.parts.indices) {
            if (i > 0) {
                val gap = matchedWordPositions[i] - matchedWordPositions[i - 1] - 1
                if (gap > 0) {
                    builder.append(" ... ")
                } else {
                    builder.append(' ')
                }
            }
            builder.append(entry.parts[i])
        }
        return builder.toString()
    }
}
