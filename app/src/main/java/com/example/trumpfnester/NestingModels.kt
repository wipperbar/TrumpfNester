package com.example.trumpfnester

import java.util.Locale
import kotlin.math.abs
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
    val isHole: Boolean = false,
    val isEngraving: Boolean = false // true = гравировка/маркировка (жёлтый цвет), false = резка (зелёный цвет)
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
    val mirrorY: Boolean = false,
    val isGridCut: Boolean = false // true = рез разделения решётки/отхода
)

enum class MetalType(
    val displayName: String,
    val prefix: String,
    val gas: String,
    val materialCode: String,
    val isoGroup: String,
    val density: Double
) {
    BLACK_STEEL("Черный St37 (Кислород O2)", "ST", "O2", "St37", "1.0038", 7.85),
    STAINLESS("Нержавейка 1.4301 (Азот N2)", "SS", "N2", "1.4301", "1.4301", 7.90)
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

enum class SheetLoadType(val code: Int, val label: String) {
    MANUAL(1, "Ручная / Стандарт (1)"),
    VACUUM_WIDE(5, "Вакуум обмер 150x50 (5)"),
    AUTO_FULL(6, "Авто + присоски/магнит (6)")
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
    val autoLoadSheet: Boolean = true,
    val loadType: SheetLoadType = SheetLoadType.AUTO_FULL,
    val autoRotateForEconomy: Boolean = true,
    val nestInScrapWindows: Boolean = true
) {
    // Эффективная толщина для таблицы резки: 0.8 -> 1.0, 1.2 (нерж.) -> 1.3
    fun getEffectiveTechThickness(): Double {
        if (abs(thickness - 0.8) < 0.05) return 1.0
        if (metalType == MetalType.STAINLESS && abs(thickness - 1.2) < 0.05) return 1.3
        return thickness
    }

    // Толщина для заголовка BEGIN_SHEET_TECH
    fun getSheetHeaderThickness(): Double {
        if (abs(thickness - 0.8) < 0.05) return 1.0
        if (metalType == MetalType.STAINLESS && abs(thickness - 1.2) < 0.05) return 1.3
        return thickness
    }

    fun getTrumpfTechTable(): String {
        val effThick = getEffectiveTechThickness()
        val thickTenths = (effThick * 10.0).roundToInt()
        val thickFormatted = String.format(Locale.US, "%03d", thickTenths)
        val suffix = if (metalType == MetalType.BLACK_STEEL && effThick <= 1.0) "O2SF" else "${metalType.gas}S0"
        return "${metalType.prefix}${thickFormatted}MD0-$suffix-30-2"
    }

    // Точная ширина реза (мм) по заданным пользователем таблицам для нержавейки и черной стали
    fun getKerfWidthMm(): Double {
        val t = thickness
        return when (metalType) {
            MetalType.STAINLESS -> when {
                t <= 1.05 -> 0.280
                t <= 1.25 -> 0.310
                t <= 1.35 -> 0.280
                t <= 1.55 -> 0.280
                t <= 2.10 -> 0.280
                t <= 2.60 -> 0.300
                t <= 3.10 -> 0.310
                t <= 4.10 -> 0.260
                t <= 5.10 -> 0.280
                t <= 6.10 -> 0.300
                t <= 8.10 -> 0.340
                t <= 10.10 -> 0.380
                else -> 0.380
            }
            MetalType.BLACK_STEEL -> when {
                t <= 1.05 -> 0.270
                t <= 1.35 -> 0.270
                t <= 1.55 -> 0.270
                t <= 2.10 -> 0.270
                t <= 2.60 -> 0.260
                t <= 3.10 -> 0.250
                t <= 4.10 -> 0.340
                t <= 5.10 -> 0.250
                t <= 6.10 -> 0.430
                t <= 8.10 -> 0.400
                t <= 10.10 -> 0.400
                t <= 12.10 -> 0.440
                t <= 16.10 -> 0.440
                else -> 0.440
            }
        }
    }
}
