package com.example.trumpfnester

import java.io.InputStream
import kotlin.math.*

// === БЛОК 1: СТРУКТУРА РЕЗУЛЬТАТА И ЧТЕНИЕ ТАБЛИЦ ПРОГРАММЫ TRUMPF .LST ===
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
        // === БЛОК 2: РАЗБОР ПОДПРОГРАММ UP (СЛОЖНЫЕ ДУГИ G02/G03/CR И ОТСЕЧЕНИЕ РЕЗОВ РЕШЁТКИ) ===
        data class ParsedSub(val partId: Int?, val isGridSub: Boolean, val part: DxfPart)
        val subprograms = mutableMapOf<String, ParsedSub>()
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
                var hasG822 = false
                var partTypeIdx: Int? = null
                var activeMotionMode = 1 // 1 = G01, 2 = G02 (CW), 3 = G03 (CCW)

                while (idx < rawLines.size && rawLines[idx].trim() != "STOP_TEXT") {
                    val rawBody = rawLines[idx].trim().replace(Regex("""^N\d+\s*"""), "")
                    val comment = rawBody.substringAfter(";", "")
                    val body = rawBody.substringBefore(";").trim()

                    Regex("""(?:НОМЕР ДЕТАЛИ|PART_ID)\s*:\s*(\d+)""").find(comment)?.let { m ->
                        partTypeIdx = (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull()
                    }

                    if (body.contains("G91")) isRelative = true
                    if (body.contains("G90")) isRelative = false
                    if (body.contains("G822")) hasG822 = true

                    if (Regex("""G0?1(?![0-9])""").containsMatchIn(body)) activeMotionMode = 1
                    if (Regex("""G0?2(?![0-9])""").containsMatchIn(body)) activeMotionMode = 2
                    if (Regex("""G0?3(?![0-9])""").containsMatchIn(body)) activeMotionMode = 3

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
                    } else if (body.isNotEmpty() && !body.startsWith("MSG") && !body.startsWith("TC_") && !body.startsWith("DEF ") && !body.startsWith("AF=") && !body.startsWith("GOTOF")) {
                        val dx = Regex("""X([+-]?[0-9.]+)""").find(body)?.groupValues?.get(1)?.toDoubleOrNull()
                        val dy = Regex("""Y([+-]?[0-9.]+)""").find(body)?.groupValues?.get(1)?.toDoubleOrNull()
                        val ni = Regex("""I([+-]?[0-9.]+)""").find(body)?.groupValues?.get(1)?.toDoubleOrNull()
                        val nj = Regex("""J([+-]?[0-9.]+)""").find(body)?.groupValues?.get(1)?.toDoubleOrNull()
                        val cr = Regex("""CR=([+-]?[0-9.]+)""").find(body)?.groupValues?.get(1)?.toDoubleOrNull()

                        val nx = if (dx != null) (if (isRelative) curX + dx else dx) else curX
                        val ny = if (dy != null) (if (isRelative) curY + dy else dy) else curY

                        if (laserOn) {
                            val isCw = activeMotionMode == 2
                            val isCcw = activeMotionMode == 3
                            if ((isCw || isCcw) && (ni != null || nj != null)) {
                                val offI = ni ?: 0.0
                                val offJ = nj ?: 0.0
                                val cx = curX + offI
                                val cy = curY + offJ
                                val r = hypot(offI, offJ)
                                if (r > 0.05) {
                                    val isFull = hypot(nx - curX, ny - curY) < 0.08
                                    val aStart = Math.toDegrees(atan2(curY - cy, curX - cx))
                                    val aEnd = Math.toDegrees(atan2(ny - cy, nx - cx))
                                    val (sDeg, eDeg) = if (isCw && !isFull) (aEnd to aStart) else (aStart to aEnd)
                                    entities.add(DxfEntity.Arc(Point2D(cx, cy), r, sDeg, eDeg, isFull, Point2D(curX, curY), Point2D(nx, ny)))
                                }
                            } else if ((isCw || isCcw) && cr != null && abs(cr) > 0.05) {
                                val chord = hypot(nx - curX, ny - curY)
                                val r = abs(cr).coerceAtLeast(chord * 0.5)
                                if (chord > 0.02) {
                                    val mx = (curX + nx) * 0.5; val my = (curY + ny) * 0.5
                                    val h = sqrt((r * r - (chord * 0.5) * (chord * 0.5)).coerceAtLeast(0.0))
                                    val ux = -(ny - curY) / chord; val uy = (nx - curX) / chord
                                    val sign = if ((isCcw && cr > 0) || (isCw && cr < 0)) 1.0 else -1.0
                                    val cx = mx + ux * h * sign; val cy = my + uy * h * sign
                                    val aStart = Math.toDegrees(atan2(curY - cy, curX - cx))
                                    val aEnd = Math.toDegrees(atan2(ny - cy, nx - cx))
                                    val (sDeg, eDeg) = if (isCw) (aEnd to aStart) else (aStart to aEnd)
                                    entities.add(DxfEntity.Arc(Point2D(cx, cy), r, sDeg, eDeg, false, Point2D(curX, curY), Point2D(nx, ny)))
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
                    val cleanedContours = contours.map { c ->
                        if (!c.isEngraving && c.entities.size >= 2 && c.entities.first() is DxfEntity.Line) {
                            val second = c.entities[1]
                            val isSecondFullCircle = second is DxfEntity.Arc && second.isFullCircle
                            val tailEnd = c.entities.last().end
                            if (isSecondFullCircle || hypot(tailEnd.x - second.start.x, tailEnd.y - second.start.y) < 1.5) {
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
                    val pw = (maxX - minX).coerceAtLeast(0.5)
                    val ph = (maxY - minY).coerceAtLeast(0.5)

                    val firstEnts = fixedContours[0].entities
                    val isOpenGridLine = hasG822 || (
                        fixedContours.size == 1 &&
                        firstEnts.size <= 3 &&
                        (pw > sheetW * 0.85 || ph > sheetH * 0.85) &&
                        hypot(firstEnts.first().start.x - firstEnts.last().end.x, firstEnts.first().start.y - firstEnts.last().end.y) > 50.0
                    )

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
                    subprograms[subName] = ParsedSub(partTypeIdx, isOpenGridLine, DxfPart(subName, norm, pw, ph, 1))
                }
            }
            idx++
        }

        // === БЛОК 3: СОПОСТАВЛЕНИЕ СЛОЖНЫХ ДЕТАЛЕЙ ПО ГАБАРИТАМ И ВЫЗОВАМ В ГЛАВНОЙ ПРОГРАММЕ HP ===
        val indexToPart = mutableMapOf<Int, DxfPart>()
        val realSubs = subprograms.filter { !it.value.isGridSub && (it.value.partId == null || it.value.partId!! < 200) }
        realSubs.forEach { (_, pSub) ->
            pSub.partId?.let { id ->
                if (!indexToPart.containsKey(id)) indexToPart[id] = pSub.part
            }
        }

        val partTableRows = tables["BEGIN_PARTS_IN_PROGRAM"]?.rows.orEmpty()
        val pTbl = tables["BEGIN_PARTS_IN_PROGRAM"]
        partTableRows.forEach { row ->
            val shortName = pTbl.valByCode(row, 7)?.takeIf { it.isNotEmpty() }
                ?: pTbl.valByCode(row, 3)?.takeIf { it.isNotEmpty() }
                ?: pTbl.valByCode(row, 1)?.takeIf { it.isNotEmpty() }
                ?: return@forEach
            if (shortName.startsWith("@")) return@forEach
            val pIdx = pTbl.valByCode(row, 240)?.toIntOrNull() ?: return@forEach
            val w = pTbl.valByCode(row, 130)?.toDoubleOrNull() ?: 100.0
            val h = pTbl.valByCode(row, 140)?.toDoubleOrNull() ?: 100.0

            val matchedSub = indexToPart[pIdx] ?: realSubs.values.map { it.part }.minByOrNull { cand ->
                val dDirect = abs(cand.width - w) + abs(cand.height - h)
                val dRot = abs(cand.width - h) + abs(cand.height - w)
                minOf(dDirect, dRot)
            }?.takeIf { cand ->
                val dDirect = abs(cand.width - w) + abs(cand.height - h)
                val dRot = abs(cand.width - h) + abs(cand.height - w)
                minOf(dDirect, dRot) < 6.0
            }

            indexToPart[pIdx] = matchedSub?.copy(name = shortName)
                ?: ShapeGenerator.createRectangle(w, h, quantity = 1).copy(name = shortName)
        }

        val placedList = mutableListOf<PlacedPart>()
        val posTbl = tables["BEGIN_PARTS_IN_PROGRAM_POS"]
        posTbl?.rows?.forEach { row ->
            val classCode = posTbl.valByCode(row, 240)?.toIntOrNull() ?: 1
            if (classCode == 5) return@forEach
            val partName = posTbl.valByCode(row, 3)?.takeIf { it.isNotEmpty() }
                ?: posTbl.valByCode(row, 250)?.takeIf { it.isNotEmpty() }
                ?: "PART"
            if (partName.startsWith("@")) return@forEach
            val posX = posTbl.valByCode(row, 60)?.toDoubleOrNull() ?: 10.0
            val posYTrumpf = posTbl.valByCode(row, 70)?.toDoubleOrNull() ?: 10.0
            val frameW = posTbl.valByCode(row, 80)?.toDoubleOrNull() ?: 100.0
            val frameH = posTbl.valByCode(row, 90)?.toDoubleOrNull() ?: 100.0
            val angle = posTbl.valByCode(row, 100)?.toDoubleOrNull() ?: 0.0
            val pIdx = posTbl.valByCode(row, 320)?.toIntOrNull() ?: 1
            val mirrorY = (posTbl.valByCode(row, 330)?.toIntOrNull() ?: 0) == 1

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
        // Восстанавливаем резы разделения решётки из главной программы HP (и сами детали, если таблица POS пуста)
        var inHp = false
        var hpX = 0.0; var hpY = 0.0
        var hpAngle = 0.0
        val hasPosTable = placedList.isNotEmpty()

        for (rawLine in rawLines) {
            val line = rawLine.trim()
            if (line.startsWith("DA,") && line.contains("'HP'")) { inHp = true; continue }
            if (inHp && line == "STOP_TEXT") break
            if (!inHp) continue

            val body = line.replace(Regex("""^N\d+\s*"""), "").substringBefore(";").trim()
            Regex("""X([+-]?[0-9.]+)""").find(body)?.let { hpX = it.groupValues[1].toDoubleOrNull() ?: hpX }
            Regex("""Y([+-]?[0-9.]+)""").find(body)?.let { hpY = it.groupValues[1].toDoubleOrNull() ?: hpY }
            if (body.startsWith("ROT RPL=")) {
                hpAngle = body.substringAfter("ROT RPL=").toDoubleOrNull() ?: hpAngle
            } else if (body == "ROT") {
                hpAngle = 0.0
            }

            val subEntry = subprograms[body]
            if (subEntry != null) {
                if (subEntry.isGridSub || (subEntry.partId != null && subEntry.partId >= 200)) {
                    val gridPart = subEntry.part.copy(name = "GRID_${subEntry.partId ?: 201}")
                    val screenY = (sheetH - hpY - gridPart.height).coerceIn(0.0, sheetH)
                    placedList.add(PlacedPart(gridPart, hpX, screenY, 0.0, isGridCut = true))
                } else if (!hasPosTable) {
                    val screenY = (sheetH - hpY - subEntry.part.height).coerceIn(0.0, sheetH)
                    placedList.add(PlacedPart(subEntry.part, hpX, screenY, hpAngle))
                }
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


