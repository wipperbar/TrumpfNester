        // <path d="..." />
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

    // Парсер DWG: если файл сохранён как ASCII DXF с расширением .dwg или содержит внедрённый DXF/контуры
    private fun parseDwg(bytes: ByteArray, fileName: String, quantity: Int): List<DxfPart> {
        val head = bytes.take(64).toByteArray().toString(StandardCharsets.ISO_8859_1)
        if (!head.startsWith("AC10")) {
            return DxfParser.parseAll(bytes.inputStream(), fileName, quantity)
        }
        // Поиск текстового блока ENTITIES/POLYLINE внутри файла DWG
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
