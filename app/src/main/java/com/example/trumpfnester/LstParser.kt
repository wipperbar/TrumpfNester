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

        val subprograms = mutableMapOf<String, DxfPart>()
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

                while (idx < rawLines.size && rawLines[idx].trim() != "STOP_TEXT") {
                    val body = rawLines[idx].trim().replace(Regex("""^N\d+\s*"""), "")
                    if (body.startsWith("G91")) isRelative = true
                    if (body.startsWith("G90")) isRelative = false

                    if (body.contains("TC_LASER_ON")) {
                        laserOn = true
                    } else if (body.contains("TC_LASER_OFF")) {
                        if (entities.isNotEmpty()) {
                            contours.add(DxfContour(entities.toList(), isHole = true))
                            entities.clear()
                        }
                        laserOn = false
                    } else if (!body.startsWith(";") && !body.startsWith("MSG") && !body.startsWith("TC_")) {
                        val dx = Regex("""X([+-]?[0-9.]+)""").find(body)?.groupValues?.get(1)?.toDoubleOrNull()
                        val dy = Regex("""Y([+-]?[0-9.]+)""").find(body)?.groupValues?.get(1)?.toDoubleOrNull()
                        val ni = Regex("""I([+-]?[0-9.]+)""").find(body)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
                        val nj = Regex("""J([+-]?[0-9.]+)""").find(body)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

                        val nx = if (dx != null) (if (isRelative) curX + dx else dx) else curX
                        val ny = if (dy != null) (if (isRelative) curY + dy else dy) else curY

                        if (laserOn && (abs(nx - curX) > 0.001 || abs(ny - curY) > 0.001 || ni != 0.0 || nj != 0.0)) {
                            if (body.contains("G02") || body.contains("G03")) {
                                val cx = curX + ni
                                val cy = curY + nj
                                val r = hypot(ni, nj)
                                if (r > 0.05) {
                                    val isFull = hypot(nx - curX, ny - curY) < 0.05
                                    val a1 = Math.toDegrees(atan2(curY - cy, curX - cx))
                                    val a2 = Math.toDegrees(atan2(ny - cy, nx - cx))
                                    entities.add(DxfEntity.Arc(Point2D(cx, cy), r, a1, a2, isFull, Point2D(curX, curY), Point2D(nx, ny)))
                                }
                            } else {
                                entities.add(DxfEntity.Line(Point2D(curX, curY), Point2D(nx, ny)))
                            }
                        }
                        curX = nx
                        curY = ny
                    }
                    idx++
                }
                if (contours.isNotEmpty()) {
                    val fixed = contours.mapIndexed { cIdx, c -> if (cIdx == contours.lastIndex) c.copy(isHole = false) else c }
                    val allPts = fixed.flatMap { c ->
                        c.entities.flatMap { e ->
                            when (e) {
                                is DxfEntity.Line -> listOf(e.start, e.end)
                                is DxfEntity.Arc -> listOf(e.start, e.end)
                            }
                        }
                    }
                    val minX = allPts.minOf { it.x }; val minY = allPts.minOf { it.y }
                    val maxX = allPts.maxOf { it.x }; val maxY = allPts.maxOf { it.y }

                    val norm = fixed.map { c ->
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
                    subprograms[subName] = DxfPart(subName, norm, (maxX - minX).coerceAtLeast(1.0), (maxY - minY).coerceAtLeast(1.0), 1)
                }
            }
            idx++
        }

        val indexToPart = mutableMapOf<Int, DxfPart>()
        val subList = subprograms.values.toList()
        sectionRecords["BEGIN_PARTS_IN_PROGRAM"]?.forEachIndexed { rowIdx, da ->
            val cols = splitCsv(da)
            val pIdx = cols.getOrNull(20)?.toIntOrNull() ?: (101 + rowIdx)
            val cleanName = cols.getOrNull(7)?.trim('\'') ?: "PART_${rowIdx + 1}"
            val w = cols.getOrNull(13)?.toDoubleOrNull() ?: 100.0
            val h = cols.getOrNull(14)?.toDoubleOrNull() ?: 100.0
            val matchedSub = subList.getOrNull(rowIdx)
            indexToPart[pIdx] = matchedSub?.copy(name = cleanName, width = w, height = h)
                ?: ShapeGenerator.createRectangle(w, h, quantity = 1).copy(name = cleanName)
        }

        val placedList = mutableListOf<PlacedPart>()
        sectionRecords["BEGIN_PARTS_IN_PROGRAM_POS"]?.forEach { da ->
            val cols = splitCsv(da)
            val posX = cols.getOrNull(4)?.toDoubleOrNull() ?: 10.0
            val posYTrumpf = cols.getOrNull(5)?.toDoubleOrNull() ?: 10.0
            val dimX = cols.getOrNull(6)?.toDoubleOrNull() ?: 100.0
            val dimY = cols.getOrNull(7)?.toDoubleOrNull() ?: 100.0
            val angle = cols.getOrNull(8)?.toDoubleOrNull() ?: 0.0
            val pIdx = cols.getOrNull(17)?.toIntOrNull() ?: 101
            val mirrorY = (cols.getOrNull(18)?.toIntOrNull() ?: 0) == 1

            val basePart = indexToPart[pIdx] ?: ShapeGenerator.createRectangle(dimX, dimY, quantity = 1)
            val screenY = (sheetH - posYTrumpf - dimY).coerceIn(0.0, sheetH)
            placedList.add(
                PlacedPart(
                    part = basePart,
                    x = posX,
                    y = screenY,
                    rotationAngle = angle,
                    mirrorX = false,
                    mirrorY = mirrorY
                )
            )
        }

        val grouped = placedList.groupBy { it.part.name }.map { (_, list) -> list.first().part.copy(quantity = list.size) }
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
