package com.example.trumpfnester

import java.io.InputStream
import java.nio.charset.StandardCharsets
import kotlin.math.*

object CadFileParser {

    fun parseAll(inputStream: InputStream, fileName: String, quantity: Int): List<DxfPart> {
        val bytes = inputStream.readBytes()
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "svg" -> parseSvg(bytes.toString(StandardCharsets.UTF_8), fileName, quantity)
            "dwg" -> parseDwg(bytes, fileName, quantity)
            else -> DxfParser.parseAll(bytes.inputStream(), fileName, quantity)
        }
    }

    // Парсер SVG (поддержка path M/L/H/V/Z, rect, circle, ellipse, line, polyline, polygon + распознавание жёлтой гравировки)
    private fun parseSvg(svgText: String, fileName: String, quantity: Int): List<DxfPart> {
        val cutEntities = mutableListOf<DxfEntity>()
        val engraveEntities = mutableListOf<DxfEntity>()

        fun isEngravingTag(tag: String): Boolean {
            val low = tag.lowercase()
            return low.contains("yellow") || low.contains("#ff0") || low.contains("#ffff00") ||
                low.contains("engrave") || low.contains("mark") || low.contains("kenn")
        }

        fun attr(tag: String, name: String): String? =
            Regex("""\b$name\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)

        // <line x1="..." y1="..." x2="..." y2="..." />
        Regex("""<line\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(svgText).forEach { m ->
            val t = m.value
            val x1 = attr(t, "x1")?.toDoubleOrNull() ?: return@forEach
            val y1 = attr(t, "y1")?.toDoubleOrNull() ?: return@forEach
            val x2 = attr(t, "x2")?.toDoubleOrNull() ?: return@forEach
            val y2 = attr(t, "y2")?.toDoubleOrNull() ?: return@forEach
            if (hypot(x2 - x1, y2 - y1) > 0.05) {
                val target = if (isEngravingTag(t)) engraveEntities else cutEntities
                target.add(DxfEntity.Line(Point2D(x1, -y1), Point2D(x2, -y2)))
            }
        }

        // <rect x="..." y="..." width="..." height="..." />
        Regex("""<rect\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(svgText).forEach { m ->
            val t = m.value
            val x = attr(t, "x")?.toDoubleOrNull() ?: 0.0
            val y = attr(t, "y")?.toDoubleOrNull() ?: 0.0
            val w = attr(t, "width")?.toDoubleOrNull() ?: return@forEach
            val h = attr(t, "height")?.toDoubleOrNull() ?: return@forEach
            if (w > 0.1 && h > 0.1) {
                val target = if (isEngravingTag(t)) engraveEntities else cutEntities
                val p1 = Point2D(x, -y)
                val p2 = Point2D(x + w, -y)
                val p3 = Point2D(x + w, -(y + h))
                val p4 = Point2D(x, -(y + h))
                target.add(DxfEntity.Line(p1, p2))
                target.add(DxfEntity.Line(p2, p3))
                target.add(DxfEntity.Line(p3, p4))
                target.add(DxfEntity.Line(p4, p1))
            }
        }

        // <circle cx="..." cy="..." r="..." />
        Regex("""<circle\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(svgText).forEach { m ->
            val t = m.value
            val cx = attr(t, "cx")?.toDoubleOrNull() ?: 0.0
            val cy = attr(t, "cy")?.toDoubleOrNull() ?: 0.0
            val r = attr(t, "r")?.toDoubleOrNull() ?: return@forEach
            if (r > 0.1) {
                val target = if (isEngravingTag(t)) engraveEntities else cutEntities
                val p = Point2D(cx + r, -cy)
                target.add(DxfEntity.Arc(Point2D(cx, -cy), r, 0.0, 360.0, true, p, p))
            }
        }

        // <polyline points="..." /> и <polygon points="..." />
        Regex("""<(polyline|polygon)\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(svgText).forEach { m ->
            val t = m.value
            val isPoly = m.groupValues[1].equals("polygon", ignoreCase = true)
            val ptsRaw = attr(t, "points") ?: return@forEach
            val nums = Regex("""[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?""").findAll(ptsRaw)
                .mapNotNull { it.value.toDoubleOrNull() }.toList()
            val pts = mutableListOf<Point2D>()
            var k = 0
            while (k + 1 < nums.size) {
                pts.add(Point2D(nums[k], -nums[k + 1]))
                k += 2
            }
            if (pts.size >= 2) {
                val target = if (isEngravingTag(t)) engraveEntities else cutEntities
                for (idx in 0 until pts.size - 1) {
                    if (hypot(pts[idx + 1].x - pts[idx].x, pts[idx + 1].y - pts[idx].y) > 0.05) {
                        target.add(DxfEntity.Line(pts[idx], pts[idx + 1]))
                    }
                }
                if (isPoly && pts.size > 2 && hypot(pts.first().x - pts.last().x, pts.first().y - pts.last().y) > 0.05) {
                    target.add(DxfEntity.Line(pts.last(), pts.first()))
                }
            }
        }
