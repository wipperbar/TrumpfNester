package com.example.trumpfnester

import java.util.Locale
import kotlin.math.*

enum class ParametricShapeType(val label: String) {
    RECTANGLE("Прямоугольник"),
    FLANGE("Фланец / Кольцо"),
    GUSSET("Косынка"),
    POLYGON("Многоугольник")
}

enum class CornerTreatment(val label: String) {
    NONE("Острые углы"),
    RADIUS("Радиус (R)"),
    CHAMFER("Фаска (C)")
}

data class CustomHole(
    val x: Double,
    val y: Double,
    val diameter: Double
)

object ShapeGenerator {

    private fun buildHoleContours(holes: List<CustomHole>): List<DxfContour> {
        return holes.filter { it.diameter > 0.1 }.map { h ->
            val r = h.diameter / 2.0
            val p = Point2D(h.x + r, h.y)
            DxfContour(
                entities = listOf(DxfEntity.Arc(Point2D(h.x, h.y), r, 0.0, 360.0, true, p, p)),
                isHole = true,
                isEngraving = false
            )
        }
    }
    fun createRectangle(
        width: Double,
        height: Double,
        cornerHoleD: Double = 0.0,
        cornerOffset: Double = 15.0,
        centerHoleD: Double = 0.0,
        quantity: Int = 1,
        cornerTreatment: CornerTreatment = CornerTreatment.NONE,
        cornerValue: Double = 0.0,
        customHoles: List<CustomHole> = emptyList()
    ): DxfPart {
        val w = width.coerceAtLeast(1.0)
        val h = height.coerceAtLeast(1.0)
        val maxCut = minOf(w / 2.0 - 0.1, h / 2.0 - 0.1).coerceAtLeast(0.0)
        val cv = cornerValue.coerceIn(0.0, maxCut)

        val outerEntities: List<DxfEntity> = when {
            cornerTreatment == CornerTreatment.RADIUS && cv > 0.05 -> listOf(
                DxfEntity.Line(Point2D(cv, 0.0), Point2D(w - cv, 0.0)),
                DxfEntity.Arc(Point2D(w - cv, cv), cv, 270.0, 360.0, false, Point2D(w - cv, 0.0), Point2D(w, cv)),
                DxfEntity.Line(Point2D(w, cv), Point2D(w, h - cv)),
                DxfEntity.Arc(Point2D(w - cv, h - cv), cv, 0.0, 90.0, false, Point2D(w, h - cv), Point2D(w - cv, h)),
                DxfEntity.Line(Point2D(w - cv, h), Point2D(cv, h)),
                DxfEntity.Arc(Point2D(cv, h - cv), cv, 90.0, 180.0, false, Point2D(cv, h), Point2D(0.0, h - cv)),
                DxfEntity.Line(Point2D(0.0, h - cv), Point2D(0.0, cv)),
                DxfEntity.Arc(Point2D(cv, cv), cv, 180.0, 270.0, false, Point2D(0.0, cv), Point2D(cv, 0.0))
            )
            cornerTreatment == CornerTreatment.CHAMFER && cv > 0.05 -> listOf(
                DxfEntity.Line(Point2D(cv, 0.0), Point2D(w - cv, 0.0)),
                DxfEntity.Line(Point2D(w - cv, 0.0), Point2D(w, cv)),
                DxfEntity.Line(Point2D(w, cv), Point2D(w, h - cv)),
                DxfEntity.Line(Point2D(w, h - cv), Point2D(w - cv, h)),
                DxfEntity.Line(Point2D(w - cv, h), Point2D(cv, h)),
                DxfEntity.Line(Point2D(cv, h), Point2D(0.0, h - cv)),
                DxfEntity.Line(Point2D(0.0, h - cv), Point2D(0.0, cv)),
                DxfEntity.Line(Point2D(0.0, cv), Point2D(cv, 0.0))
            )
            else -> listOf(
                DxfEntity.Line(Point2D(0.0, 0.0), Point2D(w, 0.0)),
                DxfEntity.Line(Point2D(w, 0.0), Point2D(w, h)),
                DxfEntity.Line(Point2D(w, h), Point2D(0.0, h)),
                DxfEntity.Line(Point2D(0.0, h), Point2D(0.0, 0.0))
            )
        }

        val allHoles = mutableListOf<CustomHole>()
        if (centerHoleD > 0.1) allHoles.add(CustomHole(w / 2.0, h / 2.0, centerHoleD))
        if (cornerHoleD > 0.1) {
            val off = cornerOffset.coerceIn(cornerHoleD / 2.0 + 1.0, minOf(w, h) / 2.0)
            allHoles.add(CustomHole(off, off, cornerHoleD))
            allHoles.add(CustomHole(w - off, off, cornerHoleD))
            allHoles.add(CustomHole(w - off, h - off, cornerHoleD))
            allHoles.add(CustomHole(off, h - off, cornerHoleD))
        }
        allHoles.addAll(customHoles)

        val contours = buildHoleContours(allHoles) + DxfContour(outerEntities, isHole = false)
        val suffix = when {
            cornerTreatment == CornerTreatment.RADIUS && cv > 0.05 -> "_R${cv.toInt()}"
            cornerTreatment == CornerTreatment.CHAMFER && cv > 0.05 -> "_C${cv.toInt()}"
            else -> ""
        }
        return DxfPart("RECT_${w.toInt()}x${h.toInt()}$suffix", contours, w, h, quantity)
    }
    fun createFlange(
        outerD: Double,
        innerD: Double,
        boltCount: Int,
        boltD: Double,
        pcd: Double,
        quantity: Int = 1,
        customHoles: List<CustomHole> = emptyList()
    ): DxfPart {
        val rOut = (outerD / 2.0).coerceAtLeast(2.0)
        val c = Point2D(rOut, rOut)
        val pOut = Point2D(rOut * 2.0, rOut)
        val outerContour = DxfContour(
            entities = listOf(DxfEntity.Arc(c, rOut, 0.0, 360.0, true, pOut, pOut)),
            isHole = false
        )

        val allHoles = mutableListOf<CustomHole>()
        if (innerD > 0.1 && innerD < outerD - 1.0) {
            allHoles.add(CustomHole(rOut, rOut, innerD))
        }
        if (boltCount > 0 && boltD > 0.1 && pcd > 0.1) {
            val rPcd = pcd / 2.0
            for (i in 0 until boltCount) {
                val ang = 2.0 * PI * i / boltCount
                allHoles.add(CustomHole(rOut + rPcd * cos(ang), rOut + rPcd * sin(ang), boltD))
            }
        }
        allHoles.addAll(customHoles)
        val contours = buildHoleContours(allHoles) + outerContour
        return DxfPart("FLANGE_D${outerD.toInt()}", contours, outerD, outerD, quantity)
    }

    fun createGusset(
        cathetX: Double,
        cathetY: Double,
        holeD: Double = 0.0,
        quantity: Int = 1,
        cornerTreatment: CornerTreatment = CornerTreatment.NONE,
        cornerValue: Double = 0.0,
        customHoles: List<CustomHole> = emptyList()
    ): DxfPart {
        val x = cathetX.coerceAtLeast(5.0)
        val y = cathetY.coerceAtLeast(5.0)
        val cv = cornerValue.coerceIn(0.0, minOf(x, y) / 3.0)
        val outerEntities: List<DxfEntity> = when {
            cornerTreatment == CornerTreatment.RADIUS && cv > 0.05 -> listOf(
                DxfEntity.Line(Point2D(cv, 0.0), Point2D(x, 0.0)),
                DxfEntity.Line(Point2D(x, 0.0), Point2D(0.0, y)),
                DxfEntity.Line(Point2D(0.0, y), Point2D(0.0, cv)),
                DxfEntity.Arc(Point2D(cv, cv), cv, 180.0, 270.0, false, Point2D(0.0, cv), Point2D(cv, 0.0))
            )
            cornerTreatment == CornerTreatment.CHAMFER && cv > 0.05 -> listOf(
                DxfEntity.Line(Point2D(cv, 0.0), Point2D(x, 0.0)),
                DxfEntity.Line(Point2D(x, 0.0), Point2D(0.0, y)),
                DxfEntity.Line(Point2D(0.0, y), Point2D(0.0, cv)),
                DxfEntity.Line(Point2D(0.0, cv), Point2D(cv, 0.0))
            )
            else -> listOf(
                DxfEntity.Line(Point2D(0.0, 0.0), Point2D(x, 0.0)),
                DxfEntity.Line(Point2D(x, 0.0), Point2D(0.0, y)),
                DxfEntity.Line(Point2D(0.0, y), Point2D(0.0, 0.0))
            )
        }
        val allHoles = mutableListOf<CustomHole>()
        if (holeD > 0.1) allHoles.add(CustomHole(x * 0.3, y * 0.3, holeD))
        allHoles.addAll(customHoles)
        return DxfPart("GUSSET_${x.toInt()}x${y.toInt()}", buildHoleContours(allHoles) + DxfContour(outerEntities, false), x, y, quantity)
    }

    fun createPolygon(
        sides: Int,
        outerD: Double,
        holeD: Double = 0.0,
        quantity: Int = 1,
        customHoles: List<CustomHole> = emptyList()
    ): DxfPart {
        val n = sides.coerceIn(3, 24)
        val r = (outerD / 2.0).coerceAtLeast(2.0)
        val pts = (0 until n).map { i ->
            val ang = 2.0 * PI * i / n
            Point2D(r + r * cos(ang), r + r * sin(ang))
        }
        val lines = (0 until n).map { i -> DxfEntity.Line(pts[i], pts[(i + 1) % n]) }
        val allHoles = mutableListOf<CustomHole>()
        if (holeD > 0.1) allHoles.add(CustomHole(r, r, holeD))
        allHoles.addAll(customHoles)
        return DxfPart("POLY${n}_D${outerD.toInt()}", buildHoleContours(allHoles) + DxfContour(lines, false), outerD, outerD, quantity)
    }

    fun exportToDxf(part: DxfPart): String {
        val sb = StringBuilder()
        fun f(v: Double) = String.format(Locale.US, "%.4f", v)
        sb.appendLine("0\nSECTION\n2\nENTITIES")
        part.contours.forEach { c ->
            val layer = if (c.isEngraving) "ENGRAVE" else "0"
            c.entities.forEach { e ->
                when (e) {
                    is DxfEntity.Line -> {
                        sb.appendLine("0\nLINE\n8\n$layer\n10\n${f(e.start.x)}\n20\n${f(e.start.y)}\n11\n${f(e.end.x)}\n21\n${f(e.end.y)}")
                    }
                    is DxfEntity.Arc -> {
                        if (e.isFullCircle) {
                            sb.appendLine("0\nCIRCLE\n8\n$layer\n10\n${f(e.center.x)}\n20\n${f(e.center.y)}\n40\n${f(e.radius)}")
                        } else {
                            sb.appendLine("0\nARC\n8\n$layer\n10\n${f(e.center.x)}\n20\n${f(e.center.y)}\n40\n${f(e.radius)}\n50\n${f(e.startAngleDeg)}\n51\n${f(e.endAngleDeg)}")
                        }
                    }
                }
            }
        }
        sb.appendLine("0\nENDSEC\n0\nEOF")
        return sb.toString()
    }
}
