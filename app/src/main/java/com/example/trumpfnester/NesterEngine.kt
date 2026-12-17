package com.example.trumpfnester

data class GridSolution(
    val part: DxfPart,
    val cols: Int,
    val rows: Int,
    val stepX: Double,
    val stepY: Double,
    val startX: Double,
    val startY: Double,
    val rotationAngle: Double,
    val placedList: List<PlacedPart>
)

object NesterEngine {
    fun calculateBestGrid(part: DxfPart, config: SheetConfig): GridSolution? {
        val usableW = config.sheetWidth - 2 * config.edgeMargin
        val usableH = config.sheetHeight - 2 * config.edgeMargin
        if (usableW <= 0 || usableH <= 0) return null

        fun eval(angle: Double): GridSolution {
            val rot90 = angle == 90.0
            val w = if (rot90) part.height else part.width
            val h = if (rot90) part.width else part.height
            val stepX = w + config.partSpacing
            val stepY = h + config.partSpacing

            val maxCols = if (usableW >= w) ((usableW - w) / stepX).toInt() + 1 else 0
            val maxRows = if (usableH >= h) ((usableH - h) / stepY).toInt() + 1 else 0

            val startX = if (rot90) config.edgeMargin + w else config.edgeMargin
            val startY = config.edgeMargin

            val placed = mutableListOf<PlacedPart>()
            var count = 0
            for (r in 0 until maxRows) {
                for (c in 0 until maxCols) {
                    if (count >= part.quantity) break
                    placed.add(PlacedPart(part, startX + c * stepX, startY + r * stepY, angle))
                    count++
                }
                if (count >= part.quantity) break
            }

            val actualRows = if (maxCols > 0 && count > 0) kotlin.math.ceil(count.toDouble() / maxCols).toInt() else 0
            val actualCols = minOf(maxCols, count)

            return GridSolution(part, actualCols, actualRows, stepX, stepY, startX, startY, angle, placed)
        }

        val sol0 = eval(0.0)
        val sol90 = eval(90.0)
        return if (sol90.placedList.size > sol0.placedList.size) sol90 else sol0
    }
    fun nest(parts: List<DxfPart>, config: SheetConfig): List<PlacedPart> {
        if (parts.size == 1) {
            return calculateBestGrid(parts.first(), config)?.placedList ?: emptyList()
        }

        val placed = mutableListOf<PlacedPart>()
        val allInstances = parts.flatMap { part -> List(part.quantity) { part } }
            .sortedByDescending { maxOf(it.width, it.height) }

        var cursorX = config.edgeMargin
        var cursorY = config.edgeMargin
        var currentRowHeight = 0.0

        val maxAllowedX = config.sheetWidth - config.edgeMargin
        val maxAllowedY = config.sheetHeight - config.edgeMargin

        for (part in allInstances) {
            var useW = part.width
            var useH = part.height
            var angle = 0.0

            if (cursorX + useW > maxAllowedX) {
                if (cursorX + part.height <= maxAllowedX && cursorY + part.width <= maxAllowedY) {
                    useW = part.height
                    useH = part.width
                    angle = 90.0
                }
            }

            if (cursorX + useW > maxAllowedX) {
                cursorX = config.edgeMargin
                cursorY += currentRowHeight + config.partSpacing
                currentRowHeight = 0.0

                if (part.width < part.height && cursorX + part.height <= maxAllowedX) {
                    useW = part.height
                    useH = part.width
                    angle = 90.0
                } else {
                    useW = part.width
                    useH = part.height
                    angle = 0.0
                }
            }

            if (cursorY + useH <= maxAllowedY && cursorX + useW <= maxAllowedX) {
                val insertX = if (angle == 90.0) cursorX + part.height else cursorX
                placed.add(PlacedPart(part, insertX, cursorY, angle))
                cursorX += useW + config.partSpacing
                if (useH > currentRowHeight) currentRowHeight = useH
            }
        }
        return placed
    }
}
