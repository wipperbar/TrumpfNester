package com.example.trumpfnester

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import kotlin.math.*

object CadFileParser {

    fun parseAll(inputStream: InputStream, fileName: String, quantity: Int): List<DxfPart> {
        val bytes = inputStream.readBytes()
        if (bytes.isEmpty()) return emptyList()
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val headText = bytes.take(512).toByteArray().toString(StandardCharsets.UTF_8).trimStart()

        return when {
            ext == "svg" || headText.startsWith("<svg", ignoreCase = true) ||
                (headText.startsWith("<?xml", ignoreCase = true) && headText.contains("<svg", ignoreCase = true)) ->
                parseSvg(bytes.toString(StandardCharsets.UTF_8), fileName, quantity)

            ext == "dwg" || headText.startsWith("AC10") ->
                parseDwg(bytes, fileName, quantity)

            else ->
                DxfParser.parseAll(bytes.inputStream(), fileName, quantity)
        }
    }

    private data class Matrix2D(
        val a: Double = 1.0, val b: Double = 0.0,
        val c: Double = 0.0, val d: Double = 1.0,
        val e: Double = 0.0, val f: Double = 0.0
    ) {
        fun apply(x: Double, y: Double): Point2D = Point2D(a * x + c * y + e, b * x + d * y + f)
        fun multiply(o: Matrix2D): Matrix2D = Matrix2D(
            a = a * o.a + c * o.b,
            b = b * o.a + d * o.b,
            c = a * o.c + c * o.d,
            d = b * o.c + d * o.d,
            e = a * o.e + c * o.f + e,
            f = b * o.e + d * o.f + f
        )
    }

    private fun parseTransformAttr(attrVal: String?): Matrix2D {
        if (attrVal.isNullOrBlank()) return Matrix2D()
        var mat = Matrix2D()
        val regex = Regex("""(matrix|translate|scale|rotate)\s*\(([^)]+)\)""", RegexOption.IGNORE_CASE)
        regex.findAll(attrVal).forEach { m ->
            val fn = m.groupValues[1].lowercase()
            val nums = Regex("""[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?""").findAll(m.groupValues[2])
                .mapNotNull { it.value.toDoubleOrNull() }.toList()
            val step = when (fn) {
                "matrix" -> if (nums.size >= 6) Matrix2D(nums[0], nums[1], nums[2], nums[3], nums[4], nums[5]) else Matrix2D()
                "translate" -> Matrix2D(e = nums.getOrElse(0) { 0.0 }, f = nums.getOrElse(1) { 0.0 })
                "scale" -> {
                    val sx = nums.getOrElse(0) { 1.0 }
                    val sy = nums.getOrElse(1) { sx }
                    Matrix2D(a = sx, d = sy)
                }
                "rotate" -> {
                    val deg = nums.getOrElse(0) { 0.0 }
                    val rad = Math.toRadians(deg)
                    val cosA = cos(rad); val sinA = sin(rad)
                    val cx = nums.getOrElse(1) { 0.0 }
                    val cy = nums.getOrElse(2) { 0.0 }
                    val rotM = Matrix2D(cosA, sinA, -sinA, cosA, 0.0, 0.0)
                    if (cx != 0.0 || cy != 0.0) {
                        Matrix2D(e = cx, f = cy).multiply(rotM).multiply(Matrix2D(e = -cx, f = -cy))
                    } else rotM
                }
                else -> Matrix2D()
            }
            mat = mat.multiply(step)
        }
        return mat
    }

    private fun parseLengthToMm(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim().lowercase()
        val num = Regex("""[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?""").find(s)?.value?.toDoubleOrNull() ?: return null
        return when {
            s.endsWith("mm") -> num
            s.endsWith("cm") -> num * 10.0
            s.endsWith("in") -> num * 25.4
            s.endsWith("pt") -> num * 25.4 / 72.0
            s.endsWith("pc") -> num * 25.4 / 6.0
            else -> num / 3.7795275591 // px -> mm (96 DPI стандарт Inkscape/Illustrator)
        }
    }
    private fun parseSvg(svgText: String, fileName: String, quantity: Int): List<DxfPart> {
        val cutEntities = mutableListOf<DxfEntity>()
        val engraveEntities = mutableListOf<DxfEntity>()

        fun attr(tag: String, name: String): String? =
            Regex("""\b$name\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)

        // Определяем коэффициент перевода координат SVG -> мм по width/height и viewBox
        var unitScaleX = 1.0
        var unitScaleY = 1.0
        val svgOpenTag = Regex("""<svg\b[^>]*>""", RegexOption.IGNORE_CASE).find(svgText)?.value
        if (svgOpenTag != null) {
            val wMm = parseLengthToMm(attr(svgOpenTag, "width"))
            val hMm = parseLengthToMm(attr(svgOpenTag, "height"))
            val vbRaw = attr(svgOpenTag, "viewBox")
            val vbNums = vbRaw?.let {
                Regex("""[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?""").findAll(it)
                    .mapNotNull { m -> m.value.toDoubleOrNull() }.toList()
            }
            if (vbNums != null && vbNums.size >= 4 && vbNums[2] > 0.0 && vbNums[3] > 0.0) {
                if (wMm != null && wMm > 0.0) unitScaleX = wMm / vbNums[2]
                if (hMm != null && hMm > 0.0) unitScaleY = hMm / vbNums[3]
            } else {
                val rawW = attr(svgOpenTag, "width")?.trim()?.lowercase() ?: ""
                if (rawW.endsWith("px") || rawW.all { it.isDigit() || it == '.' }) {
                    unitScaleX = 1.0 / 3.7795275591
                    unitScaleY = 1.0 / 3.7795275591
                }
            }
        }
        val rootScale = Matrix2D(a = unitScaleX, d = unitScaleY)

        fun isEngravingTag(tag: String, groupEngrave: Boolean): Boolean {
            if (groupEngrave) return true
            val low = tag.lowercase()
            return low.contains("yellow") || low.contains("#ff0") || low.contains("#ffff00") ||
                low.contains("255,255,0") || low.contains("255, 255, 0") ||
                low.contains("engrave") || low.contains("mark") || low.contains("kenn")
        }

        fun toSheetPt(m: Matrix2D, x: Double, y: Double): Point2D {
            val p = m.apply(x, y)
            return Point2D(p.x, -p.y)
        }

        // Проходим по всем тегам SVG по порядку с учётом стека групп <g transform="...">
        val groupMatrices = mutableListOf(rootScale)
        val groupEngraveFlags = mutableListOf(false)
        val tagRegex = Regex("""<(/?[a-zA-Z0-9:_-]+)\b([^>]*)>""")

        tagRegex.findAll(svgText).forEach { m ->
            val rawTagName = m.groupValues[1].lowercase()
            val fullTag = m.value
            val isSelfClosing = fullTag.endsWith("/>")

            if (rawTagName == "/g") {
                if (groupMatrices.size > 1) {
                    groupMatrices.removeAt(groupMatrices.lastIndex)
                    groupEngraveFlags.removeAt(groupEngraveFlags.lastIndex)
                }
                return@forEach
            }
            if (rawTagName == "g") {
                if (!isSelfClosing) {
                    val gMat = parseTransformAttr(attr(fullTag, "transform"))
                    groupMatrices.add(groupMatrices.last().multiply(gMat))
                    groupEngraveFlags.add(isEngravingTag(fullTag, groupEngraveFlags.last()))
                }
                return@forEach
            }

            val localMat = parseTransformAttr(attr(fullTag, "transform"))
            val curMat = groupMatrices.last().multiply(localMat)
            val target = if (isEngravingTag(fullTag, groupEngraveFlags.last())) engraveEntities else cutEntities

            when (rawTagName) {
                "line" -> {
                    val x1 = attr(fullTag, "x1")?.toDoubleOrNull() ?: return@forEach
                    val y1 = attr(fullTag, "y1")?.toDoubleOrNull() ?: return@forEach
                    val x2 = attr(fullTag, "x2")?.toDoubleOrNull() ?: return@forEach
                    val y2 = attr(fullTag, "y2")?.toDoubleOrNull() ?: return@forEach
                    val p1 = toSheetPt(curMat, x1, y1)
                    val p2 = toSheetPt(curMat, x2, y2)
                    if (hypot(p2.x - p1.x, p2.y - p1.y) > 0.02) target.add(DxfEntity.Line(p1, p2))
                }
                "rect" -> {
                    val x = attr(fullTag, "x")?.toDoubleOrNull() ?: 0.0
                    val y = attr(fullTag, "y")?.toDoubleOrNull() ?: 0.0
                    val w = attr(fullTag, "width")?.toDoubleOrNull() ?: return@forEach
                    val h = attr(fullTag, "height")?.toDoubleOrNull() ?: return@forEach
                    val rx = (attr(fullTag, "rx")?.toDoubleOrNull() ?: 0.0).coerceAtMost(w / 2.0)
                    val ry = (attr(fullTag, "ry")?.toDoubleOrNull() ?: rx).coerceAtMost(h / 2.0)
                    if (w > 0.05 && h > 0.05) {
                        if (rx > 0.05 || ry > 0.05) {
                            val dStr = "M${x + rx},$y L${x + w - rx},$y A$rx,$ry 0 0 1 ${x + w},${y + ry} " +
                                "L${x + w},${y + h - ry} A$rx,$ry 0 0 1 ${x + w - rx},${y + h} " +
                                "L${x + rx},${y + h} A$rx,$ry 0 0 1 $x,${y + h - ry} " +
                                "L$x,${y + ry} A$rx,$ry 0 0 1 ${x + rx},$y Z"
                            parseSvgPathData(dStr, curMat, target)
                        } else {
                            val p1 = toSheetPt(curMat, x, y)
                            val p2 = toSheetPt(curMat, x + w, y)
                            val p3 = toSheetPt(curMat, x + w, y + h)
                            val p4 = toSheetPt(curMat, x, y + h)
                            target.add(DxfEntity.Line(p1, p2))
                            target.add(DxfEntity.Line(p2, p3))
                            target.add(DxfEntity.Line(p3, p4))
                            target.add(DxfEntity.Line(p4, p1))
                        }
                    }
                }
                "circle" -> {
                    val cx = attr(fullTag, "cx")?.toDoubleOrNull() ?: 0.0
                    val cy = attr(fullTag, "cy")?.toDoubleOrNull() ?: 0.0
                    val r = attr(fullTag, "r")?.toDoubleOrNull() ?: return@forEach
                    if (r > 0.05) {
                        val c = toSheetPt(curMat, cx, cy)
                        val edgeX = toSheetPt(curMat, cx + r, cy)
                        val edgeY = toSheetPt(curMat, cx, cy + r)
                        val rxReal = hypot(edgeX.x - c.x, edgeX.y - c.y)
                        val ryReal = hypot(edgeY.x - c.x, edgeY.y - c.y)
                        if (abs(rxReal - ryReal) < 0.05) {
                            val pStart = Point2D(c.x + rxReal, c.y)
                            target.add(DxfEntity.Arc(c, rxReal, 0.0, 360.0, true, pStart, pStart))
                        } else {
                            val dStr = "M${cx + r},$cy A$r,$r 0 1 0 ${cx - r},$cy A$r,$r 0 1 0 ${cx + r},$cy Z"
                            parseSvgPathData(dStr, curMat, target)
                        }
                    }
                }
                "ellipse" -> {
                    val cx = attr(fullTag, "cx")?.toDoubleOrNull() ?: 0.0
                    val cy = attr(fullTag, "cy")?.toDoubleOrNull() ?: 0.0
                    val rx = attr(fullTag, "rx")?.toDoubleOrNull() ?: return@forEach
                    val ry = attr(fullTag, "ry")?.toDoubleOrNull() ?: return@forEach
                    if (rx > 0.05 && ry > 0.05) {
                        val dStr = "M${cx + rx},$cy A$rx,$ry 0 1 0 ${cx - rx},$cy A$rx,$ry 0 1 0 ${cx + rx},$cy Z"
                        parseSvgPathData(dStr, curMat, target)
                    }
                }
                "polyline", "polygon" -> {
                    val isPoly = rawTagName == "polygon"
                    val ptsRaw = attr(fullTag, "points") ?: return@forEach
                    val nums = Regex("""[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?""").findAll(ptsRaw)
                        .mapNotNull { it.value.toDoubleOrNull() }.toList()
                    val pts = mutableListOf<Point2D>()
                    var k = 0
                    while (k + 1 < nums.size) {
                        pts.add(toSheetPt(curMat, nums[k], nums[k + 1]))
                        k += 2
                    }
                    if (pts.size >= 2) {
                        for (idx in 0 until pts.size - 1) {
                            if (hypot(pts[idx + 1].x - pts[idx].x, pts[idx + 1].y - pts[idx].y) > 0.02) {
                                target.add(DxfEntity.Line(pts[idx], pts[idx + 1]))
                            }
                        }
                        if (isPoly && pts.size > 2 && hypot(pts.first().x - pts.last().x, pts.first().y - pts.last().y) > 0.02) {
                            target.add(DxfEntity.Line(pts.last(), pts.first()))
                        }
                    }
                }
                "path" -> {
                    val d = attr(fullTag, "d") ?: return@forEach
                    parseSvgPathData(d, curMat, target)
                }
            }
        }

        return DxfParser.buildPartsFromEntities(cutEntities, engraveEntities, fileName, quantity)
    }
    private fun parseSvgPathData(d: String, mat: Matrix2D, out: MutableList<DxfEntity>) {
        val tokens = Regex("""[MmLlHhVvZzCcSsQqTtAa]|[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?""")
            .findAll(d).map { it.value }.toList()
        var idx = 0
        var cmd = 'M'
        var curX = 0.0; var curY = 0.0
        var startX = 0.0; var startY = 0.0
        var lastCtrlX = 0.0; var lastCtrlY = 0.0
        var lastCmd = ' '

        fun toPt(x: Double, y: Double): Point2D {
            val p = mat.apply(x, y)
            return Point2D(p.x, -p.y)
        }

        fun hasNextNum(): Boolean = idx < tokens.size &&
            tokens[idx][0].let { it.isDigit() || it == '-' || it == '+' || it == '.' }

        fun nextNum(): Double? = if (hasNextNum()) tokens[idx++].toDoubleOrNull() else null

        while (idx < tokens.size) {
            val tok = tokens[idx]
            if (tok.length == 1 && tok[0].isLetter()) {
                cmd = tok[0]
                idx++
                if (cmd == 'Z' || cmd == 'z') {
                    val p1 = toPt(curX, curY); val p2 = toPt(startX, startY)
                    if (hypot(p2.x - p1.x, p2.y - p1.y) > 0.02) out.add(DxfEntity.Line(p1, p2))
                    curX = startX; curY = startY
                    lastCmd = cmd
                }
                continue
            }
            when (cmd) {
                'M', 'm' -> {
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    curX = if (cmd == 'm') curX + x else x
                    curY = if (cmd == 'm') curY + y else y
                    startX = curX; startY = curY
                    lastCtrlX = curX; lastCtrlY = curY
                    lastCmd = cmd
                    cmd = if (cmd == 'm') 'l' else 'L'
                }
                'L', 'l' -> {
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    val nx = if (cmd == 'l') curX + x else x
                    val ny = if (cmd == 'l') curY + y else y
                    val p1 = toPt(curX, curY); val p2 = toPt(nx, ny)
                    if (hypot(p2.x - p1.x, p2.y - p1.y) > 0.02) out.add(DxfEntity.Line(p1, p2))
                    curX = nx; curY = ny; lastCtrlX = curX; lastCtrlY = curY; lastCmd = cmd
                }
                'H', 'h' -> {
                    val x = nextNum() ?: break
                    val nx = if (cmd == 'h') curX + x else x
                    val p1 = toPt(curX, curY); val p2 = toPt(nx, curY)
                    if (hypot(p2.x - p1.x, p2.y - p1.y) > 0.02) out.add(DxfEntity.Line(p1, p2))
                    curX = nx; lastCtrlX = curX; lastCtrlY = curY; lastCmd = cmd
                }
                'V', 'v' -> {
                    val y = nextNum() ?: break
                    val ny = if (cmd == 'v') curY + y else y
                    val p1 = toPt(curX, curY); val p2 = toPt(curX, ny)
                    if (hypot(p2.x - p1.x, p2.y - p1.y) > 0.02) out.add(DxfEntity.Line(p1, p2))
                    curY = ny; lastCtrlX = curX; lastCtrlY = curY; lastCmd = cmd
                }

                'C', 'c' -> {
                    val x1 = nextNum() ?: break; val y1 = nextNum() ?: break
                    val x2 = nextNum() ?: break; val y2 = nextNum() ?: break
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    val nx = if (cmd == 'c') curX + x else x
                    val ny = if (cmd == 'c') curY + y else y
                    val cx1 = if (cmd == 'c') curX + x1 else x1; val cy1 = if (cmd == 'c') curY + y1 else y1
                    val cx2 = if (cmd == 'c') curX + x2 else x2; val cy2 = if (cmd == 'c') curY + y2 else y2
                    var prev = toPt(curX, curY)
                    for (step in 1..12) {
                        val t = step / 12.0; val mt = 1.0 - t
                        val bx = mt * mt * mt * curX + 3 * mt * mt * t * cx1 + 3 * mt * t * t * cx2 + t * t * t * nx
                        val by = mt * mt * mt * curY + 3 * mt * mt * t * cy1 + 3 * mt * t * t * cy2 + t * t * t * ny
                        val cur = toPt(bx, by)
                        if (hypot(cur.x - prev.x, cur.y - prev.y) > 0.02) out.add(DxfEntity.Line(prev, cur))
                        prev = cur
                    }
                    curX = nx; curY = ny; lastCtrlX = cx2; lastCtrlY = cy2; lastCmd = cmd
                }
                'S', 's' -> {
                    val x2 = nextNum() ?: break; val y2 = nextNum() ?: break
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    val cx1 = if (lastCmd in listOf('C', 'c', 'S', 's')) 2 * curX - lastCtrlX else curX
                    val cy1 = if (lastCmd in listOf('C', 'c', 'S', 's')) 2 * curY - lastCtrlY else curY
                    val cx2 = if (cmd == 's') curX + x2 else x2; val cy2 = if (cmd == 's') curY + y2 else y2
                    val nx = if (cmd == 's') curX + x else x; val ny = if (cmd == 's') curY + y else y
                    var prev = toPt(curX, curY)
                    for (step in 1..12) {
                        val t = step / 12.0; val mt = 1.0 - t
                        val bx = mt * mt * mt * curX + 3 * mt * mt * t * cx1 + 3 * mt * t * t * cx2 + t * t * t * nx
                        val by = mt * mt * mt * curY + 3 * mt * mt * t * cy1 + 3 * mt * t * t * cy2 + t * t * t * ny
                        val cur = toPt(bx, by)
                        if (hypot(cur.x - prev.x, cur.y - prev.y) > 0.02) out.add(DxfEntity.Line(prev, cur))
                        prev = cur
                    }
                    curX = nx; curY = ny; lastCtrlX = cx2; lastCtrlY = cy2; lastCmd = cmd
                }
                'Q', 'q' -> {
                    val x1 = nextNum() ?: break; val y1 = nextNum() ?: break
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    val cx1 = if (cmd == 'q') curX + x1 else x1; val cy1 = if (cmd == 'q') curY + y1 else y1
                    val nx = if (cmd == 'q') curX + x else x; val ny = if (cmd == 'q') curY + y else y
                    var prev = toPt(curX, curY)
                    for (step in 1..10) {
                        val t = step / 10.0; val mt = 1.0 - t
                        val bx = mt * mt * curX + 2 * mt * t * cx1 + t * t * nx
                        val by = mt * mt * curY + 2 * mt * t * cy1 + t * t * ny
                        val cur = toPt(bx, by)
                        if (hypot(cur.x - prev.x, cur.y - prev.y) > 0.02) out.add(DxfEntity.Line(prev, cur))
                        prev = cur
                    }
                    curX = nx; curY = ny; lastCtrlX = cx1; lastCtrlY = cy1; lastCmd = cmd
                }
                'T', 't' -> {
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    val cx1 = if (lastCmd in listOf('Q', 'q', 'T', 't')) 2 * curX - lastCtrlX else curX
                    val cy1 = if (lastCmd in listOf('Q', 'q', 'T', 't')) 2 * curY - lastCtrlY else curY
                    val nx = if (cmd == 't') curX + x else x; val ny = if (cmd == 't') curY + y else y
                    var prev = toPt(curX, curY)
                    for (step in 1..10) {
                        val t = step / 10.0; val mt = 1.0 - t
                        val bx = mt * mt * curX + 2 * mt * t * cx1 + t * t * nx
                        val by = mt * mt * curY + 2 * mt * t * cy1 + t * t * ny
                        val cur = toPt(bx, by)
                        if (hypot(cur.x - prev.x, cur.y - prev.y) > 0.02) out.add(DxfEntity.Line(prev, cur))
                        prev = cur
                    }
                    curX = nx; curY = ny; lastCtrlX = cx1; lastCtrlY = cy1; lastCmd = cmd
                }
                'A', 'a' -> {
                    val rxIn = abs(nextNum() ?: break); val ryIn = abs(nextNum() ?: break)
                    val xRotDeg = nextNum() ?: break
                    val largeArc = (nextNum() ?: break) != 0.0
                    val sweepFlag = (nextNum() ?: break) != 0.0
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    val nx = if (cmd == 'a') curX + x else x
                    val ny = if (cmd == 'a') curY + y else y
                    emitSvgArc(curX, curY, nx, ny, rxIn, ryIn, xRotDeg, largeArc, sweepFlag, ::toPt, out)
                    curX = nx; curY = ny; lastCtrlX = curX; lastCtrlY = curY; lastCmd = cmd
                }
                else -> idx++
            }
        }
    }
    private fun emitSvgArc(
        x1: Double, y1: Double, x2: Double, y2: Double,
        rx0: Double, ry0: Double, xRotDeg: Double,
        largeArc: Boolean, sweepFlag: Boolean,
        toPt: (Double, Double) -> Point2D,
        out: MutableList<DxfEntity>
    ) {
        if (hypot(x2 - x1, y2 - y1) < 1e-5) return
        if (rx0 < 1e-5 || ry0 < 1e-5) {
            out.add(DxfEntity.Line(toPt(x1, y1), toPt(x2, y2)))
            return
        }
        val phi = Math.toRadians(xRotDeg % 360.0)
        val cosPhi = cos(phi); val sinPhi = sin(phi)
        val dx2 = (x1 - x2) / 2.0; val dy2 = (y1 - y2) / 2.0
        val x1p = cosPhi * dx2 + sinPhi * dy2
        val y1p = -sinPhi * dx2 + cosPhi * dy2

        var rx = rx0; var ry = ry0
        val lam = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry)
        if (lam > 1.0) {
            val s = sqrt(lam)
            rx *= s; ry *= s
        }

        val num = (rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p).coerceAtLeast(0.0)
        val den = (rx * rx * y1p * y1p + ry * ry * x1p * x1p).coerceAtLeast(1e-9)
        val factor = (if (largeArc == sweepFlag) -1.0 else 1.0) * sqrt(num / den)
        val cxp = factor * (rx * y1p / ry)
        val cyp = factor * (-ry * x1p / rx)

        val cx = cosPhi * cxp - sinPhi * cyp + (x1 + x2) / 2.0
        val cy = sinPhi * cxp + cosPhi * cyp + (y1 + y2) / 2.0

        fun vecAngle(ux: Double, uy: Double, vx: Double, vy: Double): Double {
            val sign = if (ux * vy - uy * vx < 0) -1.0 else 1.0
            val dot = (ux * vx + uy * vy) / (hypot(ux, uy) * hypot(vx, vy)).coerceAtLeast(1e-9)
            return sign * acos(dot.coerceIn(-1.0, 1.0))
        }

        val ux = (x1p - cxp) / rx; val uy = (y1p - cyp) / ry
        val vx = (-x1p - cxp) / rx; val vy = (-y1p - cyp) / ry
        val theta1 = vecAngle(1.0, 0.0, ux, uy)
        var dTheta = vecAngle(ux, uy, vx, vy)
        if (!sweepFlag && dTheta > 0) dTheta -= 2.0 * PI
        if (sweepFlag && dTheta < 0) dTheta += 2.0 * PI

        val steps = maxOf(8, (abs(dTheta) / (PI / 18.0)).roundToInt())
        var prev = toPt(x1, y1)
        for (i in 1..steps) {
            val th = theta1 + dTheta * i / steps
            val lx = rx * cos(th); val ly = ry * sin(th)
            val wx = cosPhi * lx - sinPhi * ly + cx
            val wy = sinPhi * lx + cosPhi * ly + cy
            val cur = toPt(wx, wy)
            if (hypot(cur.x - prev.x, cur.y - prev.y) > 0.02) out.add(DxfEntity.Line(prev, cur))
            prev = cur
        }
    }

    private fun parseDwg(bytes: ByteArray, fileName: String, quantity: Int): List<DxfPart> {
        val head = bytes.take(64).toByteArray().toString(StandardCharsets.ISO_8859_1)
        if (!head.startsWith("AC10")) {
            return DxfParser.parseAll(bytes.inputStream(), fileName, quantity)
        }

        // 1. Проверяем гибридный DWG со встроенной ASCII-секцией ENTITIES
        val text = bytes.toString(StandardCharsets.ISO_8859_1)
        val entPos = text.indexOf("ENTITIES")
        if (entPos != -1) {
            val sub = text.substring(maxOf(0, entPos - 20))
            val parsed = DxfParser.parseAll(sub.byteInputStream(StandardCharsets.ISO_8859_1), fileName, quantity)
            if (parsed.isNotEmpty()) return parsed
        }

        // 2. Бинарный сканер 2D-примитивов DWG (R13/R14/R2000+): поиск последовательностей (x1, y1, z=0, x2, y2, z=0) и окружностей (cx, cy, cz=0, r)
        val cutEntities = mutableListOf<DxfEntity>()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        fun isValidCoord(v: Double): Boolean =
            v.isFinite() && abs(v) < 25000.0 && (abs(v) > 1e-4 || v == 0.0)

        var pos = 64
        while (pos + 48 <= bytes.size) {
            val d0 = buf.getDouble(pos)
            val d1 = buf.getDouble(pos + 8)
            val d2 = buf.getDouble(pos + 16)
            val d3 = buf.getDouble(pos + 24)
            val d4 = buf.getDouble(pos + 32)
            val d5 = buf.getDouble(pos + 40)

            // Признак 2D-отрезка в бинарном потоке AutoCAD: Z1 == 0.0 и Z2 == 0.0, X/Y в пределах листа
            if (d2 == 0.0 && d5 == 0.0 && isValidCoord(d0) && isValidCoord(d1) && isValidCoord(d3) && isValidCoord(d4)) {
                val len = hypot(d3 - d0, d4 - d1)
                if (len in 0.5..6000.0 && (d0 != 0.0 || d1 != 0.0 || d3 != 0.0 || d4 != 0.0)) {
                    cutEntities.add(DxfEntity.Line(Point2D(d0, d1), Point2D(d3, d4)))
                    pos += 48
                    continue
                }
            }
            // Признак 2D-окружности в бинарном потоке AutoCAD: centerZ == 0.0, radius > 0.5 и < 3000
            if (d2 == 0.0 && isValidCoord(d0) && isValidCoord(d1) && d3.isFinite() && d3 in 0.5..3000.0 &&
                (d0 != 0.0 || d1 != 0.0) && abs(d3 - round(d3 * 1000.0) / 1000.0) < 1e-6
            ) {
                val pStart = Point2D(d0 + d3, d1)
                cutEntities.add(DxfEntity.Arc(Point2D(d0, d1), d3, 0.0, 360.0, true, pStart, pStart))
                pos += 32
                continue
            }
            pos += 1
        }

        return if (cutEntities.isNotEmpty()) {
            DxfParser.buildPartsFromEntities(cutEntities, emptyList(), fileName, quantity)
        } else {
            emptyList()
        }
    }
}

