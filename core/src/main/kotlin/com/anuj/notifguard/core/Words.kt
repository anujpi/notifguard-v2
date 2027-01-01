package com.anuj.notifguard.core

/** The words he picked, found whole in what somebody wrote. */
object Words {
    private class Compiled(val words: List<String>, val patterns: List<Regex>)

    /** For the list last asked about, so that no message compiles anything. */
    @Volatile private var last = Compiled(emptyList(), emptyList())

    fun hit(text: String, words: List<String>): Boolean {
        if (words.isEmpty()) return false
        val patterns = compiled(words)
        val key = TextCleaner.key(text)
        return patterns.any { it.containsMatchIn(key) }
    }

    private fun compiled(words: List<String>): List<Regex> {
        last.takeIf { it.words == words }?.let { return it.patterns }
        // Marks count as letters: a Hindi vowel sign makes it another word.
        val patterns = words.map(TextCleaner::key).filter { it.isNotEmpty() }
            .map { Regex("(?<![\\p{L}\\p{M}\\p{N}])${Regex.escape(it)}(?:e?s)?(?![\\p{L}\\p{M}\\p{N}])") }
        last = Compiled(words.toList(), patterns)
        return patterns
    }
}
