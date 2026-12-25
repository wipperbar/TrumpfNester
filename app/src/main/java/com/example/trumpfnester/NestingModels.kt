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

// === END БЛОК 1 ===

// === БЛОК 2: ПАРАМЕТРЫ РАСКРОЯ, ТЕХНОЛОГИЧЕСКИЕ РЕЖИМЫ TRUMPF И ПЕРЕЧИСЛЕНИЯ ===
enum class MetalType(val displayName: String, val densityKgM3: Double, val isoGroup: String) {
    BLACK_STEEL("Чёрная сталь (St37 / 1.0038)", 7850.0, "ST"),
    STAINLESS("Нержавейка (1.4301 / AISI 304)", 7900.0, "SS")
}

enum class NestAlignment(val label: String) {
    BOTTOM_LEFT("От нуля станка (низ-лево)"),
    BOTTOM_RIGHT("Снизу справа"),
    TOP_LEFT("Сверху слева"),
    TOP_RIGHT("Сверху справа")
}

enum class NestOrientation(val label: String) {
    AUTO("Авто (оптимально)"),
    ALONG_X("Вдоль листа (по X)"),
    ACROSS_Y("Поперёк листа (по Y)")
}

enum class ContourCutDirection(val label: String) {
    AUTO("Авто (стандарт TRUMPF)"),
    CLOCKWISE("По часовой стрелке"),
    COUNTER_CLOCKWISE("Против часовой стрелки")
}

enum class PartCutSequenceMode(val label: String) {
    SNAKE_Y("Змейкой по оси Y (от нуля вверх)"),
    SNAKE_X("Змейкой по оси X (от нуля вбок)"),
    ROWS_FROM_ZERO_Y("Строго рядами от нуля по Y"),
    ROWS_FROM_ZERO_X("Строго рядами от нуля по X")
}

enum class PierceMode(val code: Int, val label: String) {
    NORMAL(10, "Обычная (10)"),
    FAST_FLY(11, "Быстрая влёт (11)"),
    SOFT_PULSE(12, "Мягкая / импульс (12)")
}

enum class TransitionMode(val code: Int, val label: String, val comment: String) {
    LIFT_HEAD(3, "С подъёмом головки Z (3)", "LIFT_HEAD"),
    FLY_LINE(4, "На лету FlyLine (4)", "FlyLine_ENDE"),
    NO_LIFT(0, "Без подъёма (0)", "NO_LIFT")
}

enum class SheetLoadType(val code: Int, val label: String) {
    AUTO_FULL(2, "Автоматически LoadMaster (2)"),
    MANUAL_TABLE(0, "Ручная укладка на стол (0)"),
    PALLET_CHANGE(1, "Смена паллеты (1)")
}

enum class MarkingMode(val label: String, val speedCode: Int, val comment: String) {
    ENGRAVING("Гравировка лучом (SprintLine)", 400, "KENNZ_SprintLine"),
    CENTER_PUNCH("Кернение точками (Korn)", 100, "KORN")
}

enum class MicrojointPlacement(val label: String) {
    END_OF_CUT("В конце реза"),
    END_AND_OPPOSITE("В конце + в противоположном углу")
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
    val nestOrientation: NestOrientation = NestOrientation.AUTO,
    val contourDirection: ContourCutDirection = ContourCutDirection.AUTO,
    val cutSequenceMode: PartCutSequenceMode = PartCutSequenceMode.SNAKE_Y
) {
    fun getTrumpfTechTable(): String {
        val prefix = if (metalType == MetalType.BLACK_STEEL) "ST" else "SS"
        val gas = if (metalType == MetalType.BLACK_STEEL) "O2" else "N2"
        val tCode = when {
            thickness <= 1.0 -> "010"
            thickness <= 1.3 -> "013"
            thickness <= 1.5 -> "015"
            thickness <= 2.0 -> "020"
            thickness <= 2.5 -> "025"
            thickness <= 3.0 -> "030"
            thickness <= 4.0 -> "040"
            thickness <= 5.0 -> "050"
            thickness <= 6.0 -> "060"
            thickness <= 8.0 -> "080"
            thickness <= 10.0 -> "100"
            thickness <= 12.0 -> "120"
            thickness <= 15.0 -> "150"
            thickness <= 16.0 -> "160"
            else -> "200"
        }
        return "${prefix}${tCode}MD0-${gas}S0-30-2"
    }

    fun getKerfWidthMm(): Double = when {
        thickness <= 1.5 -> 0.16
        thickness <= 3.0 -> 0.20
        thickness <= 6.0 -> 0.28
        thickness <= 10.0 -> 0.35
        else -> 0.45
    }
}
// === END БЛОК 2 ===

