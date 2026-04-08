package org.eu.nl.syu.yareader.dictionary

import android.content.Intent
import android.net.Uri

private val definitionWordTrimChars = charArrayOf(
    '.', ',', ';', ':', '!', '?', '"', '\'', '(', ')', '[', ']', '{', '}', '<', '>', '«', '»'
)

fun normalizeDefinitionQuery(selection: String): String? {
    val normalized = selection.trim().replace(Regex("\\s+"), " ")
    if (normalized.isEmpty()) return null

    val words = normalized
        .split(' ')
        .map { it.trim(*definitionWordTrimChars) }
        .filter { it.isNotBlank() }

    if (words.isEmpty()) return null

    return when (words.size) {
        1 -> words.first()
        in 2..3 -> words.joinToString(" ")
        else -> words.first()
    }
}

fun buildDefinitionSearchIntent(query: String): Intent {
    return Intent(Intent.ACTION_VIEW, buildDefinitionFallbackUri(query))
}

fun buildDefinitionFallbackUri(query: String): Uri {
    val encoded = java.net.URLEncoder.encode("define $query", "UTF-8")
    return Uri.parse("https://www.google.com/search?q=$encoded")
}
