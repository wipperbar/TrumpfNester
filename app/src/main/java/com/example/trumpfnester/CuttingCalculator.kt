package com.example.trumpfnester

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot

data class JobStats(
    val sheetWeightKg: Double,
    val partsWeightKg: Double,
    val scrapWeightKg: Double,
    val utilizationPercent: Double,
    val totalCutLengthM: Double,
    val totalPierces: Int,
    val estimatedMinutes: Double
)

object CuttingCalculator {

    fun calculate(config: SheetConfig, placedParts: List<PlacedPart>): JobStats {
        val density = if (config.metalType == MetalType.STAINLESS) 7.90 else 7.85
        val sheetAreaMm2 = config.sheetWidth * config.sheetHeight
        val sheetWeightKg = (sheetAreaMm2 * config.thickness * density) / 1_000_000.0

        var totalPartsAreaMm2 = 0.0
        var totalCutLengthMm = 0.0
        var totalPierces = 0

        placedParts.forEach { placed ->
            val part = placed.part
            var partNetAreaMm2 = 0.0

            part.contours.forEach { contour ->
                val area = calculateContourAreaMm2(contour)
                if (contour.isHole) partNetAreaMm2 -= area else partNetAreaMm2 += area
                val leadIn = if (contour.isHole) config.holeLeadInLength else config.outerLeadInLength
                totalCutLengthMm += calculateContourLengthMm(contour) + leadIn
                totalPierces += 1
            }

            if (partNetAreaMm2 <= 0.0) {
                partNetAreaMm2 = part.width * part.height
            }

            totalPartsAreaMm2 += partNetAreaMm2
        }

        val partsWeightKg = (totalPartsAreaMm2 * config.thickness * density) / 1_000_000.0
        val scrapWeightKg = (sheetWeightKg - partsWeightKg).coerceAtLeast(0.0)
        val utilization = if (sheetAreaMm2 > 0) (totalPartsAreaMm2 / sheetAreaMm2) * 100.0 else 0.0

        val feedRateMPerMin = estimateFeedRate(config.metalType, config.thickness, config.sprintLineCut)
        val pierceTimeSec = estimatePierceTimeSec(config.thickness, config.pierceMode)

        val totalCutLengthM = totalCutLengthMm / 1000.0
        val cuttingTimeMin = if (feedRateMPerMin > 0) totalCutLengthM / feedRateMPerMin else 0.0
        val evaporationTimeMin = if (config.filmEvaporation) (totalCutLengthM / 18.0) else 0.0
        val piercingTimeMin = (totalPierces * pierceTimeSec) / 60.0
        val estimatedMinutes = (cuttingTimeMin + evaporationTimeMin + piercingTimeMin) * 1.15

        return JobStats(
            sheetWeightKg = sheetWeightKg,
            partsWeightKg = partsWeightKg,
            scrapWeightKg = scrapWeightKg,
            utilizationPercent = utilization,
            totalCutLengthM = totalCutLengthM,
            totalPierces = totalPierces,
            estimatedMinutes = estimatedMinutes
        )
    }

    private fun calculateContourAreaMm2(contour: DxfContour): Double {
        val first = contour.entities.firstOrNull() ?: return 0.0
        if (first is DxfEntity.Arc && first.isFullCircle) {
            return PI * first.radius * first.radius
        }
        var sum = 0.0
        contour.entities.forEach { e ->
            sum += (e.start.x * e.end.y) - (e.end.x * e.start.y)
        }
        return abs(sum) * 0.5
    }

    private fun calculateContourLengthMm(contour: DxfContour): Double {
        var length = 0.0
        contour.entities.forEach { e ->
            when (e) {
                is DxfEntity.Line -> length += hypot(e.end.x - e.start.x, e.end.y - e.start.y)
                is DxfEntity.Arc -> {
                    if (e.isFullCircle) {
                        length += 2.0 * PI * e.radius
                    } else {
                        val sweepDeg = ((e.endAngleDeg - e.startAngleDeg + 360.0) % 360.0)
                        length += 2.0 * PI * e.radius * (sweepDeg / 360.0)
                    }
                }
            }
        }
        return length
    }

    private fun estimateFeedRate(metal: MetalType, thick: Double, sprintLine: Boolean): Double {
        val baseSpeed = when (metal) {
            MetalType.STAINLESS -> when {
                thick <= 1.0 -> 14.0
                thick <= 1.5 -> 10.5
                thick <= 2.0 -> 7.5
                thick <= 3.0 -> 4.5
                thick <= 4.0 -> 2.8
                thick <= 6.0 -> 1.6
                thick <= 8.0 -> 1.0
                else -> 0.6
            }
            MetalType.BLACK_STEEL -> when {
                thick <= 1.0 -> 11.0
                thick <= 1.5 -> 8.5
                thick <= 2.0 -> 6.8
                thick <= 3.0 -> 4.8
                thick <= 4.0 -> 3.6
                thick <= 6.0 -> 2.5
                thick <= 8.0 -> 1.9
                thick <= 10.0 -> 1.4
                thick <= 15.0 -> 0.9
                else -> 0.6
            }
        }
        return if (sprintLine && thick <= 3.0) baseSpeed * 1.2 else baseSpeed
    }

    private fun estimatePierceTimeSec(thick: Double, mode: PierceMode): Double {
        if (mode == PierceMode.EDGE_START) return 0.0
        val base = when {
            thick <= 1.5 -> 0.15
            thick <= 3.0 -> 0.35
            thick <= 5.0 -> 0.8
            thick <= 8.0 -> 1.5
            thick <= 12.0 -> 2.5
            else -> 4.0
        }
        return if (mode == PierceMode.SOFT) base * 1.6 else base
    }
}

