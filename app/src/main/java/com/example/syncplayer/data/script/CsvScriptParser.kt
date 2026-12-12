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
        val headerNames = header?.map { it.lowercase().replace(" ", "").replace("_", "") } ?: emptyList()

        // Detect dual-channel (5-column) format
        val isDualChannel = detectDualChannel(dataRows, headerNames)

        val timeColumn = header?.indexOfFirstName("at", "time", "timestamp", "t", "ms", "milliseconds", "seconds", "sec")
            ?.takeIf { it >= 0 } ?: 0
        val timeUnit = detectTimeUnit(header, dataRows, timeColumn, if (isDualChannel) 2 else detectPositionColumn(dataRows))

        val actions = if (isDualChannel) {
            parseDualChannel(dataRows, timeColumn, timeUnit)
        } else {
            val positionColumn = header?.indexOfFirstName("pos", "position", "p", "value", "stroke", "speed")
                ?.takeIf { it >= 0 } ?: detectPositionColumn(dataRows)
            val directionColumn = if (positionColumn == 2 && dataRows.looksLikeUfoDirectionRows()) 1 else null
            val positionScale = detectPositionScale(dataRows, positionColumn)
            dataRows.mapIndexedNotNull { index, row ->
                parseSingleChannelAction(
                    lineNumber = index + 1 + if (header == null) 0 else 1,
                    row = row,
                    timeColumn = timeColumn,
                    positionColumn = positionColumn,
                    directionColumn = directionColumn,
                    timeUnit = timeUnit,
                    positionScale = positionScale
                )
            }
        }
            .sortedBy { it.atMs }
            .distinctBy { it.atMs }
            .toList()

        require(actions.isNotEmpty()) { "CSV script has no actions." }
        Script(
            videoName = videoName,
            actions = actions,
            format = if (isDualChannel) ScriptFormat.VORZE_CSV else ScriptFormat.CSV
        )
    }

    private fun detectDualChannel(dataRows: List<List<String>>, headerNames: List<String>): Boolean {
        if (dataRows.isEmpty()) return false
        val maxCols = dataRows.maxOfOrNull { it.size } ?: return false
        if (maxCols < 5) return false

        // Check header hints for dual-channel
        val leftDirHint = headerNames.getOrNull(1)?.contains("left") == true || headerNames.getOrNull(1)?.contains("ldir") == true
        val rightDirHint = headerNames.getOrNull(3)?.contains("right") == true || headerNames.getOrNull(3)?.contains("rdir") == true
        if (leftDirHint && rightDirHint) return true

        // Heuristic: column 1 and 3 are all 0/1 (directions), column 2 and 4 have values > 1 (strengths)
        val col1Values = dataRows.mapNotNull { it.getOrNull(1)?.toDoubleOrNull() }
        val col2Values = dataRows.mapNotNull { it.getOrNull(2)?.toDoubleOrNull() }
        val col3Values = dataRows.mapNotNull { it.getOrNull(3)?.toDoubleOrNull() }
        val col4Values = dataRows.mapNotNull { it.getOrNull(4)?.toDoubleOrNull() }

        if (col1Values.isEmpty() || col2Values.isEmpty() || col3Values.isEmpty() || col4Values.isEmpty()) return false

        val col1IsDirection = col1Values.all { it == 0.0 || it == 1.0 }
        val col3IsDirection = col3Values.all { it == 0.0 || it == 1.0 }
        val col2HasStrength = col2Values.any { it > 1.0 }
        val col4HasStrength = col4Values.any { it > 1.0 }

        return col1IsDirection && col3IsDirection && col2HasStrength && col4HasStrength
    }

    private fun parseDualChannel(
        dataRows: List<List<String>>,
        timeColumn: Int,
        timeUnit: TimeUnit
    ): List<ScriptAction> {
        return dataRows.mapIndexedNotNull { index, row ->
            val rawTime = row.getOrNull(timeColumn)?.toDoubleOrNull() ?: return@mapIndexedNotNull null
            val rawLeftDir = row.getOrNull(1)?.toDoubleOrNull()
            val rawLeftPos = row.getOrNull(2)?.toDoubleOrNull()
            val rawRightDir = row.getOrNull(3)?.toDoubleOrNull()
            val rawRightPos = row.getOrNull(4)?.toDoubleOrNull()

            if (rawLeftDir == null || rawLeftPos == null || rawRightDir == null || rawRightPos == null) {
                return@mapIndexedNotNull null
            }

            val atMs = when (timeUnit) {
                TimeUnit.MILLISECONDS -> rawTime.roundToLong()
                TimeUnit.SECONDS -> (rawTime * 1000.0).roundToLong()
                TimeUnit.TENTHS_OF_SECONDS -> (rawTime * 100.0).roundToLong()
            }

            val leftPosition = rawLeftPos.roundToLong().toInt().coerceIn(0, 100)
            val rightPosition = rawRightPos.roundToLong().toInt().coerceIn(0, 100)
            val leftClockwise = rawLeftDir.toInt() == 1
            val rightClockwise = rawRightDir.toInt() == 1

            ScriptAction(
                atMs = atMs.coerceAtLeast(0L),
                position = leftPosition,
                clockwise = leftClockwise,
                rightPosition = rightPosition,
                rightClockwise = rightClockwise
            )
        }
    }

    private fun parseSingleChannelAction(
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
