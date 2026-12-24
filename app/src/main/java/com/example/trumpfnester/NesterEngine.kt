package com.example.trumpfnester

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

// === БЛОК 1: СТРУКТУРЫ ГАБАРИТОВ, БЫСТРАЯ СЕТКА ЗАНЯТОСТИ И ПРОВЕРКА ЗАЗОРА ===
object NesterEngine {

    private data class RectMm(val x1: Double, val y1: Double, val x2: Double, val y2: Double) {
        val w: Double get() = x2 - x1
        val h: Double get() = y2 - y1
        fun intersects(other: RectMm, clearance: Double = 1.0): Boolean {
            return !(x2 + clearance <= other.x1 + 1e-4 || other.x2 + clearance <= x1 + 1e-4 ||
                     y2 + clearance <= other.y1 + 1e-4 || other.y2 + clearance <= y1 + 1e-4)
        }
    }

    private data class SegMm(val x1: Double, val y1: Double, val x2: Double, val y2: Double)

    private fun pointToSegDist(px: Double, py: Double, s: SegMm): Double {
        val dx = s.x2 - s.x1
        val dy = s.y2 - s.y1
        val len2 = dx * dx + dy * dy
        if (len2 < 1e-9) return hypot(px - s.x1, py - s.y1)
        val t = (((px - s.x1) * dx + (py - s.y1) * dy) / len2).coerceIn(0.0, 1.0)
        return hypot(px - (s.x1 + t * dx), py - (s.y1 + t * dy))
    }

    private fun ccwOrder(ax: Double, ay: Double, bx: Double, by: Double, cx: Double, cy: Double): Boolean =
        (cy - ay) * (bx - ax) > (by - ay) * (cx - ax)

    private fun segmentsCross(a: SegMm, b: SegMm): Boolean {
        return (ccwOrder(a.x1, a.y1, b.x1, b.y1, b.x2, b.y2) != ccwOrder(a.x2, a.y2, b.x1, b.y1, b.x2, b.y2)) &&
               (ccwOrder(a.x1, a.y1, a.x2, a.y2, b.x1, b.y1) != ccwOrder(a.x1, a.y1, a.x2, a.y2, b.x2, b.y2))
    }

    private fun segToSegDist(a: SegMm, b: SegMm): Double {
        if (segmentsCross(a, b)) return 0.0
        return minOf(
            pointToSegDist(a.x1, a.y1, b),
            pointToSegDist(a.x2, a.y2, b),
            pointToSegDist(b.x1, b.y1, a),
            pointToSegDist(b.x2, b.y2, a)
        )
    }

    private fun isPointInSegPoly(px: Double, py: Double, poly: List<SegMm>): Boolean {
        var inside = false
        for (s in poly) {
            if ((s.y1 > py) != (s.y2 > py)) {
                val xInt = (s.x2 - s.x1) * (py - s.y1) / ((s.y2 - s.y1).takeIf { abs(it) > 1e-9 } ?: 1e-9) + s.x1
                if (px < xInt) inside = !inside
            }
        }
        return inside
    }
 // === БЛОК 2: ШАБЛОНЫ КОНТУРОВ (0°, 90°, 180°, 270°) И ПОИСК КАРМАНОВ/ОТВЕРСТИЙ ===
    private fun buildRotatedTemplate(part: DxfPart, rotDeg: Double): Triple<Double, Double, List<SegMm>> {
        val rad = Math.toRadians(rotDeg)
        val cosA = cos(rad)
        val sinA = sin(rad)
        fun rotPt(lx: Double, ly: Double): Pair<Double, Double> =
            (lx * cosA - ly * sinA) to (lx * sinA + ly * cosA)

        val rawSegs = mutableListOf<SegMm>()
        part.contours.forEach { c ->
            if (!c.isHole && !c.isEngraving) {
                c.entities.forEach { e ->
                    when (e) {
                        is DxfEntity.Line -> {
                            val p1 = rotPt(e.start.x, e.start.y)
                            val p2 = rotPt(e.end.x, e.end.y)
                            rawSegs.add(SegMm(p1.first, p1.second, p2.first, p2.second))
                        }
                        is DxfEntity.Arc -> {
                            val steps = if (e.isFullCircle) 16 else 6
                            val sRad = Math.toRadians(e.startAngleDeg)
                            val sweep = if (e.isFullCircle) 360.0 else ((e.endAngleDeg - e.startAngleDeg + 360.0) % 360.0)
                            var prev = rotPt(e.center.x + e.radius * cos(sRad), e.center.y + e.radius * sin(sRad))
                            for (st in 1..steps) {
                                val ang = sRad + Math.toRadians(sweep * st / steps)
                                val cur = rotPt(e.center.x + e.radius * cos(ang), e.center.y + e.radius * sin(ang))
                                rawSegs.add(SegMm(prev.first, prev.second, cur.first, cur.second))
                                prev = cur
                            }
                        }
                    }
                }
            }
        }
        val corners = listOf(0.0 to 0.0, part.width to 0.0, 0.0 to part.height, part.width to part.height)
            .map { rotPt(it.first, it.second) }
        val minX = corners.minOf { it.first }
        val minY = corners.minOf { it.second }
        val maxX = corners.maxOf { it.first }
        val maxY = corners.maxOf { it.second }
        val normSegs = rawSegs.map { SegMm(it.x1 - minX, it.y1 - minY, it.x2 - minX, it.y2 - minY) }
        return Triple(maxX - minX, maxY - minY, normSegs)
    }

    private fun originForBounds(boxX: Double, boxY: Double, part: DxfPart, rotDeg: Double): Pair<Double, Double> {
        val rad = Math.toRadians(rotDeg)
        val cosA = cos(rad)
        val sinA = sin(rad)
        val corners = listOf(0.0 to 0.0, part.width to 0.0, 0.0 to part.height, part.width to part.height)
            .map { (lx, ly) -> (lx * cosA - ly * sinA) to (lx * sinA + ly * cosA) }
        val minX = corners.minOf { it.first }
        val minY = corners.minOf { it.second }
        return (boxX - minX) to (boxY - minY)
    }

    private fun extractWorldOuterSegs(placed: PlacedPart): List<SegMm> {
        val rad = Math.toRadians(placed.rotationAngle)
        val cosA = cos(rad); val sinA = sin(rad)
        val mx = if (placed.mirrorX) -1.0 else 1.0; val my = if (placed.mirrorY) -1.0 else 1.0
        fun tr(lx: Double, ly: Double): Pair<Double, Double> {
            val sx = lx * mx; val sy = ly * my
            return (placed.x + sx * cosA - sy * sinA) to (placed.y + sx * sinA + sy * cosA)
        }
        val segs = mutableListOf<SegMm>()
        placed.part.contours.forEach { c ->
            if (!c.isHole && !c.isEngraving) {
                c.entities.forEach { e ->
                    when (e) {
                        is DxfEntity.Line -> {
                            val p1 = tr(e.start.x, e.start.y); val p2 = tr(e.end.x, e.end.y)
                            segs.add(SegMm(p1.first, p1.second, p2.first, p2.second))
                        }
                        is DxfEntity.Arc -> {
                            val steps = if (e.isFullCircle) 16 else 6
                            val sRad = Math.toRadians(e.startAngleDeg)
                            val sweep = if (e.isFullCircle) 360.0 else ((e.endAngleDeg - e.startAngleDeg + 360.0) % 360.0)
                            var prev = tr(e.center.x + e.radius * cos(sRad), e.center.y + e.radius * sin(sRad))
                            for (st in 1..steps) {
                                val ang = sRad + Math.toRadians(sweep * st / steps)
                                val cur = tr(e.center.x + e.radius * cos(ang), e.center.y + e.radius * sin(ang))
                                segs.add(SegMm(prev.first, prev.second, cur.first, cur.second))
                                prev = cur
                            }
                        }
                    }
                }
            }
        }
        return segs
    }

// === БЛОК 3: МГНОВЕННАЯ АВТОРАСКЛАДКА «ВАЛЕТОМ» + УКЛАДКА ВНУТРЬ ВЫРЕЗОВ И ОТВЕРСТИЙ ===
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
        val placedSegments = mutableListOf<Pair<RectMm, List<SegMm>>>()

        val margin = config.edgeMargin
        val gap = maxOf(config.partSpacing, 1.0)
        val minSheetX = margin
        val minSheetY = margin
        val maxSheetX = config.sheetWidth - margin
        val maxSheetY = config.sheetHeight - margin
        val alignRight = config.nestAlignment == NestAlignment.BOTTOM_RIGHT || config.nestAlignment == NestAlignment.TOP_RIGHT
        val alignBottom = config.nestAlignment == NestAlignment.BOTTOM_LEFT || config.nestAlignment == NestAlignment.BOTTOM_RIGHT

        // Быстрая растровая карта занятости листа с разрешением 4 мм для мгновенного отсечения
        val cellMm = 4.0
        val gridW = ceil(config.sheetWidth / cellMm).toInt().coerceAtLeast(1)
        val gridH = ceil(config.sheetHeight / cellMm).toInt().coerceAtLeast(1)
        val occupiedGrid = BooleanArray(gridW * gridH)

        fun markGridOccupied(segs: List<SegMm>) {
            for (s in segs) {
                val x1 = floor((minOf(s.x1, s.x2)) / cellMm).toInt().coerceIn(0, gridW - 1)
                val x2 = floor((maxOf(s.x1, s.x2)) / cellMm).toInt().coerceIn(0, gridW - 1)
                val y1 = floor((minOf(s.y1, s.y2)) / cellMm).toInt().coerceIn(0, gridH - 1)
                val y2 = floor((maxOf(s.y1, s.y2)) / cellMm).toInt().coerceIn(0, gridH - 1)
                for (gx in x1..x2) {
                    for (gy in y1..y2) occupiedGrid[gy * gridW + gx] = true
                }
            }
        }

        val templateCache = mutableMapOf<Pair<String, Double>, Triple<Double, Double, List<SegMm>>>()
        fun getTemplate(part: DxfPart, rot: Double) =
            templateCache.getOrPut(part.name to rot) { buildRotatedTemplate(part, rot) }

        fun isValidTrueShape(bx: Double, by: Double, pw: Double, ph: Double, localSegs: List<SegMm>): Boolean {
            if (bx < minSheetX - 0.01 || bx + pw > maxSheetX + 0.01) return false
            if (by < minSheetY - 0.01 || by + ph > maxSheetY + 0.01) return false
            val candRect = RectMm(bx, by, bx + pw, by + ph)
            val worldSegs = localSegs.map { SegMm(it.x1 + bx, it.y1 + by, it.x2 + bx, it.y2 + by) }

            for ((otherRect, otherSegs) in placedSegments) {
                if (candRect.intersects(otherRect, gap - 0.01)) {
                    for (s1 in worldSegs) {
                        for (s2 in otherSegs) {
                            if (segToSegDist(s1, s2) < gap - 0.02) return false
                        }
                    }
                    // Запрет попадания детали внутрь чужого контура, если выключена укладка в окна/отходы
                    if (!config.nestInScrapWindows) {
                        if (worldSegs.isNotEmpty() && isPointInSegPoly(worldSegs[0].x1, worldSegs[0].y1, otherSegs)) return false
                        if (otherSegs.isNotEmpty() && isPointInSegPoly(otherSegs[0].x1, otherSegs[0].y1, worldSegs)) return false
                    }
                }
            }
            return true
        }

        val candXs = LinkedHashSet<Double>().apply { add(if (alignRight) maxSheetX else minSheetX) }
        val candYs = LinkedHashSet<Double>().apply { add(if (alignBottom) maxSheetY else minSheetY) }
        var unplacedCount = 0

        for (part in sorted) {
            val allowedAngles = when (config.nestOrientation) {
                NestOrientation.ALONG_X -> listOf(0.0, 180.0)
                NestOrientation.ACROSS_Y -> listOf(90.0, 270.0)
                NestOrientation.AUTO -> if (config.autoRotateForEconomy && abs(part.width - part.height) > 0.5) {
                    listOf(0.0, 180.0, 90.0, 270.0)
                } else {
                    listOf(0.0, 180.0)
                }
            }

            var bestScore = Double.POSITIVE_INFINITY
            var bestPlacement: Triple<Double, Double, Double>? = null

            val orderedXs = if (alignRight) candXs.sortedDescending() else candXs.sorted()
            val orderedYs = if (alignBottom) candYs.sortedDescending() else candYs.sorted()

            for (rotAngle in allowedAngles) {
                val (pw, ph, localSegs) = getTemplate(part, rotAngle)
                for (cyAnchor in orderedYs) {
                    val baseCy = if (alignBottom) cyAnchor - ph else cyAnchor
                    if (baseCy < minSheetY - 0.01 || baseCy + ph > maxSheetY + 0.01) continue

                    for (cxAnchor in orderedXs) {
                        val baseCx = if (alignRight) cxAnchor - pw else cxAnchor
                        if (baseCx < minSheetX - 0.01 || baseCx + pw > maxSheetX + 0.01) continue

                        // Быстрая проверка центральной ячейки детали по растровой сетке
                        val midGx = ((baseCx + pw * 0.5) / cellMm).toInt().coerceIn(0, gridW - 1)
                        val midGy = ((baseCy + ph * 0.5) / cellMm).toInt().coerceIn(0, gridH - 1)
                        if (occupiedGrid[midGy * gridW + midGx]) continue

                        if (isValidTrueShape(baseCx, baseCy, pw, ph, localSegs)) {
                            var slideX = baseCx
                            var slideY = baseCy
                            val stepX = if (alignRight) (pw * 0.15).coerceIn(2.0, 20.0) else -(pw * 0.15).coerceIn(2.0, 20.0)
                            val stepY = if (alignBottom) (ph * 0.15).coerceIn(2.0, 20.0) else -(ph * 0.15).coerceIn(2.0, 20.0)

                            repeat(6) {
                                if (isValidTrueShape(slideX + stepX, slideY, pw, ph, localSegs)) slideX += stepX
                            }
                            repeat(6) {
                                if (isValidTrueShape(slideX, slideY + stepY, pw, ph, localSegs)) slideY += stepY
                            }

                            val distY = if (alignBottom) (maxSheetY - (slideY + ph)) else (slideY - minSheetY)
                            val distX = if (alignRight) (maxSheetX - (slideX + pw)) else (slideX - minSheetX)
                            val score = distY * 10000.0 + distX
                            if (score < bestScore) {
                                bestScore = score
                                bestPlacement = Triple(slideX, slideY, rotAngle)
                            }
                            break
                        }
                    }
                }
            }

            if (bestPlacement != null) {
                val (bx, by, bRot) = bestPlacement
                val (fw, fh, localSegs) = getTemplate(part, bRot)
                val (ox, oy) = originForBounds(bx, by, part, bRot)
                placed.add(PlacedPart(part = part, x = ox, y = oy, rotationAngle = bRot))
                val worldSegs = localSegs.map { SegMm(it.x1 + bx, it.y1 + by, it.x2 + bx, it.y2 + by) }
                placedSegments.add(RectMm(bx, by, bx + fw, by + fh) to worldSegs)
                markGridOccupied(worldSegs)

                if (alignRight) candXs.add(bx - gap) else candXs.add(bx + fw + gap)
                if (alignBottom) candYs.add(by - gap) else candYs.add(by + fh + gap)

                // Добавляем внутренние точки U-образных вырезов и отверстий крупной детали как кандидаты для мелких деталей
                if (config.nestInScrapWindows && (fw > 45.0 || fh > 45.0)) {
                    for (seg in worldSegs) {
                        val sx = (seg.x1 + seg.x2) * 0.5
                        val sy = (seg.y1 + seg.y2) * 0.5
                        if (alignRight) {
                            candXs.add(sx - gap)
                            candXs.add(sx + gap)
                        } else {
                            candXs.add(sx + gap)
                            candXs.add(sx - gap)
                        }
                        if (alignBottom) {
                            candYs.add(sy - gap)
                            candYs.add(sy + gap)
                        } else {
                            candYs.add(sy + gap)
                            candYs.add(sy - gap)
                        }
                    }
                }
            } else {
                unplacedCount++
            }
        }
        return NestResult(placed, placed.size, unplacedCount)
    }

    // === БЛОК 4: ПОИСК БЛИЖАЙШЕГО СВОБОДНОГО ПУСТОГО МЕСТА (ДЛЯ КОПИРОВАНИЯ И ПЕРЕТАСКИВАНИЯ) ===
    fun findNearestFreeSpot(
        movingParts: List<PlacedPart>,
        allParts: List<PlacedPart>,
        movingIndices: Set<Int>,
        config: SheetConfig,
        minGapMm: Double = 1.0
    ): Pair<Double, Double>? {
        if (movingParts.isEmpty()) return null
        val gap = maxOf(minGapMm, 1.0)
        val margin = config.edgeMargin
        val maxW = config.sheetWidth - margin
        val maxH = config.sheetHeight - margin

        val mBounds = movingParts.map { getPartBoundsMm(it) }
        val gMinX = mBounds.minOf { it[0] }; val gMinY = mBounds.minOf { it[1] }
        val gMaxX = mBounds.maxOf { it[2] }; val gMaxY = mBounds.maxOf { it[3] }
        val gw = gMaxX - gMinX; val gh = gMaxY - gMinY

        val staticParts = allParts.filterIndexed { idx, p -> idx !in movingIndices && !p.isGridCut }
        val staticData = staticParts.map { getPartBoundsMm(it) to extractWorldOuterSegs(it) }
        val baseMovingSegs = movingParts.flatMap { extractWorldOuterSegs(it) }

        fun isSpotFree(dx: Double, dy: Double): Boolean {
            val nx1 = gMinX + dx; val ny1 = gMinY + dy
            val nx2 = gMaxX + dx; val ny2 = gMaxY + dy
            if (nx1 < margin - 0.01 || nx2 > maxW + 0.01 || ny1 < margin - 0.01 || ny2 > maxH + 0.01) return false
            val candRect = RectMm(nx1, ny1, nx2, ny2)
            val shiftedSegs = baseMovingSegs.map { SegMm(it.x1 + dx, it.y1 + dy, it.x2 + dx, it.y2 + dy) }
            for ((sb, sSegs) in staticData) {
                val otherRect = RectMm(sb[0], sb[1], sb[2], sb[3])
                if (candRect.intersects(otherRect, gap - 0.01)) {
                    for (s1 in shiftedSegs) {
                        for (s2 in sSegs) {
                            if (segToSegDist(s1, s2) < gap - 0.02) return false
                        }
                    }
                }
            }
            return true
        }

        if (isSpotFree(0.0, 0.0)) return 0.0 to 0.0

        val step = minOf(gw, gh, 20.0).coerceIn(4.0, 20.0)
        var bestShift: Pair<Double, Double>? = null
        var bestDist = Double.POSITIVE_INFINITY

        // Спиральный поиск ближайшей свободной точки вокруг текущей позиции
        for (radiusStep in 1..120) {
            val r = radiusStep * step
            if (bestDist < r - step) break
            val candidates = listOf(
                r to 0.0, -r to 0.0, 0.0 to r, 0.0 to -r,
                r to r, r to -r, -r to r, -r to -r,
                r * 0.5 to r, r * 0.5 to -r, r to r * 0.5, r to -r * 0.5
            )
            for ((dx, dy) in candidates) {
                val d = hypot(dx, dy)
                if (d < bestDist && isSpotFree(dx, dy)) {
                    bestDist = d
                    bestShift = dx to dy
                }
            }
        }
        return bestShift
    }

    // === БЛОК 5: ГЕНЕРАЦИЯ ВЕРТИКАЛЬНЫХ И ГОРИЗОНТАЛЬНЫХ РЕЗОВ РЕШЁТКИ ===
    fun generateGridCuts(
        currentPlaced: List<PlacedPart>,
        config: SheetConfig,
        stepMm: Double = 500.0
    ): List<PlacedPart> {
        val realParts = currentPlaced.filter { !it.isGridCut }
        if (realParts.isEmpty()) return currentPlaced

        val clearance = config.partSpacing.coerceAtLeast(3.0)
        val partBoxes = realParts.map { p ->
            val b = getPartBoundsMm(p)
            RectMm(b[0] - clearance, b[1] - clearance, b[2] + clearance, b[3] + clearance)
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
        // === БЛОК 6: ГОРИЗОНТАЛЬНЫЕ РЕЗЫ РЕШЁТКИ И ЗАВЕРШЕНИЕ ===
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

