package com.custom.quickanki.domain.lemmatizer

import java.util.Locale

/**
 * 轻量级本地英文词形还原器（零第三方重型 NLP 依赖）。
 * 结合 160+ 核心不规则动词/名词/形容词映射表与词尾规则还原，
 * 返回去重候选原型列表并保留原始词兜底，避免一词多义误判。
 */
object EnglishLemmatizer {

    private val VOWELS = setOf('a', 'e', 'i', 'o', 'u')

    // 常见不规则动词（过去式 / 过去分词 / 特殊第三人称单数 / 特殊现在分词）
    private val IRREGULAR_VERBS: Map<String, List<String>> = mapOf(
        "am" to listOf("be"),
        "is" to listOf("be"),
        "are" to listOf("be"),
        "was" to listOf("be"),
        "were" to listOf("be"),
        "been" to listOf("be"),
        "being" to listOf("be"),
        "arose" to listOf("arise"),
        "arisen" to listOf("arise"),
        "awoke" to listOf("awake"),
        "awoken" to listOf("awake"),
        "bore" to listOf("bear", "bore"),
        "borne" to listOf("bear"),
        "born" to listOf("bear", "born"),
        "beaten" to listOf("beat"),
        "became" to listOf("become"),
        "began" to listOf("begin"),
        "begun" to listOf("begin"),
        "bent" to listOf("bend"),
        "bet" to listOf("bet"),
        "bound" to listOf("bind", "bound"),
        "bit" to listOf("bite", "bit"),
        "bitten" to listOf("bite"),
        "bled" to listOf("bleed"),
        "blew" to listOf("blow"),
        "blown" to listOf("blow"),
        "broke" to listOf("break", "broke"),
        "broken" to listOf("break"),
        "bred" to listOf("breed"),
        "brought" to listOf("bring"),
        "built" to listOf("build"),
        "burnt" to listOf("burn"),
        "bought" to listOf("buy"),
        "caught" to listOf("catch"),
        "chose" to listOf("choose"),
        "chosen" to listOf("choose"),
        "clung" to listOf("cling"),
        "came" to listOf("come"),
        "crept" to listOf("creep"),
        "dealt" to listOf("deal"),
        "dug" to listOf("dig"),
        "does" to listOf("do"),
        "did" to listOf("do"),
        "done" to listOf("do"),
        "drew" to listOf("draw"),
        "drawn" to listOf("draw"),
        "dreamt" to listOf("dream"),
        "drank" to listOf("drink"),
        "drunk" to listOf("drink", "drunk"),
        "drove" to listOf("drive"),
        "driven" to listOf("drive"),
        "ate" to listOf("eat"),
        "eaten" to listOf("eat"),
        "fell" to listOf("fall", "fell"),
        "fallen" to listOf("fall"),
        "fed" to listOf("feed"),
        "felt" to listOf("feel", "felt"),
        "fought" to listOf("fight"),
        "found" to listOf("find", "found"),
        "fled" to listOf("flee"),
        "flung" to listOf("fling"),
        "flew" to listOf("fly"),
        "flown" to listOf("fly"),
        "forbade" to listOf("forbid"),
        "forbidden" to listOf("forbid"),
        "forgot" to listOf("forget"),
        "forgotten" to listOf("forget"),
        "forgave" to listOf("forgive"),
        "forgiven" to listOf("forgive"),
        "froze" to listOf("freeze"),
        "frozen" to listOf("freeze"),
        "got" to listOf("get"),
        "gotten" to listOf("get"),
        "gave" to listOf("give"),
        "given" to listOf("give"),
        "goes" to listOf("go"),
        "went" to listOf("go"),
        "gone" to listOf("go"),
        "ground" to listOf("grind", "ground"),
        "grew" to listOf("grow"),
        "grown" to listOf("grow"),
        "hung" to listOf("hang"),
        "has" to listOf("have"),
        "had" to listOf("have"),
        "heard" to listOf("hear"),
        "hid" to listOf("hide"),
        "hidden" to listOf("hide"),
        "held" to listOf("hold"),
        "kept" to listOf("keep"),
        "knelt" to listOf("kneel"),
        "knew" to listOf("know"),
        "known" to listOf("know"),
        "laid" to listOf("lay"),
        "led" to listOf("lead"),
        "leant" to listOf("lean"),
        "leapt" to listOf("leap"),
        "learnt" to listOf("learn"),
        "left" to listOf("leave", "left"),
        "lent" to listOf("lend"),
        "lay" to listOf("lie", "lay"),
        "lain" to listOf("lie"),
        "lying" to listOf("lie"),
        "lit" to listOf("light"),
        "lost" to listOf("lose"),
        "made" to listOf("make"),
        "meant" to listOf("mean"),
        "met" to listOf("meet"),
        "mistook" to listOf("mistake"),
        "mistaken" to listOf("mistake"),
        "overcame" to listOf("overcome"),
        "overtook" to listOf("overtake"),
        "overtaken" to listOf("overtake"),
        "paid" to listOf("pay"),
        "proven" to listOf("prove"),
        "rang" to listOf("ring"),
        "rung" to listOf("ring"),
        "rose" to listOf("rise", "rose"),
        "risen" to listOf("rise"),
        "ran" to listOf("run"),
        "said" to listOf("say"),
        "saw" to listOf("see", "saw"),
        "seen" to listOf("see"),
        "sought" to listOf("seek"),
        "sold" to listOf("sell"),
        "sent" to listOf("send"),
        "shook" to listOf("shake"),
        "shaken" to listOf("shake"),
        "shone" to listOf("shine"),
        "shot" to listOf("shoot", "shot"),
        "shown" to listOf("show"),
        "shrank" to listOf("shrink"),
        "shrunk" to listOf("shrink"),
        "sang" to listOf("sing"),
        "sung" to listOf("sing"),
        "sank" to listOf("sink"),
        "sunk" to listOf("sink"),
        "sat" to listOf("sit"),
        "slept" to listOf("sleep"),
        "slid" to listOf("slide"),
        "slung" to listOf("sling"),
        "slit" to listOf("slit"),
        "smelt" to listOf("smell"),
        "sown" to listOf("sow"),
        "spoke" to listOf("speak"),
        "spoken" to listOf("speak"),
        "sped" to listOf("speed"),
        "spelt" to listOf("spell"),
        "spent" to listOf("spend"),
        "spilt" to listOf("spill"),
        "spun" to listOf("spin"),
        "spat" to listOf("spit"),
        "spoilt" to listOf("spoil"),
        "sprang" to listOf("spring"),
        "sprung" to listOf("spring"),
        "stood" to listOf("stand"),
        "stole" to listOf("steal"),
        "stolen" to listOf("steal"),
        "stuck" to listOf("stick"),
        "stung" to listOf("sting"),
        "stank" to listOf("stink"),
        "stunk" to listOf("stink"),
        "strode" to listOf("stride"),
        "struck" to listOf("strike"),
        "strung" to listOf("string"),
        "strove" to listOf("strive"),
        "striven" to listOf("strive"),
        "swore" to listOf("swear"),
        "sworn" to listOf("swear"),
        "swept" to listOf("sweep"),
        "swollen" to listOf("swell"),
        "swam" to listOf("swim"),
        "swum" to listOf("swim"),
        "swung" to listOf("swing"),
        "took" to listOf("take"),
        "taken" to listOf("take"),
        "taught" to listOf("teach"),
        "tore" to listOf("tear"),
        "torn" to listOf("tear"),
        "told" to listOf("tell"),
        "thought" to listOf("think", "thought"),
        "threw" to listOf("throw"),
        "thrown" to listOf("throw"),
        "trod" to listOf("tread"),
        "trodden" to listOf("tread"),
        "underwent" to listOf("undergo"),
        "undergone" to listOf("undergo"),
        "understood" to listOf("understand"),
        "undertook" to listOf("undertake"),
        "undertaken" to listOf("undertake"),
        "woke" to listOf("wake"),
        "woken" to listOf("wake"),
        "wore" to listOf("wear"),
        "worn" to listOf("wear"),
        "wove" to listOf("weave"),
        "woven" to listOf("weave"),
        "wept" to listOf("weep"),
        "won" to listOf("win"),
        "wound" to listOf("wind", "wound"),
        "withdrew" to listOf("withdraw"),
        "withdrawn" to listOf("withdraw"),
        "withheld" to listOf("withhold"),
        "withstood" to listOf("withstand"),
        "wrung" to listOf("wring"),
        "wrote" to listOf("write"),
        "written" to listOf("write"),
        "dying" to listOf("die"),
        "tying" to listOf("tie"),
        "vying" to listOf("vie")
    )

    // 常见不规则名词复数映射
    private val IRREGULAR_NOUNS: Map<String, List<String>> = mapOf(
        "children" to listOf("child"),
        "men" to listOf("man"),
        "women" to listOf("woman"),
        "people" to listOf("person", "people"),
        "feet" to listOf("foot"),
        "teeth" to listOf("tooth"),
        "geese" to listOf("goose"),
        "mice" to listOf("mouse"),
        "lice" to listOf("louse"),
        "oxen" to listOf("ox"),
        "leaves" to listOf("leave", "leaf"),
        "lives" to listOf("live", "life"),
        "knives" to listOf("knife"),
        "wives" to listOf("wife"),
        "wolves" to listOf("wolf"),
        "halves" to listOf("half"),
        "shelves" to listOf("shelf"),
        "thieves" to listOf("thief"),
        "calves" to listOf("calf"),
        "loaves" to listOf("loaf"),
        "scarves" to listOf("scarf"),
        "elves" to listOf("elf"),
        "selves" to listOf("self"),
        "cacti" to listOf("cactus"),
        "fungi" to listOf("fungus"),
        "alumni" to listOf("alumnus"),
        "nuclei" to listOf("nucleus"),
        "stimuli" to listOf("stimulus"),
        "syllabi" to listOf("syllabus"),
        "radii" to listOf("radius"),
        "foci" to listOf("focus"),
        "analyses" to listOf("analysis"),
        "bases" to listOf("base", "basis"),
        "crises" to listOf("crisis"),
        "diagnoses" to listOf("diagnosis"),
        "hypotheses" to listOf("hypothesis"),
        "oases" to listOf("oasis"),
        "parentheses" to listOf("parenthesis"),
        "synopses" to listOf("synopsis"),
        "theses" to listOf("thesis"),
        "criteria" to listOf("criterion"),
        "phenomena" to listOf("phenomenon"),
        "data" to listOf("datum", "data"),
        "media" to listOf("medium", "media"),
        "curricula" to listOf("curriculum"),
        "memoranda" to listOf("memorandum"),
        "bacteria" to listOf("bacterium"),
        "indices" to listOf("index"),
        "appendices" to listOf("appendix"),
        "matrices" to listOf("matrix"),
        "vertices" to listOf("vertex"),
        "dice" to listOf("die", "dice"),
        "pence" to listOf("penny")
    )

    // 常见不规则形容词/副词比较级与最高级
    private val IRREGULAR_ADJECTIVES: Map<String, List<String>> = mapOf(
        "better" to listOf("good", "well"),
        "best" to listOf("good", "well"),
        "worse" to listOf("bad", "ill"),
        "worst" to listOf("bad", "ill"),
        "farther" to listOf("far"),
        "farthest" to listOf("far"),
        "further" to listOf("far", "further"),
        "furthest" to listOf("far"),
        "elder" to listOf("old"),
        "eldest" to listOf("old"),
        "less" to listOf("little"),
        "least" to listOf("little"),
        "more" to listOf("much", "many"),
        "most" to listOf("much", "many")
    )

    // 常见缩略词底词映射
    private val CONTRACTION_BASES: Map<String, String> = mapOf(
        "don't" to "do",
        "doesn't" to "do",
        "didn't" to "do",
        "can't" to "can",
        "couldn't" to "could",
        "won't" to "will",
        "wouldn't" to "would",
        "shouldn't" to "should",
        "isn't" to "be",
        "aren't" to "be",
        "wasn't" to "be",
        "weren't" to "be",
        "haven't" to "have",
        "hasn't" to "have",
        "hadn't" to "have",
        "mustn't" to "must",
        "needn't" to "need",
        "mightn't" to "might",
        "shan't" to "shall"
    )

    // 本身以 -s / -es 结尾但不应盲目去掉 s 的常见词尾或高频词
    private val NON_PLURAL_S_WORDS = setOf(
        "this", "his", "its", "us", "thus", "plus", "bus", "gas", "yes",
        "news", "lens", "chaos", "status", "campus", "focus", "bonus", "virus",
        "genus", "series", "species", "means", "basis", "crisis", "thesis",
        "analysis", "diagnosis", "emphasis", "hypothesis", "synopsis", "axis",
        "always", "perhaps", "sometimes", "nowadays", "towards", "backwards",
        "forwards", "upwards", "downwards", "besides", "whereas", "unless",
        "across", "against", "physics", "mathematics", "economics", "politics",
        "ethics", "statistics", "athletics", "linguistics", "electronics",
        "mechanics", "dynamics", "graphics", "lyrics", "classics"
    )

    /**
     * 对单个英文单词执行词形还原，返回按置信度排序的去重候选原型列表（始终保留原词作为兜底）。
     */
    fun lemmatize(rawWord: String): List<String> {
        val normalized = rawWord
            .trim()
            .replace('’', '\'')
            .lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return emptyList()

        val candidates = LinkedHashSet<String>()

        // 1. 常见否定缩略词
        CONTRACTION_BASES[normalized]?.let { candidates.add(it) }

        // 处理所有格（如 student's -> student）
        val baseWord = when {
            normalized.endsWith("'s") && normalized.length > 2 -> normalized.dropLast(2)
            normalized.endsWith("s'") && normalized.length > 2 -> normalized.dropLast(1)
            else -> normalized
        }

        // 2. 不规则词表（动词 -> 名词 -> 形容词）
        IRREGULAR_VERBS[baseWord]?.forEach { candidates.add(it) }
        IRREGULAR_NOUNS[baseWord]?.forEach { candidates.add(it) }
        IRREGULAR_ADJECTIVES[baseWord]?.forEach { candidates.add(it) }

        // 3. 若未在纯不规则词表中完全确定，则应用规则词形还原
        applyRuleBasedLemmatization(baseWord, candidates)

        // 4. 保留规范化后的原词兜底，避免如 building / morning / saw / leaves 等多义词丢失原词释义
        if (baseWord != normalized) {
            candidates.add(baseWord)
        }
        candidates.add(normalized)

        return candidates.toList()
    }

    /**
     * 获取最高优先级的单个原型（供短语拼接与快速展示使用）。
     */
    fun primaryLemma(rawWord: String): String {
        return lemmatize(rawWord).firstOrNull()
            ?: rawWord.trim().lowercase(Locale.ROOT)
    }

    private fun applyRuleBasedLemmatization(
        word: String,
        candidates: LinkedHashSet<String>
    ) {
        if (word.length < 3 || '\'' in word) return

        // A. -ies -> -y（studies -> study, cities -> city）
        if (word.endsWith("ies") && word.length > 4) {
            candidates.add(word.dropLast(3) + "y")
        }

        // B. -ied -> -y（tried -> try, carried -> carry）
        if (word.endsWith("ied") && word.length > 4) {
            candidates.add(word.dropLast(3) + "y")
        }

        // C. -ier / -iest -> -y（happier -> happy, easiest -> easy）
        if (word.endsWith("ier") && word.length > 4) {
            candidates.add(word.dropLast(3) + "y")
        }
        if (word.endsWith("iest") && word.length > 5) {
            candidates.add(word.dropLast(4) + "y")
        }

        // D. -ing 还原（running -> run, making -> make, picking -> pick, studying -> study）
        if (word.endsWith("ing") && word.length >= 5) {
            val stem = word.dropLast(3)
            if (stem.length >= 2) {
                when {
                    // 双写辅音还原（running -> run, stopping -> stop, getting -> get）
                    endsWithDoubledConsonant(stem) -> {
                        candidates.add(stem.dropLast(1))
                        candidates.add(stem)
                    }
                    // 优先判断脱落哑音 e（making -> make, taking -> take, using -> use, living -> live）
                    shouldPreferSilentE(stem) -> {
                        candidates.add(stem + "e")
                        candidates.add(stem)
                    }
                    else -> {
                        candidates.add(stem)
                        if (canTakeSilentE(stem)) {
                            candidates.add(stem + "e")
                        }
                    }
                }
            }
        }

        // E. -ed 还原（stopped -> stop, picked -> pick, used -> use, decided -> decide）
        if (word.endsWith("ed") && !word.endsWith("ied") && word.length >= 4) {
            val stem = word.dropLast(2)
            if (stem.length >= 2) {
                when {
                    endsWithDoubledConsonant(stem) -> {
                        candidates.add(stem.dropLast(1))
                        candidates.add(stem)
                    }
                    shouldPreferSilentE(stem) -> {
                        candidates.add(stem + "e")
                        candidates.add(stem)
                    }
                    else -> {
                        candidates.add(stem)
                        if (canTakeSilentE(stem)) {
                            candidates.add(stem + "e")
                        }
                    }
                }
            }
        }

        // F. -ves -> -f / -fe 兜底规则
        if (word.endsWith("ves") && word.length >= 5) {
            val stem = word.dropLast(3)
            candidates.add(stem + "ve")
            candidates.add(stem + "f")
            candidates.add(stem + "fe")
        }

        // G. -es / -s 复数与第三人称单数还原
        if (word.endsWith("s") &&
            !word.endsWith("ss") &&
            !word.endsWith("us") &&
            !word.endsWith("is") &&
            !word.endsWith("ous") &&
            word !in NON_PLURAL_S_WORDS
        ) {
            when {
                word.endsWith("ches") ||
                    word.endsWith("shes") ||
                    word.endsWith("xes") ||
                    word.endsWith("zes") ||
                    word.endsWith("sses") -> {
                    if (word.length > 4) {
                        candidates.add(word.dropLast(2))
                    }
                }

                word.endsWith("oes") && word.length > 4 -> {
                    candidates.add(word.dropLast(2))
                    candidates.add(word.dropLast(1))
                }

                word.endsWith("es") && word.length > 3 && !word.endsWith("ies") -> {
                    // 如 takes -> take, makes -> make, uses -> use
                    candidates.add(word.dropLast(1))
                    if (word.length > 4) {
                        val strippedEs = word.dropLast(2)
                        if (strippedEs.lastOrNull() in setOf('s', 'x', 'z', 'h')) {
                            candidates.add(strippedEs)
                        }
                    }
                }

                !word.endsWith("ies") && word.length >= 3 -> {
                    candidates.add(word.dropLast(1))
                }
            }
        }

        // H. 规则形容词比较级/最高级（-er / -est）
        if (word.endsWith("est") && word.length >= 5 && !word.endsWith("iest")) {
            val stem = word.dropLast(3)
            if (stem.length >= 2) {
                when {
                    endsWithDoubledConsonant(stem) -> candidates.add(stem.dropLast(1))
                    shouldPreferSilentE(stem) -> {
                        candidates.add(stem + "e")
                        candidates.add(stem)
                    }
                    else -> {
                        candidates.add(stem)
                        if (canTakeSilentE(stem)) candidates.add(stem + "e")
                    }
                }
            }
        } else if (word.endsWith("er") && word.length >= 5 && !word.endsWith("ier")) {
            val stem = word.dropLast(2)
            if (stem.length >= 2) {
                if (endsWithDoubledConsonant(stem)) {
                    candidates.add(stem.dropLast(1))
                } else if (shouldPreferSilentE(stem)) {
                    candidates.add(stem + "e")
                }
            }
        }
    }

    private fun endsWithDoubledConsonant(stem: String): Boolean {
        if (stem.length < 3) return false
        val last = stem[stem.length - 1]
        val secondLast = stem[stem.length - 2]
        if (last != secondLast) return false
        if (isVowel(last)) return false
        // 排除本身词尾就是双写辅音的常见动词（如 pass -> passed, call -> called, miss -> missed, buzz）
        return last !in setOf('l', 's', 'z', 'f')
    }

    private fun shouldPreferSilentE(stem: String): Boolean {
        if (stem.length < 2) return false
        val last = stem.last()
        val prev = stem[stem.length - 2]

        // 常见必带哑音 e 的辅音词尾（如 -c, -v, -z, -dg, -bl, -pl, -tl, -dl, -kl, -gl, -fl, -cl）
        if (last == 'v' || last == 'c' || last == 'z') return true
        if (stem.endsWith("dg") || stem.endsWith("nc") || stem.endsWith("rc")) return true
        if (last == 'l' && prev in setOf('b', 'c', 'd', 'f', 'g', 'k', 'p', 't', 'z')) return true
        if (stem.endsWith("at") || stem.endsWith("iz") || stem.endsWith("is") || stem.endsWith("ut")) {
            if (stem.length >= 3 && !stem.endsWith("eat") && !stem.endsWith("oat") && !stem.endsWith("out")) {
                return true
            }
        }
        // 短词干的 元音+单辅音 结构（如 mak, tak, us, liv, writ, com, hop, lov, mov, shar, car, decid）
        if (isVowel(prev) && !isVowel(last) && last !in setOf('w', 'x', 'y')) {
            val beforePrev = stem.getOrNull(stem.length - 3)
            if (beforePrev == null || !isVowel(beforePrev)) {
                // 排除本身就是 CVC 闭音节动词（如 open, listen, happen, enter, offer, visit, limit, cover）
                val nonSilentEEndings = setOf("en", "er", "el", "et", "it", "ot", "an", "in", "on", "un", "op", "ip")
                val tail2 = stem.takeLast(2)
                if (stem.length >= 4 && tail2 in nonSilentEEndings) {
                    return false
                }
                return true
            }
        }
        return false
    }

    private fun canTakeSilentE(stem: String): Boolean {
        if (stem.length < 2) return false
        val last = stem.last()
        return !isVowel(last) && last !in setOf('w', 'x', 'y')
    }

    private fun isVowel(ch: Char): Boolean = ch in VOWELS
}
