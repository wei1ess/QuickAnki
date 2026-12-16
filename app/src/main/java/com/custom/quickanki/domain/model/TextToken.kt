package com.custom.quickanki.domain.model

/**
 * 表示原句拆分后的单个词块或标点块，严格保留在原句中的字符起止偏移量，
 * 用于交互式点击、断续短语匹配以及无损生成加粗 HTML 原句。
 */
data class TextToken(
    val index: Int,
    val rawText: String,
    val cleanWord: String,
    val isWord: Boolean,
    val startOffset: Int,
    val endOffset: Int
)
