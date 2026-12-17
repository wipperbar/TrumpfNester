package com.example.trumpfnester

import java.io.InputStream
import kotlin.math.*

object DxfParser {
    fun parseAll(inputStream: InputStream, fileName: String, quantity: Int): List<DxfPart> {
        val lines = inputStream.bufferedReader().readLines()
        val raw = mutableListOf<DxfEntity>()
        var i = 0
        while (i < lines.size) {
            when (lines[i].trim()) {
                "LINE" -> {
                    var x1 = 0.0; var y1 = 0.0; var x2 = 0.0; var y2 = 0.0; i++
                    while (i < lines.size && lines[i].trim() != "0") {
                        val v = lines.getOrNull(i + 1)?.trim()?.toDoubleOrNull() ?: 0.0
                        when (lines[i].trim()) {
                            "10" -> x1 = v; "20" -> y1 = v; "11" -> x2 = v; "21" -> y2 = v
                        }
                        i += 2
                    }
                    raw.add(DxfEntity.Line(Point2D(x1, y1), Point2D(x2, y2)))
                }
                "CIRCLE" -> {
                    var cx = 0.0; var cy = 0.0; var r = 0.0; i++
                    while (i < lines.size && lines[i].trim() != "0") {
                        val v = lines.getOrNull(i + 1)?.trim()?.toDoubleOrNull() ?: 0.0
                        when (lines[i].trim()) { "10" -> cx = v; "20" -> cy = v; "40" -> r = v }
                        i += 2
                    }
                    val p = Point2D(cx + r, cy)
                    raw.add(DxfEntity.Arc(Point2D(cx, cy), r, 0.0, 360.0, true, p, p))
                }
                "ARC" -> {
                    var cx = 0.0; var cy = 0.0; var r = 0.0; var a1 = 0.0; var a2 = 0.0; i++
                    while (i < lines.size && lines[i].trim() != "0") {
                        val v = lines.getOrNull(i + 1)?.trim()?.toDoubleOrNull() ?: 0.0
                        when (lines[i].trim()) {
                            "10" -> cx = v; "20" -> cy = v; "40" -> r = v; "50" -> a1 = v; "51" -> a2 = v
                        }
                        i += 2
                    }
                    val p1 = Point2D(cx + r * cos(Math.toRadians(a1)), cy + r * sin(Math.toRadians(a1)))
                    val p2 = Point2D(cx + r * cos(Math.toRadians(a2)), cy + r * sin(Math.toRadians(a2)))
                    raw.add(DxfEntity.Arc(Point2D(cx, cy), r, a1, a2, false, p1, p2))
                }
                "LWPOLYLINE" -> {
                    val pts = mutableListOf<Point2D>(); var closed = false; var cx = 0.0; var hasX = false; i++
                    while (i < lines.size && lines[i].trim() != "0") {
                        val c = lines[i].trim(); val s = lines.getOrNull(i + 1)?.trim() ?: ""
                        when (c) {
                            "70" -> closed = ((s.toIntOrNull() ?: 0) and 1) == 1
                            "10" -> { cx = s.toDoubleOrNull() ?: 0.0; hasX = true }
                            "20" -> if (hasX) { pts.add(Point2D(cx, s.toDoubleOrNull() ?: 0.0)); hasX = false }
                        }
                        i += 2
                    }
                    for (k in 0 until pts.size - 1) raw.add(DxfEntity.Line(pts[k], pts[k + 1]))
                    if (closed && pts.size > 2) raw.add(DxfEntity.Line(pts.last(), pts.first()))
                }
                else -> i++
            }
        }
        return splitIntoParts(raw, fileName, quantity)
    }

    private data class BBox(val minX: Double, val minY: Double, val maxX: Double, val maxY: Double) {
        val width get() = maxX - minX
        val height get() = maxY - minY
        val area get() = width * height
        fun contains(other: BBox): Boolean =
            other.minX >= minX - 0.1 && other.maxX <= maxX + 0.1 &&
            other.minY >= minY - 0.1 && other.maxY <= maxY + 0.1
    }

    private fun getBBox(es: List<DxfEntity>): BBox {
        var x1 = Double.MAX_VALUE; var y1 = Double.MAX_VALUE; var x2 = Double.MIN_VALUE; var y2 = Double.MIN_VALUE
        es.forEach { e ->
            if (e is DxfEntity.Arc && e.isFullCircle) {
                x1 = min(x1, e.center.x - e.radius); y1 = min(y1, e.center.y - e.radius)
                x2 = max(x2, e.center.x + e.radius); y2 = max(y2, e.center.y + e.radius)
            } else {
                x1 = min(x1, min(e.start.x, e.end.x)); y1 = min(y1, min(e.start.y, e.end.y))
                x2 = max(x2, max(e.start.x, e.end.x)); y2 = max(y2, max(e.start.y, e.end.y))
            }
        }
        return if (x1 == Double.MAX_VALUE) BBox(0.0, 0.0, 0.0, 0.0) else BBox(x1, y1, x2, y2)
    }

    private fun splitIntoParts(entities: List<DxfEntity>, fileName: String, quantity: Int): List<DxfPart> {
        val rem = entities.toMutableList()
        val chains = mutableListOf<List<DxfEntity>>()
        while (rem.isNotEmpty()) {
            val first = rem.removeAt(0)
            if (first is DxfEntity.Arc && first.isFullCircle) { chains.add(listOf(first)); continue }
            val chain = mutableListOf(first)
            while (true) {
                val tail = chain.last().end
                val idx = rem.indexOfFirst { !(it is DxfEntity.Arc && it.isFullCircle) && hypot(it.start.x - tail.x, it.start.y - tail.y) < 0.05 }
                if (idx != -1) chain.add(rem.removeAt(idx)) else break
            }
            chains.add(chain)
        }
        if (chains.isEmpty()) return emptyList()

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
                    is DxfEntity.Line -> DxfEntity.Line(Point2D(e.start.x - outerBox.minX, e.start.y - outerBox.minY), Point2D(e.end.x - outerBox.minX, e.end.y - outerBox.minY))
                    is DxfEntity.Arc -> e.copy(
                        center = Point2D(e.center.x - outerBox.minX, e.center.y - outerBox.minY),
                        start = Point2D(e.start.x - outerBox.minX, e.start.y - outerBox.minY),
                        end = Point2D(e.end.x - outerBox.minX, e.end.y - outerBox.minY)
                    )
                }
            }

            val contours = holes.map { DxfContour(norm(it), true) } + DxfContour(norm(outerChain), false)
            val partName = if (sorted.size == 1) baseName else "${baseName}_${resultParts.size + 1}"
            resultParts.add(DxfPart(partName, contours, outerBox.width, outerBox.height, quantity))
        }
        return resultParts
    }
}
