package com.example.trumpfnester

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object NesterEngine {

    private data class RectMm(val x1: Double, val y1: Double, val x2: Double, val y2: Double) {
        val w: Double get() = x2 - x1
        val h: Double get() = y2 - y1
        fun intersects(other: RectMm, clearance: Double = 0.0): Boolean {
            return !(x2 + clearance <= other.x1 || other.x2 + clearance <= x1 ||
                     y2 + clearance <= other.y1 || other.y2 + clearance <= y1)
        }
    }

    private data class HoleWindow(val localX: Double, val localY: Double, val w: Double, val h: Double)

    private fun extractInnerWindows(part: DxfPart): List<HoleWindow> {
        val windows = mutableListOf<HoleWindow>()
        part.contours.forEach { contour ->
            if (contour.isHole && !contour.isEngraving && contour.entities.isNotEmpty()) {
                var minX = Double.POSITIVE_INFINITY
                var minY = Double.POSITIVE_INFINITY
                var maxX = Double.NEGATIVE_INFINITY
                var maxY = Double.NEGATIVE_INFINITY
                contour.entities.forEach { ent ->
                    when (ent) {
                        is DxfEntity.Line -> {
                            minX = minOf(minX, ent.start.x, ent.end.x)
                            minY = minOf(minY, ent.start.y, ent.end.y)
                            maxX = maxOf(maxX, ent.start.x, ent.end.x)
                            maxY = maxOf(maxY, ent.start.y, ent.end.y)
                        }
                        is DxfEntity.Arc -> {
                            minX = minOf(minX, ent.center.x - ent.radius)
                            minY = minOf(minY, ent.center.y - ent.radius)
                            maxX = maxOf(maxX, ent.center.x + ent.radius)
                            maxY = maxOf(maxY, ent.center.y + ent.radius)
                        }
                    }
                }
                if (minX < maxX && minY < maxY) {
                    val isCircle = contour.entities.size == 1 && (contour.entities[0] as? DxfEntity.Arc)?.isFullCircle == true
                    if (isCircle) {
                        val r = (maxX - minX) / 2.0
                        val inscribedSide = r * 1.4142
                        val inset = (r * 2.0 - inscribedSide) / 2.0
                        windows.add(HoleWindow(minX + inset, minY + inset, inscribedSide, inscribedSide))
                    } else {
                        windows.add(HoleWindow(minX, minY, maxX - minX, maxY - minY))
                    }
                }
            }
        }
        return windows
    }

    fun nest(parts: List<DxfPart>, config: SheetConfig): List<PlacedPart> {
        val allInstances = mutableListOf<DxfPart>()
        for (part in parts) {
            repeat(part.quantity.coerceAtLeast(0)) {
                allInstances.add(part)
            }
        }
        val sorted = allInstances.sortedByDescending { it.width * it.height }
        val placed = mutableListOf<PlacedPart>()
        val occupiedRects = mutableListOf<RectMm>()
        val freeWindows = mutableListOf<RectMm>()

        val margin = config.edgeMargin
        val gap = config.partSpacing
        val maxSheetX = config.sheetWidth - margin
        val maxSheetY = config.sheetHeight - margin

        for (part in sorted) {
            val orientations = if (config.autoRotateForEconomy && kotlin.math.abs(part.width - part.height) > 0.5) {
                listOf(
                    Triple(0.0, part.width, part.height),
                    Triple(90.0, part.height, part.width)
                )
            } else {
                listOf(Triple(0.0, part.width, part.height))
            }

            var placedSuccessfully = false

            if (config.nestInScrapWindows && freeWindows.isNotEmpty()) {
                val sortedWins = freeWindows.sortedBy { it.w * it.h }
                for (wIdx in sortedWins.indices) {
                    val win = sortedWins[wIdx]
                    for ((rotAngle, pw, ph) in orientations) {
                        if (pw + 2 * gap <= win.w && ph + 2 * gap <= win.h) {
                            val px = win.x1 + gap
                            val py = win.y1 + gap
                            val candidate = RectMm(px, py, px + pw, py + ph)
                            if (occupiedRects.none { it.intersects(candidate, gap - 0.05) }) {
                                placed.add(PlacedPart(part = part, x = px, y = py, rotationAngle = rotAngle))
                                occupiedRects.add(candidate)
                                freeWindows.remove(win)
                                val rightRem = RectMm(px + pw, win.y1, win.x2, win.y2)
                                val bottomRem = RectMm(win.x1, py + ph, px + pw, win.y2)
                                if (rightRem.w > 15.0 && rightRem.h > 15.0) freeWindows.add(rightRem)
                                if (bottomRem.w > 15.0 && bottomRem.h > 15.0) freeWindows.add(bottomRem)
                                placedSuccessfully = true
                                break
                            }
                        }
                    }
                    if (placedSuccessfully) break
                }
            }

            if (!placedSuccessfully) {
                var bestScore = Double.POSITIVE_INFINITY
                var bestPlacement: Triple<Double, Double, Double>? = null

                for ((rotAngle, pw, ph) in orientations) {
                    val candXs = mutableListOf(margin)
                    val candYs = mutableListOf(margin)
                    occupiedRects.forEach { r ->
                        candXs.add(r.x2 + gap)
                        candYs.add(r.y2 + gap)
                    }

                    for (cx in candXs.distinct().sorted()) {
                        if (cx + pw > maxSheetX + 0.01) continue
                        for (cy in candYs.distinct().sorted()) {
                            if (cy + ph > maxSheetY + 0.01) continue
                            val candRect = RectMm(cx, cy, cx + pw, cy + ph)
                            if (occupiedRects.none { it.intersects(candRect, gap - 0.05) }) {
                                val score = if (config.autoRotateForEconomy) {
                                    max(cx + pw, cy + ph) * 1000.0 + cx * 2.0 + cy
                                } else {
                                    cy * 1000.0 + cx
                                }
                                if (score < bestScore) {
                                    bestScore = score
                                    bestPlacement = Triple(cx, cy, rotAngle)
                                }
                            }
                        }
                    }
                }

                bestPlacement?.let { (bx, by, bRot) ->
                    val rot90 = bRot == 90.0
                    val fw = if (rot90) part.height else part.width
                    val fh = if (rot90) part.width else part.height
                    placed.add(PlacedPart(part = part, x = bx, y = by, rotationAngle = bRot))
                    occupiedRects.add(RectMm(bx, by, bx + fw, by + fh))

                    if (config.nestInScrapWindows) {
                        extractInnerWindows(part).forEach { hw ->
                            val wx = if (rot90) bx + (part.height - hw.localY - hw.h) else bx + hw.localX
                            val wy = if (rot90) by + hw.localX else by + hw.localY
                            val ww = if (rot90) hw.h else hw.w
                            val wh = if (rot90) hw.w else hw.h
                            if (ww > 15.0 && wh > 15.0) {
                                freeWindows.add(RectMm(wx, wy, wx + ww, wy + wh))
                            }
                        }
                    }
                }
            }
        }
        return placed
    }

    // Разделение решётки на части: резы проходят ПОЛНОСТЬЮ от края 0 до противоположного края листа без отступов по 10 мм
    fun generateGridCuts(
        currentPlaced: List<PlacedPart>,
        config: SheetConfig,
        stepMm: Double = 500.0
    ): List<PlacedPart> {
        val realParts = currentPlaced.filter { !it.isGridCut }
        if (realParts.isEmpty()) return currentPlaced

        val clearance = config.partSpacing.coerceAtLeast(3.0)
        val partBoxes = realParts.map { p ->
            val rad = Math.toRadians(p.rotationAngle)
            val cosA = cos(rad)
            val sinA = sin(rad)
            val mx = if (p.mirrorX) -1.0 else 1.0
            val my = if (p.mirrorY) -1.0 else 1.0
            val corners = listOf(
                0.0 to 0.0,
                p.part.width * mx to 0.0,
                0.0 to p.part.height * my,
                p.part.width * mx to p.part.height * my
            ).map { (cx, cy) -> (p.x + cx * cosA - cy * sinA) to (p.y + cx * sinA + cy * cosA) }
            RectMm(
                corners.minOf { it.first } - clearance,
                corners.minOf { it.second } - clearance,
                corners.maxOf { it.first } + clearance,
                corners.maxOf { it.second } + clearance
            )
        }

        val maxUsedX = (partBoxes.maxOfOrNull { it.x2 } ?: config.sheetWidth).coerceAtMost(config.sheetWidth)
        val gridCuts = mutableListOf<PlacedPart>()
        var cutIdx = 1

        // Вертикальные резы сквозь весь лист от Y=0.0 до Y=sheetHeight
        val fullHeight = config.sheetHeight
        var xPos = stepMm
        while (xPos < maxUsedX + stepMm * 0.5 && xPos < config.sheetWidth - 15.0) {
            var safeX = xPos
            while (safeX < config.sheetWidth - 15.0 && partBoxes.any { safeX in it.x1..it.x2 }) {
                safeX += 10.0
            }
            if (safeX < config.sheetWidth - 15.0) {
                val lineContour = DxfContour(
                    entities = listOf(DxfEntity.Line(Point2D(0.0, 0.0), Point2D(0.0, fullHeight))),
                    isHole = false,
                    isEngraving = false
                )
                val cutPart = DxfPart(
                    name = "GRID_V_$cutIdx",
                    contours = listOf(lineContour),
                    width = 0.2,
                    height = fullHeight,
                    quantity = 1
                )
                gridCuts.add(PlacedPart(part = cutPart, x = safeX, y = 0.0, isGridCut = true))
                cutIdx++
                xPos = safeX + stepMm
            } else {
                break
            }
        }

        // Горизонтальные резы сквозь весь лист от X=0.0 до X=sheetWidth
        val fullWidth = config.sheetWidth
        var yPos = stepMm
        while (yPos < config.sheetHeight - 15.0) {
            var safeY = yPos
            while (safeY < config.sheetHeight - 15.0 && partBoxes.any { safeY in it.y1..it.y2 }) {
                safeY += 10.0
            }
            if (safeY < config.sheetHeight - 15.0) {
                val lineContour = DxfContour(
                    entities = listOf(DxfEntity.Line(Point2D(0.0, 0.0), Point2D(fullWidth, 0.0))),
                    isHole = false,
                    isEngraving = false
                )
                val cutPart = DxfPart(
                    name = "GRID_H_$cutIdx",
                    contours = listOf(lineContour),
                    width = fullWidth,
                    height = 0.2,
                    quantity = 1
                )
                gridCuts.add(PlacedPart(part = cutPart, x = 0.0, y = safeY, isGridCut = true))
                cutIdx++
                yPos = safeY + stepMm
            } else {
                break
            }
        }

        return realParts + gridCuts
    }
}

