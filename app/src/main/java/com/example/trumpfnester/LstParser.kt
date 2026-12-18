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

    fun parse(inputStream: InputStream, fileName: String): ParsedLstProgram {
        val rawLines = inputStream.bufferedReader().readLines()
        val progName = fileName.substringBeforeLast(".").ifEmpty { "EDITED_LST" }
        var sheetW = 2500.0
        var sheetH = 1250.0
        var thickness = 2.0
        var metalType = MetalType.BLACK_STEEL

        var currentSection = ""
        val sectionRecords = mutableMapOf<String, MutableList<String>>()

        for (rawLine in rawLines) {
            val line = rawLine.trim()
            if (line.startsWith("BEGIN_")) {
                currentSection = line
                sectionRecords.putIfAbsent(currentSection, mutableListOf())
                continue
            }
            if (line.startsWith("ENDE_")) {
                currentSection = ""
                continue
            }
            if (currentSection.isNotEmpty() && currentSection != "BEGIN_PROGRAMM") {
                val list = sectionRecords[currentSection] ?: continue
                if (line.startsWith("DA,")) {
                    list.add(line)
                } else if ((line.startsWith("*") || line.startsWith("-")) && list.isNotEmpty()) {
                    val prev = list.removeAt(list.lastIndex)
                    list.add(prev + line.drop(1).trim())
                }
            }
        }

        sectionRecords["BEGIN_SHEET_TECH"]?.firstOrNull()?.let { da ->
            val cols = splitCsv(da)
            if (cols.size >= 5) {
                sheetW = cols[2].toDoubleOrNull() ?: sheetW
                sheetH = cols[3].toDoubleOrNull() ?: sheetH
                thickness = cols[4].toDoubleOrNull() ?: thickness
            }
            if (da.contains("1.4301") || da.contains("SS") || da.contains("N2")) {
                metalType = MetalType.STAINLESS
            }
        }

        // Разбираем все подпрограммы UP: сохраняем внутренние отверстия, наружный контур и гравировку (KENNZ)
        val subprograms = mutableMapOf<String, Pair<Int, DxfPart>>() // subName -> (partTypeIndex, DxfPart)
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
                        // Пропускаем предварительный проход выпаривания (ABDAMPFEN), чтобы не дублировать контур
                        isVaporPass = comment.contains("ABDAMPFEN", ignoreCase = true)
                        isEngravePass = comment.contains("KENNZ", ignoreCase = true)
                        laserOn = !isVaporPass
                        // В TruTops подход к точке врезки выполняется в первом кадре после TC_LASER_ON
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
                            val isArc = body.contains("G02") || body.contains("G03") || body.contains("G2") || body.contains("G3")
                            if (isArc && (ni != null || nj != null)) {
                                val offI = ni ?: 0.0
                                val offJ = nj ?: 0.0
                                val cx = curX + offI
                                val cy = curY + offJ
                                val r = hypot(offI, offJ)
                                if (r > 0.05) {
                                    val isFull = hypot(nx - curX, ny - curY) < 0.05
                                    val a1 = Math.toDegrees(atan2(curY - cy, curX - cx))
                                    val a2 = Math.toDegrees(atan2(ny - cy, nx - cx))
                                    entities.add(DxfEntity.Arc(Point2D(cx, cy), r, a1, a2, isFull, Point2D(curX, curY), Point2D(nx, ny)))
                                }
                            } else if (hypot(nx - curX, ny - curY) > 0.02) {
                                // Отбрасываем первый короткий отрезок врезки (lead-in), если контур замкнут
                                entities.add(DxfEntity.Line(Point2D(curX, curY), Point2D(nx, ny)))
                            }
                        }
                        curX = nx
                        curY = ny
                    }
                    idx++
                }
                if (contours.isNotEmpty()) {
                    // Убираем первый отрезок врезки (lead-in) у каждого контура резки, если за ним идёт замкнутый контур
                    val cleanedContours = contours.map { c ->
                        if (!c.isEngraving && c.entities.size > 2 && c.entities.first() is DxfEntity.Line) {
                            val tailEnd = c.entities.last().end
                            val secondStart = c.entities[1].start
                            if (hypot(tailEnd.x - secondStart.x, tailEnd.y - secondStart.y) < 0.5) {
                                c.copy(entities = c.entities.drop(1))
                            } else c
                        } else c
                    }

                    // Находим контур с максимальной площадью (это наружный контур детали), остальные — внутренние отверстия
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

        // Сопоставляем PartTypeIndex (1, 2, 3...) с реальной геометрией детали из подпрограмм
        val indexToPart = mutableMapOf<Int, DxfPart>()
        subprograms.values.forEach { (pIdx, part) ->
            if (pIdx < 100 && !indexToPart.containsKey(pIdx)) {
                indexToPart[pIdx] = part
            }
        }

        sectionRecords["BEGIN_PARTS_IN_PROGRAM"]?.forEach { da ->
            val cols = splitCsv(da)
            val rawName = cols.getOrNull(1)?.trim('\'') ?: return@forEach
            if (rawName.startsWith("@")) return@forEach // Пропускаем @GRID_1 и @BLANK_1
            val pIdx = cols.getOrNull(17)?.toIntOrNull() ?: return@forEach
            val w = cols.getOrNull(9)?.toDoubleOrNull() ?: 100.0
            val h = cols.getOrNull(10)?.toDoubleOrNull() ?: 100.0
            val existing = indexToPart[pIdx]
            indexToPart[pIdx] = existing?.copy(name = rawName)
                ?: ShapeGenerator.createRectangle(w, h, quantity = 1).copy(name = rawName)
        }

        // Читаем точные позиции и углы каждой детали на листе из BEGIN_PARTS_IN_PROGRAM_POS
        val placedList = mutableListOf<PlacedPart>()
        sectionRecords["BEGIN_PARTS_IN_PROGRAM_POS"]?.forEach { da ->
            val cols = splitCsv(da)
            val partName = cols.getOrNull(2)?.trim('\'') ?: return@forEach
            if (partName.startsWith("@")) return@forEach
            val posX = cols.getOrNull(3)?.toDoubleOrNull() ?: 10.0
            val posYTrumpf = cols.getOrNull(4)?.toDoubleOrNull() ?: 10.0
            val frameW = cols.getOrNull(5)?.toDoubleOrNull() ?: 100.0
            val frameH = cols.getOrNull(6)?.toDoubleOrNull() ?: 100.0
            val angle = cols.getOrNull(7)?.toDoubleOrNull() ?: 0.0
            val pIdx = cols.getOrNull(16)?.toIntOrNull() ?: 1
            val mirrorY = (cols.getOrNull(17)?.toIntOrNull() ?: 0) == 1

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

        // Восстанавливаем резы разделения решётки (PartTypeIndex >= 101) из главной программы HP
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
            if (subEntry != null && subEntry.first >= 100) {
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
