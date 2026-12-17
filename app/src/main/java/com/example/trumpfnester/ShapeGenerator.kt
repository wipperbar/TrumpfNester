package com.example.trumpfnester

import java.util.Locale
import kotlin.math.*

enum class ParametricShapeType(val label: String) {
    RECTANGLE("Прямоугольник"),
    FLANGE("Круг / Фланец"),
    GUSSET("Косынка"),
    POLYGON("Многоугольник")
}

object ShapeGenerator {

    fun createRectangle(
        width: Double,
        height: Double,
        cornerHoleDia: Double = 0.0,
        cornerHoleOffset: Double = 15.0,
        centerHoleDia: Double = 0.0,
        quantity: Int = 1
    ): DxfPart {
        val contours = mutableListOf<DxfContour>()

        if (centerHoleDia > 0.0 && centerHoleDia < minOf(width, height)) {
            contours.add(makeCircleContour(width / 2.0, height / 2.0, centerHoleDia / 2.0, isHole = true))
        }

        if (cornerHoleDia > 0.0 && width > 2 * cornerHoleOffset && height > 2 * cornerHoleOffset) {
            val r = cornerHoleDia / 2.0
            val pts = listOf(
                Point2D(cornerHoleOffset, cornerHoleOffset),
                Point2D(width - cornerHoleOffset, cornerHoleOffset),
                Point2D(width - cornerHoleOffset, height - cornerHoleOffset),
                Point2D(cornerHoleOffset, height - cornerHoleOffset)
            )
            pts.forEach { p -> contours.add(makeCircleContour(p.x, p.y, r, isHole = true)) }
        }

        val p1 = Point2D(0.0, 0.0)
        val p2 = Point2D(width, 0.0)
        val p3 = Point2D(width, height)
        val p4 = Point2D(0.0, height)
        contours.add(
            DxfContour(
                entities = listOf(
                    DxfEntity.Line(p1, p2),
                    DxfEntity.Line(p2, p3),
                    DxfEntity.Line(p3, p4),
                    DxfEntity.Line(p4, p1)
                ),
                isHole = false
            )
        )

        val name = "RECT_${width.toInt()}x${height.toInt()}"
        return DxfPart(name, contours, width, height, quantity)
    }

    fun createFlange(
        outerDia: Double,
        innerDia: Double = 0.0,
        boltCount: Int = 0,
        boltDia: Double = 0.0,
        pcdDia: Double = 0.0,
        quantity: Int = 1
    ): DxfPart {
        val rOut = outerDia / 2.0
        val contours = mutableListOf<DxfContour>()

        if (innerDia > 0.0 && innerDia < outerDia) {
            contours.add(makeCircleContour(rOut, rOut, innerDia / 2.0, isHole = true))
        }

        if (boltCount > 0 && boltDia > 0.0 && pcdDia > 0.0 && pcdDia < outerDia) {
            val rPcd = pcdDia / 2.0
            val rBolt = boltDia / 2.0
            for (i in 0 until boltCount) {
                val angle = 2.0 * PI * i / boltCount
                val bx = rOut + rPcd * cos(angle)
                val by = rOut + rPcd * sin(angle)
                contours.add(makeCircleContour(bx, by, rBolt, isHole = true))
            }
        }

        contours.add(makeCircleContour(rOut, rOut, rOut, isHole = false))
        val name = if (innerDia > 0.0) "FLANGE_${outerDia.toInt()}_${innerDia.toInt()}" else "DISK_${outerDia.toInt()}"
        return DxfPart(name, contours, outerDia, outerDia, quantity)
    }

    fun createGusset(
        width: Double,
        height: Double,
        holeDia: Double = 0.0,
        quantity: Int = 1
    ): DxfPart {
        val contours = mutableListOf<DxfContour>()
        if (holeDia > 0.0) {
            contours.add(makeCircleContour(width / 3.0, height / 3.0, holeDia / 2.0, isHole = true))
        }

        val p1 = Point2D(0.0, 0.0)
        val p2 = Point2D(width, 0.0)
        val p3 = Point2D(0.0, height)
        contours.add(
            DxfContour(
                entities = listOf(
                    DxfEntity.Line(p1, p2),
                    DxfEntity.Line(p2, p3),
                    DxfEntity.Line(p3, p1)
                ),
                isHole = false
            )
        )
        return DxfPart("KOSYNKA_${width.toInt()}x${height.toInt()}", contours, width, height, quantity)
    }

    fun createPolygon(
        sides: Int,
        outerDia: Double,
        centerHoleDia: Double = 0.0,
        quantity: Int = 1
    ): DxfPart {
        val n = sides.coerceIn(3, 64)
        val r = outerDia / 2.0
        val rawPts = (0 until n).map { i ->
            val ang = 2.0 * PI * i / n - PI / 2.0
            Point2D(r * cos(ang), r * sin(ang))
        }

        val minX = rawPts.minOf { it.x }
        val minY = rawPts.minOf { it.y }
        val maxX = rawPts.maxOf { it.x }
        val maxY = rawPts.maxOf { it.y }

        val pts = rawPts.map { Point2D(it.x - minX, it.y - minY) }
        val contours = mutableListOf<DxfContour>()

        if (centerHoleDia > 0.0 && centerHoleDia < outerDia * 0.8) {
            contours.add(makeCircleContour(-minX, -minY, centerHoleDia / 2.0, isHole = true))
        }

        val lines = (0 until n).map { i ->
            DxfEntity.Line(pts[i], pts[(i + 1) % n])
        }
        contours.add(DxfContour(lines, isHole = false))

        return DxfPart("POLY${n}_D${outerDia.toInt()}", contours, maxX - minX, maxY - minY, quantity)
    }
    private fun makeCircleContour(cx: Double, cy: Double, r: Double, isHole: Boolean): DxfContour {
        val startPt = Point2D(cx + r, cy)
        return DxfContour(
            entities = listOf(
                DxfEntity.Arc(
                    center = Point2D(cx, cy),
                    radius = r,
                    startAngleDeg = 0.0,
                    endAngleDeg = 360.0,
                    isFullCircle = true,
                    start = startPt,
                    end = startPt
                )
            ),
            isHole = isHole
        )
    }

    fun exportToDxf(part: DxfPart): String {
        val sb = StringBuilder()
        fun f(v: Double) = String.format(Locale.US, "%.4f", v)

        sb.appendLine("0")
        sb.appendLine("SECTION")
        sb.appendLine("2")
        sb.appendLine("ENTITIES")

        part.contours.forEach { contour ->
            contour.entities.forEach { entity ->
                when (entity) {
                    is DxfEntity.Line -> {
                        sb.appendLine("0")
                        sb.appendLine("LINE")
                        sb.appendLine("8")
                        sb.appendLine("0")
                        sb.appendLine("10")
                        sb.appendLine(f(entity.start.x))
                        sb.appendLine("20")
                        sb.appendLine(f(entity.start.y))
                        sb.appendLine("11")
                        sb.appendLine(f(entity.end.x))
                        sb.appendLine("21")
                        sb.appendLine(f(entity.end.y))
                    }
                    is DxfEntity.Arc -> {
                        if (entity.isFullCircle) {
                            sb.appendLine("0")
                            sb.appendLine("CIRCLE")
                            sb.appendLine("8")
                            sb.appendLine("0")
                            sb.appendLine("10")
                            sb.appendLine(f(entity.center.x))
                            sb.appendLine("20")
                            sb.appendLine(f(entity.center.y))
                            sb.appendLine("40")
                            sb.appendLine(f(entity.radius))
                        }
                    }
                }
            }
        }

        sb.appendLine("0")
        sb.appendLine("ENDSEC")
        sb.appendLine("0")
        sb.appendLine("EOF")
        return sb.toString()
    }
}
