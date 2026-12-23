package com.example.trumpfnester

import java.io.InputStream
import kotlin.math.*

data class ParsedLstProgram(
    val programName: String,
    val sheetWidth: Double,
    val sheetHeight: Double,
    val thickness: Double,
    val metalType: MetalType,
    val parts: List<DxfPart>,
    val placedParts: List<PlacedPart>
)

object LstParser {

    private data class TableData(
        val colByCode: Map<Int, Int> = emptyMap(),
        val rows: MutableList<List<String>> = mutableListOf()
    )

    fun parse(inputStream: InputStream, fileName: String): ParsedLstProgram {
        val rawLines = inputStream.bufferedReader().readLines()
        val progName = fileName.substringBeforeLast(".").ifEmpty { "EDITED_LST" }
        var sheetW = 2500.0
        var sheetH = 1250.0
        var thickness = 2.0
        var metalType = MetalType.BLACK_STEEL

        // Читаем все таблицы по кодам атрибутов MM,AT (работает и для TruTops, и для нашего генератора)
        var currentSection = ""
        val tables = mutableMapOf<String, TableData>()
        var curColMap = mutableMapOf<Int, Int>()
        var curColOrder = 0
        var curRows = mutableListOf<String>()

        for (rawLine in rawLines) {
            val line = rawLine.trim()
            if (line.startsWith("BEGIN_")) {
                currentSection = line
                curColMap = mutableMapOf()
                curColOrder = 0
                curRows = mutableListOf()
                continue
            }
            if (line.startsWith("ENDE_")) {
                if (currentSection.isNotEmpty() && currentSection != "BEGIN_PROGRAMM") {
                    tables[currentSection] = TableData(
                        colByCode = curColMap.toMap(),
                        rows = curRows.map { splitCsv(it) }.toMutableList()
                    )
                }
                currentSection = ""
                continue
            }
            if (currentSection.isNotEmpty() && currentSection != "BEGIN_PROGRAMM") {
                if (line.startsWith("MM,AT,")) {
                    curColOrder++
                    val code = line.split(",").getOrNull(3)?.trim()?.toIntOrNull()
                    if (code != null) curColMap[code] = curColOrder
                } else if (line.startsWith("DA,")) {
                    curRows.add(line)
                } else if ((line.startsWith("*") || line.startsWith("-")) && curRows.isNotEmpty()) {
                    val prev = curRows.removeAt(curRows.lastIndex)
                    curRows.add(prev + line.drop(1).trim())
                }
            }
        }

        fun TableData?.valByCode(row: List<String>, code: Int): String? {
            val idx = this?.colByCode?.get(code) ?: return null
            return row.getOrNull(idx)?.trim('\'', ' ')
        }

        tables["BEGIN_SHEET_TECH"]?.let { tbl ->
            tbl.rows.firstOrNull()?.let { row ->
                sheetW = tbl.valByCode(row, 20)?.toDoubleOrNull() ?: sheetW
                sheetH = tbl.valByCode(row, 30)?.toDoubleOrNull() ?: sheetH
                thickness = tbl.valByCode(row, 40)?.toDoubleOrNull() ?: thickness
                val rawRow = row.joinToString(",")
                if (rawRow.contains("1.4301") || rawRow.contains("SS0") || rawRow.contains("CR0") || rawRow.contains("N2")) {
                    metalType = MetalType.STAINLESS
                }
            }
        }
        // Разбираем все подпрограммы UP
        val subprograms = mutableMapOf<String, Pair<Int, DxfPart>>() // subName -> (partId, DxfPart)
        var idx = 0
        while (idx < rawLines.size) {
            val line = rawLines[idx].trim()
            if (line.startsWith("DA,") && line.contains("'UP'")) {
                val cols = splitCsv(line)
                val subName = cols.getOrNull(1)?.trim('\'') ?: "PART"
                while (idx < rawLines.size && rawLines[idx].trim() != "START_TEXT") idx++
                idx++

                val contours = mutableListOf<DxfContour>()
                val entities = mutableListOf<DxfEntity>()
                var curX = 0.0
                var curY = 0.0
                var isRelative = true
                var laserOn = false
                var isVaporPass = false
                var isEngravePass = false
                var partTypeIdx = 1

                while (idx < rawLines.size && rawLines[idx].trim() != "STOP_TEXT") {
                    val rawBody = rawLines[idx].trim().replace(Regex("""^N\d+\s*"""), "")
                    val comment = rawBody.substringAfter(";", "")
                    val body = rawBody.substringBefore(";").trim()

                    Regex("""НОМЕР ДЕТАЛИ\s*:\s*(\d+)|PART_ID\s*:\s*(\d+)""").find(comment)?.let { m ->
                        partTypeIdx = (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull() ?: partTypeIdx
                    }

                    if (body.startsWith("G91")) isRelative = true
                    if (body.startsWith("G90")) isRelative = false

                    if (body.contains("TC_LASER_ON")) {
                        isVaporPass = comment.contains("ABDAMPFEN", ignoreCase = true)
                        isEngravePass = comment.contains("KENNZ", ignoreCase = true) || comment.contains("KORN", ignoreCase = true)
                        laserOn = !isVaporPass
                    } else if (body.contains("TC_LASER_OFF")) {
                        if (entities.isNotEmpty() && !isVaporPass) {
                            contours.add(DxfContour(entities.toList(), isHole = true, isEngraving = isEngravePass))
                        }
                        entities.clear()
                        laserOn = false
                        isVaporPass = false
                        isEngravePass = false
                    } else if (body.isNotEmpty() && !body.startsWith("MSG") && !body.startsWith("TC_") && !body.startsWith("DEF ") && !body.startsWith("AF=")) {
                        val dx = Regex("""X([+-]?[0-9.]+)""").find(body)?.groupValues?.get(1)?.toDoubleOrNull()
                        val dy = Regex("""Y([+-]?[0-9.]+)""").find(body)?.groupValues?.get(1)?.toDoubleOrNull()
                        val ni = Regex("""I([+-]?[0-9.]+)""").find(body)?.groupValues?.get(1)?.toDoubleOrNull()
                        val nj = Regex("""J([+-]?[0-9.]+)""").find(body)?.groupValues?.get(1)?.toDoubleOrNull()

                        val nx = if (dx != null) (if (isRelative) curX + dx else dx) else curX
                        val ny = if (dy != null) (if (isRelative) curY + dy else dy) else curY

                        if (laserOn) {
                            val isCw = Regex("""\bG0?2\b""").containsMatchIn(body)
                            val isCcw = Regex("""\bG0?3\b""").containsMatchIn(body)
                            if ((isCw || isCcw) && (ni != null || nj != null)) {
                                val offI = ni ?: 0.0
                                val offJ = nj ?: 0.0
                                val cx = curX + offI
                                val cy = curY + offJ
                                val r = hypot(offI, offJ)
                                if (r > 0.05) {
                                    val isFull = hypot(nx - curX, ny - curY) < 0.05
                                    val aStart = Math.toDegrees(atan2(curY - cy, curX - cx))
                                    val aEnd = Math.toDegrees(atan2(ny - cy, nx - cx))
                                    // В DxfEntity.Arc отрисовка всегда идёт против часовой (CCW) от startAngleDeg до endAngleDeg
                                    val (sDeg, eDeg) = if (isCw && !isFull) (aEnd to aStart) else (aStart to aEnd)
                                    entities.add(DxfEntity.Arc(Point2D(cx, cy), r, sDeg, eDeg, isFull, Point2D(curX, curY), Point2D(nx, ny)))
                                }
                            } else if (hypot(nx - curX, ny - curY) > 0.02) {
                                entities.add(DxfEntity.Line(Point2D(curX, curY), Point2D(nx, ny)))
                            }
                        }
                        curX = nx
                        curY = ny
                    }
                    idx++
                }

                if (contours.isNotEmpty()) {
                    // Убираем первый отрезок врезки (lead-in) перед замкнутым контуром
                    val cleanedContours = contours.map { c ->
                        if (!c.isEngraving && c.entities.size >= 2 && c.entities.first() is DxfEntity.Line) {
                            val second = c.entities[1]
                            val isSecondFullCircle = second is DxfEntity.Arc && second.isFullCircle
                            val tailEnd = c.entities.last().end
                            if (isSecondFullCircle || hypot(tailEnd.x - second.start.x, tailEnd.y - second.start.y) < 0.5) {
                                c.copy(entities = c.entities.drop(1))
                            } else c
                        } else c
                    }

                    fun contourArea(c: DxfContour): Double {
                        val xs = mutableListOf<Double>(); val ys = mutableListOf<Double>()
                        c.entities.forEach { e ->
                            when (e) {
                                is DxfEntity.Line -> { xs.add(e.start.x); xs.add(e.end.x); ys.add(e.start.y); ys.add(e.end.y) }
                                is DxfEntity.Arc -> {
                                    xs.add(e.center.x - e.radius); xs.add(e.center.x + e.radius)
                                    ys.add(e.center.y - e.radius); ys.add(e.center.y + e.radius)
                                }
                            }
                        }
                        return if (xs.isEmpty()) 0.0 else (xs.max() - xs.min()) * (ys.max() - ys.min())
                    }

                    val cutContours = cleanedContours.filter { !it.isEngraving }
                    val outerContour = cutContours.maxByOrNull { contourArea(it) }
                    val fixedContours = cleanedContours.map { c ->
                        when {
                            c.isEngraving -> c
                            c === outerContour -> c.copy(isHole = false)
                            else -> c.copy(isHole = true)
                        }
                    }

                    val allPts = fixedContours.flatMap { c ->
                        c.entities.flatMap { e ->
                            when (e) {
                                is DxfEntity.Line -> listOf(e.start, e.end)
                                is DxfEntity.Arc -> if (e.isFullCircle) {
                                    listOf(
                                        Point2D(e.center.x - e.radius, e.center.y - e.radius),
                                        Point2D(e.center.x + e.radius, e.center.y + e.radius)
                                    )
                                } else listOf(e.start, e.end)
                            }
                        }
                    }
                    val minX = allPts.minOf { it.x }; val minY = allPts.minOf { it.y }
                    val maxX = allPts.maxOf { it.x }; val maxY = allPts.maxOf { it.y }

                    val norm = fixedContours.map { c ->
                        c.copy(entities = c.entities.map { e ->
                            when (e) {
                                is DxfEntity.Line -> DxfEntity.Line(Point2D(e.start.x - minX, e.start.y - minY), Point2D(e.end.x - minX, e.end.y - minY))
                                is DxfEntity.Arc -> e.copy(
                                    center = Point2D(e.center.x - minX, e.center.y - minY),
                                    start = Point2D(e.start.x - minX, e.start.y - minY),
                                    end = Point2D(e.end.x - minX, e.end.y - minY)
                                )
                            }
                        })
                    }
                    subprograms[subName] = partTypeIdx to DxfPart(subName, norm, (maxX - minX).coerceAtLeast(1.0), (maxY - minY).coerceAtLeast(1.0), 1)
                }
            }
            idx++
        }
        // Определяем, какие подпрограммы используются для решётки (@GRID) и какие — для реальных деталей
        val gridSubNames = mutableSetOf<String>()
        val indexToPart = mutableMapOf<Int, DxfPart>()
        subprograms.forEach { (sName, pair) ->
            val (pIdx, part) = pair
            if (pIdx >= 200) {
                gridSubNames.add(sName)
            } else if (!indexToPart.containsKey(pIdx)) {
                indexToPart[pIdx] = part
            }
        }

        tables["BEGIN_PARTS_IN_PROGRAM"]?.let { tbl ->
            tbl.rows.forEach { row ->
                val shortName = tbl.valByCode(row, 7)?.takeIf { it.isNotEmpty() }
                    ?: tbl.valByCode(row, 3)?.takeIf { it.isNotEmpty() }
                    ?: tbl.valByCode(row, 1)?.takeIf { it.isNotEmpty() }
                    ?: return@forEach
                if (shortName.startsWith("@")) return@forEach
                val pIdx = tbl.valByCode(row, 240)?.toIntOrNull() ?: return@forEach
                val w = tbl.valByCode(row, 130)?.toDoubleOrNull() ?: 100.0
                val h = tbl.valByCode(row, 140)?.toDoubleOrNull() ?: 100.0
                val existing = indexToPart[pIdx]
                indexToPart[pIdx] = existing?.copy(name = shortName)
                    ?: ShapeGenerator.createRectangle(w, h, quantity = 1).copy(name = shortName)
            }
        }

        val placedList = mutableListOf<PlacedPart>()
        tables["BEGIN_PARTS_IN_PROGRAM_POS"]?.let { tbl ->
            tbl.rows.forEach { row ->
                val classCode = tbl.valByCode(row, 240)?.toIntOrNull() ?: 1
                if (classCode == 5) return@forEach // Пропускаем строку самой решётки @GRID_1
                val partName = tbl.valByCode(row, 3)?.takeIf { it.isNotEmpty() }
                    ?: tbl.valByCode(row, 250)?.takeIf { it.isNotEmpty() }
                    ?: "PART"
                if (partName.startsWith("@")) return@forEach
                val posX = tbl.valByCode(row, 60)?.toDoubleOrNull() ?: 10.0
                val posYTrumpf = tbl.valByCode(row, 70)?.toDoubleOrNull() ?: 10.0
                val frameW = tbl.valByCode(row, 80)?.toDoubleOrNull() ?: 100.0
                val frameH = tbl.valByCode(row, 90)?.toDoubleOrNull() ?: 100.0
                val angle = tbl.valByCode(row, 100)?.toDoubleOrNull() ?: 0.0
                val pIdx = tbl.valByCode(row, 320)?.toIntOrNull() ?: 1
                val mirrorY = (tbl.valByCode(row, 330)?.toIntOrNull() ?: 0) == 1

                val basePart = indexToPart[pIdx] ?: ShapeGenerator.createRectangle(frameW, frameH, quantity = 1).copy(name = partName)
                val topY = (sheetH - posYTrumpf - frameH).coerceIn(0.0, sheetH)
                val (insX, insY) = when (((angle.roundToInt() % 360) + 360) % 360) {
                    90 -> (posX + frameW) to topY
                    180 -> (posX + frameW) to (topY + frameH)
                    270 -> posX to (topY + frameH)
                    else -> posX to topY
                }
                placedList.add(PlacedPart(basePart, insX, insY, angle, mirrorX = false, mirrorY = mirrorY))
            }
        }

        // Восстанавливаем резы разделения решётки из главной программы HP
        var inHp = false
        var hpX = 0.0; var hpY = 0.0
        for (rawLine in rawLines) {
            val line = rawLine.trim()
            if (line.startsWith("DA,") && line.contains("'HP'")) { inHp = true; continue }
            if (inHp && line == "STOP_TEXT") break
            if (!inHp) continue

            val body = line.replace(Regex("""^N\d+\s*"""), "").substringBefore(";").trim()
            Regex("""X([+-]?[0-9.]+)""").find(body)?.let { hpX = it.groupValues[1].toDoubleOrNull() ?: hpX }
            Regex("""Y([+-]?[0-9.]+)""").find(body)?.let { hpY = it.groupValues[1].toDoubleOrNull() ?: hpY }

            val subEntry = subprograms[body]
            if (subEntry != null && (body in gridSubNames || subEntry.first >= 200)) {
                val gridPart = subEntry.second.copy(name = "GRID_${subEntry.first}")
                val screenY = (sheetH - hpY - gridPart.height).coerceIn(0.0, sheetH)
                placedList.add(PlacedPart(gridPart, hpX, screenY, 0.0, isGridCut = true))
            }
        }

        val grouped = placedList.filter { !it.isGridCut }.groupBy { it.part.name }
            .map { (_, list) -> list.first().part.copy(quantity = list.size) }

        return ParsedLstProgram(progName, sheetW, sheetH, thickness, metalType, grouped, placedList)
    }

    private fun splitCsv(line: String): List<String> {
        val res = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            if (ch == '\'') inQuotes = !inQuotes
            if (ch == ',' && !inQuotes) {
                res.add(cur.toString().trim())
                cur.clear()
            } else {
                cur.append(ch)
            }
        }
        res.add(cur.toString().trim())
        return res
    }
}
