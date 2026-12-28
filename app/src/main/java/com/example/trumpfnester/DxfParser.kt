package com.example.trumpfnester

import java.io.InputStream
import kotlin.math.*

// === БЛОК 1: ВНУТРЕННИЕ СТРУКТУРЫ СЕГМЕНТОВ И ОТЛОЖЕННЫХ ВСТАВОК БЛОКОВ ===
object DxfParser {

    private data class Seg(
        val start: Point2D,
        val end: Point2D,
        val isArc: Boolean = false,
        val center: Point2D = Point2D(0.0, 0.0),
        val radius: Double = 0.0,
        val ccw: Boolean = true,
        val isFullCircle: Boolean = false
    ) {
        fun reversed(): Seg = if (isFullCircle) this else Seg(end, start, isArc, center, radius, !ccw, false)

        fun toEntity(): DxfEntity {
            if (!isArc) return DxfEntity.Line(start, end)
            if (isFullCircle) {
                val p = Point2D(center.x + radius, center.y)
                return DxfEntity.Arc(center, radius, 0.0, 360.0, true, p, p, isClockwise = false)
            }
            val a1 = Math.toDegrees(atan2(start.y - center.y, start.x - center.x))
            val a2 = Math.toDegrees(atan2(end.y - center.y, end.x - center.x))
            return DxfEntity.Arc(center, radius, a1, a2, false, start, end, isClockwise = !ccw)
        }
    }

    private data class PendingInsert(
        val blockName: String,
        val insX: Double,
        val insY: Double,
        val scaleX: Double,
        val scaleY: Double,
        val rotDeg: Double
    )

    private data class RawBlock(
        val baseX: Double,
        val baseY: Double,
        val cutSegs: List<Seg>,
        val engraveSegs: List<Seg>,
        val inserts: List<PendingInsert>
    )

    private fun isEngravingEntity(layer: String, colorCode: Int): Boolean =
        colorCode == 2 || layer.contains("ENGRAV") || layer.contains("MARK") ||
            layer.contains("KENN") || layer.contains("YELLOW") || layer.contains("GRAV")

    private fun bulgeToSeg(p1: Point2D, p2: Point2D, bulge: Double): Seg {
        val chordDx = p2.x - p1.x
        val chordDy = p2.y - p1.y
        val chordLen = hypot(chordDx, chordDy)
        if (abs(bulge) < 1e-5 || chordLen < 1e-5) return Seg(p1, p2)
        val theta = 4.0 * atan(abs(bulge))
        val r = chordLen / (2.0 * sin(theta / 2.0))
        val distToCenter = r * cos(theta / 2.0)
        val midX = (p1.x + p2.x) / 2.0
        val midY = (p1.y + p2.y) / 2.0
        val nx = -chordDy / chordLen
        val ny = chordDx / chordLen
        val sign = if (bulge > 0) 1.0 else -1.0
        val cx = midX + nx * distToCenter * sign
        val cy = midY + ny * distToCenter * sign
        return Seg(p1, p2, isArc = true, center = Point2D(cx, cy), radius = r, ccw = bulge > 0)
    }
    // === END БЛОК 1 ===


    // === БЛОК 2: РАЗБОР БАЗОВЫХ DXF-ПРИМИТИВОВ (LINE, CIRCLE, ARC, LWPOLYLINE) ===
    private fun parseSingleEntity(
        lines: List<String>,
        startIdx: Int,
        entityType: String,
        cutOut: MutableList<Seg>,
        engraveOut: MutableList<Seg>,
        insertsOut: MutableList<PendingInsert>
    ): Int {
        var i = startIdx
        when (entityType) {
            "LINE" -> {
                var x1 = 0.0; var y1 = 0.0; var x2 = 0.0; var y2 = 0.0
                var layer = "0"; var colorCode = 256
                i += 2
                while (i < lines.size && lines[i].trim() != "0") {
                    val c = lines[i].trim(); val s = lines.getOrNull(i + 1)?.trim() ?: ""
                    val v = s.toDoubleOrNull() ?: 0.0
                    when (c) {
                        "8" -> layer = s.uppercase()
                        "62" -> colorCode = s.toIntOrNull() ?: 256
                        "10" -> x1 = v; "20" -> y1 = v; "11" -> x2 = v; "21" -> y2 = v
                    }
                    i += 2
                }
                if (!isIgnoredLayer(layer) && hypot(x2 - x1, y2 - y1) > 0.02) {
                    val target = if (isEngravingEntity(layer, colorCode)) engraveOut else cutOut
                    target.add(Seg(Point2D(x1, y1), Point2D(x2, y2)))
                }
            }
            "CIRCLE" -> {
                var cx = 0.0; var cy = 0.0; var r = 0.0
                var layer = "0"; var colorCode = 256
                i += 2
                while (i < lines.size && lines[i].trim() != "0") {
                    val c = lines[i].trim(); val s = lines.getOrNull(i + 1)?.trim() ?: ""
                    val v = s.toDoubleOrNull() ?: 0.0
                    when (c) {
                        "8" -> layer = s.uppercase()
                        "62" -> colorCode = s.toIntOrNull() ?: 256
                        "10" -> cx = v; "20" -> cy = v; "40" -> r = v
                    }
                    i += 2
                }
                if (!isIgnoredLayer(layer) && r > 0.05) {
                    val p = Point2D(cx + r, cy)
                    val target = if (isEngravingEntity(layer, colorCode)) engraveOut else cutOut
                    target.add(Seg(p, p, isArc = true, center = Point2D(cx, cy), radius = r, ccw = true, isFullCircle = true))
                }
            }
            "ARC" -> {
                var cx = 0.0; var cy = 0.0; var r = 0.0; var a1 = 0.0; var a2 = 0.0
                var layer = "0"; var colorCode = 256
                i += 2
                while (i < lines.size && lines[i].trim() != "0") {
                    val c = lines[i].trim(); val s = lines.getOrNull(i + 1)?.trim() ?: ""
                    val v = s.toDoubleOrNull() ?: 0.0
                    when (c) {
                        "8" -> layer = s.uppercase()
                        "62" -> colorCode = s.toIntOrNull() ?: 256
                        "10" -> cx = v; "20" -> cy = v; "40" -> r = v; "50" -> a1 = v; "51" -> a2 = v
                    }
                    i += 2
                }
                if (!isIgnoredLayer(layer) && r > 0.05) {
                    val p1 = Point2D(cx + r * cos(Math.toRadians(a1)), cy + r * sin(Math.toRadians(a1)))
                    val p2 = Point2D(cx + r * cos(Math.toRadians(a2)), cy + r * sin(Math.toRadians(a2)))
                    val target = if (isEngravingEntity(layer, colorCode)) engraveOut else cutOut
                    target.add(Seg(p1, p2, isArc = true, center = Point2D(cx, cy), radius = r, ccw = true))
                }
            }
            "LWPOLYLINE" -> {
                data class PolyVertex(val pt: Point2D, var bulge: Double = 0.0)
                val verts = mutableListOf<PolyVertex>()
                var closed = false; var cx = 0.0; var hasX = false
                var layer = "0"; var colorCode = 256
                i += 2
                while (i < lines.size && lines[i].trim() != "0") {
                    val c = lines[i].trim(); val s = lines.getOrNull(i + 1)?.trim() ?: ""
                    when (c) {
                        "8" -> layer = s.uppercase()
                        "62" -> colorCode = s.toIntOrNull() ?: 256
                        "70" -> closed = ((s.toIntOrNull() ?: 0) and 1) == 1
                        "10" -> { cx = s.toDoubleOrNull() ?: 0.0; hasX = true }
                        "20" -> if (hasX) { verts.add(PolyVertex(Point2D(cx, s.toDoubleOrNull() ?: 0.0))); hasX = false }
                        "42" -> if (verts.isNotEmpty()) { verts.last().bulge = s.toDoubleOrNull() ?: 0.0 }
                    }
                    i += 2
                }
                if (!isIgnoredLayer(layer) && verts.size >= 2) {
                    val target = if (isEngravingEntity(layer, colorCode)) engraveOut else cutOut
                    if (verts.size == 2 && abs(abs(verts[0].bulge) - 1.0) < 0.02 && abs(abs(verts[1].bulge) - 1.0) < 0.02) {
                        val mid = Point2D((verts[0].pt.x + verts[1].pt.x) / 2.0, (verts[0].pt.y + verts[1].pt.y) / 2.0)
                        val r = hypot(verts[1].pt.x - verts[0].pt.x, verts[1].pt.y - verts[0].pt.y) / 2.0
                        val p = Point2D(mid.x + r, mid.y)
                        target.add(Seg(p, p, isArc = true, center = mid, radius = r, ccw = true, isFullCircle = true))
                    } else {
                        for (k in 0 until verts.size - 1) {
                            val v1 = verts[k]; val v2 = verts[k + 1]
                            if (hypot(v2.pt.x - v1.pt.x, v2.pt.y - v1.pt.y) > 0.02) {
                                target.add(bulgeToSeg(v1.pt, v2.pt, v1.bulge))
                            }
                        }
                        if (closed && verts.size > 2) {
                            val vLast = verts.last(); val vFirst = verts.first()
                            if (hypot(vFirst.pt.x - vLast.pt.x, vFirst.pt.y - vLast.pt.y) > 0.02) {
                                target.add(bulgeToSeg(vLast.pt, vFirst.pt, vLast.bulge))
                            }
                        }
                    }
                }
            }
            else -> i = parseComplexEntity(lines, i, entityType, cutOut, engraveOut, insertsOut)
        }
        return i
    }

    // === БЛОК 3: МАТЕМАТИЧЕСКИЙ NURBS / B-SPLINE ВЫЧИСЛИТЕЛЬ (АЛГОРИТМ ДЕ БУРА) ===
    private fun evaluateNurbsSpline(
        ctrlPts: List<Point2D>,
        knotsIn: List<Double>,
        weightsIn: List<Double>,
        degreeIn: Int,
        closed: Boolean
    ): List<Point2D> {
        if (ctrlPts.size < 2) return ctrlPts
        val n = ctrlPts.size - 1
        val p = degreeIn.coerceIn(1, minOf(5, n))

        val weights = if (weightsIn.size == ctrlPts.size) weightsIn else List(ctrlPts.size) { 1.0 }
        val expectedKnots = n + p + 2
        val knots: List<Double> = if (knotsIn.size == expectedKnots) {
            knotsIn
        } else {
            // Генерируем стандартный зажатый (clamped) узловой вектор, если в файле неполные узлы
            List(expectedKnots) { idx ->
                when {
                    idx <= p -> 0.0
                    idx >= n + 1 -> (n - p + 1).toDouble()
                    else -> (idx - p).toDouble()
                }
            }
        }

        val uStart = knots[p]
        val uEnd = knots[n + 1]
        if (uEnd - uStart <= 1e-9) return ctrlPts

        val samples = (ctrlPts.size * 12).coerceIn(24, 360)
        val outPts = mutableListOf<Point2D>()

        fun basisN(i: Int, k: Int, u: Double): Double {
            if (k == 0) {
                val lastSpan = (i == n && abs(u - uEnd) <= 1e-9)
                return if ((u >= knots[i] && u < knots[i + 1]) || lastSpan) 1.0 else 0.0
            }
            var res = 0.0
            val d1 = knots[i + k] - knots[i]
            if (d1 > 1e-9) res += ((u - knots[i]) / d1) * basisN(i, k - 1, u)
            val d2 = knots[i + k + 1] - knots[i + 1]
            if (d2 > 1e-9) res += ((knots[i + k + 1] - u) / d2) * basisN(i + 1, k - 1, u)
            return res
        }

        for (step in 0..samples) {
            val u = uStart + (uEnd - uStart) * step / samples.toDouble()
            var numX = 0.0; var numY = 0.0; var den = 0.0
            for (i in 0..n) {
                val b = basisN(i, p, u) * weights[i]
                if (b != 0.0) {
                    numX += b * ctrlPts[i].x
                    numY += b * ctrlPts[i].y
                    den += b
                }
            }
            if (den > 1e-9) {
                outPts.add(Point2D(numX / den, numY / den))
            }
        }

        if (closed && outPts.size >= 3 && hypot(outPts.first().x - outPts.last().x, outPts.first().y - outPts.last().y) > 0.02) {
            outPts.add(outPts.first())
        }
        return if (outPts.size >= 2) outPts else ctrlPts
    }

       // === БЛОК 4: РАЗБОР СЛОЖНЫХ DXF-ПРИМИТИВОВ (POLYLINE, SPLINE, ELLIPSE, INSERT) ===
    private fun parseComplexEntity(
        lines: List<String>,
        startIdx: Int,
        entityType: String,
        cutOut: MutableList<Seg>,
        engraveOut: MutableList<Seg>,
        insertsOut: MutableList<PendingInsert>
    ): Int {
        var i = startIdx
        when (entityType) {
            "POLYLINE" -> {
                data class PolyVertex(val pt: Point2D, var bulge: Double = 0.0)
                val verts = mutableListOf<PolyVertex>()
                var closed = false; var layer = "0"; var colorCode = 256
                i += 2
                while (i < lines.size && lines[i].trim() != "0") {
                    val c = lines[i].trim(); val s = lines.getOrNull(i + 1)?.trim() ?: ""
                    when (c) {
                        "8" -> layer = s.uppercase()
                        "62" -> colorCode = s.toIntOrNull() ?: 256
                        "70" -> closed = ((s.toIntOrNull() ?: 0) and 1) == 1
                    }
                    i += 2
                }
                while (i < lines.size) {
                    val c = lines[i].trim(); val v = lines.getOrNull(i + 1)?.trim() ?: ""
                    if (c == "0" && v == "VERTEX") {
                        var vx = 0.0; var vy = 0.0; var vb = 0.0
                        i += 2
                        while (i < lines.size && lines[i].trim() != "0") {
                            val vc = lines[i].trim(); val vs = lines.getOrNull(i + 1)?.trim() ?: ""
                            when (vc) {
                                "10" -> vx = vs.toDoubleOrNull() ?: 0.0
                                "20" -> vy = vs.toDoubleOrNull() ?: 0.0
                                "42" -> vb = vs.toDoubleOrNull() ?: 0.0
                            }
                            i += 2
                        }
                        verts.add(PolyVertex(Point2D(vx, vy), vb))
                    } else if (c == "0" && v == "SEQEND") {
                        i += 2; break
                    } else i += 2
                }
                if (!isIgnoredLayer(layer) && verts.size >= 2) {
                    val target = if (isEngravingEntity(layer, colorCode)) engraveOut else cutOut
                    for (k in 0 until verts.size - 1) {
                        if (hypot(verts[k + 1].pt.x - verts[k].pt.x, verts[k + 1].pt.y - verts[k].pt.y) > 0.02) {
                            target.add(bulgeToSeg(verts[k].pt, verts[k + 1].pt, verts[k].bulge))
                        }
                    }
                    if (closed && verts.size > 2 && hypot(verts.first().pt.x - verts.last().pt.x, verts.first().pt.y - verts.last().pt.y) > 0.02) {
                        target.add(bulgeToSeg(verts.last().pt, verts.first().pt, verts.last().bulge))
                    }
                }
            }
            "SPLINE" -> {
                val ctrlPts = mutableListOf<Point2D>()
                val knots = mutableListOf<Double>()
                val weights = mutableListOf<Double>()
                var degree = 3; var closed = false
                var sx = 0.0; var hasSx = false
                var layer = "0"; var colorCode = 256
                i += 2
                while (i < lines.size && lines[i].trim() != "0") {
                    val c = lines[i].trim(); val s = lines.getOrNull(i + 1)?.trim() ?: ""
                    when (c) {
                        "8" -> layer = s.uppercase()
                        "62" -> colorCode = s.toIntOrNull() ?: 256
                        "70" -> closed = ((s.toIntOrNull() ?: 0) and 1) == 1
                        "71" -> degree = s.toIntOrNull() ?: 3
                        "40" -> s.toDoubleOrNull()?.let { knots.add(it) }
                        "41" -> s.toDoubleOrNull()?.let { weights.add(it) }
                        "10" -> { sx = s.toDoubleOrNull() ?: 0.0; hasSx = true }
                        "20" -> if (hasSx) { ctrlPts.add(Point2D(sx, s.toDoubleOrNull() ?: 0.0)); hasSx = false }
                    }
                    i += 2
                }
                if (!isIgnoredLayer(layer) && ctrlPts.size >= 2) {
                    val target = if (isEngravingEntity(layer, colorCode)) engraveOut else cutOut
                    val pts = evaluateNurbsSpline(ctrlPts, knots, weights, degree, closed)
                    for (k in 0 until pts.size - 1) {
                        if (hypot(pts[k + 1].x - pts[k].x, pts[k + 1].y - pts[k].y) > 0.02) {
                            target.add(Seg(pts[k], pts[k + 1]))
                        }
                    }
                }
            }
            "ELLIPSE" -> {
                var cx = 0.0; var cy = 0.0; var mx = 1.0; var my = 0.0
                var ratio = 1.0; var startParam = 0.0; var endParam = 2.0 * PI
                var layer = "0"; var colorCode = 256
                i += 2
                while (i < lines.size && lines[i].trim() != "0") {
                    val c = lines[i].trim(); val s = lines.getOrNull(i + 1)?.trim() ?: ""
                    val v = s.toDoubleOrNull() ?: 0.0
                    when (c) {
                        "8" -> layer = s.uppercase()
                        "62" -> colorCode = s.toIntOrNull() ?: 256
                        "10" -> cx = v; "20" -> cy = v
                        "11" -> mx = v; "21" -> my = v
                        "40" -> ratio = v; "41" -> startParam = v; "42" -> endParam = v
                    }
                    i += 2
                }
                if (!isIgnoredLayer(layer)) {
                    val target = if (isEngravingEntity(layer, colorCode)) engraveOut else cutOut
                    val majorLen = hypot(mx, my)
                    if (majorLen > 0.05) {
                        val rot = atan2(my, mx)
                        val cosR = cos(rot); val sinR = sin(rot)
                        val a = majorLen; val b = majorLen * ratio
                        val sweep = if (endParam >= startParam) endParam - startParam else (endParam + 2.0 * PI - startParam)
                        val steps = maxOf(16, (sweep / (PI / 18.0)).roundToInt())
                        var prevPt: Point2D? = null
                        for (st in 0..steps) {
                            val t = startParam + sweep * st / steps.toDouble()
                            val lx = a * cos(t); val ly = b * sin(t)
                            val wx = cx + lx * cosR - ly * sinR
                            val wy = cy + lx * sinR + ly * cosR
                            val curPt = Point2D(wx, wy)
                            prevPt?.let { p ->
                                if (hypot(curPt.x - p.x, curPt.y - p.y) > 0.02) target.add(Seg(p, curPt))
                            }
                            prevPt = curPt
                        }
                    }
                }
            }
            "INSERT" -> {
                var bName = ""; var ix = 0.0; var iy = 0.0
                var sx = 1.0; var sy = 1.0; var rot = 0.0
                var layer = "0"
                i += 2
                while (i < lines.size && lines[i].trim() != "0") {
                    val c = lines[i].trim(); val s = lines.getOrNull(i + 1)?.trim() ?: ""
                    val v = s.toDoubleOrNull() ?: 0.0
                    when (c) {
                        "8" -> layer = s.uppercase()
                        "2" -> bName = s
                        "10" -> ix = v; "20" -> iy = v
                        "41" -> sx = v; "42" -> sy = v; "50" -> rot = v
                    }
                    i += 2
                }
                if (!isIgnoredLayer(layer) && bName.isNotEmpty() && !isSystemOrDimBlock(bName)) {
                    insertsOut.add(PendingInsert(bName, ix, iy, sx, sy, rot))
                }
            }
            else -> {
                i += 2
                while (i < lines.size && lines[i].trim() != "0") i += 2
            }
        }
        return i
    }
    // === END БЛОК 4 ===

    
    // === БЛОК 5: ГЛАВНЫЙ ПАРСЕР ФАЙЛА DXF С ТОЧНЫМ ЗЕРКАЛИРОВАНИЕМ ДУГ В INSERT ===
    private fun isSystemOrDimBlock(name: String): Boolean {
        val up = name.uppercase()
        return up.startsWith("*MODEL_SPACE") ||
            up.startsWith("*PAPER_SPACE") ||
            (up.startsWith("*D") && up.drop(2).all { it.isDigit() }) ||
            up.startsWith("_CAXARROW") ||
            up.startsWith("_ARCHTICK") ||
            up.startsWith("_DOT")
    }

    private fun transformBlockSegments(
        segs: List<Seg>,
        baseX: Double,
        baseY: Double,
        ins: PendingInsert,
        out: MutableList<Seg>
    ) {
        val rad = Math.toRadians(ins.rotDeg)
        val cosA = cos(rad); val sinA = sin(rad)
        val isMirrored = (ins.scaleX * ins.scaleY) < 0.0
        val isUniformScale = abs(abs(ins.scaleX) - abs(ins.scaleY)) < 1e-4

        fun xform(pt: Point2D): Point2D {
            val lx = (pt.x - baseX) * ins.scaleX
            val ly = (pt.y - baseY) * ins.scaleY
            return Point2D(ins.insX + lx * cosA - ly * sinA, ins.insY + lx * sinA + ly * cosA)
        }

        for (seg in segs) {
            if (!seg.isArc) {
                val ns = xform(seg.start); val ne = xform(seg.end)
                if (hypot(ne.x - ns.x, ne.y - ns.y) > 0.02) out.add(Seg(ns, ne))
            } else if (!isMirrored && isUniformScale) {
                val ns = xform(seg.start); val ne = xform(seg.end); val nc = xform(seg.center)
                val nr = seg.radius * abs(ins.scaleX)
                out.add(Seg(ns, ne, true, nc, nr, seg.ccw, seg.isFullCircle))
            } else {
                // При зеркальном отражении или неравномерном масштабе переводим дугу в точные мировые сегменты
                val a1 = if (seg.isFullCircle) 0.0 else atan2(seg.start.y - seg.center.y, seg.start.x - seg.center.x)
                var a2 = if (seg.isFullCircle) 2.0 * PI else atan2(seg.end.y - seg.center.y, seg.end.x - seg.center.x)
                if (!seg.isFullCircle) {
                    if (seg.ccw && a2 <= a1) a2 += 2.0 * PI
                    if (!seg.ccw && a2 >= a1) a2 -= 2.0 * PI
                }
                val steps = if (seg.isFullCircle) 48 else maxOf(12, (abs(a2 - a1) / (PI / 18.0)).roundToInt())
                var prev = xform(if (seg.isFullCircle) Point2D(seg.center.x + seg.radius, seg.center.y) else seg.start)
                for (st in 1..steps) {
                    val ang = a1 + (a2 - a1) * st / steps.toDouble()
                    val lp = Point2D(seg.center.x + seg.radius * cos(ang), seg.center.y + seg.radius * sin(ang))
                    val wp = xform(lp)
                    if (hypot(wp.x - prev.x, wp.y - prev.y) > 0.02) out.add(Seg(prev, wp))
                    prev = wp
                }
            }
        }
    }

    private fun resolveBlockRecursive(
        blockName: String,
        blocks: Map<String, RawBlock>,
        depth: Int = 0
    ): Pair<List<Seg>, List<Seg>> {
        if (depth > 12) return emptyList<Seg>() to emptyList()
        val blk = blocks[blockName] ?: return emptyList<Seg>() to emptyList()
        val totalCut = blk.cutSegs.toMutableList()
        val totalEng = blk.engraveSegs.toMutableList()

        for (ins in blk.inserts) {
            val childBlk = blocks[ins.blockName] ?: continue
            val (childCut, childEng) = resolveBlockRecursive(ins.blockName, blocks, depth + 1)
            transformBlockSegments(childCut, childBlk.baseX, childBlk.baseY, ins, totalCut)
            transformBlockSegments(childEng, childBlk.baseX, childBlk.baseY, ins, totalEng)
        }
        return totalCut to totalEng
    }

    fun parseAll(inputStream: InputStream, fileName: String, quantity: Int): List<DxfPart> {
        val lines = inputStream.bufferedReader().readLines()
        val blocks = mutableMapOf<String, RawBlock>()
        val cutSegs = mutableListOf<Seg>()
        val engraveSegs = mutableListOf<Seg>()
        val rootInserts = mutableListOf<PendingInsert>()

        var i = 0
        var inBlocksSection = false
        var inEntitiesSection = false
        var hasSectionMarkers = false

        var currentBlockName: String? = null
        var currentBlockX = 0.0
        var currentBlockY = 0.0
        var currentBlockCut = mutableListOf<Seg>()
        var currentBlockEng = mutableListOf<Seg>()
        var currentBlockInserts = mutableListOf<PendingInsert>()

        while (i < lines.size) {
            val code = lines[i].trim()
            val value = lines.getOrNull(i + 1)?.trim() ?: ""

            if (code == "2" && value.equals("BLOCKS", true)) {
                hasSectionMarkers = true; inBlocksSection = true; inEntitiesSection = false
                i += 2; continue
            }
            if (code == "2" && value.equals("ENTITIES", true)) {
                hasSectionMarkers = true; inBlocksSection = false; inEntitiesSection = true; currentBlockName = null
                i += 2; continue
            }
            if (code == "0" && value.equals("ENDSEC", true)) {
                inBlocksSection = false; inEntitiesSection = false; currentBlockName = null
                i += 2; continue
            }

            if (inBlocksSection && code == "0" && value == "BLOCK") {
                var bName = ""; var bx = 0.0; var by = 0.0
                i += 2
                while (i < lines.size && lines[i].trim() != "0") {
                    val c = lines[i].trim(); val s = lines.getOrNull(i + 1)?.trim() ?: ""
                    when (c) {
                        "2" -> bName = s
                        "10" -> bx = s.toDoubleOrNull() ?: 0.0
                        "20" -> by = s.toDoubleOrNull() ?: 0.0
                    }
                    i += 2
                }
                if (bName.isNotEmpty() && !isSystemOrDimBlock(bName)) {
                    currentBlockName = bName; currentBlockX = bx; currentBlockY = by
                    currentBlockCut = mutableListOf(); currentBlockEng = mutableListOf(); currentBlockInserts = mutableListOf()
                } else {
                    currentBlockName = null
                }
                continue
            }

            if (inBlocksSection && code == "0" && value == "ENDBLK") {
                currentBlockName?.let { bName ->
                    blocks[bName] = RawBlock(currentBlockX, currentBlockY, currentBlockCut, currentBlockEng, currentBlockInserts)
                }
                currentBlockName = null; i += 2; continue
            }

            if (inBlocksSection && code == "0") {
                if (currentBlockName != null) {
                    i = parseSingleEntity(lines, i, value, currentBlockCut, currentBlockEng, currentBlockInserts)
                } else i += 2
                continue
            }

            if ((inEntitiesSection || !hasSectionMarkers) && code == "0") {
                i = parseSingleEntity(lines, i, value, cutSegs, engraveSegs, rootInserts)
                continue
            }

            i += 2
        }

        for (ins in rootInserts) {
            val blk = blocks[ins.blockName] ?: continue
            val (blkCut, blkEng) = resolveBlockRecursive(ins.blockName, blocks)
            transformBlockSegments(blkCut, blk.baseX, blk.baseY, ins, cutSegs)
            transformBlockSegments(blkEng, blk.baseX, blk.baseY, ins, engraveSegs)
        }

        return buildPartsFromSegs(cutSegs, engraveSegs, fileName, quantity)
    }

    // === БЛОК 6: СШИВКА ЦЕПОЧЕК (0.85 ММ), АВТОЗАМЫКАНИЕ ДО 1.5 ММ И СКРУГЛЕНИЕ УГЛОВ R0.20 ===
    private fun isIgnoredLayer(layer: String): Boolean =
        layer == "DEFPOINTS" || layer.contains("DIM") || layer.contains("AXIS") ||
            layer.contains("RAMKA") || layer.contains("FRAME") || layer.contains("TEXT") ||
            layer.contains("MEASURE") || layer.contains("CENTER")

    private fun chainSegs(segs: List<Seg>, tol: Double = 0.85): List<List<Seg>> {
        val rem = segs.toMutableList()
        val chains = mutableListOf<List<Seg>>()
        while (rem.isNotEmpty()) {
            val first = rem.removeAt(0)
            if (first.isFullCircle) { chains.add(listOf(first)); continue }
            val chain = mutableListOf(first)
            while (true) {
                val tail = chain.last().end
                val idx = rem.indexOfFirst {
                    !it.isFullCircle && (hypot(it.start.x - tail.x, it.start.y - tail.y) < tol || hypot(it.end.x - tail.x, it.end.y - tail.y) < tol)
                }
                if (idx != -1) {
                    val nextSeg = rem.removeAt(idx)
                    if (hypot(nextSeg.start.x - tail.x, nextSeg.start.y - tail.y) < tol) chain.add(nextSeg)
                    else chain.add(nextSeg.reversed())
                } else break
            }
            while (true) {
                val head = chain.first().start
                val idx = rem.indexOfFirst {
                    !it.isFullCircle && (hypot(it.end.x - head.x, it.end.y - head.y) < tol || hypot(it.start.x - head.x, it.start.y - head.y) < tol)
                }
                if (idx != -1) {
                    val prevSeg = rem.removeAt(idx)
                    if (hypot(prevSeg.end.x - head.x, prevSeg.end.y - head.y) < tol) chain.add(0, prevSeg)
                    else chain.add(0, prevSeg.reversed())
                } else break
            }
            if (chain.size >= 2) {
                val gap = hypot(chain.first().start.x - chain.last().end.x, chain.first().start.y - chain.last().end.y)
                if (gap in 0.02..1.5) {
                    chain.add(Seg(chain.last().end, chain.first().start))
                }
            }
            chains.add(chain)
        }
        return chains
    }

    private fun isChainClosed(chain: List<Seg>, tol: Double = 1.55): Boolean {
        if (chain.isEmpty()) return false
        if (chain.size == 1 && chain.first().isFullCircle) return true
        if (chain.size < 2) return false
        return hypot(chain.first().start.x - chain.last().end.x, chain.first().start.y - chain.last().end.y) <= tol
    }

    private fun roundSharpCorners(chain: List<Seg>, radiusMm: Double = 0.20): List<Seg> {
        if (chain.size < 2) return chain
        val closed = isChainClosed(chain, 1.55)
        val n = chain.size
        val trimStart = DoubleArray(n)
        val trimEnd = DoubleArray(n)
        val cornerArcs = arrayOfNulls<Seg>(n)

        for (i in 0 until n) {
            val nextIdx = (i + 1) % n
            if (!closed && nextIdx == 0) break
            val s1 = chain[i]; val s2 = chain[nextIdx]
            if (s1.isArc || s2.isArc) continue

            val len1 = hypot(s1.end.x - s1.start.x, s1.end.y - s1.start.y)
            val len2 = hypot(s2.end.x - s2.start.x, s2.end.y - s2.start.y)
            if (len1 < radiusMm * 2.5 || len2 < radiusMm * 2.5) continue

            val u1x = (s1.start.x - s1.end.x) / len1; val u1y = (s1.start.y - s1.end.y) / len1
            val u2x = (s2.end.x - s2.start.x) / len2; val u2y = (s2.end.y - s2.start.y) / len2

            val dot = (u1x * u2x + u1y * u2y).coerceIn(-1.0, 1.0)
            val angle = acos(dot)
            if (angle in 0.15..2.70) {
                val halfAng = angle / 2.0
                val tanDist = (radiusMm / tan(halfAng)).coerceAtMost(minOf(len1, len2) * 0.4)
                val actualR = tanDist * tan(halfAng)
                if (actualR >= 0.05) {
                    trimEnd[i] = tanDist; trimStart[nextIdx] = tanDist
                    val pArcStart = Point2D(s1.end.x + u1x * tanDist, s1.end.y + u1y * tanDist)
                    val pArcEnd = Point2D(s2.start.x + u2x * tanDist, s2.start.y + u2y * tanDist)
                    val bisX = u1x + u2x; val bisY = u1y + u2y
                    val bisLen = hypot(bisX, bisY).takeIf { it > 1e-6 } ?: 1.0
                    val distToCenter = actualR / sin(halfAng)
                    val cx = s1.end.x + (bisX / bisLen) * distToCenter
                    val cy = s1.end.y + (bisY / bisLen) * distToCenter
                    val cross = (-u1x) * u2y - (-u1y) * u2x
                    cornerArcs[i] = Seg(pArcStart, pArcEnd, isArc = true, center = Point2D(cx, cy), radius = actualR, ccw = cross > 0.0)
                }
            }
        }

        val out = mutableListOf<Seg>()
        for (i in 0 until n) {
            val s = chain[i]
            if (s.isArc) out.add(s) else {
                val len = hypot(s.end.x - s.start.x, s.end.y - s.start.y).takeIf { it > 1e-6 } ?: 1.0
                val dx = (s.end.x - s.start.x) / len; val dy = (s.end.y - s.start.y) / len
                val ns = Point2D(s.start.x + dx * trimStart[i], s.start.y + dy * trimStart[i])
                val ne = Point2D(s.end.x - dx * trimEnd[i], s.end.y - dy * trimEnd[i])
                if (hypot(ne.x - ns.x, ne.y - ns.y) > 0.01) out.add(Seg(ns, ne))
            }
            cornerArcs[i]?.let { out.add(it) }
        }
        return out
    }

    // === БЛОК 7: РАСЧЁТ ГАБАРИТОВ КОНТУРА И СБОРКА ДЕТАЛИ DxfPart ===
    private data class BBox(val minX: Double, val minY: Double, val maxX: Double, val maxY: Double) {
        val width get() = maxX - minX
        val height get() = maxY - minY
        val area get() = width * height
        fun contains(other: BBox): Boolean =
            other.minX >= minX - 0.5 && other.maxX <= maxX + 0.5 &&
                other.minY >= minY - 0.5 && other.maxY <= maxY + 0.5
    }

    private fun isAngleInArc(angleDeg: Double, startDeg: Double, endDeg: Double): Boolean {
        val a = (angleDeg % 360.0 + 360.0) % 360.0
        val s = (startDeg % 360.0 + 360.0) % 360.0
        val e = (endDeg % 360.0 + 360.0) % 360.0
        return if (s <= e) a in s..e else (a >= s || a <= e)
    }

    private fun getBBox(es: List<DxfEntity>): BBox {
        var x1 = Double.MAX_VALUE; var y1 = Double.MAX_VALUE
        var x2 = -Double.MAX_VALUE; var y2 = -Double.MAX_VALUE
        fun addPt(px: Double, py: Double) {
            if (px < x1) x1 = px; if (py < y1) y1 = py
            if (px > x2) x2 = px; if (py > y2) y2 = py
        }
        es.forEach { e ->
            when (e) {
                is DxfEntity.Line -> { addPt(e.start.x, e.start.y); addPt(e.end.x, e.end.y) }
                is DxfEntity.Arc -> {
                    if (e.isFullCircle) {
                        addPt(e.center.x - e.radius, e.center.y - e.radius)
                        addPt(e.center.x + e.radius, e.center.y + e.radius)
                    } else {
                        addPt(e.start.x, e.start.y); addPt(e.end.x, e.end.y)
                        if (isAngleInArc(0.0, e.startAngleDeg, e.endAngleDeg)) addPt(e.center.x + e.radius, e.center.y)
                        if (isAngleInArc(90.0, e.startAngleDeg, e.endAngleDeg)) addPt(e.center.x, e.center.y + e.radius)
                        if (isAngleInArc(180.0, e.startAngleDeg, e.endAngleDeg)) addPt(e.center.x - e.radius, e.center.y)
                        if (isAngleInArc(270.0, e.startAngleDeg, e.endAngleDeg)) addPt(e.center.x, e.center.y - e.radius)
                    }
                }
            }
        }
        return if (x1 == Double.MAX_VALUE) BBox(0.0, 0.0, 0.0, 0.0) else BBox(x1, y1, x2, y2)
    }

    fun buildPartsFromEntities(
        cutEntities: List<DxfEntity>,
        engraveEntities: List<DxfEntity>,
        fileName: String,
        quantity: Int
    ): List<DxfPart> {
        fun toSegs(es: List<DxfEntity>): List<Seg> = es.map { e ->
            when (e) {
                is DxfEntity.Line -> Seg(e.start, e.end)
                is DxfEntity.Arc -> Seg(e.start, e.end, true, e.center, e.radius, ccw = true, isFullCircle = e.isFullCircle)
            }
        }
        return buildPartsFromSegs(toSegs(cutEntities), toSegs(engraveEntities), fileName, quantity)
    }

    private fun buildPartsFromSegs(
        cutSegs: List<Seg>,
        engraveSegs: List<Seg>,
        fileName: String,
        quantity: Int
    ): List<DxfPart> {
        val rawChains = chainSegs(cutSegs, 0.85)
        if (rawChains.isEmpty()) return emptyList()
        val closedRaw = rawChains.filter { isChainClosed(it, 1.55) }
        val filteredChains = if (closedRaw.isNotEmpty()) closedRaw else rawChains
        val chains = filteredChains
            .map { roundSharpCorners(it, 0.20) }
            .map { chain -> chain.map { it.toEntity() } }

        val engraveChains = chainSegs(engraveSegs, 0.85)
            .map { chain -> chain.map { it.toEntity() } }
            .map { it to getBBox(it) }

        val sorted = chains.map { it to getBBox(it) }.sortedByDescending { it.second.area }
        val used = BooleanArray(sorted.size)
        val baseName = fileName.substringBeforeLast(".").replace(Regex("[^A-Za-z0-9_А-Яа-я-]"), "_").ifEmpty { "PART" }
        val resultParts = mutableListOf<DxfPart>()

        for (i in sorted.indices) {
            if (used[i]) continue
            used[i] = true
            val (outerChain, outerBox) = sorted[i]
            val holes = mutableListOf<List<DxfEntity>>()
            for (j in i + 1 until sorted.size) {
                if (!used[j] && outerBox.contains(sorted[j].second)) {
                    used[j] = true
                    holes.add(sorted[j].first)
                }
            }
            val partEngravings = engraveChains.filter { outerBox.contains(it.second) }.map { it.first }

            fun norm(es: List<DxfEntity>): List<DxfEntity> = es.map { e ->
                when (e) {
                    is DxfEntity.Line -> DxfEntity.Line(
                        Point2D(e.start.x - outerBox.minX, e.start.y - outerBox.minY),
                        Point2D(e.end.x - outerBox.minX, e.end.y - outerBox.minY)
                    )
                    is DxfEntity.Arc -> e.copy(
                        center = Point2D(e.center.x - outerBox.minX, e.center.y - outerBox.minY),
                        start = Point2D(e.start.x - outerBox.minX, e.start.y - outerBox.minY),
                        end = Point2D(e.end.x - outerBox.minX, e.end.y - outerBox.minY)
                    )
                }
            }

            val contours = partEngravings.map { DxfContour(norm(it), isHole = false, isEngraving = true) } +
                holes.map { DxfContour(norm(it), isHole = true, isEngraving = false) } +
                DxfContour(norm(outerChain), isHole = false, isEngraving = false)

            val partName = if (sorted.size == 1 || (resultParts.isEmpty() && holes.size == sorted.size - 1)) baseName else "${baseName}_${resultParts.size + 1}"
            resultParts.add(DxfPart(partName, contours, outerBox.width, outerBox.height, quantity))
        }
        return resultParts
    }
}




