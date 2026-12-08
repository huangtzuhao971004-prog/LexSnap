package com.example.domain

import java.util.Locale

data class SentenceToken(
    val id: Int,
    val text: String,
    val isWord: Boolean,
    val normalizedWord: String,
    val sentence: String
)

object WordTokenizer {
    private val tokenRegex = Regex("[A-Za-z]+(?:'[A-Za-z]+)?|[^A-Za-z]+")

    fun tokenize(rawText: String): List<SentenceToken> {
        val cleaned = rawText
            .replace("\r\n", "\n")
            .replace(Regex("[ \\t]+"), " ")
            .trim()
        if (cleaned.isEmpty()) return emptyList()

        val sentences = splitIntoSentences(cleaned)
        val tokens = mutableListOf<SentenceToken>()
        var nextId = 0

        sentences.forEachIndexed { index, sentence ->
            tokenRegex.findAll(sentence).forEach { match ->
                val part = match.value
                val isWord = part.any { it.isLetter() }
                val normalized = if (isWord) normalizeWord(part) else ""
                tokens.add(
                    SentenceToken(
                        id = nextId++,
                        text = part,
                        isWord = isWord,
                        normalizedWord = normalized,
                        sentence = sentence.trim()
                    )
                )
            }
            if (index < sentences.lastIndex) {
                tokens.add(
                    SentenceToken(
                        id = nextId++,
                        text = " ",
                        isWord = false,
                        normalizedWord = "",
                        sentence = sentence.trim()
                    )
                )
            }
        }
        return tokens
    }

    fun normalizeWord(word: String): String {
        return word.trim()
            .trim('\'', '"', '.', ',', '!', '?', ';', ':', '(', ')', '[', ']')
            .lowercase(Locale.US)
    }

    private fun splitIntoSentences(text: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        for (i in text.indices) {
            val ch = text[i]
            current.append(ch)
            val isSentenceEnd = ch == '.' || ch == '!' || ch == '?' || ch == '\n'
            val nextIsBoundary = i == text.lastIndex || text[i + 1].isWhitespace()
            if (isSentenceEnd && nextIsBoundary) {
                val built = current.toString().trim()
                if (built.isNotEmpty()) {
                    result.add(built)
                }
                current.clear()
            }
        }
        val tail = current.toString().trim()
        if (tail.isNotEmpty()) {
            result.add(tail)
        }
        return if (result.isEmpty()) listOf(text) else result
    }
}

object WordLemmatizer {
    private val irregulars = mapOf(
        "better" to "good",
        "best" to "good",
        "worse" to "bad",
        "worst" to "bad",
        "went" to "go",
        "gone" to "go",
        "did" to "do",
        "done" to "do",
        "was" to "be",
        "were" to "be",
        "been" to "be",
        "am" to "be",
        "is" to "be",
        "are" to "be",
        "had" to "have",
        "has" to "have",
        "made" to "make",
        "built" to "build",
        "understood" to "understand",
        "spoke" to "speak",
        "spoken" to "speak",
        "wrote" to "write",
        "written" to "write",
        "read" to "read",
        "taught" to "teach",
        "sought" to "seek",
        "overcame" to "overcome",
        "undertook" to "undertake",
        "undertaken" to "undertake",
        "led" to "lead",
        "rose" to "rise",
        "risen" to "rise",
        "children" to "child",
        "people" to "person",
        "mice" to "mouse",
        "criteria" to "criteria",
        "phenomena" to "phenomenon"
    )

    fun candidateLemmas(rawWord: String): List<String> {
        val w = WordTokenizer.normalizeWord(rawWord)
        if (w.isBlank()) return emptyList()

        val candidates = LinkedHashSet<String>()
        candidates.add(w)

        // Strip possessive 's
        if (w.endsWith("'s") && w.length > 3) {
            candidates.add(w.removeSuffix("'s"))
        }

        irregulars[w]?.let { candidates.add(it) }

        if (w.length > 4 && w.endsWith("ies")) {
            candidates.add(w.dropLast(3) + "y")
        }
        if (w.length > 4 && w.endsWith("ied")) {
            candidates.add(w.dropLast(3) + "y")
        }
        if (w.length > 5 && w.endsWith("ing")) {
            val stem = w.dropLast(3)
            candidates.add(stem)
            candidates.add(stem + "e")
            if (stem.length >= 2 && stem.last() == stem[stem.length - 2]) {
                candidates.add(stem.dropLast(1))
            }
        }
        if (w.length > 4 && w.endsWith("ed")) {
            val stem = w.dropLast(2)
            candidates.add(stem)
            candidates.add(w.dropLast(1)) // e.g. created -> create
            if (stem.length >= 2 && stem.last() == stem[stem.length - 2]) {
                candidates.add(stem.dropLast(1))
            }
        }
        if (w.length > 4 && w.endsWith("es")) {
            candidates.add(w.dropLast(2))
            candidates.add(w.dropLast(1))
        }
        if (w.length > 3 && w.endsWith("s") && !w.endsWith("ss")) {
            candidates.add(w.dropLast(1))
        }
        if (w.length > 4 && w.endsWith("er")) {
            val stem = w.dropLast(2)
            candidates.add(stem)
            candidates.add(stem + "e")
            if (stem.endsWith("i")) {
                candidates.add(stem.dropLast(1) + "y")
            }
        }
        if (w.length > 5 && w.endsWith("est")) {
            val stem = w.dropLast(3)
            candidates.add(stem)
            candidates.add(stem + "e")
            if (stem.endsWith("i")) {
                candidates.add(stem.dropLast(1) + "y")
            }
        }
        if (w.length > 5 && w.endsWith("ly")) {
            val stem = w.dropLast(2)
            candidates.add(stem)
            if (stem.endsWith("i")) {
                candidates.add(stem.dropLast(1) + "y")
            }
            candidates.add(stem + "le")
        }

        return candidates.filter { it.isNotBlank() }
    }
}
