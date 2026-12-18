package com.example.trumpfnester

import kotlin.math.*

object NesterEngine {

    private data class RectMm(val x1: Double, val y1: Double, val x2: Double, val y2: Double) {
        fun overlaps(other: RectMm, gap: Double): Boolean =
            x1 < other.x2 + gap - 0.01 && x2 + gap - 0.01 > other.x1 &&
            y1 < other.y2 + gap - 0.01 && y2 + gap - 0.01 > other.y1
    }

    // Плотная укладка Bottom-Left (прижатие деталей максимально близко друг к другу от нижнего края вверх)
    fun nest(parts: List<DxfPart>, config: SheetConfig): List<PlacedPart> {
        if (parts.isEmpty()) return emptyList()

        val margin = config.edgeMargin
        val gap = config.partSpacing
        val sW = config.sheetWidth
        val sH = config.sheetHeight

        val maxX = sW - margin
        val minY = margin
        val maxY = sH - margin

        if (maxX <= margin || maxY <= minY) return emptyList()

        val placed = mutableListOf<PlacedPart>()
        val occupiedRects = mutableListOf<RectMm>()

        // Сортируем от крупных деталей к мелким, чтобы мелкие потом уложились в отходы/окна крупных
        val instances = parts.flatMap { p -> List(p.quantity) { p } }
            .sortedByDescending { it.width * it.height }

        val candidateAngles = if (config.autoRotateForEconomy) listOf(0.0, 90.0, 180.0, 270.0) else listOf(0.0)

        for (part in instances) {
            var bestPlacement: PlacedPart? = null
            var bestRect: RectMm? = null
            var bestScore = Double.MAX_VALUE // Минимизируем X (плотное прижатие влево), затем (maxY - y2) (прижатие вниз)

            for (angle in candidateAngles) {
                val rot90or270 = (angle == 90.0 || angle == 270.0)
                val effW = if (rot90or270) part.height else part.width
                val effH = if (rot90or270) part.width else part.height

                if (effW > maxX - margin + 0.01 || effH > maxY - minY + 0.01) continue

                // Собираем опорные координаты X и Y (от краёв листа, границ уже уложенных деталей и внутренних окон)
                val candXs = mutableSetOf(margin)
                val candYs = mutableSetOf(maxY - effH)

                occupiedRects.forEach { r ->
                    candXs.add(r.x2 + gap)
                    candXs.add(r.x1)
                    if (r.x1 - gap - effW >= margin) candXs.add(r.x1 - gap - effW)

                    candYs.add(r.y1 - gap - effH)
                    candYs.add(r.y2 + gap)
                    candYs.add(r.y1)
                    candYs.add(r.y2 - effH)
                }

                // Если включена укладка в окна/отходы внутри сложных деталей — добавляем координаты внутренних отверстий
                if (config.nestInScrapWindows) {
                    placed.forEach { host ->
                        host.part.contours.filter { it.isHole && !it.isEngraving }.forEach { hole ->
                            val hb = getContourBoundsOnSheet(host, hole)
                            val innerW = (hb[2] - hb[0]) - 2.0 * gap
                            val innerH = (hb[3] - hb[1]) - 2.0 * gap
                            if (innerW >= effW && innerH >= effH) {
                                candXs.add(hb[0] + gap)
                                candYs.add(hb[3] - gap - effH)
                            }
                        }
                    }
                }

                for (cx in candXs.sorted()) {
                    if (cx < margin - 0.01 || cx + effW > maxX + 0.01) continue
                    for (cy in candYs.sortedDescending()) {
                        if (cy < minY - 0.01 || cy + effH > maxY + 0.01) continue

                        val candRect = RectMm(cx, cy, cx + effW, cy + effH)
                        val collides = occupiedRects.anyIndexedOverlap(candRect, gap, placed, part, config.nestInScrapWindows)
                        if (!collides) {
                            // Приоритет: плотно к левому краю (cx) и к нижнему краю (maxY - (cy + effH))
                            val score = cx * 10000.0 + (maxY - (cy + effH))
                            if (score < bestScore) {
                                bestScore = score
                                bestRect = candRect
                                val (insX, insY) = computeInsertPointForAngle(cx, cy, part.width, part.height, angle)
                                bestPlacement = PlacedPart(part, insX, insY, angle)
                            }
                        }
                    }
                }
            }

            if (bestPlacement != null && bestRect != null) {
                placed.add(bestPlacement)
                occupiedRects.add(bestRect)
            }
        }
        return placed
    }
    private fun List<RectMm>.anyIndexedOverlap(
        cand: RectMm,
        gap: Double,
        placed: List<PlacedPart>,
        newPart: DxfPart,
        allowInWindow: Boolean
    ): Boolean {
        for (i in indices) {
            val r = this[i]
            if (!cand.overlaps(r, gap)) continue

            // Если включена укладка в отход внутри детали, проверяем, не помещается ли деталь целиком в окно host-детали
            if (allowInWindow && i < placed.size) {
                val host = placed[i]
                val fitsInsideWindow = host.part.contours.any { hole ->
                    if (!hole.isHole || hole.isEngraving) return@any false
                    val hb = getContourBoundsOnSheet(host, hole)
                    cand.x1 >= hb[0] + gap - 0.01 &&
                        cand.x2 <= hb[2] - gap + 0.01 &&
                        cand.y1 >= hb[1] + gap - 0.01 &&
                        cand.y2 <= hb[3] - gap + 0.01
                }
                if (fitsInsideWindow) continue
            }
            return true
        }
        return false
    }

    private fun computeInsertPointForAngle(leftX: Double, topY: Double, w: Double, h: Double, angle: Double): Pair<Double, Double> {
        return when (((angle.roundToInt() % 360) + 360) % 360) {
            90 -> (leftX + h) to topY
            180 -> (leftX + w) to (topY + h)
            270 -> leftX to (topY + w)
            else -> leftX to topY
        }
    }

    private fun getContourBoundsOnSheet(placed: PlacedPart, contour: DxfContour): List<Double> {
        val rad = Math.toRadians(placed.rotationAngle)
        val cosA = cos(rad); val sinA = sin(rad)
        val mx = if (placed.mirrorX) -1.0 else 1.0
        val my = if (placed.mirrorY) -1.0 else 1.0

        val pts = mutableListOf<Point2D>()
        contour.entities.forEach { e ->
            when (e) {
                is DxfEntity.Line -> { pts.add(e.start); pts.add(e.end) }
                is DxfEntity.Arc -> {
                    if (e.isFullCircle) {
                        pts.add(Point2D(e.center.x - e.radius, e.center.y - e.radius))
                        pts.add(Point2D(e.center.x + e.radius, e.center.y + e.radius))
                    } else {
                        pts.add(e.start); pts.add(e.end)
                    }
                }
            }
        }
        if (pts.isEmpty()) return listOf(placed.x, placed.y, placed.x, placed.y)
        val mapped = pts.map { pt ->
            val sx = pt.x * mx; val sy = pt.y * my
            (placed.x + sx * cosA - sy * sinA) to (placed.y + sx * sinA + sy * cosA)
        }
        return listOf(
            mapped.minOf { it.first },
            mapped.minOf { it.second },
            mapped.maxOf { it.first },
            mapped.maxOf { it.second }
        )
    }
    // Генерация резов разделения решётки (скелета) на удобные для съёма части
    fun generateGridCuts(placedParts: List<PlacedPart>, config: SheetConfig, stepMm: Double = 500.0): List<PlacedPart> {
        // Удаляем старые резы решётки перед пересчётом
        val partsOnly = placedParts.filter { !it.isGridCut }
        if (partsOnly.isEmpty()) return emptyList()

        val sW = config.sheetWidth
        val sH = config.sheetHeight
        val clearance = config.partSpacing.coerceAtLeast(3.0)
        val edge = config.edgeMargin.coerceAtLeast(2.0)

        // Габариты всех деталей на листе
        val partBoxes = partsOnly.map { p ->
            val rad = Math.toRadians(p.rotationAngle)
            val cosA = cos(rad); val sinA = sin(rad)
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

        val gridCuts = mutableListOf<PlacedPart>()
        var cutIdx = 1

        // 1. Вертикальные резы разделения скелета через заданный шаг (например, каждые 500 мм)
        var gx = stepMm
        while (gx < sW - 50.0) {
            // Находим свободные вертикальные интервалы по Y, не пересекающие ни одну деталь
            val blocked = partBoxes.filter { gx in it.x1..it.x2 }.sortedBy { it.y1 }
            var curY = edge
            for (b in blocked) {
                if (b.y1 - curY >= 40.0) {
                    val segLen = b.y1 - curY
                    val cutPart = DxfPart(
                        name = "GRID_V_$cutIdx",
                        contours = listOf(DxfContour(listOf(DxfEntity.Line(Point2D(0.0, 0.0), Point2D(0.0, segLen))), isHole = false)),
                        width = 0.2,
                        height = segLen
                    )
                    gridCuts.add(PlacedPart(cutPart, gx, curY, 0.0, isGridCut = true))
                    cutIdx++
                }
                curY = maxOf(curY, b.y2)
            }
            if ((sH - edge) - curY >= 40.0) {
                val segLen = (sH - edge) - curY
                val cutPart = DxfPart(
                    name = "GRID_V_$cutIdx",
                    contours = listOf(DxfContour(listOf(DxfEntity.Line(Point2D(0.0, 0.0), Point2D(0.0, segLen))), isHole = false)),
                    width = 0.2,
                    height = segLen
                )
                gridCuts.add(PlacedPart(cutPart, gx, curY, 0.0, isGridCut = true))
                cutIdx++
            }
            gx += stepMm
        }

        // 2. Горизонтальный рез отсечения свободного остатка листа справа от раскладки
        val maxUsedX = partBoxes.maxOfOrNull { it.x2 } ?: edge
        if (sW - maxUsedX >= 80.0 && maxUsedX > edge + 20.0) {
            val cutLen = sH - 2.0 * edge
            if (cutLen > 50.0) {
                val cutPart = DxfPart(
                    name = "GRID_TRIM_$cutIdx",
                    contours = listOf(DxfContour(listOf(DxfEntity.Line(Point2D(0.0, 0.0), Point2D(0.0, cutLen))), isHole = false)),
                    width = 0.2,
                    height = cutLen
                )
                gridCuts.add(PlacedPart(cutPart, maxUsedX, edge, 0.0, isGridCut = true))
            }
        }

        return partsOnly + gridCuts
    }
}
