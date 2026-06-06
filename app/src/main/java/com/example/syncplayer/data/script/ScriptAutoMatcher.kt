package com.example.syncplayer.data.script

object ScriptAutoMatcher {
    private val mediaExtensions = setOf("mp3", "wav", "mp4")

    fun findScriptForMedia(mediaName: String, scripts: List<NamedDocument>): NamedDocument? {
        val mediaStem = mediaName.stem()
        return scripts
            .filter { it.name.extension().equals("csv", ignoreCase = true) }
            .sortedBy { it.name.lowercase() }
            .firstOrNull { csv ->
                val csvStem = csv.name.stem()
                csvStem.equals(mediaStem, ignoreCase = true) ||
                    csvStem.equals("${mediaStem}ufo", ignoreCase = true)
            }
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
}

data class NamedDocument(
    val name: String,
    val uri: String
)

data class AutoMatch(
    val media: NamedDocument,
    val script: NamedDocument
)
