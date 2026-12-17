package com.example.trumpfnester

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

object TrumpfLstGenerator {

    fun generateLst(
        programName: String,
        config: SheetConfig,
        parts: List<DxfPart>,
        placedParts: List<PlacedPart>
    ): String {
        val sb = StringBuilder()
        val dateStr = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(Date())
        val techTable = config.getTrumpfTechTable()
        val uniqueParts = placedParts.map { it.part }.distinctBy { it.name }

        val gridSol = if (parts.size == 1) NesterEngine.calculateBestGrid(parts.first(), config) else null
        val isAutoGridUnchanged = gridSol != null &&
                placedParts.size == gridSol.placedList.size &&
                placedParts.zip(gridSol.placedList).all { (a, b) ->
                    abs(a.x - b.x) < 0.01 &&
                    abs(a.y - b.y) < 0.01 &&
                    a.rotationAngle == b.rotationAngle &&
                    !a.mirrorX && !a.mirrorY
                }
        val isFullGrid = isAutoGridUnchanged &&
                gridSol != null &&
                gridSol.placedList.size == gridSol.cols * gridSol.rows &&
                gridSol.placedList.isNotEmpty()

        sb.appendLine("N10 DEF REAL AF ;AF=ACTUAL FEED")
        sb.appendLine("N20 MSG(\"PROGRAM,$programName\")")
        sb.appendLine("N30 MSG(\"TRUTOPS LASER V17.04 - TruLaser 3030 (L20) - SIEMENS\")")
        sb.appendLine("N40 MSG(\"SHEET ${fmt2(config.thickness)} X ${fmt2(config.sheetWidth)} X ${fmt2(config.sheetHeight)} \")")
        sb.appendLine("N50 ;(DATE: $dateStr)")
        sb.appendLine("N60 G71")
        if (isFullGrid) sb.appendLine("N65 G90")
        sb.appendLine("N70 F141000")
        if (config.useMicrojoints) sb.appendLine("N80 TC_MICROJOINT(\"MIJO-1\")")
        if (config.prePierceAll) sb.appendLine("N90 TC_PCS_PIERCE")
        sb.appendLine("N100 ;(TRANSFERNAME: $programName.LST PROGRAMME RUNS: 1)")
        sb.appendLine("N110 ;(SHEET: L20 ($techTable))")
        sb.appendLine("N140 TC_POS_LEVEL(${fmt1(config.posLevel)})")
        if (config.sheetMeasure) sb.appendLine("N150 TC_SHEET_TECH(\"SHT-1\") ;BLECHLAGE")
        if (config.autoLoadSheet) sb.appendLine("N160 TC_SHEET_LOAD(\"SHL-1\")")

        if (isFullGrid && gridSol != null) {
            val subProgName = "SP1${gridSol.part.name.take(14)}"
            sb.appendLine("DEF INT COL, ROW")
            sb.appendLine("N170 GOTOF ENTRY_LASER")
            sb.appendLine("N180 ENTRY_LASER:")
            sb.appendLine("FOR ROW = 0 TO ${gridSol.rows - 1}")
            sb.appendLine("  FOR COL = 0 TO ${gridSol.cols - 1}")
            sb.appendLine("    TRANS X=(${fmt3(gridSol.startX)} + COL * ${fmt3(gridSol.stepX)}) Y=(${fmt3(gridSol.startY)} + ROW * ${fmt3(gridSol.stepY)})")
            sb.appendLine("    N190 G00 X0 Y0")
            if (gridSol.rotationAngle != 0.0) {
                sb.appendLine("    N200 ROT RPL=${fmt2(gridSol.rotationAngle)}")
            }
            sb.appendLine("    N210 $subProgName")
            if (gridSol.rotationAngle != 0.0) {
                sb.appendLine("    N220 ROT")
            }
            sb.appendLine("    N230 TC_PART_END(1)")
            sb.appendLine("  ENDFOR")
            sb.appendLine("ENDFOR")
            sb.appendLine("TRANS")
            sb.appendLine("N240 TC_LASER_OFF(2)")
            sb.appendLine("N250 TC_PART_END(-1)")
            sb.appendLine("N260 M30")
            sb.appendLine("N270")
        } else {
            var lineNum = 170
            fun nextN(): String { val n = "N$lineNum"; lineNum += 10; return n }

            sb.appendLine("${nextN()} GOTOF ENTRY_LASER")
            val instanceCounters = mutableMapOf<String, Int>()

            placedParts.forEachIndexed { index, placed ->
                val partIdx = uniqueParts.indexOfFirst { it.name == placed.part.name }
                val subProgName = "SP${partIdx + 1}${placed.part.name.take(14)}"
                val count = (instanceCounters[subProgName] ?: 0) + 1
                instanceCounters[subProgName] = count

                if (index == 0) sb.appendLine("${nextN()}ENTRY_LASER:")
                else sb.appendLine("${nextN()};ENTRY_LASER:")

                sb.appendLine("${nextN()};(PART: ${partIdx + 1} INSTANCE: $count)")
                sb.appendLine("${nextN()}X${fmt3(placed.x)}Y${fmt3(placed.y)}")

                val hasMirror = placed.mirrorX || placed.mirrorY
                if (placed.mirrorX && placed.mirrorY) {
                    sb.appendLine("${nextN()}MIRROR X0 Y0")
                } else if (placed.mirrorX) {
                    sb.appendLine("${nextN()}MIRROR X0")
                } else if (placed.mirrorY) {
                    sb.appendLine("${nextN()}MIRROR Y0")
                }

                if (placed.rotationAngle != 0.0) {
                    sb.appendLine("${nextN()}ROT RPL=${fmt2(placed.rotationAngle)}")
                }

                sb.appendLine("${nextN()}$subProgName")

                if (placed.rotationAngle != 0.0) {
                    sb.appendLine("${nextN()}ROT")
                }
                if (hasMirror) {
                    sb.appendLine("${nextN()}MIRROR")
                }

                sb.appendLine("${nextN()}TC_PART_END($count)")
            }

            sb.appendLine("${nextN()}TC_LASER_OFF(2)")
            sb.appendLine("${nextN()}TC_PART_END(-1)")
            sb.appendLine("${nextN()}M30")
            sb.appendLine(nextN())
        }

        uniqueParts.forEachIndexed { index, part ->
            val subProgName = "SP${index + 1}${part.name.take(14)}"
            sb.appendLine("")
            generateSubprogram(sb, subProgName, index + 1, part, config, techTable)
        }

        return sb.toString()
    }
    private fun generateSubprogram(
        sb: StringBuilder,
        subProgName: String,
        partIndex: Int,
        part: DxfPart,
        config: SheetConfig,
        techTable: String
    ) {
        sb.appendLine(";%_N_${subProgName}_SPF")
        var subN = 10
        fun nextSubN(): String { val n = "N$subN"; subN += 10; return n }

        val cutCode = if (config.sprintLineCut) 110 else 100
        val cutComment = if (config.sprintLineCut) "SprintLine" else "LTT2"
        val pierceVal = config.pierceMode.code

        sb.appendLine("${nextSubN()} DEF REAL AF ;AF=ACTUAL FEED")
        sb.appendLine("${nextSubN()} MSG(\"SUBPROGRAM,$subProgName\")")
        sb.appendLine("${nextSubN()}G91")
        sb.appendLine("${nextSubN()};(PART NUMBER:$partIndex)")
        sb.appendLine("${nextSubN()}TC_POS_LEVEL(${fmt1(config.posLevel)})")

        var curX = 0.0
        var curY = 0.0

        part.contours.forEachIndexed { cIdx, contour ->
            val firstEntity = contour.entities.firstOrNull() ?: return@forEachIndexed
            val isLastContour = (cIdx == part.contours.lastIndex)
            sb.appendLine("${nextSubN()};(CONTOUR:${cIdx + 1})")

            if (firstEntity is DxfEntity.Arc && firstEntity.isFullCircle) {
                val pierceX = firstEntity.center.x
                val pierceY = firstEntity.center.y
                val leadDx = firstEntity.radius
                val moveX = pierceX - curX
                val moveY = pierceY - curY

                if (cIdx == 0) sb.appendLine("${nextSubN()}G00X${fmt3(moveX)}Y${fmt3(moveY)}")
                else sb.appendLine("${nextSubN()}G01X${fmt3(moveX)}Y${fmt3(moveY)}")

                sb.appendLine("${nextSubN()}TC_LASER_ON(9,\"$techTable\",$pierceVal,110) ;SprintLine")
                if (config.kerfCorrection) {
                    sb.appendLine("${nextSubN()}TC_LASERCORR_ON(T_LEFT)")
                }
                sb.appendLine("${nextSubN()}X${fmt3(leadDx)}Y0.000")
                sb.appendLine("${nextSubN()}TC_LASER_ON(11,\"$techTable\",0,$cutCode) ;$cutComment")
                sb.appendLine("${nextSubN()}G03I${fmt3(-firstEntity.radius)}")

                curX = pierceX + leadDx
                curY = pierceY
            } else {
                val orientedEntities = ensureContourDirection(contour.entities, clockwise = !contour.isHole)
                val startPt = orientedEntities.first().start
                val firstSeg = orientedEntities.first()
                val segDx = firstSeg.end.x - firstSeg.start.x
                val segDy = firstSeg.end.y - firstSeg.start.y
                val len = hypot(segDx, segDy).takeIf { it > 0 } ?: 1.0

                val leadInLen = if (contour.isHole) {
                    minOf(config.holeLeadInLength, len * 0.45)
                } else {
                    config.outerLeadInLength
                }

                val leadDx = -(segDy / len) * leadInLen
                val leadDy = (segDx / len) * leadInLen
                val pierceX = startPt.x + leadDx
                val pierceY = startPt.y + leadDy

                val moveX = pierceX - curX
                val moveY = pierceY - curY

                if (cIdx == 0) sb.appendLine("${nextSubN()}G00X${fmt3(moveX)}Y${fmt3(moveY)}")
                else sb.appendLine("${nextSubN()}G01X${fmt3(moveX)}Y${fmt3(moveY)}")

                if (config.filmEvaporation) {
                    sb.appendLine("${nextSubN()}TC_LASER_ON(11,\"$techTable\",0,400) ;ABDAMPFEN_SprintLine")
                    sb.appendLine("${nextSubN()}X${fmt3(-leadDx)}Y${fmt3(-leadDy)}")
                    writeEntities(sb, orientedEntities, ::nextSubN)
                    sb.appendLine("${nextSubN()}TC_LASER_OFF(3) ;ABDAMPFEN-ENDE_SprintLine")
                    sb.appendLine("${nextSubN()}X${fmt3(leadDx)}Y${fmt3(leadDy)}")
                }

                sb.appendLine("${nextSubN()}TC_LASER_ON(9,\"$techTable\",$pierceVal,110) ;SprintLine")
                if (config.kerfCorrection) {
                    sb.appendLine("${nextSubN()}TC_LASERCORR_ON(T_LEFT)")
                }

                if (config.arcLeadIn) {
                    sb.appendLine("${nextSubN()}G02X${fmt3(-leadDx)}Y${fmt3(-leadDy)}I${fmt3(-leadDx * 0.5)}J${fmt3(-leadDy * 0.5)}")
                } else {
                    sb.appendLine("${nextSubN()}X${fmt3(-leadDx)}Y${fmt3(-leadDy)}")
                }

                sb.appendLine("${nextSubN()}TC_LASER_ON(11,\"$techTable\",0,$cutCode) ;$cutComment")
                writeEntities(sb, orientedEntities, ::nextSubN)

                curX = orientedEntities.last().end.x
                curY = orientedEntities.last().end.y
            }

            if (isLastContour) {
                sb.appendLine("${nextSubN()}TC_LASER_OFF(3) ;SprintLine_ENDE")
            } else {
                sb.appendLine("${nextSubN()}TC_LASER_OFF(${config.transitionMode.code}) ;${config.transitionMode.comment}")
            }
        }

        sb.appendLine("${nextSubN()}G01")
        sb.appendLine("${nextSubN()}G90")
        sb.appendLine("${nextSubN()}M17")
        sb.appendLine("${nextSubN()}M02")
    }

    private fun writeEntities(sb: StringBuilder, entities: List<DxfEntity>, nextSubN: () -> String) {
        entities.forEach { entity ->
            val dx = entity.end.x - entity.start.x
            val dy = entity.end.y - entity.start.y
            when (entity) {
                is DxfEntity.Line -> sb.appendLine("${nextSubN()}G01X${fmt3(dx)}Y${fmt3(dy)}")
                is DxfEntity.Arc -> {
                    val iOff = entity.center.x - entity.start.x
                    val jOff = entity.center.y - entity.start.y
                    sb.appendLine("${nextSubN()}G02X${fmt3(dx)}Y${fmt3(dy)}I${fmt3(iOff)}J${fmt3(jOff)}")
                }
            }
        }
    }

    private fun ensureContourDirection(entities: List<DxfEntity>, clockwise: Boolean): List<DxfEntity> {
        var signedArea = 0.0
        entities.forEach { e -> signedArea += (e.end.x - e.start.x) * (e.end.y + e.start.y) }
        val isCurrentlyCW = signedArea > 0
        if (isCurrentlyCW == clockwise) return entities
        return entities.reversed().map { e ->
            when (e) {
                is DxfEntity.Line -> DxfEntity.Line(e.end, e.start)
                is DxfEntity.Arc -> e.copy(start = e.end, end = e.start)
            }
        }
    }

    private fun fmt3(v: Double): String = String.format(Locale.US, "%.3f", v)
    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
    private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)
}
