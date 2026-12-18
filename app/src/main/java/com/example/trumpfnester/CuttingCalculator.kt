package com.example.trumpfnester

import kotlin.math.PI
import kotlin.math.hypot

data class NestingStats(
    val sheetWeightKg: Double,
    val partsWeightKg: Double,
    val scrapWeightKg: Double,
    val utilizationPercent: Double,
    val totalCutLengthM: Double,
    val totalPierces: Int,
    val estimatedMinutes: Double
)

object CuttingCalculator {
    fun calculate(config: SheetConfig, placedParts: List<PlacedPart>): NestingStats {
        val density = config.metalType.density
        val sheetAreaMm2 = config.sheetWidth * config.sheetHeight
        val sheetWeightKg = (sheetAreaMm2 * config.thickness * density) / 1_000_000.0

        var partsNetAreaMm2 = 0.0
        var totalCutMm = 0.0
        var totalPierces = 0

        for (placed in placedParts) {
            val part = placed.part
            if (!placed.isGridCut) {
                var outerArea = 0.0
                var holesArea = 0.0
                for (contour in part.contours) {
                    if (contour.isEngraving) continue
                    val cArea = computeContourArea(contour)
                    if (contour.isHole) holesArea += cArea else if (cArea > outerArea) outerArea = cArea
                }
                partsNetAreaMm2 += (outerArea - holesArea).coerceAtLeast(0.0)
            }

            for (contour in part.contours) {
                totalPierces++
                val leadIn = if (placed.isGridCut || contour.isEngraving) 0.0
                else if (contour.isHole) config.holeLeadInLength else config.outerLeadInLength
                val cLen = computeContourLength(contour) + leadIn
                totalCutMm += if (config.filmEvaporation && !placed.isGridCut && !contour.isEngraving) cLen * 2.0 else cLen
            }
        }

        val partsWeightKg = (partsNetAreaMm2 * config.thickness * density) / 1_000_000.0
        val scrapWeightKg = (sheetWeightKg - partsWeightKg).coerceAtLeast(0.0)
        val utilization = if (sheetWeightKg > 0.0) (partsWeightKg / sheetWeightKg) * 100.0 else 0.0
        val totalCutM = totalCutMm / 1000.0

        val speedMPerMin = estimateCuttingSpeed(config)
        val pierceTimeSec = estimatePierceTimeSec(config)
        val rapidMoveSec = placedParts.size * 0.6

        val cutTimeMin = totalCutM / speedMPerMin
        val pierceTimeMin = (totalPierces * pierceTimeSec) / 60.0
        val totalMinutes = cutTimeMin + pierceTimeMin + (rapidMoveSec / 60.0)

        return NestingStats(
            sheetWeightKg = sheetWeightKg,
            partsWeightKg = partsWeightKg,
            scrapWeightKg = scrapWeightKg,
            utilizationPercent = utilization,
            totalCutLengthM = totalCutM,
            totalPierces = totalPierces,
            estimatedMinutes = totalMinutes
        )
    }

    private fun computeContourLength(contour: DxfContour): Double {
        var len = 0.0
        for (e in contour.entities) {
            len += when (e) {
                is DxfEntity.Line -> hypot(e.end.x - e.start.x, e.end.y - e.start.y)
                is DxfEntity.Arc -> {
                    if (e.isFullCircle) 2.0 * PI * e.radius
                    else {
                        val sweep = ((e.endAngleDeg - e.startAngleDeg + 360.0) % 360.0)
                        2.0 * PI * e.radius * (sweep / 360.0)
                    }
                }
            }
        }
        return len
    }

    private fun computeContourArea(contour: DxfContour): Double {
        if (contour.entities.size == 1) {
            val single = contour.entities.first()
            if (single is DxfEntity.Arc && single.isFullCircle) {
                return PI * single.radius * single.radius
            }
        }
        val pts = mutableListOf<Point2D>()
        for (e in contour.entities) {
            pts.add(e.start)
            pts.add(e.end)
        }
        if (pts.size < 3) return 0.0
        var sum = 0.0
        for (i in pts.indices) {
            val p1 = pts[i]
            val p2 = pts[(i + 1) % pts.size]
            sum += (p1.x * p2.y - p2.x * p1.y)
        }
        return kotlin.math.abs(sum) * 0.5
    }

    private fun estimateCuttingSpeed(config: SheetConfig): Double {
        val t = config.thickness
        return when (config.metalType) {
            MetalType.BLACK_STEEL -> when {
                t <= 1.0 -> 8.0; t <= 2.0 -> 5.4; t <= 3.0 -> 4.2; t <= 5.0 -> 3.0
                t <= 8.0 -> 2.3; t <= 12.0 -> 1.5; t <= 16.0 -> 1.0; else -> 0.8
            }
            MetalType.STAINLESS -> when {
                t <= 1.0 -> 10.0; t <= 2.0 -> 5.2; t <= 3.0 -> 2.8; t <= 5.0 -> 2.0
                t <= 8.0 -> 1.3; else -> 0.9
            }
        }
    }

    private fun estimatePierceTimeSec(config: SheetConfig): Double {
        if (config.pierceMode == PierceMode.EDGE_START) return 0.1
        val base = when {
            config.thickness <= 2.0 -> 0.2
            config.thickness <= 5.0 -> 0.6
            config.thickness <= 10.0 -> 1.5
            else -> 3.5
        }
        return if (config.pierceMode == PierceMode.SOFT) base * 1.4 else base
    }
}
