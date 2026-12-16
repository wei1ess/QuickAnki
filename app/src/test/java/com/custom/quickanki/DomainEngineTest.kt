package com.custom.quickanki

import com.custom.quickanki.domain.card.SentenceHtmlFormatter
import com.custom.quickanki.domain.lemmatizer.EnglishLemmatizer
import com.custom.quickanki.domain.phrase.PhrasalVerbDetector
import com.custom.quickanki.domain.tokenizer.SentenceTokenizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainEngineTest {

    @Test
    fun `splitIntoSentences preserves abbreviations and splits correctly`() {
        val paragraph =
            "Dr. Smith visited the U.S. last week, e.g. New York and Boston. Did he enjoy it? Yes! Look at v1.2 now."
        val sentences = SentenceTokenizer.splitIntoSentences(paragraph)
        assertEquals(4, sentences.size)
        assertEquals("Dr. Smith visited the U.S. last week, e.g. New York and Boston.", sentences[0])
        assertEquals("Did he enjoy it?", sentences[1])
        assertEquals("Yes!", sentences[2])
        assertEquals("Look at v1.2 now.", sentences[3])
    }

    @Test
    fun `tokenize keeps compound words contractions and exact offsets`() {
        val sentence = "Well-known authors don't give up easily, right?"
        val tokens = SentenceTokenizer.tokenize(sentence)
        for (token in tokens) {
            assertEquals(token.rawText, sentence.substring(token.startOffset, token.endOffset))
        }
        assertEquals("well-known", tokens[0].cleanWord)
        assertTrue(tokens[0].isWord)
        assertEquals("don't", tokens[2].cleanWord)
        assertTrue(tokens[2].isWord)
        assertEquals(",", tokens[6].rawText)
        assertTrue(!tokens[6].isWord)
    }

    @Test
    fun `lemmatizer handles irregulars multi-sense words and suffix rules`() {
        assertEquals(listOf("see", "saw"), EnglishLemmatizer.lemmatize("saw"))
        assertTrue(EnglishLemmatizer.lemmatize("leaves").containsAll(listOf("leave", "leaf", "leaves")))
        assertEquals("go", EnglishLemmatizer.primaryLemma("went"))
        assertEquals("take", EnglishLemmatizer.primaryLemma("took"))
        assertEquals("write", EnglishLemmatizer.primaryLemma("written"))
        assertEquals("buy", EnglishLemmatizer.primaryLemma("bought"))
        assertEquals("study", EnglishLemmatizer.primaryLemma("studies"))
        assertEquals("stop", EnglishLemmatizer.primaryLemma("stopped"))
        assertEquals("run", EnglishLemmatizer.primaryLemma("running"))
        assertEquals("make", EnglishLemmatizer.primaryLemma("making"))
        assertEquals("child", EnglishLemmatizer.primaryLemma("children"))
    }

    @Test
    fun `phrasal verb detector finds separable phrases bidirectionally and builds query`() {
        val sentence = "I picked it up yesterday."
        val tokens = SentenceTokenizer.tokenize(sentence)

        val pickedIdx = tokens.first { it.cleanWord == "picked" }.index
        val upIdx = tokens.first { it.cleanWord == "up" }.index

        val fromVerb = PhrasalVerbDetector.detectSuggestedPhrase(tokens, pickedIdx)
        assertNotNull(fromVerb)
        assertEquals("pick up", fromVerb!!.canonicalPhrase)
        assertEquals(listOf(pickedIdx, upIdx), fromVerb.matchedTokenIndices)
        assertEquals("pick ... up", fromVerb.displayPreview)

        val fromParticle = PhrasalVerbDetector.detectSuggestedPhrase(tokens, upIdx)
        assertNotNull(fromParticle)
        assertEquals("pick up", fromParticle!!.canonicalPhrase)
        assertEquals(listOf(pickedIdx, upIdx), fromParticle.matchedTokenIndices)

        assertEquals("pick up", PhrasalVerbDetector.buildPhraseQuery(tokens, setOf(pickedIdx, upIdx)))

        val idiomSentence = "Never take his kindness for granted!"
        val idiomTokens = SentenceTokenizer.tokenize(idiomSentence)
        val takeIdx = idiomTokens.first { it.cleanWord == "take" }.index
        val idiom = PhrasalVerbDetector.detectSuggestedPhrase(idiomTokens, takeIdx)
        assertNotNull(idiom)
        assertEquals("take for granted", idiom!!.canonicalPhrase)
    }

    @Test
    fun `html formatter escapes special chars and bolds exact discontiguous targets`() {
        val sentence = "A & B <picked> it up yesterday."
        val tokens = SentenceTokenizer.tokenize(sentence)
        val pickedIdx = tokens.first { it.cleanWord == "picked" }.index
        val upIdx = tokens.first { it.cleanWord == "up" }.index

        val formatted = SentenceHtmlFormatter.formatWithBoldTargets(
            originalSentence = sentence,
            tokens = tokens,
            selectedIndices = setOf(pickedIdx, upIdx)
        )
        assertEquals("A &amp; B &lt;<b>picked</b>&gt; it <b>up</b> yesterday.", formatted)
    }
}
