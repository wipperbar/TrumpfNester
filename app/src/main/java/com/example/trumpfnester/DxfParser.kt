package com.example.trumpfnester

import java.io.InputStream
import kotlin.math.*

object DxfParser {
    fun parseAll(inputStream: InputStream, fileName: String, quantity: Int): List<DxfPart> {
        val lines = inputStream.bufferedReader().readLines()
        val raw = mutableListOf<DxfEntity>()
        var i = 0
        var inEntities = false
        var hasEntitiesMarker = false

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
                        var x1 = 0.0; var y1 = 0.0; var x2 = 0.0; var y2 = 0.0; var layer = "0"
                        i += 2
                        while (i < lines.size && lines[i].trim() != "0") {
                            val c = lines[i].trim()
                            val s = lines.getOrNull(i + 1)?.trim() ?: ""
                            val v = s.toDoubleOrNull() ?: 0.0
                            when (c) {
                                "8" -> layer = s.uppercase()
                                "10" -> x1 = v
                                "20" -> y1 = v
                                "11" -> x2 = v
                                "21" -> y2 = v
                            }
                            i += 2
                        }
                        if (!isIgnoredLayer(layer) && hypot(x2 - x1, y2 - y1) > 0.05) {
                            raw.add(DxfEntity.Line(Point2D(x1, y1), Point2D(x2, y2)))
                        }
                    }
                    "CIRCLE" -> {
                        var cx = 0.0; var cy = 0.0; var r = 0.0; var layer = "0"
                        i += 2
                        while (i < lines.size && lines[i].trim() != "0") {
                            val c = lines[i].trim()
                            val s = lines.getOrNull(i + 1)?.trim() ?: ""
                            val v = s.toDoubleOrNull() ?: 0.0
                            when (c) {
                                "8" -> layer = s.uppercase()
                                "10" -> cx = v
                                "20" -> cy = v
                                "40" -> r = v
                            }
                            i += 2
                        }
                        if (!isIgnoredLayer(layer) && r > 0.1) {
                            val p = Point2D(cx + r, cy)
                            raw.add(DxfEntity.Arc(Point2D(cx, cy), r, 0.0, 360.0, true, p, p))
                        }
                    }
                    "ARC" -> {
                        var cx = 0.0; var cy = 0.0; var r = 0.0; var a1 = 0.0; var a2 = 0.0; var layer = "0"
                        i += 2
                        while (i < lines.size && lines[i].trim() != "0") {
                            val c = lines[i].trim()
                            val s = lines.getOrNull(i + 1)?.trim() ?: ""
                            val v = s.toDoubleOrNull() ?: 0.0
                            when (c) {
                                "8" -> layer = s.uppercase()
                                "10" -> cx = v
                                "20" -> cy = v
                                "40" -> r = v
                                "50" -> a1 = v
                                "51" -> a2 = v
                            }
                            i += 2
                        }
                        if (!isIgnoredLayer(layer) && r > 0.1) {
                            val p1 = Point2D(cx + r * cos(Math.toRadians(a1)), cy + r * sin(Math.toRadians(a1)))
                            val p2 = Point2D(cx + r * cos(Math.toRadians(a2)), cy + r * sin(Math.toRadians(a2)))
                            raw.add(DxfEntity.Arc(Point2D(cx, cy), r, a1, a2, false, p1, p2))
                        }
                    }
                    "LWPOLYLINE" -> {
                        val pts = mutableListOf<Point2D>()
                        var closed = false; var cx = 0.0; var hasX = false; var layer = "0"
                        i += 2
                        while (i < lines.size && lines[i].trim() != "0") {
                            val c = lines[i].trim()
                            val s = lines.getOrNull(i + 1)?.trim() ?: ""
                            when (c) {
                                "8" -> layer = s.uppercase()
                                "70" -> closed = ((s.toIntOrNull() ?: 0) and 1) == 1
                                "10" -> { cx = s.toDoubleOrNull() ?: 0.0; hasX = true }
                                "20" -> if (hasX) { pts.add(Point2D(cx, s.toDoubleOrNull() ?: 0.0)); hasX = false }
                            }
                            i += 2
                        }
                        if (!isIgnoredLayer(layer) && pts.size >= 2) {
                            for (k in 0 until pts.size - 1) {
                                if (hypot(pts[k + 1].x - pts[k].x, pts[k + 1].y - pts[k].y) > 0.05) {
                                    raw.add(DxfEntity.Line(pts[k], pts[k + 1]))
                                }
                            }
                            if (closed && pts.size > 2 && hypot(pts.first().x - pts.last().x, pts.first().y - pts.last().y) > 0.05) {
                                raw.add(DxfEntity.Line(pts.last(), pts.first()))
                            }
                        }
                    }
                    "POLYLINE" -> {
                        val pts = mutableListOf<Point2D>()
                        var closed = false; var layer = "0"
                        i += 2
                        while (i < lines.size && lines[i].trim() != "0") {
                            val c = lines[i].trim()
                            val s = lines.getOrNull(i + 1)?.trim() ?: ""
                            when (c) {
                                "8" -> layer = s.uppercase()
                                "70" -> closed = ((s.toIntOrNull() ?: 0) and 1) == 1
                            }
                            i += 2
                        }
                        while (i < lines.size) {
                            val c0 = lines[i].trim()
                            val v0 = lines.getOrNull(i + 1)?.trim() ?: ""
                            if (c0 == "0" && v0 == "SEQEND") { i += 2; break }
                            if (c0 == "0" && v0 == "VERTEX") {
                                var vx = 0.0; var vy = 0.0
                                i += 2
                                while (i < lines.size && lines[i].trim() != "0") {
                                    val c = lines[i].trim()
                                    val s = lines.getOrNull(i + 1)?.trim() ?: ""
                                    when (c) {
                                        "10" -> vx = s.toDoubleOrNull() ?: 0.0
                                        "20" -> vy = s.toDoubleOrNull() ?: 0.0
                                    }
                                    i += 2
                                }
                                pts.add(Point2D(vx, vy))
                            } else {
                                i += 2
                            }
                        }
                        if (!isIgnoredLayer(layer) && pts.size >= 2) {
                            for (k in 0 until pts.size - 1) {
                                if (hypot(pts[k + 1].x - pts[k].x, pts[k + 1].y - pts[k].y) > 0.05) {
                                    raw.add(DxfEntity.Line(pts[k], pts[k + 1]))
                                }
                            }
                            if (closed && pts.size > 2 && hypot(pts.first().x - pts.last().x, pts.first().y - pts.last().y) > 0.05) {
                                raw.add(DxfEntity.Line(pts.last(), pts.first()))
                            }
                        }
                    }
                    else -> i += 2
                }
            } else {
                i += 2
            }
        }
        return splitIntoParts(raw, fileName, quantity)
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
                is DxfEntity.Line -> {
                    addPt(e.start.x, e.start.y)
                    addPt(e.end.x, e.end.y)
                }
                is DxfEntity.Arc -> {
                    if (e.isFullCircle) {
                        addPt(e.center.x - e.radius, e.center.y - e.radius)
                        addPt(e.center.x + e.radius, e.center.y + e.radius)
                    } else {
                        addPt(e.start.x, e.start.y)
                        addPt(e.end.x, e.end.y)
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

    private fun isChainClosed(chain: List<DxfEntity>, tol: Double = 0.5): Boolean {
        if (chain.isEmpty()) return false
        if (chain.size == 1 && chain.first() is DxfEntity.Arc && (chain.first() as DxfEntity.Arc).isFullCircle) return true
        if (chain.size < 2) return false
        return hypot(chain.first().start.x - chain.last().end.x, chain.first().start.y - chain.last().end.y) <= tol
    }
    private fun splitIntoParts(entities: List<DxfEntity>, fileName: String, quantity: Int): List<DxfPart> {
        val rem = entities.toMutableList()
        val allChains = mutableListOf<List<DxfEntity>>()
        val tol = 0.5

        while (rem.isNotEmpty()) {
            val first = rem.removeAt(0)
            if (first is DxfEntity.Arc && first.isFullCircle) {
                allChains.add(listOf(first))
                continue
            }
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
            allChains.add(chain)
        }
        if (allChains.isEmpty()) return emptyList()
        val closedChains = allChains.filter { isChainClosed(it, tol) }
        val chains = if (closedChains.isNotEmpty()) closedChains else allChains

        val sorted = chains.map { it to getBBox(it) }.sortedByDescending { it.second.area }
        val used = BooleanArray(sorted.size)
        val baseName = fileName.substringBeforeLast(".").replace(Regex("[^A-Za-z0-9_]"), "_").ifEmpty { "PART" }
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

            val contours = holes.map { DxfContour(norm(it), true) } + DxfContour(norm(outerChain), false)
            val partName = if (sorted.size == 1 || (resultParts.isEmpty() && holes.size == sorted.size - 1)) baseName else "${baseName}_${resultParts.size + 1}"
            resultParts.add(DxfPart(partName, contours, outerBox.width, outerBox.height, quantity))
        }
        return resultParts
    }
}
