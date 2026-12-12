package com.example.syncplayer.data.subtitle

import com.example.syncplayer.data.script.NamedDocument

object SubtitleAutoMatcher {
    private val subtitleExtensions = setOf("srt", "ass", "ssa", "vtt")

    fun findSubtitleForMedia(mediaName: String, subtitles: List<NamedDocument>): NamedDocument? {
        val mediaStem = mediaName.stem()
        return subtitles
            .filter { it.name.extension().lowercase() in subtitleExtensions }
            .sortedBy { it.name.lowercase() }
            .firstOrNull { sub ->
                val subStem = sub.name.stem()
                subStem.equals(mediaStem, ignoreCase = true) ||
                    subStem.equals(mediaName, ignoreCase = true)
            }
    }

    private fun String.extension(): String =
        substringAfterLast('.', missingDelimiterValue = "")

    private fun String.stem(): String =
        substringBeforeLast('.', missingDelimiterValue = this)
}
