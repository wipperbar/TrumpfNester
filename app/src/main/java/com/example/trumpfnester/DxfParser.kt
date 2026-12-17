package com.example.trumpfnester

import java.io.InputStream
import kotlin.math.*

object DxfParser {
    fun parse(inputStream: InputStream, fileName: String, quantity: Int): DxfPart {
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
        var minX = Double.MAX_VALUE; var minY = Double.MAX_VALUE; var maxX = Double.MIN_VALUE; var maxY = Double.MIN_VALUE
        raw.forEach { e ->
            if (e is DxfEntity.Arc && e.isFullCircle) {
                minX = min(minX, e.center.x - e.radius); minY = min(minY, e.center.y - e.radius)
                maxX = max(maxX, e.center.x + e.radius); maxY = max(maxY, e.center.y + e.radius)
            } else {
                minX = min(minX, min(e.start.x, e.end.x)); minY = min(minY, min(e.start.y, e.end.y))
                maxX = max(maxX, max(e.start.x, e.end.x)); maxY = max(maxY, max(e.start.y, e.end.y))
            }
        }
        if (minX == Double.MAX_VALUE) { minX = 0.0; minY = 0.0; maxX = 0.0; maxY = 0.0 }
        val norm = raw.map { e ->
            when (e) {
                is DxfEntity.Line -> DxfEntity.Line(Point2D(e.start.x - minX, e.start.y - minY), Point2D(e.end.x - minX, e.end.y - minY))
                is DxfEntity.Arc -> e.copy(
                    center = Point2D(e.center.x - minX, e.center.y - minY),
                    start = Point2D(e.start.x - minX, e.start.y - minY),
                    end = Point2D(e.end.x - minX, e.end.y - minY)
                )
            }
        }
        val cleanName = fileName.substringBeforeLast(".").replace(Regex("[^A-Za-z0-9_]"), "_").ifEmpty { "PART" }
        return DxfPart(cleanName, buildContours(norm), maxX - minX, maxY - minY, quantity)
    }

    private fun buildContours(entities: List<DxfEntity>): List<DxfContour> {
        val rem = entities.toMutableList(); val list = mutableListOf<List<DxfEntity>>()
        while (rem.isNotEmpty()) {
            val first = rem.removeAt(0)
            if (first is DxfEntity.Arc && first.isFullCircle) { list.add(listOf(first)); continue }
            val chain = mutableListOf(first)
            while (true) {
                val tail = chain.last().end
                val idx = rem.indexOfFirst { !(it is DxfEntity.Arc && it.isFullCircle) && hypot(it.start.x - tail.x, it.start.y - tail.y) < 0.05 }
                if (idx != -1) chain.add(rem.removeAt(idx)) else break
            }
            list.add(chain)
        }
        if (list.isEmpty()) return emptyList()
        val maxIdx = list.indices.maxByOrNull { area(list[it]) } ?: 0
        val holes = list.filterIndexed { idx, _ -> idx != maxIdx }.map { DxfContour(it, true) }
        return holes + DxfContour(list[maxIdx], false)
    }

    private fun area(es: List<DxfEntity>): Double {
        var x1 = Double.MAX_VALUE; var y1 = Double.MAX_VALUE; var x2 = Double.MIN_VALUE; var y2 = Double.MIN_VALUE
        es.forEach { e ->
            if (e is DxfEntity.Arc && e.isFullCircle) return PI * e.radius * e.radius
            x1 = min(x1, min(e.start.x, e.end.x)); y1 = min(y1, min(e.start.y, e.end.y))
            x2 = max(x2, max(e.start.x, e.end.x)); y2 = max(y2, max(e.start.y, e.end.y))
        }
        return (x2 - x1) * (y2 - y1)
    }
}
