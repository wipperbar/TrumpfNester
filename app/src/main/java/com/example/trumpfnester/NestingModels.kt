package com.example.trumpfnester

import java.util.Locale
import kotlin.math.roundToInt

data class Point2D(val x: Double, val y: Double)

sealed class DxfEntity {
    abstract val start: Point2D
    abstract val end: Point2D

    data class Line(
        override val start: Point2D,
        override val end: Point2D
    ) : DxfEntity()

    data class Arc(
        val center: Point2D,
        val radius: Double,
        val startAngleDeg: Double,
        val endAngleDeg: Double,
        val isFullCircle: Boolean = false,
        override val start: Point2D,
        override val end: Point2D
    ) : DxfEntity()
}

data class DxfContour(
    val entities: List<DxfEntity>,
    val isHole: Boolean = false
)

data class DxfPart(
    val name: String,
    val contours: List<DxfContour>,
    val width: Double,
    val height: Double,
    val quantity: Int = 1
)

data class PlacedPart(
    val part: DxfPart,
    val x: Double,
    val y: Double,
    val rotationAngle: Double = 0.0,
    val mirrorX: Boolean = false,
    val mirrorY: Boolean = false
)

enum class MetalType(
    val displayName: String,
    val prefix: String,
    val gas: String,
    val materialCode: String
) {
    BLACK_STEEL("Черный St37 (Кислород O2)", "ST", "O2", "St37"),
    STAINLESS("Нержавейка 1.4301 (Азот N2)", "SS", "N2", "1.4301")
}

enum class PierceMode(val code: Int, val label: String) {
    NORMAL(10, "Обычный (10)"),
    SOFT(20, "Мягкий (20)"),
    EDGE_START(0, "Без прожига (0)")
}

enum class TransitionMode(val code: Int, val comment: String, val label: String) {
    LIFT_HEAD(3, "SprintLine_ENDE", "Подъем (OFF 3)"),
    FLY_LINE(4, "FlyLine_ENDE", "FlyLine (OFF 4)")
}

data class SheetConfig(
    val sheetWidth: Double = 2500.0,
    val sheetHeight: Double = 1250.0,
    val thickness: Double = 2.0,
    val metalType: MetalType = MetalType.BLACK_STEEL,
    val edgeMargin: Double = 10.0,
    val partSpacing: Double = 5.0,
    val kerfCorrection: Boolean = false,
    val filmEvaporation: Boolean = false,
    val pierceMode: PierceMode = PierceMode.NORMAL,
    val sprintLineCut: Boolean = false,
    val outerLeadInLength: Double = 3.0,
    val holeLeadInLength: Double = 2.0,
    val arcLeadIn: Boolean = false,
    val transitionMode: TransitionMode = TransitionMode.LIFT_HEAD,
    val posLevel: Double = 40.0,
    val useMicrojoints: Boolean = true,
    val prePierceAll: Boolean = true,
    val sheetMeasure: Boolean = true,
    val autoLoadSheet: Boolean = true
) {
    fun getTrumpfTechTable(): String {
        val thickTenths = (thickness * 10.0).roundToInt()
        val thickFormatted = String.format(Locale.US, "%03d", thickTenths)
        return "${metalType.prefix}${thickFormatted}MD0-${metalType.gas}S0-30-2"
    }
}
