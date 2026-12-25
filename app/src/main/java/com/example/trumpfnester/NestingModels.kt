package com.example.trumpfnester

// === БЛОК 1: ГЕОМЕТРИЧЕСКИЕ ПРИМИТИВЫ, МОДЕЛИ ДЕТАЛЕЙ И ПЕРЕЧИСЛЕНИЯ РЕЖИМОВ ===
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
    val isEngraving: Boolean = false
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
    val isGridCut: Boolean = false
)

data class NestResult(
    val placedParts: List<PlacedPart>,
    val placedCount: Int,
    val unplacedCount: Int
)

enum class MetalType(
    val displayName: String,
    val materialCode: String,
    val isoGroup: String,
    val density: Double
) {
    BLACK_STEEL("Черная сталь (St37)", "St37", "1.0038", 7.85),
    STAINLESS("Нержавейка (1.4301)", "1.4301", "1.4301", 7.90)
}

enum class PierceMode(val label: String, val code: Int) {
    NORMAL("Обычный (10)", 10),
    SOFT("Мягкий (20)", 20),
    EDGE("С края (0)", 0)
}

enum class TransitionMode(val label: String, val code: Int, val comment: String) {
    LIFT_HEAD("С подъемом (3)", 3, "SprintLine_ENDE"),
    FLY_LINE("На лету FlyLine (4)", 4, "FlyLine_ENDE")
}

enum class SheetLoadType(val label: String, val code: Int) {
    AUTO_FULL("Авто (6)", 6),
    MANUAL("Вручную (1)", 1),
    VACUUM_WIDE("Широкий (5)", 5)
}

enum class MarkingMode(val label: String, val speedCode: Int, val comment: String) {
    ENGRAVING("Гравировка", 500, "KENNZ_SprintLine"),
    CENTER_PUNCH("Кернение", 600, "KORN_SprintLine")
}

enum class NestAlignment(val label: String) {
    BOTTOM_LEFT("Снизу-влево (станок)"),
    BOTTOM_RIGHT("Снизу-вправо"),
    TOP_LEFT("Сверху-влево"),
    TOP_RIGHT("Сверху-вправо")
}

enum class NestOrientation(val label: String) {
    AUTO("Авто (экономия)"),
    ALONG_X("Вдоль листа (0°)"),
    ACROSS_Y("Поперёк листа (90°)")
}

enum class MicrojointPlacement(val label: String) {
    END_OF_CUT("В конце реза"),
    END_AND_OPPOSITE("В конце и в противоположном углу")
}

// === БЛОК 2: КОНФИГУРАЦИЯ ЛИСТА И ТЕХНОЛОГИЧЕСКИЕ ТАБЛИЦЫ TRUMPF ===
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
    val microjointWidthMm: Double = 0.40,
    val microjointPlacement: MicrojointPlacement = MicrojointPlacement.END_OF_CUT,
    val prePierceAll: Boolean = true,
    val sheetMeasure: Boolean = false,
    val autoLoadSheet: Boolean = true,
    val loadType: SheetLoadType = SheetLoadType.AUTO_FULL,
    val autoRotateForEconomy: Boolean = true,
    val nestInScrapWindows: Boolean = true,
    val markingMode: MarkingMode = MarkingMode.ENGRAVING,
    val nestAlignment: NestAlignment = NestAlignment.BOTTOM_LEFT,
    val nestOrientation: NestOrientation = NestOrientation.AUTO
) {
    fun getEffectiveTechThickness(): Double {
        if (thickness <= 0.85) return 1.0
        if (metalType == MetalType.STAINLESS && thickness in 1.15..1.25) return 1.3
        return thickness
    }

    fun getSheetHeaderThickness(): Double {
        if (thickness <= 0.85) return 0.8
        if (metalType == MetalType.STAINLESS && thickness in 1.15..1.25) return 1.2
        return thickness
    }

    fun getTrumpfTechTable(): String {
        val eff = getEffectiveTechThickness()
        val tenths = kotlin.math.round(eff * 10.0).toInt().toString().padStart(2, '0')
        return when (metalType) {
            MetalType.BLACK_STEEL -> "ST0${tenths}MD0-O2S0-30-2"
            MetalType.STAINLESS -> "SS0${tenths}MD0-N2S0-30-2"
        }
    }

    fun getKerfWidthMm(): Double {
        val t = thickness
        return when (metalType) {
            MetalType.BLACK_STEEL -> when {
                t <= 0.85 -> 0.16
                t <= 1.05 -> 0.18
                t <= 1.55 -> 0.20
                t <= 2.05 -> 0.22
                t <= 3.05 -> 0.25
                t <= 4.05 -> 0.28
                t <= 5.05 -> 0.30
                t <= 6.05 -> 0.32
                t <= 8.05 -> 0.36
                t <= 10.05 -> 0.40
                t <= 12.75 -> 0.45
                t <= 16.05 -> 0.50
                else -> 0.55
            }
            MetalType.STAINLESS -> when {
                t <= 0.85 -> 0.16
                t <= 1.05 -> 0.18
                t <= 1.35 -> 0.20
                t <= 1.55 -> 0.22
                t <= 2.05 -> 0.24
                t <= 3.05 -> 0.28
                t <= 4.05 -> 0.32
                t <= 5.05 -> 0.35
                t <= 6.05 -> 0.38
                t <= 8.05 -> 0.42
                t <= 10.05 -> 0.46
                else -> 0.50
            }
        }
    }
}
