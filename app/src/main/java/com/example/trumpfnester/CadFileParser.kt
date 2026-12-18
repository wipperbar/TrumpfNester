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
        Regex("""<path\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(svgText).forEach { m ->
            val t = m.value
            val d = attr(t, "d") ?: return@forEach
            val target = if (isEngravingTag(t)) engraveEntities else cutEntities
            parseSvgPathData(d, target)
        }

        return DxfParser.buildPartsFromEntities(cutEntities, engraveEntities, fileName, quantity)
    }

    private fun parseSvgPathData(d: String, out: MutableList<DxfEntity>) {
        val tokens = Regex("""[MmLlHhVvZzCcSsQqTtAa]|[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?""")
            .findAll(d).map { it.value }.toList()
        var idx = 0
        var cmd = 'M'
        var curX = 0.0; var curY = 0.0
        var startX = 0.0; var startY = 0.0

        fun nextNum(): Double? = if (idx < tokens.size && tokens[idx][0].let { it.isDigit() || it == '-' || it == '+' || it == '.' }) {
            tokens[idx++].toDoubleOrNull()
        } else null

        while (idx < tokens.size) {
            val tok = tokens[idx]
            if (tok.length == 1 && tok[0].isLetter()) {
                cmd = tok[0]
                idx++
                if (cmd == 'Z' || cmd == 'z') {
                    if (hypot(startX - curX, startY - curY) > 0.05) {
                        out.add(DxfEntity.Line(Point2D(curX, -curY), Point2D(startX, -startY)))
                    }
                    curX = startX; curY = startY
                }
                continue
            }
            when (cmd) {
                'M', 'm' -> {
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    curX = if (cmd == 'm') curX + x else x
                    curY = if (cmd == 'm') curY + y else y
                    startX = curX; startY = curY
                    cmd = if (cmd == 'm') 'l' else 'L'
                }
                'L', 'l' -> {
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    val nx = if (cmd == 'l') curX + x else x
                    val ny = if (cmd == 'l') curY + y else y
                    if (hypot(nx - curX, ny - curY) > 0.05) {
                        out.add(DxfEntity.Line(Point2D(curX, -curY), Point2D(nx, -ny)))
                    }
                    curX = nx; curY = ny
                }
                'H', 'h' -> {
                    val x = nextNum() ?: break
                    val nx = if (cmd == 'h') curX + x else x
                    if (abs(nx - curX) > 0.05) out.add(DxfEntity.Line(Point2D(curX, -curY), Point2D(nx, -curY)))
                    curX = nx
                }
                'V', 'v' -> {
                    val y = nextNum() ?: break
                    val ny = if (cmd == 'v') curY + y else y
                    if (abs(ny - curY) > 0.05) out.add(DxfEntity.Line(Point2D(curX, -curY), Point2D(curX, -ny)))
                    curY = ny
                }
                'C', 'c' -> {
                    val x1 = nextNum() ?: break; val y1 = nextNum() ?: break
                    val x2 = nextNum() ?: break; val y2 = nextNum() ?: break
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    val nx = if (cmd == 'c') curX + x else x
                    val ny = if (cmd == 'c') curY + y else y
                    val cx1 = if (cmd == 'c') curX + x1 else x1; val cy1 = if (cmd == 'c') curY + y1 else y1
                    val cx2 = if (cmd == 'c') curX + x2 else x2; val cy2 = if (cmd == 'c') curY + y2 else y2
                    var px = curX; var py = curY
                    for (step in 1..8) {
                        val t = step / 8.0; val mt = 1.0 - t
                        val bx = mt * mt * mt * curX + 3 * mt * mt * t * cx1 + 3 * mt * t * t * cx2 + t * t * t * nx
                        val by = mt * mt * mt * curY + 3 * mt * mt * t * cy1 + 3 * mt * t * t * cy2 + t * t * t * ny
                        if (hypot(bx - px, by - py) > 0.05) out.add(DxfEntity.Line(Point2D(px, -py), Point2D(bx, -by)))
                        px = bx; py = by
                    }
                    curX = nx; curY = ny
                }
                'A', 'a' -> {
                    nextNum(); nextNum(); nextNum(); nextNum(); nextNum()
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    val nx = if (cmd == 'a') curX + x else x
                    val ny = if (cmd == 'a') curY + y else y
                    if (hypot(nx - curX, ny - curY) > 0.05) {
                        out.add(DxfEntity.Line(Point2D(curX, -curY), Point2D(nx, -ny)))
                    }
                    curX = nx; curY = ny
                }
                else -> idx++
            }
        }
    }

    private fun parseDwg(bytes: ByteArray, fileName: String, quantity: Int): List<DxfPart> {
        val head = bytes.take(64).toByteArray().toString(StandardCharsets.ISO_8859_1)
        if (!head.startsWith("AC10")) {
            return DxfParser.parseAll(bytes.inputStream(), fileName, quantity)
        }
        val text = bytes.toString(StandardCharsets.ISO_8859_1)
        val entPos = text.indexOf("ENTITIES")
        if (entPos != -1) {
            val sub = text.substring(maxOf(0, entPos - 20))
            val parsed = DxfParser.parseAll(sub.byteInputStream(StandardCharsets.ISO_8859_1), fileName, quantity)
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }
}
