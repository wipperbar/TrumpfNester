package com.example.trumpfnester

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// === БЛОК 1: СТРУКТУРЫ ГАБАРИТОВ, ОКРУЖНОСТЕЙ И ТОЧНАЯ ПРОВЕРКА ЗАЗОРА МЕЖДУ КОНТУРАМИ ===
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

    private data class CircleMm(val cx: Double, val cy: Double, val r: Double)

    private data class PlacedShapeData(
        val rect: RectMm,
        val outerSegs: List<SegMm>,
        val holePolys: List<List<SegMm>>,
        val circles: List<CircleMm>
    )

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

    // Точка находится в металле детали, если она внутри наружного контура, но ВНЕ всех внутренних отверстий
    private fun isPointInMetal(px: Double, py: Double, outerSegs: List<SegMm>, holePolys: List<List<SegMm>>): Boolean {
        if (!isPointInSegPoly(px, py, outerSegs)) return false
        for (hole in holePolys) {
            if (isPointInSegPoly(px, py, hole)) return false
        }
        return true
    }

    // === БЛОК 2: ШАБЛОНЫ КОНТУРОВ ПОД ЛЮБЫМ УГЛОМ С ТОЧНЫМ СОВПАДЕНИЕМ КООРДИНАТ ХОЛСТА ===
    private data class RotatedTemplate(
        val width: Double,
        val height: Double,
        val outerSegs: List<SegMm>,
        val holePolys: List<List<SegMm>>,
        val circles: List<CircleMm>
    )

    private fun simplifySegList(segs: List<SegMm>, maxSegs: Int = 48): List<SegMm> {
        if (segs.size <= maxSegs) return segs
        val step = (segs.size.toDouble() / maxSegs).coerceAtLeast(1.0)
        val out = mutableListOf<SegMm>()
        var idx = 0.0
        var prevStart = segs.first().x1 to segs.first().y1
        while (idx.toInt() < segs.size - 1) {
            val nextIdx = (idx + step).toInt().coerceAtMost(segs.size - 1)
            val endPt = segs[nextIdx].x2 to segs[nextIdx].y2
            out.add(SegMm(prevStart.first, prevStart.second, endPt.first, endPt.second))
            prevStart = endPt
            idx += step
        }
        val last = segs.last()
        if (hypot(last.x2 - prevStart.first, last.y2 - prevStart.second) > 0.05) {
            out.add(SegMm(prevStart.first, prevStart.second, last.x2, last.y2))
        }
        return out
    }

    private fun buildRotatedTemplate(part: DxfPart, rotDeg: Double): RotatedTemplate {
        val rad = Math.toRadians(rotDeg)
        val cosA = cos(rad)
        val sinA = sin(rad)
        fun rotPt(lx: Double, ly: Double): Pair<Double, Double> {
            val sy = part.height - ly
            return (lx * cosA - sy * sinA) to (lx * sinA + sy * cosA)
        }

        fun contourToSegs(c: DxfContour): List<SegMm> {
            val out = mutableListOf<SegMm>()
            c.entities.forEach { e ->
                when (e) {
                    is DxfEntity.Line -> {
                        val p1 = rotPt(e.start.x, e.start.y)
                        val p2 = rotPt(e.end.x, e.end.y)
                        out.add(SegMm(p1.first, p1.second, p2.first, p2.second))
                    }
                    is DxfEntity.Arc -> {
                        val steps = if (e.isFullCircle) 24 else 12
                        val sRad = Math.toRadians(e.startAngleDeg)
                        val sweep = if (e.isFullCircle) {
                            360.0
                        } else if (e.isClockwise) {
                            ((e.startAngleDeg - e.endAngleDeg + 360.0) % 360.0)
                        } else {
                            ((e.endAngleDeg - e.startAngleDeg + 360.0) % 360.0)
                        }
                        val dir = if (!e.isFullCircle && e.isClockwise) -1.0 else 1.0
                        var prev = rotPt(e.center.x + e.radius * cos(sRad), e.center.y + e.radius * sin(sRad))
                        for (st in 1..steps) {
                            val ang = sRad + Math.toRadians(dir * sweep * st / steps)
                            val cur = rotPt(e.center.x + e.radius * cos(ang), e.center.y + e.radius * sin(ang))
                            out.add(SegMm(prev.first, prev.second, cur.first, cur.second))
                            prev = cur
                        }
                    }
                }
            }
            return simplifySegList(out, 48)
        }

        val rawOuter = mutableListOf<SegMm>()
        val rawHoles = mutableListOf<List<SegMm>>()
        val rawCircles = mutableListOf<CircleMm>()

        part.contours.forEach { c ->
            if (!c.isEngraving) {
                if (c.isHole) {
                    rawHoles.add(contourToSegs(c))
                } else {
                    rawOuter.addAll(contourToSegs(c))
                    c.entities.forEach { e ->
                        if (e is DxfEntity.Arc && e.isFullCircle) {
                            val rc = rotPt(e.center.x, e.center.y)
                            rawCircles.add(CircleMm(rc.first, rc.second, e.radius))
                        }
                    }
                }
            }
        }

        val probe = PlacedPart(part, 0.0, 0.0, rotDeg)
        val b = getPartBoundsMm(probe)
        val minX = b[0]
        val minY = b[1]
        val w = (b[2] - b[0]).coerceAtLeast(0.5)
        val h = (b[3] - b[1]).coerceAtLeast(0.5)

        val normOuter = simplifySegList(rawOuter.map { SegMm(it.x1 - minX, it.y1 - minY, it.x2 - minX, it.y2 - minY) }, 48)
        val normHoles = rawHoles.map { hl -> hl.map { SegMm(it.x1 - minX, it.y1 - minY, it.x2 - minX, it.y2 - minY) } }
        val normCircles = rawCircles.map { CircleMm(it.cx - minX, it.cy - minY, it.r) }

        return RotatedTemplate(w, h, normOuter, normHoles, normCircles)
    }

    private fun originForBounds(boxX: Double, boxY: Double, part: DxfPart, rotDeg: Double): Pair<Double, Double> {
        val probe = PlacedPart(part, 0.0, 0.0, rotDeg)
        val b = getPartBoundsMm(probe)
        return (boxX - b[0]) to (boxY - b[1])
    }

    private fun extractWorldOuterSegs(placed: PlacedPart): List<SegMm> {
        val rad = Math.toRadians(placed.rotationAngle)
        val cosA = cos(rad); val sinA = sin(rad)
        val mx = if (placed.mirrorX) -1.0 else 1.0; val my = if (placed.mirrorY) -1.0 else 1.0
        fun tr(lx: Double, ly: Double): Pair<Double, Double> {
            val sx = lx * mx
            val sy = (placed.part.height - ly) * my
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
                            val steps = if (e.isFullCircle) 24 else 12
                            val sRad = Math.toRadians(e.startAngleDeg)
                            val sweep = if (e.isFullCircle) {
                                360.0
                            } else if (e.isClockwise) {
                                ((e.startAngleDeg - e.endAngleDeg + 360.0) % 360.0)
                            } else {
                                ((e.endAngleDeg - e.startAngleDeg + 360.0) % 360.0)
                            }
                            val dir = if (!e.isFullCircle && e.isClockwise) -1.0 else 1.0
                            var prev = tr(e.center.x + e.radius * cos(sRad), e.center.y + e.radius * sin(sRad))
                            for (st in 1..steps) {
                                val ang = sRad + Math.toRadians(dir * sweep * st / steps)
                                val cur = tr(e.center.x + e.radius * cos(ang), e.center.y + e.radius * sin(ang))
                                segs.add(SegMm(prev.first, prev.second, cur.first, cur.second))
                                prev = cur
                            }
                        }
                    }
                }
            }
        }
        return simplifySegList(segs, 48)
    }
    // === END БЛОК 2 ===



    // === БЛОК 3: ДВУХЭТАПНАЯ ПРОМЫШЛЕННАЯ РАСКЛАДКА (СЕТКА + ДОБОР + УКЛАДКА В КАРМАНЫ БЕЗ НАЕЗДА НА СТЕНКИ) ===
    fun nest(parts: List<DxfPart>, config: SheetConfig): List<PlacedPart> {
        return nestWithStats(parts, config).placedParts
    }

    fun nestWithStats(parts: List<DxfPart>, config: SheetConfig): NestResult {
        val validGroups = parts.filter { it.quantity > 0 }.sortedByDescending { it.width * it.height }
        if (validGroups.isEmpty()) return NestResult(emptyList(), 0, 0)

        val placed = mutableListOf<PlacedPart>()
        val placedShapes = mutableListOf<PlacedShapeData>()

        val margin = config.edgeMargin
        val gap = maxOf(config.partSpacing, 1.0)
        val minX = margin
        val minY = margin
        val maxX = config.sheetWidth - margin
        val maxY = config.sheetHeight - margin
        val alignRight = config.nestAlignment == NestAlignment.BOTTOM_RIGHT || config.nestAlignment == NestAlignment.TOP_RIGHT
        val alignBottom = config.nestAlignment == NestAlignment.BOTTOM_LEFT || config.nestAlignment == NestAlignment.BOTTOM_RIGHT

        val templateCache = mutableMapOf<Pair<String, Double>, RotatedTemplate>()
        fun getTemplate(part: DxfPart, rot: Double) =
            templateCache.getOrPut(part.name to rot) { buildRotatedTemplate(part, rot) }

        fun isValidPosition(bx: Double, by: Double, tmpl: RotatedTemplate): Boolean {
            val pw = tmpl.width; val ph = tmpl.height
            if (bx < minX - 0.01 || bx + pw > maxX + 0.01) return false
            if (by < minY - 0.01 || by + ph > maxY + 0.01) return false
            val candRect = RectMm(bx, by, bx + pw, by + ph)
            val worldOuter = tmpl.outerSegs.map { SegMm(it.x1 + bx, it.y1 + by, it.x2 + bx, it.y2 + by) }
            val worldHoles = tmpl.holePolys.map { h -> h.map { SegMm(it.x1 + bx, it.y1 + by, it.x2 + bx, it.y2 + by) } }
            val worldCircles = tmpl.circles.map { CircleMm(it.cx + bx, it.cy + by, it.r) }
            val midX = bx + pw * 0.5; val midY = by + ph * 0.5

            for (other in placedShapes) {
                if (candRect.intersects(other.rect, gap - 0.01)) {
                    // 1. Точная проверка дистанции между всеми сегментами контуров
                    for (s1 in worldOuter) {
                        for (s2 in other.outerSegs) {
                            if (segToSegDist(s1, s2) < gap - 0.02) return false
                        }
                    }
                    // 2. Точная проверка для круглых деталей/окружностей (чтобы шайба не касалась стенок)
                    for (c1 in worldCircles) {
                        for (s2 in other.outerSegs) {
                            if (pointToSegDist(c1.cx, c1.cy, s2) - c1.r < gap - 0.02) return false
                        }
                    }
                    for (c2 in other.circles) {
                        for (s1 in worldOuter) {
                            if (pointToSegDist(c2.cx, c2.cy, s1) - c2.r < gap - 0.02) return false
                        }
                    }
                    // 3. Проверка непопадания новой детали в металл (стенки) существующей детали
                    if (isPointInMetal(midX, midY, other.outerSegs, other.holePolys)) return false
                    for (s1 in worldOuter) {
                        if (isPointInMetal(s1.x1, s1.y1, other.outerSegs, other.holePolys)) return false
                    }
                    // 4. Обратная проверка непопадания существующей детали в металл новой детали
                    val oMidX = (other.rect.x1 + other.rect.x2) * 0.5
                    val oMidY = (other.rect.y1 + other.rect.y2) * 0.5
                    if (isPointInMetal(oMidX, oMidY, worldOuter, worldHoles)) return false
                    for (s2 in other.outerSegs) {
                        if (isPointInMetal(s2.x1, s2.y1, worldOuter, worldHoles)) return false
                    }
                    // 5. Если выключена укладка в окна/отходы — запрет любого вложения внутрь наружного контура
                    if (!config.nestInScrapWindows) {
                        if (isPointInSegPoly(midX, midY, other.outerSegs)) return false
                        if (isPointInSegPoly(oMidX, oMidY, worldOuter)) return false
                    }
                }
            }
            return true
        }

        fun addPlacedInstance(part: DxfPart, bx: Double, by: Double, rot: Double) {
            val tmpl = getTemplate(part, rot)
            val (ox, oy) = originForBounds(bx, by, part, rot)
            placed.add(PlacedPart(part = part, x = ox, y = oy, rotationAngle = rot))
            val worldOuter = tmpl.outerSegs.map { SegMm(it.x1 + bx, it.y1 + by, it.x2 + bx, it.y2 + by) }
            val worldHoles = tmpl.holePolys.map { h -> h.map { SegMm(it.x1 + bx, it.y1 + by, it.x2 + bx, it.y2 + by) } }
            val worldCircles = tmpl.circles.map { CircleMm(it.cx + bx, it.cy + by, it.r) }
            placedShapes.add(PlacedShapeData(RectMm(bx, by, bx + tmpl.width, by + tmpl.height), worldOuter, worldHoles, worldCircles))
        }

        val leftoverParts = mutableListOf<DxfPart>()

        // ЭТАП 1: Регулярные ряды и столбцы для одинаковых деталей
        for (group in validGroups) {
            val qty = group.quantity
            val baseRotations = when (config.nestOrientation) {
                NestOrientation.ALONG_X -> listOf(0.0)
                NestOrientation.ACROSS_Y -> listOf(90.0)
                NestOrientation.AUTO -> if (config.autoRotateForEconomy && abs(group.width - group.height) > 0.5) {
                    listOf(0.0, 90.0)
                } else {
                    listOf(0.0)
                }
            }

            var bestGridLayout: List<Triple<Double, Double, Double>> = emptyList()

            for (rot in baseRotations) {
                val tmpl = getTemplate(group, rot)
                val pw = tmpl.width; val ph = tmpl.height
                var stepX = pw + gap
                if (config.autoRotateForEconomy && qty >= 2) {
                    var testX = pw + gap
                    val minTryX = (pw * 0.45).coerceAtLeast(gap + 2.0)
                    while (testX - 2.0 >= minTryX) {
                        val s1 = tmpl.outerSegs
                        val s2 = tmpl.outerSegs.map { SegMm(it.x1 + (testX - 2.0), it.y1, it.x2 + (testX - 2.0), it.y2) }
                        var ok = true
                        for (a in s1) {
                            for (b in s2) {
                                if (segToSegDist(a, b) < gap - 0.02) { ok = false; break }
                            }
                            if (!ok) break
                        }
                        if (ok) testX -= 2.0 else break
                    }
                    stepX = testX
                }
                val stepY = ph + gap

                val candidatePositions = mutableListOf<Triple<Double, Double, Double>>()
                var curY = if (alignBottom) maxY - ph else minY
                while ((if (alignBottom) curY >= minY - 0.01 else curY + ph <= maxY + 0.01) && candidatePositions.size < qty) {
                    var curX = if (alignRight) maxX - pw else minX
                    var placedInThisRow = false
                    while ((if (alignRight) curX >= minX - 0.01 else curX + pw <= maxX + 0.01) && candidatePositions.size < qty) {
                        if (isValidPosition(curX, curY, tmpl)) {
                            candidatePositions.add(Triple(curX, curY, rot))
                            placedInThisRow = true
                            curX += if (alignRight) -stepX else stepX
                        } else {
                            curX += if (alignRight) -(pw * 0.5 + gap).coerceAtLeast(6.0) else (pw * 0.5 + gap).coerceAtLeast(6.0)
                        }
                    }
                    curY += if (alignBottom) {
                        if (placedInThisRow) -stepY else -(ph * 0.5 + gap).coerceAtLeast(6.0)
                    } else {
                        if (placedInThisRow) stepY else (ph * 0.5 + gap).coerceAtLeast(6.0)
                    }
                }

                if (candidatePositions.size > bestGridLayout.size) {
                    bestGridLayout = candidatePositions
                }
            }

            bestGridLayout.forEach { (bx, by, rot) -> addPlacedInstance(group, bx, by, rot) }

            val remQty = qty - bestGridLayout.size
            if (remQty > 0) {
                leftoverParts.add(group.copy(quantity = remQty))
            }
        }

        // === БЛОК 4: ЭТАП 2 (ДОБОР ОСТАТКА В КАРМАНЫ), ДОБАВЛЕНИЕ ДЕТАЛЕЙ БЕЗ СБРОСА РУЧНОЙ РАСКЛАДКИ, УМНАЯ КОПИЯ И МАГНИТ ===
        var unplacedCount = 0
        if (leftoverParts.isNotEmpty()) {
            val extraAngles = if (config.autoRotateForEconomy) {
                listOf(90.0, 270.0, 0.0, 180.0, 45.0, 135.0, 30.0, 60.0)
            } else {
                when (config.nestOrientation) {
                    NestOrientation.ALONG_X -> listOf(0.0, 180.0)
                    NestOrientation.ACROSS_Y -> listOf(90.0, 270.0)
                    NestOrientation.AUTO -> listOf(90.0, 270.0, 0.0, 180.0)
                }
            }

            val anchorXs = LinkedHashSet<Double>().apply {
                add(if (alignRight) maxX else minX)
                placedShapes.forEach { s ->
                    add(if (alignRight) s.rect.x1 - gap else s.rect.x2 + gap)
                    add(if (alignRight) s.rect.x2 else s.rect.x1)
                    if (config.nestInScrapWindows && (s.rect.w > 40.0 || s.rect.h > 40.0)) {
                        var sx = s.rect.x1 + gap
                        while (sx < s.rect.x2 - gap) { add(sx); sx += 12.0 }
                    }
                }
            }
            val anchorYs = LinkedHashSet<Double>().apply {
                add(if (alignBottom) maxY else minY)
                placedShapes.forEach { s ->
                    add(if (alignBottom) s.rect.y1 - gap else s.rect.y2 + gap)
                    add(if (alignBottom) s.rect.y2 else s.rect.y1)
                    if (config.nestInScrapWindows && (s.rect.w > 40.0 || s.rect.h > 40.0)) {
                        var sy = s.rect.y1 + gap
                        while (sy < s.rect.y2 - gap) { add(sy); sy += 12.0 }
                    }
                }
            }

            for (remGroup in leftoverParts) {
                repeat(remGroup.quantity) {
                    var placedExtra = false
                    val xsList = if (alignRight) anchorXs.sortedDescending() else anchorXs.sorted()
                    val ysList = if (alignBottom) anchorYs.sortedDescending() else anchorYs.sorted()

                    for (ang in extraAngles) {
                        val tmpl = getTemplate(remGroup, ang)
                        val pw = tmpl.width; val ph = tmpl.height
                        for (ay in ysList) {
                            val cy = if (alignBottom) ay - ph else ay
                            if (cy < minY - 0.01 || cy + ph > maxY + 0.01) continue
                            for (ax in xsList) {
                                val cx = if (alignRight) ax - pw else ax
                                if (cx < minX - 0.01 || cx + pw > maxX + 0.01) continue
                                if (isValidPosition(cx, cy, tmpl)) {
                                    addPlacedInstance(remGroup, cx, cy, ang)
                                    anchorXs.add(if (alignRight) cx - gap else cx + pw + gap)
                                    anchorYs.add(if (alignBottom) cy - gap else cy + ph + gap)
                                    placedExtra = true
                                    break
                                }
                            }
                            if (placedExtra) break
                        }
                        if (placedExtra) break
                    }
                    if (!placedExtra) unplacedCount++
                }
            }
        }

        return NestResult(placed, placed.size, unplacedCount)
    }

    // Укладка новых деталей на свободное место листа БЕЗ сброса уже размещённых/подвинутых вручную деталей
    fun nestAdditionalParts(
        existingPlaced: List<PlacedPart>,
        newParts: List<DxfPart>,
        config: SheetConfig
    ): NestResult {
        if (existingPlaced.isEmpty()) return nestWithStats(newParts, config)
        if (newParts.isEmpty()) return NestResult(existingPlaced, existingPlaced.size, 0)

        val margin = config.edgeMargin
        val gap = maxOf(config.partSpacing, 0.5)
        val minX = margin; val minY = margin
        val maxX = config.sheetWidth - margin; val maxY = config.sheetHeight - margin

        val alignRight = config.nestAlignment == NestAlignment.BOTTOM_RIGHT || config.nestAlignment == NestAlignment.TOP_RIGHT
        val alignBottom = config.nestAlignment == NestAlignment.BOTTOM_LEFT || config.nestAlignment == NestAlignment.BOTTOM_RIGHT

        val resultList = existingPlaced.toMutableList()
        data class FixedObstacle(val rect: RectMm, val outerSegs: List<SegMm>)
        val obstacles = mutableListOf<FixedObstacle>()

        existingPlaced.filter { !it.isGridCut }.forEach { p ->
            val b = getPartBoundsMm(p)
            obstacles.add(FixedObstacle(RectMm(b[0], b[1], b[2], b[3]), extractWorldOuterSegs(p)))
        }

        val templateCache = HashMap<Pair<String, Double>, RotatedTemplate>()
        fun getTemplate(part: DxfPart, rotDeg: Double): RotatedTemplate =
            templateCache.getOrPut(part.name to rotDeg) { buildRotatedTemplate(part, rotDeg) }

        fun isSpotValid(cx: Double, cy: Double, tmpl: RotatedTemplate): Boolean {
            if (cx < minX - 0.01 || cx + tmpl.width > maxX + 0.01) return false
            if (cy < minY - 0.01 || cy + tmpl.height > maxY + 0.01) return false
            val candRect = RectMm(cx, cy, cx + tmpl.width, cy + tmpl.height)
            val candSegs = tmpl.outerSegs.map { SegMm(it.x1 + cx, it.y1 + cy, it.x2 + cx, it.y2 + cy) }
            for (obs in obstacles) {
                if (candRect.intersects(obs.rect, gap - 0.01)) {
                    for (s1 in candSegs) {
                        for (s2 in obs.outerSegs) {
                            if (segToSegDist(s1, s2) < gap - 0.02) return false
                        }
                    }
                    val midX = cx + tmpl.width * 0.5; val midY = cy + tmpl.height * 0.5
                    if (isPointInSegPoly(midX, midY, obs.outerSegs)) return false
                    for (s1 in candSegs) {
                        if (isPointInSegPoly(s1.x1, s1.y1, obs.outerSegs)) return false
                    }
                    val oMidX = (obs.rect.x1 + obs.rect.x2) * 0.5; val oMidY = (obs.rect.y1 + obs.rect.y2) * 0.5
                    if (isPointInSegPoly(oMidX, oMidY, candSegs)) return false
                    for (s2 in obs.outerSegs) {
                        if (isPointInSegPoly(s2.x1, s2.y1, candSegs)) return false
                    }
                }
            }
            return true
        }

        val angles = if (config.autoRotateForEconomy) {
            listOf(0.0, 90.0, 180.0, 270.0, 45.0, 135.0, 30.0, 60.0)
        } else {
            when (config.nestOrientation) {
                NestOrientation.ALONG_X -> listOf(0.0, 180.0)
                NestOrientation.ACROSS_Y -> listOf(90.0, 270.0)
                NestOrientation.AUTO -> listOf(0.0, 90.0, 180.0, 270.0)
            }
        }

        val anchorXs = LinkedHashSet<Double>().apply {
            add(if (alignRight) maxX else minX)
            var gx = minX
            while (gx < maxX) { add(gx); gx += 25.0 }
            obstacles.forEach { o ->
                add(if (alignRight) o.rect.x1 - gap else o.rect.x2 + gap)
                add(if (alignRight) o.rect.x2 else o.rect.x1)
            }
        }
        val anchorYs = LinkedHashSet<Double>().apply {
            add(if (alignBottom) maxY else minY)
            var gy = minY
            while (gy < maxY) { add(gy); gy += 25.0 }
            obstacles.forEach { o ->
                add(if (alignBottom) o.rect.y1 - gap else o.rect.y2 + gap)
                add(if (alignBottom) o.rect.y2 else o.rect.y1)
            }
        }

        var unplaced = 0
        for (partGroup in newParts.sortedByDescending { it.width * it.height }) {
            repeat(partGroup.quantity) {
                var placedOk = false
                val xsList = if (alignRight) anchorXs.sortedDescending() else anchorXs.sorted()
                val ysList = if (alignBottom) anchorYs.sortedDescending() else anchorYs.sorted()
                for (ang in angles) {
                    val tmpl = getTemplate(partGroup, ang)
                    val pw = tmpl.width; val ph = tmpl.height
                    for (ay in ysList) {
                        val cy = if (alignBottom) ay - ph else ay
                        if (cy < minY - 0.01 || cy + ph > maxY + 0.01) continue
                        for (ax in xsList) {
                            val cx = if (alignRight) ax - pw else ax
                            if (cx < minX - 0.01 || cx + pw > maxX + 0.01) continue
                            if (isSpotValid(cx, cy, tmpl)) {
                                val (ox, oy) = originForBounds(cx, cy, partGroup, ang)
                                val newPlaced = PlacedPart(partGroup, ox, oy, ang)
                                resultList.add(newPlaced)
                                val segs = tmpl.outerSegs.map { SegMm(it.x1 + cx, it.y1 + cy, it.x2 + cx, it.y2 + cy) }
                                obstacles.add(FixedObstacle(RectMm(cx, cy, cx + pw, cy + ph), segs))
                                anchorXs.add(if (alignRight) cx - gap else cx + pw + gap)
                                anchorYs.add(if (alignBottom) cy - gap else cy + ph + gap)
                                placedOk = true
                                break
                            }
                        }
                        if (placedOk) break
                    }
                    if (placedOk) break
                }
                if (!placedOk) unplaced++
            }
        }
        return NestResult(resultList, resultList.size, unplaced)
    }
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

    fun computeSafeSnapShift(
        movingParts: List<PlacedPart>,
        allParts: List<PlacedPart>,
        movingIndices: Set<Int>,
        config: SheetConfig,
        direction: String,
        targetGapMm: Double
    ): Pair<Double, Double> {
        if (movingParts.isEmpty()) return 0.0 to 0.0
        val gap = maxOf(targetGapMm, 0.5)
        val margin = config.edgeMargin
        val maxW = config.sheetWidth - margin
        val maxH = config.sheetHeight - margin

        val mBounds = movingParts.map { getPartBoundsMm(it) }
        val gMinX = mBounds.minOf { it[0] }; val gMinY = mBounds.minOf { it[1] }
        val gMaxX = mBounds.maxOf { it[2] }; val gMaxY = mBounds.maxOf { it[3] }

        val staticParts = allParts.filterIndexed { idx, p -> idx !in movingIndices && !p.isGridCut }
        val staticData = staticParts.map { getPartBoundsMm(it) to extractWorldOuterSegs(it) }
        val baseMovingSegs = movingParts.flatMap { extractWorldOuterSegs(it) }

        fun isValidShift(dx: Double, dy: Double): Boolean {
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
                    val midX = (nx1 + nx2) * 0.5; val midY = (ny1 + ny2) * 0.5
                    if (isPointInSegPoly(midX, midY, sSegs)) return false
                    for (s1 in shiftedSegs) {
                        if (isPointInSegPoly(s1.x1, s1.y1, sSegs)) return false
                    }
                    val oMidX = (sb[0] + sb[2]) * 0.5; val oMidY = (sb[1] + sb[3]) * 0.5
                    if (isPointInSegPoly(oMidX, oMidY, shiftedSegs)) return false
                    for (s2 in sSegs) {
                        if (isPointInSegPoly(s2.x1, s2.y1, shiftedSegs)) return false
                    }
                }
            }
            return true
        }

        val (ux, uy, maxTravel) = when (direction) {
            "LEFT" -> Triple(-1.0, 0.0, (gMinX - margin).coerceAtLeast(0.0))
            "RIGHT" -> Triple(1.0, 0.0, (maxW - gMaxX).coerceAtLeast(0.0))
            "UP" -> Triple(0.0, -1.0, (gMinY - margin).coerceAtLeast(0.0))
            "DOWN" -> Triple(0.0, 1.0, (maxH - gMaxY).coerceAtLeast(0.0))
            else -> return 0.0 to 0.0
        }

        var bestDist = 0.0
        var curDist = 0.5
        while (curDist <= maxTravel + 0.01) {
            val d = curDist.coerceAtMost(maxTravel)
            if (isValidShift(ux * d, uy * d)) {
                bestDist = d
            } else {
                break
            }
            if (d >= maxTravel) break
            curDist += 0.5
        }
        return (ux * bestDist) to (uy * bestDist)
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

          // === БЛОК 6: ГОРИЗОНТАЛЬНЫЕ РЕЗЫ РЕШЁТКИ И СОРТИРОВКА ОЧЕРЕДИ РЕЗКИ (ЗМЕЙКА / РЯДАМИ ОТ НУЛЯ) ===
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

        return sortPartsForCutting(realParts, config) + gridCuts
    }

    fun sortPartsForCutting(parts: List<PlacedPart>, config: SheetConfig): List<PlacedPart> {
        val real = parts.filter { !it.isGridCut }
        val grids = parts.filter { it.isGridCut }
        if (real.size <= 1) return real + grids

        data class ItemPos(val part: PlacedPart, val cx: Double, val cyFromZero: Double, val w: Double, val h: Double)
        val items = real.map { p ->
            val b = getPartBoundsMm(p)
            val cx = (b[0] + b[2]) * 0.5
            val cyZero = config.sheetHeight - ((b[1] + b[3]) * 0.5)
            ItemPos(p, cx, cyZero, (b[2] - b[0]).coerceAtLeast(5.0), (b[3] - b[1]).coerceAtLeast(5.0))
        }

        val sortedReal = when (config.cutSequenceMode) {
            PartCutSequenceMode.SNAKE_Y, PartCutSequenceMode.ROWS_FROM_ZERO_Y -> {
                val colTol = (items.map { it.w }.sorted()[items.size / 2] * 0.65).coerceAtLeast(15.0)
                val byX = items.sortedBy { it.cx }
                val cols = mutableListOf<MutableList<ItemPos>>()
                for (it in byX) {
                    val lastCol = cols.lastOrNull()
                    if (lastCol == null || abs(it.cx - lastCol.map { c -> c.cx }.average()) > colTol) {
                        cols.add(mutableListOf(it))
                    } else {
                        lastCol.add(it)
                    }
                }
                cols.flatMapIndexed { colIdx, col ->
                    val asc = col.sortedBy { it.cyFromZero }
                    if (config.cutSequenceMode == PartCutSequenceMode.SNAKE_Y && colIdx % 2 == 1) {
                        asc.asReversed()
                    } else {
                        asc
                    }
                }.map { it.part }
            }
            PartCutSequenceMode.SNAKE_X, PartCutSequenceMode.ROWS_FROM_ZERO_X -> {
                val rowTol = (items.map { it.h }.sorted()[items.size / 2] * 0.65).coerceAtLeast(15.0)
                val byY = items.sortedBy { it.cyFromZero }
                val rows = mutableListOf<MutableList<ItemPos>>()
                for (it in byY) {
                    val lastRow = rows.lastOrNull()
                    if (lastRow == null || abs(it.cyFromZero - lastRow.map { r -> r.cyFromZero }.average()) > rowTol) {
                        rows.add(mutableListOf(it))
                    } else {
                        lastRow.add(it)
                    }
                }
                rows.flatMapIndexed { rowIdx, row ->
                    val asc = row.sortedBy { it.cx }
                    if (config.cutSequenceMode == PartCutSequenceMode.SNAKE_X && rowIdx % 2 == 1) {
                        asc.asReversed()
                    } else {
                        asc
                    }
                }.map { it.part }
            }
        }
        return sortedReal + grids
    }
}
// === END БЛОК 6 ===

