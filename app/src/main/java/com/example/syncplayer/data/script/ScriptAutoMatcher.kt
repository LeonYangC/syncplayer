package com.example.syncplayer.data.script

object ScriptAutoMatcher {
    private val mediaExtensions = setOf("mp3", "wav", "mp4")
    private const val FUZZY_MATCH_THRESHOLD = 0.85

    fun findScriptForMedia(mediaName: String, scripts: List<NamedDocument>): NamedDocument? {
        val mediaStem = mediaName.stem()
        val csvFiles = scripts
            .filter { it.name.extension().equals("csv", ignoreCase = true) }
            .sortedBy { it.name.lowercase() }

        val exactMatch = csvFiles.firstOrNull { csv ->
            val csvStem = csv.name.stem()
            csvStem.equals(mediaStem, ignoreCase = true) ||
                csvStem.equals("${mediaStem}ufo", ignoreCase = true)
        }
        if (exactMatch != null) return exactMatch

        val normalizedMedia = mediaStem.normalizedTitleForMatch()
        if (normalizedMedia.isEmpty()) return null

        return csvFiles
            .mapNotNull { csv ->
                val score = normalizedMedia.similarityTo(csv.name.stem().normalizedTitleForMatch())
                csv.takeIf { score >= FUZZY_MATCH_THRESHOLD }?.let { it to score }
            }
            .maxWithOrNull(compareBy<Pair<NamedDocument, Double>> { it.second }.thenBy { it.first.name.lowercase() })
            ?.first
    }

    fun findMatch(files: List<NamedDocument>): AutoMatch? {
        val mediaFiles = files
            .filter { it.name.extension().lowercase() in mediaExtensions }
            .sortedBy { it.name.lowercase() }
        val csvFiles = files.filter { it.name.extension().equals("csv", ignoreCase = true) }

        for (media in mediaFiles) {
            val script = findScriptForMedia(media.name, csvFiles)
            if (script != null) {
                return AutoMatch(media = media, script = script)
            }
        }

        return null
    }

    private fun String.extension(): String =
        substringAfterLast('.', missingDelimiterValue = "")

    private fun String.stem(): String =
        substringBeforeLast('.', missingDelimiterValue = this)

    private fun String.normalizedTitleForMatch(): String {
        val withoutBracketNotes = replace(Regex("""[\[(（【].*?[\])）】]"""), "")
        return withoutBracketNotes
            .lowercase()
            .replace(Regex("""ufo\s*tw|ufotw|ufo|緩和|乳輪有|乳輪無"""), "")
            .filter { it.isLetterOrDigit() }
    }

    private fun String.similarityTo(other: String): Double {
        if (isEmpty() || other.isEmpty()) return 0.0
        if (this == other) return 1.0
        val distance = levenshteinDistance(other)
        val maxLength = maxOf(length, other.length)
        return 1.0 - (distance.toDouble() / maxLength.toDouble())
    }

    private fun String.levenshteinDistance(other: String): Int {
        var previous = IntArray(other.length + 1) { it }
        var current = IntArray(other.length + 1)

        for (i in indices) {
            current[0] = i + 1
            for (j in other.indices) {
                val cost = if (this[i] == other[j]) 0 else 1
                current[j + 1] = minOf(
                    current[j] + 1,
                    previous[j + 1] + 1,
                    previous[j] + cost
                )
            }
            val tmp = previous
            previous = current
            current = tmp
        }

        return previous[other.length]
    }
}

data class NamedDocument(
    val name: String,
    val uri: String
)

data class AutoMatch(
    val media: NamedDocument,
    val script: NamedDocument
)
