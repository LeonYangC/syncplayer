package com.example.syncplayer.data.script

import com.example.syncplayer.domain.model.Script
import com.example.syncplayer.domain.model.ScriptAction
import com.example.syncplayer.domain.model.ScriptFormat
import kotlin.math.roundToLong

class CsvScriptParser {
    fun parse(videoName: String, csvText: String): Result<Script> = runCatching {
        val rows = csvText
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { splitCsvLine(it) }
            .filter { it.size >= 2 }
            .toList()

        require(rows.isNotEmpty()) { "CSV script has no rows." }

        val header = rows.first().takeIf { row -> row.any { it.toDoubleOrNull() == null } }
        val dataRows = if (header != null) rows.drop(1) else rows
        val timeColumn = header?.indexOfFirstName("at", "time", "timestamp", "t", "ms", "milliseconds", "seconds", "sec")
            ?.takeIf { it >= 0 } ?: 0
        val positionColumn = header?.indexOfFirstName("pos", "position", "p", "value", "stroke", "speed")
            ?.takeIf { it >= 0 } ?: detectPositionColumn(dataRows)
        val directionColumn = if (positionColumn == 2 && dataRows.looksLikeUfoDirectionRows()) 1 else null
        val timeUnit = detectTimeUnit(header, dataRows, timeColumn, positionColumn)
        val positionScale = detectPositionScale(dataRows, positionColumn)

        val actions = dataRows
            .mapIndexedNotNull { index, row ->
                parseAction(
                    lineNumber = index + 1 + if (header == null) 0 else 1,
                    row = row,
                    timeColumn = timeColumn,
                    positionColumn = positionColumn,
                    directionColumn = directionColumn,
                    timeUnit = timeUnit,
                    positionScale = positionScale
                )
            }
            .sortedBy { it.atMs }
            .distinctBy { it.atMs }
            .toList()

        require(actions.isNotEmpty()) { "CSV script has no actions." }
        Script(
            videoName = videoName,
            actions = actions,
            format = ScriptFormat.CSV
        )
    }

    private fun parseAction(
        lineNumber: Int,
        row: List<String>,
        timeColumn: Int,
        positionColumn: Int,
        directionColumn: Int?,
        timeUnit: TimeUnit,
        positionScale: PositionScale
    ): ScriptAction? {
        val rawTime = row.getOrNull(timeColumn)?.toDoubleOrNull() ?: return null
        val rawPosition = row.getOrNull(positionColumn)?.toDoubleOrNull()
            ?: error("Invalid CSV position at line $lineNumber: ${row.joinToString(",")}")

        val atMs = when (timeUnit) {
            TimeUnit.MILLISECONDS -> rawTime.roundToLong()
            TimeUnit.SECONDS -> (rawTime * 1000.0).roundToLong()
            TimeUnit.TENTHS_OF_SECONDS -> (rawTime * 100.0).roundToLong()
        }
        val position = when (positionScale) {
            PositionScale.ZERO_TO_ONE -> (rawPosition * 100.0).roundToLong()
            PositionScale.ZERO_TO_ONE_HUNDRED -> rawPosition.roundToLong()
        }

        return ScriptAction(
            atMs = atMs.coerceAtLeast(0L),
            position = position.toInt().coerceIn(0, 100),
            clockwise = directionColumn?.let { row.getOrNull(it)?.toIntOrNull() == 1 }
        )
    }

    private fun splitCsvLine(line: String): List<String> {
        val delimiter = when {
            line.contains('\t') -> '\t'
            line.contains(';') && !line.contains(',') -> ';'
            else -> ','
        }
        return line
            .split(delimiter)
            .map { it.trim().trim('"') }
            .filter { it.isNotEmpty() }
    }

    private fun detectTimeUnit(
        header: List<String>?,
        dataRows: List<List<String>>,
        timeColumn: Int,
        positionColumn: Int
    ): TimeUnit {
        val headerName = header?.getOrNull(timeColumn)?.lowercase().orEmpty()
        if ("ms" in headerName || "millisecond" in headerName) return TimeUnit.MILLISECONDS
        if ("sec" in headerName || headerName == "s") return TimeUnit.SECONDS
        if (positionColumn == 2 && dataRows.looksLikeUfoDirectionRows()) return TimeUnit.TENTHS_OF_SECONDS

        val values = dataRows.mapNotNull { it.getOrNull(timeColumn)?.toDoubleOrNull() }
        if (values.any { it % 1.0 != 0.0 }) return TimeUnit.SECONDS
        val medianDelta = values
            .zipWithNext { previous, current -> current - previous }
            .filter { it > 0.0 }
            .sorted()
            .let { deltas -> deltas.getOrNull(deltas.size / 2) }
        if (medianDelta != null && medianDelta < 50.0) return TimeUnit.MILLISECONDS

        val max = values.maxOrNull() ?: return TimeUnit.MILLISECONDS
        return if (max <= 10_000.0) TimeUnit.SECONDS else TimeUnit.MILLISECONDS
    }

    private fun detectPositionColumn(dataRows: List<List<String>>): Int {
        val maxColumnCount = dataRows.maxOfOrNull { it.size } ?: return 1
        if (maxColumnCount >= 3) {
            if (dataRows.looksLikeUfoDirectionRows()) return 2
        }
        return 1
    }

    private fun List<List<String>>.looksLikeUfoDirectionRows(): Boolean {
        val secondColumnValues = mapNotNull { it.getOrNull(1)?.toDoubleOrNull() }
        val thirdColumnValues = mapNotNull { it.getOrNull(2)?.toDoubleOrNull() }
        val secondLooksLikeDirection = secondColumnValues.isNotEmpty() &&
            secondColumnValues.all { it == 0.0 || it == 1.0 }
        val thirdLooksLikeMovement = thirdColumnValues.any { it > 1.0 }
        return secondLooksLikeDirection && thirdLooksLikeMovement
    }

    private fun detectPositionScale(
        dataRows: List<List<String>>,
        positionColumn: Int
    ): PositionScale {
        val values = dataRows.mapNotNull { it.getOrNull(positionColumn)?.toDoubleOrNull() }
        val min = values.minOrNull() ?: return PositionScale.ZERO_TO_ONE_HUNDRED
        val max = values.maxOrNull() ?: return PositionScale.ZERO_TO_ONE_HUNDRED
        return if (min >= 0.0 && max <= 1.0) {
            PositionScale.ZERO_TO_ONE
        } else {
            PositionScale.ZERO_TO_ONE_HUNDRED
        }
    }

    private fun List<String>.indexOfFirstName(vararg names: String): Int =
        indexOfFirst { cell ->
            val normalized = cell.lowercase().replace(" ", "").replace("_", "")
            names.any { normalized == it || normalized.contains(it) }
        }

    private enum class TimeUnit {
        MILLISECONDS,
        SECONDS,
        TENTHS_OF_SECONDS
    }

    private enum class PositionScale {
        ZERO_TO_ONE,
        ZERO_TO_ONE_HUNDRED
    }
}
