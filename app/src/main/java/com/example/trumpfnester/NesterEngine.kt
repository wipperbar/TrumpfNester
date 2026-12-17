package com.example.trumpfnester

import kotlin.math.ceil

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
        val usableW = config.sheetWidth - 2.0 * config.edgeMargin
        val usableH = config.sheetHeight - 2.0 * config.edgeMargin
        if (usableW <= 0.0 || usableH <= 0.0 || part.width <= 0.0 || part.height <= 0.0) return null

        fun eval(angle: Double): GridSolution {
            val rot90 = (angle == 90.0)
            val effW = if (rot90) part.height else part.width
            val effH = if (rot90) part.width else part.height

            val stepX = effW + config.partSpacing
            val stepY = effH + config.partSpacing

            val maxCols = if (usableW + 0.001 >= effW) ((usableW - effW + 0.001) / stepX).toInt() + 1 else 0
            val maxRows = if (usableH + 0.001 >= effH) ((usableH - effH + 0.001) / stepY).toInt() + 1 else 0

            // Старт по X от левого края + отступ (при повороте на 90° сдвиг на effW)
            val startX = if (rot90) config.edgeMargin + effW else config.edgeMargin
            // Старт по Y от противоположного (нижнего) края листа вверх
            val startY = config.sheetHeight - config.edgeMargin - effH

            val placed = mutableListOf<PlacedPart>()
            var count = 0
            for (r in 0 until maxRows) {
                for (c in 0 until maxCols) {
                    if (count >= part.quantity) break
                    placed.add(
                        PlacedPart(
                            part = part,
                            x = startX + c * stepX,
                            y = startY - r * stepY,
                            rotationAngle = angle
                        )
                    )
                    count++
                }
                if (count >= part.quantity) break
            }

            val actualRows = if (maxCols > 0 && count > 0) ceil(count.toDouble() / maxCols).toInt() else 0
            val actualCols = minOf(maxCols, count)

            // Для цикла FOR ROW в LST используем отрицательный шаг -stepY, т.к. идём от низа листа вверх
            return GridSolution(part, actualCols, actualRows, stepX, -stepY, startX, startY, angle, placed)
        }

        val sol0 = eval(0.0)
        val sol90 = eval(90.0)
        return if (sol90.placedList.size > sol0.placedList.size) sol90 else sol0
    }

    fun nest(parts: List<DxfPart>, config: SheetConfig): List<PlacedPart> {
        if (parts.isEmpty()) return emptyList()
        if (parts.size == 1) {
            return calculateBestGrid(parts.first(), config)?.placedList ?: emptyList()
        }

        val placed = mutableListOf<PlacedPart>()
        val allInstances = parts.flatMap { part -> List(part.quantity) { part } }
            .sortedByDescending { maxOf(it.width, it.height) }

        var cursorX = config.edgeMargin
        var cursorBottomY = config.sheetHeight - config.edgeMargin
        var currentRowHeight = 0.0

        val maxAllowedX = config.sheetWidth - config.edgeMargin + 0.001
        val minAllowedY = config.edgeMargin - 0.001

        for (part in allInstances) {
            var effW = part.width
            var effH = part.height
            var angle = 0.0

            if (cursorX + effW > maxAllowedX) {
                if (cursorX + part.height <= maxAllowedX && cursorBottomY - part.width >= minAllowedY) {
                    effW = part.height
                    effH = part.width
                    angle = 90.0
                }
            }

            if (cursorX + effW > maxAllowedX) {
                cursorX = config.edgeMargin
                cursorBottomY -= (currentRowHeight + config.partSpacing)
                currentRowHeight = 0.0

                if (part.width < part.height && cursorX + part.height <= maxAllowedX && cursorBottomY - part.width >= minAllowedY) {
                    effW = part.height
                    effH = part.width
                    angle = 90.0
                } else {
                    effW = part.width
                    effH = part.height
                    angle = 0.0
                }
            }

            val topY = cursorBottomY - effH
            if (topY >= minAllowedY && cursorX + effW <= maxAllowedX) {
                val insertX = if (angle == 90.0) cursorX + effW else cursorX
                placed.add(PlacedPart(part, insertX, topY, angle))
                cursorX += effW + config.partSpacing
                if (effH > currentRowHeight) currentRowHeight = effH
            }
        }
        return placed
    }
}
