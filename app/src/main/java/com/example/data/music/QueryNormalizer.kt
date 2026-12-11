package com.example.data.music

/**
 * Unicode-safe query normalization, Tamil-to-Latin phonetic transliteration,
 * South Asian / English spelling variation generation, and fallback query builders
 * so songs in Tamil, Hindi, Telugu, Malayalam, Kannada, and English are found reliably.
 */
object QueryNormalizer {

    private val STOP_WORDS = setOf(
        "song", "songs", "music", "audio", "mp3", "full", "video", "lyrics",
        "lyric", "official", "hd", "4k", "from", "by", "the", "a", "an", "of", "in",
        "movie", "film", "ost", "track"
    )

    private val NON_LETTER_DIGIT_SPACE = Regex("[^\\p{L}\\p{M}\\p{N}\\s]")
    private val MULTI_SPACE = Regex("\\s+")
    private val INITIALS_DOTS = Regex("\\b([a-zA-Z])\\.\\s*([a-zA-Z])\\.?\\b")
    private val SINGLE_DOT_INITIAL = Regex("\\b([a-zA-Z])\\.\\s*")

    /**
     * Unicode-safe normalization: preserves Tamil, Hindi, Telugu, Malayalam, Kannada,
     * and Latin letters/combining marks and digits while stripping punctuation.
     */
    fun normalizeUnicode(query: String): String =
        query.lowercase()
            .replace(NON_LETTER_DIGIT_SPACE, " ")
            .replace(MULTI_SPACE, " ")
            .trim()

    /**
     * Simplifies punctuation & compresses dotted initials (e.g. "A.R. Rahman" -> "AR Rahman",
     * "G.V. Prakash" -> "GV Prakash", "D. Imman" -> "D Imman") while keeping Unicode scripts intact.
     */
    fun simplifyPunctuation(query: String): String {
        val compactedInitials = query
            .replace(INITIALS_DOTS, "$1$2")
            .replace(SINGLE_DOT_INITIAL, "$1 ")
            .replace("'", "")
            .replace("’", "")
        return normalizeUnicode(compactedInitials)
    }

    /**
     * Strips generic search filler words ("full song", "official audio", "lyrics", etc.).
     */
    fun stripStopWords(query: String): String {
        val norm = normalizeUnicode(query)
        val tokens = norm.split(" ").filter { it.isNotBlank() && it !in STOP_WORDS }
        return if (tokens.isEmpty()) norm else tokens.joinToString(" ")
    }

    fun containsTamilScript(text: String): Boolean =
        text.any { ch -> ch in '\u0B80'..'\u0BFF' }

    fun containsIndicScript(text: String): Boolean =
        text.any { ch ->
            ch in '\u0900'..'\u097F' || // Devanagari (Hindi / Marathi)
                ch in '\u0B80'..'\u0BFF' || // Tamil
                ch in '\u0C00'..'\u0C7F' || // Telugu
                ch in '\u0C80'..'\u0CFF' || // Kannada
                ch in '\u0D00'..'\u0D7F'    // Malayalam
        }

    // Tamil independent vowels
    private val TAMIL_VOWELS = mapOf(
        '\u0B85' to "a", '\u0B86' to "aa", '\u0B87' to "i", '\u0B88' to "ee",
        '\u0B89' to "u", '\u0B8A' to "oo", '\u0B8E' to "e", '\u0B8F' to "e",
        '\u0B90' to "ai", '\u0B92' to "o", '\u0B93' to "o", '\u0B94' to "au",
        '\u0B83' to "h"
    )

    // Tamil consonants (base sound before vowel sign / pulli)
    private val TAMIL_CONSONANTS = mapOf(
        '\u0B95' to "k", '\u0B99' to "ng", '\u0B9A' to "s", '\u0B9C' to "j",
        '\u0B9E' to "nj", '\u0B9F' to "t", '\u0BA3' to "n", '\u0BA4' to "th",
        '\u0BA8' to "n", '\u0BA9' to "n", '\u0BAA' to "p", '\u0BAE' to "m",
        '\u0BAF' to "y", '\u0BB0' to "r", '\u0BB1' to "r", '\u0BB2' to "l",
        '\u0BB3' to "l", '\u0BB4' to "zh", '\u0BB5' to "v", '\u0BB6' to "sh",
        '\u0BB7' to "sh", '\u0BB8' to "s", '\u0BB9' to "h"
    )

    // Tamil dependent vowel signs
    private val TAMIL_VOWEL_SIGNS = mapOf(
        '\u0BBE' to "aa", // ா
        '\u0BBF' to "i",  // ி
        '\u0BC0' to "ee", // ீ
        '\u0BC1' to "u",  // ு
        '\u0BC2' to "oo", // ூ
        '\u0BC6' to "e",  // ெ
        '\u0BC7' to "e",  // ே
        '\u0BC8' to "ai", // ை
        '\u0BCA' to "o",  // ொ
        '\u0BCB' to "o",  // ோ
        '\u0BCC' to "au"  // ௌ
    )

    private const val TAMIL_PULLI = '\u0BCD' // ்

    /**
     * Practical phonetic Tamil-script-to-Latin transliterator so searches typed in Tamil
     * (e.g., "ஆசை கூட", "முன்பே வா", "வெண்ணிலவே", "காதல்") also match JioSaavn's
     * predominantly Romanized catalog titles ("Aasa Kooda", "Munbe Vaa", "Vennilave", "Kadhal").
     */
    fun transliterateTamilToLatin(input: String): String {
        if (!containsTamilScript(input)) return input
        val sb = StringBuilder(input.length * 2)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            val vowel = TAMIL_VOWELS[ch]
            if (vowel != null) {
                sb.append(vowel)
                i++
                continue
            }
            val consonant = TAMIL_CONSONANTS[ch]
            if (consonant != null) {
                val next = input.getOrNull(i + 1)
                // Handle common intervocalic/post-nasal voicing (e.g., ன்ப -> nb, ந்த -> ndh, ங்க -> ng)
                val voicedConsonant = when {
                    ch == '\u0BAA' && i > 0 && input[i - 1] == TAMIL_PULLI &&
                        (input.getOrNull(i - 2) == '\u0BA9' || input.getOrNull(i - 2) == '\u0BAE') -> "b"
                    ch == '\u0B9F' && i > 0 && input[i - 1] == TAMIL_PULLI &&
                        input.getOrNull(i - 2) == '\u0BA3' -> "d"
                    ch == '\u0B9F' && i > 0 && input[i - 1] != ' ' && input[i - 1] != TAMIL_PULLI -> "d"
                    ch == '\u0BA4' && i > 0 && input[i - 1] == TAMIL_PULLI &&
                        input.getOrNull(i - 2) == '\u0BA8' -> "dh"
                    ch == '\u0BA4' && i > 0 && input[i - 1] != ' ' && input[i - 1] != TAMIL_PULLI -> "dh"
                    ch == '\u0B95' && i > 0 && input[i - 1] == TAMIL_PULLI &&
                        input.getOrNull(i - 2) == '\u0B99' -> "g"
                    else -> consonant
                }
                when {
                    next == TAMIL_PULLI -> {
                        sb.append(voicedConsonant)
                        i += 2
                    }
                    next != null && TAMIL_VOWEL_SIGNS.containsKey(next) -> {
                        sb.append(voicedConsonant)
                        sb.append(TAMIL_VOWEL_SIGNS[next])
                        i += 2
                    }
                    else -> {
                        sb.append(voicedConsonant).append('a')
                        i++
                    }
                }
                continue
            }
            sb.append(ch)
            i++
        }
        return sb.toString().replace(MULTI_SPACE, " ").trim()
    }

    /**
     * Produces a phonetic canonical form for tolerant spelling comparison across
     * South Indian & English Romanization differences (e.g., "Vathi" vs "Vaathi",
     * "Aasai" vs "Aasa", "Kolavari" vs "Kolaveri", "Munbe Va" vs "Munbe Vaa").
     */
    fun phoneticCanonical(text: String): String {
        val base = if (containsTamilScript(text)) transliterateTamilToLatin(text) else text
        return normalizeUnicode(base)
            .replace("aa", "a")
            .replace("ee", "i")
            .replace("ii", "i")
            .replace("oo", "u")
            .replace("uu", "u")
            .replace("ae", "e")
            .replace("ai", "a")
            .replace("zh", "l")
            .replace("th", "t")
            .replace("dh", "d")
            .replace("kh", "k")
            .replace("gh", "g")
            .replace("bh", "b")
            .replace("ph", "f")
            .replace("sh", "s")
            .replace("ch", "c")
            .replace("w", "v")
            .replace("y", "i")
            .replace(Regex("([a-z])\\1+"), "$1")
            .trim()
    }

    /**
     * Generates ordered fallback/variation queries when a primary query returns sparse or zero results:
     * 1. Tamil transliteration (if Tamil script was entered)
     * 2. Punctuation/initials-simplified query ("A.R. Rahman" -> "AR Rahman")
     * 3. Stop-word stripped query
     * 4. Common spelling variations (collapsed double vowels, common South-Asian vowel endings)
     * 5. Title-only and Artist-only splits when separators ("-", "|", "by", "from") or 3+ words appear
     */
    fun generateFallbackQueries(rawQuery: String): List<String> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return emptyList()

        val candidates = linkedSetOf<String>()
        val originalLower = trimmed.lowercase()

        fun addCandidate(q: String) {
            val clean = q.replace(MULTI_SPACE, " ").trim()
            if (clean.length >= 2 && clean.lowercase() != originalLower) {
                candidates.add(clean)
            }
        }

        // 1. Tamil script -> phonetic Latin + colloquial ending variant (e.g. "aasai" -> "aasa")
        if (containsTamilScript(trimmed)) {
            val transliterated = transliterateTamilToLatin(trimmed)
            addCandidate(transliterated)
            val relaxedDoubleVowel = transliterated.replace(Regex("ai\\b"), "a")
            addCandidate(relaxedDoubleVowel)
            val colloquial = transliterated
                .replace(Regex("ai\\b"), "a")
                .replace("aa", "a")
                .replace("oo", "u")
            addCandidate(colloquial)
        }

        // 2. Combined punctuation/initials simplification + stop-word stripping
        val simplified = simplifyPunctuation(trimmed)
        val cleanStripped = stripStopWords(simplified)
        addCandidate(cleanStripped)
        addCandidate(simplified)

        // 3. Title-only / Artist-only split on explicit separators ("-", "|", "by", "from")
        val sepSplit = Regex("\\s*(?:-|–|—|\\||\\bby\\b|\\bfrom\\b)\\s*", RegexOption.IGNORE_CASE)
            .split(trimmed)
            .map { it.trim() }
            .filter { it.length >= 2 }
        if (sepSplit.size >= 2) {
            sepSplit.forEach { part ->
                val partClean = stripStopWords(simplifyPunctuation(part))
                addCandidate(partClean)
                addCandidate(part)
            }
        }

        // 4. Common spelling variations (expanded & collapsed South Indian Romanization)
        val norm = normalizeUnicode(trimmed)
        val expandedVowels = norm
            .replace(Regex("\\bvathi\\b"), "vaathi")
            .replace(Regex("\\bna\\s+ready\\b"), "naa ready")
            .replace(Regex("\\bva\\b"), "vaa")
            .replace(Regex("\\bkoda\\b"), "kooda")
            .replace(Regex("\\baasai\\b"), "aasa")
            .replace(Regex("\\bkesaria\\b"), "kesariya")
            .replace(Regex("\\bkolavari\\b"), "kolaveri")
            .replace(Regex("\\bbuttabomma\\b"), "butta bomma")
        addCandidate(expandedVowels)

        val collapsedVowels = norm
            .replace("aa", "a")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace("th", "t")
            .replace("dh", "d")
            .replace("zh", "l")
        addCandidate(collapsedVowels)

        // 5. Multi-word partial fallbacks: first 2 words (often song title) and last 2 words (often artist/film)
        val tokens = cleanStripped.split(" ").filter { it.isNotBlank() }
        if (tokens.size >= 3) {
            addCandidate(tokens.take(2).joinToString(" "))
            addCandidate(tokens.takeLast(2).joinToString(" "))
        } else if (tokens.size == 2 && tokens[0].length >= 4) {
            addCandidate(tokens[0])
        }

        return candidates.toList()
    }
}
