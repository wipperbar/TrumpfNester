package com.example.trumpfnester

import java.io.InputStream
import kotlin.math.*

object DxfParser {

    fun parseAll(inputStream: InputStream, fileName: String, quantity: Int): List<DxfPart> {
        val lines = inputStream.bufferedReader().readLines()
        val cutRaw = mutableListOf<DxfEntity>()
        val engraveRaw = mutableListOf<DxfEntity>()
        var i = 0
        var inEntities = false
        var hasEntitiesMarker = false

        fun isEngravingEntity(layer: String, colorCode: Int): Boolean =
            colorCode == 2 || layer.contains("ENGRAV") || layer.contains("MARK") ||
                layer.contains("KENN") || layer.contains("YELLOW") || layer.contains("GRAV")

        fun bulgeToArc(p1: Point2D, p2: Point2D, bulge: Double): DxfEntity {
            val chordDx = p2.x - p1.x
            val chordDy = p2.y - p1.y
            val chordLen = hypot(chordDx, chordDy)
            if (abs(bulge) < 1e-5 || chordLen < 1e-5) return DxfEntity.Line(p1, p2)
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
            val a1 = Math.toDegrees(atan2(p1.y - cy, p1.x - cx))
            val a2 = Math.toDegrees(atan2(p2.y - cy, p2.x - cx))
            val (sDeg, eDeg) = if (bulge > 0) (a1 to a2) else (a2 to a1)
            return DxfEntity.Arc(Point2D(cx, cy), r, sDeg, eDeg, false, p1, p2)
        }
        while (i < lines.size) {
            val code = lines[i].trim()
            val value = lines.getOrNull(i + 1)?.trim() ?: ""

            if (code == "2" && value.equals("ENTITIES", ignoreCase = true)) {
                inEntities = true
                hasEntitiesMarker = true
                i += 2
                continue
            }
            if (code == "0" && value.equals("ENDSEC", ignoreCase = true)) {
                inEntities = false
                i += 2
                continue
            }
            if (hasEntitiesMarker && !inEntities) {
                i += 2
                continue
            }

            if (code == "0") {
                when (value) {
                    "LINE" -> {
                        var x1 = 0.0; var y1 = 0.0; var x2 = 0.0; var y2 = 0.0
                        var layer = "0"; var colorCode = 256
                        i += 2
                        while (i < lines.size && lines[i].trim() != "0") {
                            val c = lines[i].trim()
                            val s = lines.getOrNull(i + 1)?.trim() ?: ""
                            val v = s.toDoubleOrNull() ?: 0.0
                            when (c) {
                                "8" -> layer = s.uppercase()
                                "62" -> colorCode = s.toIntOrNull() ?: 256
                                "10" -> x1 = v; "20" -> y1 = v; "11" -> x2 = v; "21" -> y2 = v
                            }
                            i += 2
                        }
                        if (!isIgnoredLayer(layer) && hypot(x2 - x1, y2 - y1) > 0.02) {
                            val target = if (isEngravingEntity(layer, colorCode)) engraveRaw else cutRaw
                            target.add(DxfEntity.Line(Point2D(x1, y1), Point2D(x2, y2)))
                        }
                    }
                    "CIRCLE" -> {
                        var cx = 0.0; var cy = 0.0; var r = 0.0
                        var layer = "0"; var colorCode = 256
                        i += 2
                        while (i < lines.size && lines[i].trim() != "0") {
                            val c = lines[i].trim()
                            val s = lines.getOrNull(i + 1)?.trim() ?: ""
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
                            val target = if (isEngravingEntity(layer, colorCode)) engraveRaw else cutRaw
                            target.add(DxfEntity.Arc(Point2D(cx, cy), r, 0.0, 360.0, true, p, p))
                        }
                    }
                    "ARC" -> {
                        var cx = 0.0; var cy = 0.0; var r = 0.0; var a1 = 0.0; var a2 = 0.0
                        var layer = "0"; var colorCode = 256
                        i += 2
                        while (i < lines.size && lines[i].trim() != "0") {
                            val c = lines[i].trim()
                            val s = lines.getOrNull(i + 1)?.trim() ?: ""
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
                            val target = if (isEngravingEntity(layer, colorCode)) engraveRaw else cutRaw
                            target.add(DxfEntity.Arc(Point2D(cx, cy), r, a1, a2, false, p1, p2))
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
                            val target = if (isEngravingEntity(layer, colorCode)) engraveRaw else cutRaw
                            for (k in 0 until verts.size - 1) {
                                val v1 = verts[k]; val v2 = verts[k + 1]
                                if (hypot(v2.pt.x - v1.pt.x, v2.pt.y - v1.pt.y) > 0.02) {
                                    target.add(bulgeToArc(v1.pt, v2.pt, v1.bulge))
                                }
                            }
                            if (closed && verts.size > 2) {
                                val vLast = verts.last(); val vFirst = verts.first()
                                if (hypot(vFirst.pt.x - vLast.pt.x, vFirst.pt.y - vLast.pt.y) > 0.02) {
                                    target.add(bulgeToArc(vLast.pt, vFirst.pt, vLast.bulge))
                                }
                            }
                        }
                    }
                    "POLYLINE" -> {
                        var layer = "0"; var colorCode = 256; var closed = false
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
                        val verts = mutableListOf<Pair<Point2D, Double>>()
                        while (i < lines.size) {
                            val c0 = lines[i].trim(); val v0 = lines.getOrNull(i + 1)?.trim() ?: ""
                            if (c0 == "0" && v0 == "SEQEND") { i += 2; break }
                            if (c0 == "0" && v0 == "VERTEX") {
                                var vx = 0.0; var vy = 0.0; var vb = 0.0
                                i += 2
                                while (i < lines.size && lines[i].trim() != "0") {
                                    val c = lines[i].trim(); val s = lines.getOrNull(i + 1)?.trim() ?: ""
                                    when (c) {
                                        "10" -> vx = s.toDoubleOrNull() ?: 0.0
                                        "20" -> vy = s.toDoubleOrNull() ?: 0.0
                                        "42" -> vb = s.toDoubleOrNull() ?: 0.0
                                    }
                                    i += 2
                                }
                                verts.add(Point2D(vx, vy) to vb)
                            } else {
                                i += 2
                            }
                        }
                        if (!isIgnoredLayer(layer) && verts.size >= 2) {
                            val target = if (isEngravingEntity(layer, colorCode)) engraveRaw else cutRaw
                            for (k in 0 until verts.size - 1) {
                                if (hypot(verts[k + 1].first.x - verts[k].first.x, verts[k + 1].first.y - verts[k].first.y) > 0.02) {
                                    target.add(bulgeToArc(verts[k].first, verts[k + 1].first, verts[k].second))
                                }
                            }
                            if (closed && verts.size > 2 && hypot(verts.first().first.x - verts.last().first.x, verts.first().first.y - verts.last().first.y) > 0.02) {
                                target.add(bulgeToArc(verts.last().first, verts.first().first, verts.last().second))
                            }
                        }
                    }
                    "SPLINE" -> {
                        val ctrlPts = mutableListOf<Point2D>()
                        val fitPts = mutableListOf<Point2D>()
                        var cx = 0.0; var hasX = false
                        var fx = 0.0; var hasFx = false
                        var closed = false; var layer = "0"; var colorCode = 256
                        i += 2
                        while (i < lines.size && lines[i].trim() != "0") {
                            val c = lines[i].trim(); val s = lines.getOrNull(i + 1)?.trim() ?: ""
                            when (c) {
                                "8" -> layer = s.uppercase()
                                "62" -> colorCode = s.toIntOrNull() ?: 256
                                "70" -> closed = ((s.toIntOrNull() ?: 0) and 1) == 1
                                "10" -> { cx = s.toDoubleOrNull() ?: 0.0; hasX = true }
                                "20" -> if (hasX) { ctrlPts.add(Point2D(cx, s.toDoubleOrNull() ?: 0.0)); hasX = false }
                                "11" -> { fx = s.toDoubleOrNull() ?: 0.0; hasFx = true }
                                "21" -> if (hasFx) { fitPts.add(Point2D(fx, s.toDoubleOrNull() ?: 0.0)); hasFx = false }
                            }
                            i += 2
                        }
                        val pts = if (fitPts.size >= 2) fitPts else ctrlPts
                        if (!isIgnoredLayer(layer) && pts.size >= 2) {
                            val target = if (isEngravingEntity(layer, colorCode)) engraveRaw else cutRaw
                            val dense = mutableListOf<Point2D>()
                            for (k in 0 until pts.size - 1) {
                                val p0 = pts[(k - 1).coerceAtLeast(0)]
                                val p1 = pts[k]
                                val p2 = pts[k + 1]
                                val p3 = pts[(k + 2).coerceAtMost(pts.size - 1)]
                                for (step in 0 until 6) {
                                    val t = step / 6.0; val t2 = t * t; val t3 = t2 * t
                                    val bx = 0.5 * ((2 * p1.x) + (-p0.x + p2.x) * t + (2 * p0.x - 5 * p1.x + 4 * p2.x - p3.x) * t2 + (-p0.x + 3 * p1.x - 3 * p2.x + p3.x) * t3)
                                    val by = 0.5 * ((2 * p1.y) + (-p0.y + p2.y) * t + (2 * p0.y - 5 * p1.y + 4 * p2.y - p3.y) * t2 + (-p0.y + 3 * p1.y - 3 * p2.y + p3.y) * t3)
                                    dense.add(Point2D(bx, by))
                                }
                            }
                            dense.add(pts.last())
                            for (k in 0 until dense.size - 1) {
                                if (hypot(dense[k + 1].x - dense[k].x, dense[k + 1].y - dense[k].y) > 0.02) {
                                    target.add(DxfEntity.Line(dense[k], dense[k + 1]))
                                }
                            }
                            if (closed && hypot(dense.first().x - dense.last().x, dense.first().y - dense.last().y) > 0.02) {
                                target.add(DxfEntity.Line(dense.last(), dense.first()))
                            }
                        }
                    }

                    "ELLIPSE" -> {
                        var cx = 0.0; var cy = 0.0; var mx = 1.0; var my = 0.0; var ratio = 1.0
                        var pStart = 0.0; var pEnd = 2.0 * PI
                        var layer = "0"; var colorCode = 256
                        i += 2
                        while (i < lines.size && lines[i].trim() != "0") {
                            val c = lines[i].trim(); val s = lines.getOrNull(i + 1)?.trim() ?: ""
                            val v = s.toDoubleOrNull() ?: 0.0
                            when (c) {
                                "8" -> layer = s.uppercase()
                                "62" -> colorCode = s.toIntOrNull() ?: 256
                                "10" -> cx = v; "20" -> cy = v; "11" -> mx = v; "21" -> my = v
                                "40" -> ratio = v; "41" -> pStart = v; "42" -> pEnd = v
                            }
                            i += 2
                        }
                        if (!isIgnoredLayer(layer)) {
                            val target = if (isEngravingEntity(layer, colorCode)) engraveRaw else cutRaw
                            val a = hypot(mx, my)
                            val b = a * ratio
                            val rot = atan2(my, mx)
                            var sweep = pEnd - pStart
                            if (sweep <= 0.0) sweep += 2.0 * PI
                            val steps = 36
                            var prevPt: Point2D? = null
                            for (sIdx in 0..steps) {
                                val t = pStart + sweep * sIdx / steps
                                val lx = a * cos(t); val ly = b * sin(t)
                                val wx = cx + lx * cos(rot) - ly * sin(rot)
                                val wy = cy + lx * sin(rot) + ly * cos(rot)
                                val curPt = Point2D(wx, wy)
                                prevPt?.let { p ->
                                    if (hypot(curPt.x - p.x, curPt.y - p.y) > 0.02) {
                                        target.add(DxfEntity.Line(p, curPt))
                                    }
                                }
                                prevPt = curPt
                            }
                        }
                    }
                    else -> i += 2
                }
            } else {
                i += 2
            }
        }
        return buildPartsFromEntities(cutRaw, engraveRaw, fileName, quantity)
    }
    private fun isIgnoredLayer(layer: String): Boolean =
        layer == "DEFPOINTS" || layer.contains("DIM") || layer.contains("AXIS") ||
            layer.contains("RAMKA") || layer.contains("FRAME") || layer.contains("TEXT")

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

    private fun chainEntities(entities: List<DxfEntity>, tol: Double = 0.5): List<List<DxfEntity>> {
        val rem = entities.toMutableList()
        val chains = mutableListOf<List<DxfEntity>>()
        while (rem.isNotEmpty()) {
            val first = rem.removeAt(0)
            if (first is DxfEntity.Arc && first.isFullCircle) { chains.add(listOf(first)); continue }
            val chain = mutableListOf(first)
            while (true) {
                val tail = chain.last().end
                val idx = rem.indexOfFirst {
                    !(it is DxfEntity.Arc && it.isFullCircle) &&
                        (hypot(it.start.x - tail.x, it.start.y - tail.y) < tol || hypot(it.end.x - tail.x, it.end.y - tail.y) < tol)
                }
                if (idx != -1) {
                    val nextEnt = rem.removeAt(idx)
                    if (hypot(nextEnt.start.x - tail.x, nextEnt.start.y - tail.y) < tol) chain.add(nextEnt)
                    else if (nextEnt is DxfEntity.Line) chain.add(DxfEntity.Line(nextEnt.end, nextEnt.start))
                    else if (nextEnt is DxfEntity.Arc) chain.add(nextEnt.copy(start = nextEnt.end, end = nextEnt.start))
                } else break
            }
            while (true) {
                val head = chain.first().start
                val idx = rem.indexOfFirst {
                    !(it is DxfEntity.Arc && it.isFullCircle) &&
                        (hypot(it.end.x - head.x, it.end.y - head.y) < tol || hypot(it.start.x - head.x, it.start.y - head.y) < tol)
                }
                if (idx != -1) {
                    val prevEnt = rem.removeAt(idx)
                    if (hypot(prevEnt.end.x - head.x, prevEnt.end.y - head.y) < tol) chain.add(0, prevEnt)
                    else if (prevEnt is DxfEntity.Line) chain.add(0, DxfEntity.Line(prevEnt.end, prevEnt.start))
                    else if (prevEnt is DxfEntity.Arc) chain.add(0, prevEnt.copy(start = prevEnt.end, end = prevEnt.start))
                } else break
            }
            chains.add(chain)
        }
        return chains
    }

    private fun isChainClosed(chain: List<DxfEntity>, tol: Double = 0.5): Boolean {
        if (chain.isEmpty()) return false
        if (chain.size == 1 && chain.first() is DxfEntity.Arc && (chain.first() as DxfEntity.Arc).isFullCircle) return true
        if (chain.size < 2) return false
        return hypot(chain.first().start.x - chain.last().end.x, chain.first().start.y - chain.last().end.y) <= tol
    }
    fun buildPartsFromEntities(
        cutEntities: List<DxfEntity>,
        engraveEntities: List<DxfEntity>,
        fileName: String,
        quantity: Int
    ): List<DxfPart> {
        val tol = 0.5
        val allCutChains = chainEntities(cutEntities, tol)
        if (allCutChains.isEmpty()) return emptyList()
        val closedChains = allCutChains.filter { isChainClosed(it, tol) }
        val chains = if (closedChains.isNotEmpty()) closedChains else allCutChains
        val engraveChains = chainEntities(engraveEntities, tol).map { it to getBBox(it) }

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


