package com.example.trumpfnester

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object NesterEngine {

    private data class RectMm(val x1: Double, val y1: Double, val x2: Double, val y2: Double) {
        val w: Double get() = x2 - x1
        val h: Double get() = y2 - y1
        fun intersects(other: RectMm, clearance: Double = 0.0): Boolean {
            return !(x2 + clearance <= other.x1 + 1e-4 || other.x2 + clearance <= x1 + 1e-4 ||
                     y2 + clearance <= other.y1 + 1e-4 || other.y2 + clearance <= y1 + 1e-4)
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
        return nestWithStats(parts, config).placedParts
    }

    fun nestWithStats(parts: List<DxfPart>, config: SheetConfig): NestResult {
        val allInstances = mutableListOf<DxfPart>()
        for (part in parts) {
            repeat(part.quantity.coerceAtLeast(0)) {
                allInstances.add(part)
            }
        }
        if (allInstances.isEmpty()) return NestResult(emptyList(), 0, 0)

        val sorted = allInstances.sortedByDescending { it.width * it.height }
        val placed = mutableListOf<PlacedPart>()
        val occupiedRects = mutableListOf<RectMm>()
        val freeWindows = mutableListOf<RectMm>()

        val margin = config.edgeMargin
        val gap = config.partSpacing
        val minSheetX = margin
        val minSheetY = margin
        val maxSheetX = config.sheetWidth - margin
        val maxSheetY = config.sheetHeight - margin
        val alignRight = config.nestAlignment == NestAlignment.BOTTOM_RIGHT || config.nestAlignment == NestAlignment.TOP_RIGHT
        val alignBottom = config.nestAlignment == NestAlignment.BOTTOM_LEFT || config.nestAlignment == NestAlignment.BOTTOM_RIGHT

        val candXs = mutableListOf(if (alignRight) maxSheetX else minSheetX)
        val candYs = mutableListOf(if (alignBottom) maxSheetY else minSheetY)
        var unplacedCount = 0

        for (part in sorted) {
            val orientations = when (config.nestOrientation) {
                NestOrientation.ALONG_X -> listOf(Triple(0.0, part.width, part.height))
                NestOrientation.ACROSS_Y -> listOf(Triple(90.0, part.height, part.width))
                NestOrientation.AUTO -> if (config.autoRotateForEconomy && abs(part.width - part.height) > 0.5) {
                    listOf(Triple(0.0, part.width, part.height), Triple(90.0, part.height, part.width))
                } else {
                    listOf(Triple(0.0, part.width, part.height))
                }
            }

            var placedSuccessfully = false

            if (config.nestInScrapWindows && freeWindows.isNotEmpty()) {
                val sortedWins = freeWindows.sortedBy { it.w * it.h }
                for (win in sortedWins) {
                    for ((rotAngle, pw, ph) in orientations) {
                        if (pw + 2 * gap <= win.w && ph + 2 * gap <= win.h) {
                            val px = win.x1 + gap
                            val py = win.y1 + gap
                            val candidate = RectMm(px, py, px + pw, py + ph)
                            if (occupiedRects.none { it.intersects(candidate, gap - 0.02) }) {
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

                val orderedXs = if (alignRight) candXs.distinct().sortedDescending() else candXs.distinct().sorted()
                val orderedYs = if (alignBottom) candYs.distinct().sortedDescending() else candYs.distinct().sorted()

                for ((rotAngle, pw, ph) in orientations) {
                    for (cyAnchor in orderedYs) {
                        val cy = if (alignBottom) cyAnchor - ph else cyAnchor
                        if (cy < minSheetY - 0.01 || cy + ph > maxSheetY + 0.01) continue

                        for (cxAnchor in orderedXs) {
                            val cx = if (alignRight) cxAnchor - pw else cxAnchor
                            if (cx < minSheetX - 0.01 || cx + pw > maxSheetX + 0.01) continue

                            val candRect = RectMm(cx, cy, cx + pw, cy + ph)
                            if (occupiedRects.none { it.intersects(candRect, gap - 0.02) }) {
                                val distY = if (alignBottom) (maxSheetY - (cy + ph)) else (cy - minSheetY)
                                val distX = if (alignRight) (maxSheetX - (cx + pw)) else (cx - minSheetX)
                                val score = distY * 10000.0 + distX
                                if (score < bestScore) {
                                    bestScore = score
                                    bestPlacement = Triple(cx, cy, rotAngle)
                                }
                                break
                            }
                        }
                    }
                }

                if (bestPlacement != null) {
                    val (bx, by, bRot) = bestPlacement
                    val rot90 = bRot == 90.0
                    val fw = if (rot90) part.height else part.width
                    val fh = if (rot90) part.width else part.height
                    placed.add(PlacedPart(part = part, x = bx, y = by, rotationAngle = bRot))
                    occupiedRects.add(RectMm(bx, by, bx + fw, by + fh))

                    if (alignRight) candXs.add(bx - gap) else candXs.add(bx + fw + gap)
                    if (alignBottom) candYs.add(by - gap) else candYs.add(by + fh + gap)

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
                } else {
                    unplacedCount++
                }
            }
        }
        return NestResult(placed, placed.size, unplacedCount)
    }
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
            } else break
        }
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
            } else break
        }

        return realParts + gridCuts
    }
}
