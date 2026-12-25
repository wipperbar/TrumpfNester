package com.example.trumpfnester

import android.graphics.Paint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.dp
import kotlin.math.*

// === БЛОК 1: ТОЧНЫЙ РАСЧЁТ ГАБАРИТОВ ДЕТАЛИ С УЧЁТОМ ПОВОРОТА И ЗЕРКАЛА ===
fun getPartBoundsMm(placed: PlacedPart): DoubleArray {
    val rad = Math.toRadians(placed.rotationAngle)
    val cosA = cos(rad)
    val sinA = sin(rad)
    val mx = if (placed.mirrorX) -1.0 else 1.0
    val my = if (placed.mirrorY) -1.0 else 1.0
    var minX = Double.POSITIVE_INFINITY
    var minY = Double.POSITIVE_INFINITY
    var maxX = Double.NEGATIVE_INFINITY
    var maxY = Double.NEGATIVE_INFINITY

    fun addPt(lx: Double, ly: Double) {
        val sx = lx * mx
        val sy = ly * my
        val wx = placed.x + (sx * cosA - sy * sinA)
        val wy = placed.y + (sx * sinA + sy * cosA)
        if (wx < minX) minX = wx
        if (wy < minY) minY = wy
        if (wx > maxX) maxX = wx
        if (wy > maxY) maxY = wy
    }

    var hasGeo = false
    placed.part.contours.forEach { c ->
        c.entities.forEach { e ->
            hasGeo = true
            when (e) {
                is DxfEntity.Line -> {
                    addPt(e.start.x, e.start.y)
                    addPt(e.end.x, e.end.y)
                }
                is DxfEntity.Arc -> {
                    if (e.isFullCircle) {
                        for (k in 0 until 16) {
                            val a = 2.0 * Math.PI * k / 16.0
                            addPt(e.center.x + e.radius * cos(a), e.center.y + e.radius * sin(a))
                        }
                    } else {
                        val sweep = ((e.endAngleDeg - e.startAngleDeg + 360.0) % 360.0)
                        for (k in 0..12) {
                            val a = Math.toRadians(e.startAngleDeg + sweep * k / 12.0)
                            addPt(e.center.x + e.radius * cos(a), e.center.y + e.radius * sin(a))
                        }
                    }
                }
            }
        }
    }

    if (!hasGeo) {
        addPt(0.0, 0.0)
        addPt(placed.part.width, 0.0)
        addPt(placed.part.width, placed.part.height)
        addPt(0.0, placed.part.height)
    }
    return doubleArrayOf(minX, minY, maxX, maxY)
}
// === END БЛОК 1 ===

// === БЛОК 2: ПРОВЕРКА КОЛЛИЗИЙ, ШТРИХОВКА И ПЕРЕВОД КОНТУРА В ГРАВИРОВКУ ===
private fun hasCollisionOrUnder1Mm(parts: List<PlacedPart>, movingIndices: Set<Int>): Boolean {
    val minClearance = 1.0
    for (mIdx in movingIndices) {
        val mp = parts.getOrNull(mIdx) ?: continue
        if (mp.isGridCut) continue
        val mb = getPartBoundsMm(mp)
        for (oIdx in parts.indices) {
            if (oIdx in movingIndices) continue
            val op = parts[oIdx]
            if (op.isGridCut) continue
            val ob = getPartBoundsMm(op)
            if (mb[2] + minClearance > ob[0] && ob[2] + minClearance > mb[0] &&
                mb[3] + minClearance > ob[1] && ob[3] + minClearance > mb[1]
            ) {
                return true
            }
        }
    }
    return false
}

private fun worldToLocalPt(placed: PlacedPart, wx: Double, wy: Double): Point2D {
    val dx = wx - placed.x
    val dy = wy - placed.y
    val rad = Math.toRadians(-placed.rotationAngle)
    val rx = dx * cos(rad) - dy * sin(rad)
    val ry = dx * sin(rad) + dy * cos(rad)
    val lx = if (placed.mirrorX) -rx else rx
    val ly = if (placed.mirrorY) -ry else ry
    return Point2D(lx, ly)
}

private fun distToContourMm(c: DxfContour, pt: Point2D): Double {
    var best = Double.POSITIVE_INFINITY
    c.entities.forEach { e ->
        when (e) {
            is DxfEntity.Line -> {
                val dx = e.end.x - e.start.x; val dy = e.end.y - e.start.y
                val l2 = dx * dx + dy * dy
                val d = if (l2 < 1e-9) hypot(pt.x - e.start.x, pt.y - e.start.y)
                else {
                    val t = (((pt.x - e.start.x) * dx + (pt.y - e.start.y) * dy) / l2).coerceIn(0.0, 1.0)
                    hypot(pt.x - (e.start.x + t * dx), pt.y - (e.start.y + t * dy))
                }
                if (d < best) best = d
            }
            is DxfEntity.Arc -> {
                val d = abs(hypot(pt.x - e.center.x, pt.y - e.center.y) - e.radius)
                if (d < best) best = d
            }
        }
    }
    return best
}

fun toggleContourEngravingAtPoint(placed: PlacedPart, wx: Double, wy: Double): PlacedPart {
    if (placed.part.contours.isEmpty()) return placed
    val loc = worldToLocalPt(placed, wx, wy)
    var bestIdx = -1
    var bestDist = Double.POSITIVE_INFINITY
    placed.part.contours.forEachIndexed { idx, c ->
        val d = distToContourMm(c, loc)
        if (d < bestDist) { bestDist = d; bestIdx = idx }
    }
    if (bestIdx !in placed.part.contours.indices) return placed
    val updated = placed.part.contours.mapIndexed { idx, c ->
        if (idx == bestIdx) c.copy(isEngraving = !c.isEngraving) else c
    }
    return placed.copy(part = placed.part.copy(contours = updated))
}

fun toggleHatchAtPoint(placed: PlacedPart, wx: Double, wy: Double, stepMm: Double = 0.5): PlacedPart {
    val loc = worldToLocalPt(placed, wx, wy)
    val existingHatchIdx = placed.part.contours.indexOfFirst { c ->
        c.isEngraving && c.entities.size >= 4 && distToContourMm(c, loc) < 8.0
    }
    if (existingHatchIdx != -1) {
        val cleaned = placed.part.contours.filterIndexed { i, _ -> i != existingHatchIdx }
        return placed.copy(part = placed.part.copy(contours = cleaned))
    }
    val target = placed.part.contours.filter { !it.isEngraving }
        .minByOrNull { distToContourMm(it, loc) } ?: return placed
    var minX = Double.POSITIVE_INFINITY; var minY = Double.POSITIVE_INFINITY
    var maxX = Double.NEGATIVE_INFINITY; var maxY = Double.NEGATIVE_INFINITY
    target.entities.forEach { e ->
        minX = minOf(minX, e.start.x, e.end.x); minY = minOf(minY, e.start.y, e.end.y)
        maxX = maxOf(maxX, e.start.x, e.end.x); maxY = maxOf(maxY, e.start.y, e.end.y)
    }
    if (!minX.isFinite() || maxX - minX < 0.5 || maxY - minY < 0.5) return placed
    val lines = mutableListOf<DxfEntity.Line>()
    var y = minY + stepMm
    while (y < maxY - 0.1) {
        lines.add(DxfEntity.Line(Point2D(minX + 0.2, y), Point2D(maxX - 0.2, y)))
        y += stepMm
    }
    if (lines.isEmpty()) return placed
    val hatchContour = DxfContour(entities = lines, isHole = false, isEngraving = true)
    return placed.copy(part = placed.part.copy(contours = placed.part.contours + hatchContour))
}
// === END БЛОК 2 ===


// === БЛОК 3: ПАНЕЛЬ УПРАВЛЕНИЯ ВЫДЕЛЕННОЙ ДЕТАЛЬЮ, ПОРЯДКОМ РЕЗКИ ИЛИ РЯДОМ ===
@Composable
fun SelectedPartControls(
    placedParts: List<PlacedPart>,
    selectedIndices: Set<Int>,
    onPlacedPartsChange: (List<PlacedPart>) -> Unit,
    onSelectedIndicesChange: (Set<Int>) -> Unit,
    onToggleMirror: (Int, Boolean) -> Unit,
    onDuplicateSelected: () -> Unit,
    onMoveCutOrder: (Int, Int) -> Unit,
    onOpenSnapDialog: () -> Unit,
    onRequestDeletePart: (Int) -> Unit
) {
    val validSel = selectedIndices.filter { it in placedParts.indices }
    if (validSel.isEmpty()) return

    if (validSel.size == 1) {
        val selIdx = validSel.first()
        val sel = placedParts[selIdx]
        var customAngleText by remember(selIdx, sel.rotationAngle) {
            mutableStateOf(String.format(Locale.US, "%.0f", sel.rotationAngle))
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF334155)),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "#%d %s (X:%.1f, Y:%.1f | %.0f°)",
                            selIdx + 1, sel.part.name, sel.x, sel.y, sel.rotationAngle
                        ),
                        color = Color(0xFFF8FAFC),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { onSelectedIndicesChange(emptySet()) },
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) { Text("Снять выбор", color = Color(0xFF38BDF8), style = MaterialTheme.typography.labelSmall) }
                }

                // Ряд 1: Ручной порядок резки детали в программе станка
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Очередь резки: #${selIdx + 1} из ${placedParts.size}",
                        color = Color(0xFF94A3B8),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = { onMoveCutOrder(selIdx, -1) },
                        enabled = selIdx > 0,
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("▲ Раньше", style = MaterialTheme.typography.labelSmall) }
                    FilledTonalButton(
                        onClick = { onMoveCutOrder(selIdx, 1) },
                        enabled = selIdx < placedParts.lastIndex,
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("▼ Позже", style = MaterialTheme.typography.labelSmall) }
                }

                // Ряд 2: Угол поворота и умное копирование на ближайшее пустое место
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = customAngleText,
                        onValueChange = { txt ->
                            customAngleText = txt
                            val parsed = txt.replace(',', '.').trim().toDoubleOrNull()
                            if (parsed != null) {
                                val deg = parsed % 360.0
                                onPlacedPartsChange(placedParts.toMutableList().apply { this[selIdx] = sel.copy(rotationAngle = deg) })
                            }
                        },
                        label = { Text("Угол (°)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = {
                            val nextDeg = (sel.rotationAngle + 45.0) % 360.0
                            onPlacedPartsChange(placedParts.toMutableList().apply { this[selIdx] = sel.copy(rotationAngle = nextDeg) })
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("+45°") }
                    FilledTonalButton(
                        onClick = {
                            val nextDeg = (sel.rotationAngle + 90.0) % 360.0
                            onPlacedPartsChange(placedParts.toMutableList().apply { this[selIdx] = sel.copy(rotationAngle = nextDeg) })
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("+90°") }
                    FilledTonalButton(
                        onClick = onDuplicateSelected,
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("Копия", maxLines = 1) }
                }

                // Ряд 3: Зеркало X/Y, Магнит и Удаление
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = sel.mirrorX,
                        onClick = { onToggleMirror(selIdx, true) },
                        label = { Text("Зерк. X", maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = sel.mirrorY,
                        onClick = { onToggleMirror(selIdx, false) },
                        label = { Text("Зерк. Y", maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = onOpenSnapDialog,
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) { Text("Магнит", maxLines = 1, style = MaterialTheme.typography.labelSmall) }
                    Button(
                        onClick = { onRequestDeletePart(selIdx) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("Удалить", maxLines = 1, style = MaterialTheme.typography.labelSmall) }
                }
            }
        }
    } else {
        Card(
            modifier = Modifier.fillMaxWidth(),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF334155)),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Выделено: ${validSel.size} шт.", color = Color(0xFFF8FAFC), style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = { onSelectedIndicesChange(emptySet()) }) { Text("Снять", color = Color(0xFF38BDF8)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = onDuplicateSelected,
                        modifier = Modifier.weight(1f)
                    ) { Text("Дублировать ряд", maxLines = 1) }
                    FilledTonalButton(
                        onClick = onOpenSnapDialog,
                        modifier = Modifier.weight(1f)
                    ) { Text("Магнит (мм)", maxLines = 1) }
                    Button(
                        onClick = {
                            val toRemove = validSel.toSet()
                            onPlacedPartsChange(placedParts.filterIndexed { i, _ -> i !in toRemove })
                            onSelectedIndicesChange(emptySet())
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) { Text("Удалить", maxLines = 1) }
                }
            }
        }
    }
}


// === БЛОК 4: ВСПОМОГАТЕЛЬНАЯ ПРОВЕРКА НАЕЗДА ДЕТАЛЕЙ ПРИ ПЕРЕТАСКИВАНИИ ===
private fun hasCollisionOrUnder1Mm(list: List<PlacedPart>, movingSet: Set<Int>): Boolean {
    for (i in movingSet) {
        if (i !in list.indices || list[i].isGridCut) continue
        val b1 = getPartBoundsMm(list[i])
        for (j in list.indices) {
            if (j in movingSet || list[j].isGridCut) continue
            val b2 = getPartBoundsMm(list[j])
            if (b1[0] < b2[2] + 1.0 && b1[2] > b2[0] - 1.0 &&
                b1[1] < b2[3] + 1.0 && b1[3] > b2[1] - 1.0
            ) {
                return true
            }
        }
    }
    return false
}
// === БЛОК 5: ХОЛСТ ЛИСТА РАСКРОЯ И ЛОКАЛЬНОЕ СОСТОЯНИЕ ЖЕСТОВ ===
@Composable
fun NestCanvasBox(
    modifier: Modifier,
    showExpandButton: Boolean,
    sW: Float,
    sH: Float,
    currentCfg: SheetConfig,
    placedParts: List<PlacedPart>,
    onPlacedPartsChange: (List<PlacedPart>) -> Unit,
    selectedIndices: Set<Int>,
    onSelectedIndicesChange: (Set<Int>) -> Unit,
    multiSelectTapMode: Boolean,
    onMultiSelectTapModeChange: (Boolean) -> Unit,
    boxSelectMode: Boolean,
    onBoxSelectModeChange: (Boolean) -> Unit,
    hatchTapMode: Boolean,
    onHatchTapModeChange: (Boolean) -> Unit,
    contourEngraveMode: Boolean,
    onContourEngraveModeChange: (Boolean) -> Unit,
    movePartsMode: Boolean = false,
    onMovePartsModeChange: (Boolean) -> Unit = {},
    showLeadIns: Boolean,
    onShowLeadInsChange: (Boolean) -> Unit,
    showCutPath: Boolean,
    onShowCutPathChange: (Boolean) -> Unit,
    showMicrojointsOverlay: Boolean = false,
    onShowMicrojointsOverlayChange: (Boolean) -> Unit = {},
    zoomScale: Float,
    onZoomScaleChange: (Float) -> Unit,
    panOffset: Offset,
    onPanOffsetChange: (Offset) -> Unit,
    onOpenFullScreen: () -> Unit,
    onOpenSnapDialog: () -> Unit,
    onDuplicateSelected: () -> Unit,
    onRequestDeletePart: (Int) -> Unit
) {
    var lastTapTimeMs by remember { mutableLongStateOf(0L) }
    var selectionBoxStart by remember { mutableStateOf<Offset?>(null) }
    var selectionBoxEnd by remember { mutableStateOf<Offset?>(null) }
    var snapTargetMm by remember { mutableStateOf<Offset?>(null) }
    var isDraggingOverlapping by remember { mutableStateOf(false) }
    var longPressMenuPartIndex by remember { mutableIntStateOf(-1) }
    var longPressSheetPt by remember { mutableStateOf(Offset.Zero) }

    val latestPlacedParts by rememberUpdatedState(placedParts)
    val latestSelectedIndices by rememberUpdatedState(selectedIndices)
    val latestZoomScale by rememberUpdatedState(zoomScale)
    val latestPanOffset by rememberUpdatedState(panOffset)
    val latestMovePartsMode by rememberUpdatedState(movePartsMode)
    val isFullScreenMode = !showExpandButton

    val toolsBar: @Composable () -> Unit = {
        NestToolsStrip(
            isFullScreenMode = isFullScreenMode,
            showExpandButton = showExpandButton,
            movePartsMode = movePartsMode,
            onMovePartsModeChange = onMovePartsModeChange,
            showCutPath = showCutPath,
            onShowCutPathChange = onShowCutPathChange,
            showLeadIns = showLeadIns,
            onShowLeadInsChange = onShowLeadInsChange,
            hatchTapMode = hatchTapMode,
            onHatchTapModeChange = onHatchTapModeChange,
            contourEngraveMode = contourEngraveMode,
            onContourEngraveModeChange = onContourEngraveModeChange,
            showMicrojointsOverlay = showMicrojointsOverlay,
            onShowMicrojointsOverlayChange = onShowMicrojointsOverlayChange,
            boxSelectMode = boxSelectMode,
            onBoxSelectModeChange = onBoxSelectModeChange,
            multiSelectTapMode = multiSelectTapMode,
            onMultiSelectTapModeChange = onMultiSelectTapModeChange,
            isPropsActive = longPressMenuPartIndex in placedParts.indices,
            onOpenProps = {
                val targetIdx = selectedIndices.firstOrNull { it in placedParts.indices }
                    ?: placedParts.indexOfLast { !it.isGridCut }
                if (targetIdx in placedParts.indices) {
                    onSelectedIndicesChange(setOf(targetIdx))
                    val b = getPartBoundsMm(placedParts[targetIdx])
                    longPressSheetPt = Offset(((b[0] + b[2]) * 0.5).toFloat(), ((b[1] + b[3]) * 0.5).toFloat())
                    longPressMenuPartIndex = targetIdx
                }
            },
            zoomScale = zoomScale,
            onResetZoom = { onZoomScaleChange(1f); onPanOffsetChange(Offset.Zero) },
            onOpenFullScreen = { onZoomScaleChange(1f); onPanOffsetChange(Offset.Zero); onOpenFullScreen() }
        )
    }

    val sheetViewport: @Composable (Modifier) -> Unit = { vpMod ->

        // === БЛОК 6: ОБРАБОТКА ЖЕСТОВ ЗУМА, ВЫДЕЛЕНИЯ И ПЕРЕТАСКИВАНИЯ (ТОЛЬКО ПО ПЕРЕКЛЮЧАТЕЛЮ) ===
        Box(
            modifier = vpMod
                .background(Color(0xFF090D16))
                .clipToBounds()
                .pointerInput(sW, sH, currentCfg, multiSelectTapMode, boxSelectMode, hatchTapMode, contourEngraveMode, isFullScreenMode) {
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val downPos = firstDown.position
                        val downTimeMs = System.currentTimeMillis()
                        var moved = false
                        var isMultiTouch = false
                        var longPressTriggered = false

                        val baseScale = minOf(size.width / sW, size.height / sH)
                        val startSheetX = ((downPos.x - latestPanOffset.x) / latestZoomScale) / baseScale
                        val startSheetY = ((downPos.y - latestPanOffset.y) / latestZoomScale) / baseScale

                        val hitIdx = latestPlacedParts.indexOfLast { p ->
                            val b = getPartBoundsMm(p)
                            startSheetX in (b[0] - 12.0)..(b[2] + 12.0) && startSheetY in (b[1] - 12.0)..(b[3] + 12.0)
                        }

                        val canMoveParts = isFullScreenMode && latestMovePartsMode && !boxSelectMode && !hatchTapMode && !contourEngraveMode
                        var draggingIndices: Set<Int> = emptySet()
                        if (canMoveParts) {
                            if (hitIdx != -1 && hitIdx in latestSelectedIndices) {
                                draggingIndices = latestSelectedIndices
                            } else if (hitIdx != -1) {
                                draggingIndices = setOf(hitIdx)
                            }
                        }

                        val initialListSnapshot = latestPlacedParts.toList()

                        if (boxSelectMode) {
                            selectionBoxStart = Offset(startSheetX, startSheetY)
                            selectionBoxEnd = Offset(startSheetX, startSheetY)
                        }

                        do {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.count { it.pressed }

                            if (activePointers >= 2) {
                                isMultiTouch = true
                                moved = true
                                selectionBoxStart = null
                                selectionBoxEnd = null
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val newScale = (latestZoomScale * zoomChange).coerceIn(1f, 25f)
                                onZoomScaleChange(newScale)
                                if (newScale > 1f) onPanOffsetChange(latestPanOffset + panChange) else onPanOffsetChange(Offset.Zero)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (activePointers == 1 && !isMultiTouch) {
                                val change = event.changes.first()
                                val delta = change.position - change.previousPosition
                                val distPx = hypot(change.position.x - downPos.x, change.position.y - downPos.y)

                                if (!moved && !longPressTriggered && hitIdx != -1 &&
                                    !boxSelectMode && !hatchTapMode && !contourEngraveMode &&
                                    System.currentTimeMillis() - downTimeMs > 420L && distPx <= 10f
                                ) {
                                    longPressTriggered = true
                                    onSelectedIndicesChange(setOf(hitIdx))
                                    longPressMenuPartIndex = hitIdx
                                    longPressSheetPt = Offset(startSheetX, startSheetY)
                                    change.consume()
                                    break
                                }

                                if (distPx > 8f) moved = true
                                if (moved && !longPressTriggered) {
                                    change.consume()
                                    if (boxSelectMode) {
                                        val curSx = ((change.position.x - latestPanOffset.x) / latestZoomScale) / baseScale
                                        val curSy = ((change.position.y - latestPanOffset.y) / latestZoomScale) / baseScale
                                        selectionBoxEnd = Offset(curSx, curSy)
                                    } else if (draggingIndices.isNotEmpty()) {
                                        if (latestSelectedIndices != draggingIndices) onSelectedIndicesChange(draggingIndices)
                                        val dxMm = ((delta.x / latestZoomScale) / baseScale).toDouble()
                                        val dyMm = ((delta.y / latestZoomScale) / baseScale).toDouble()

                                        val mut = latestPlacedParts.toMutableList()
                                        draggingIndices.forEach { idx ->
                                            if (idx in mut.indices) {
                                                val p = mut[idx]
                                                mut[idx] = p.copy(
                                                    x = (p.x + dxMm).coerceIn(0.0, sW.toDouble()),
                                                    y = (p.y + dyMm).coerceIn(0.0, sH.toDouble())
                                                )
                                            }
                                        }

                                        val overlappingNow = hasCollisionOrUnder1Mm(mut, draggingIndices)
                                        isDraggingOverlapping = overlappingNow

                                        if (!overlappingNow && draggingIndices.size == 1) {
                                            val singleIdx = draggingIndices.first()
                                            val cur = mut[singleIdx]
                                            val curBounds = getPartBoundsMm(cur)
                                            val snapDist = 10.0 / latestZoomScale
                                            val margin = currentCfg.edgeMargin
                                            val gap = maxOf(currentCfg.partSpacing, 1.0)
                                            var snappedX: Double? = null
                                            var snappedY: Double? = null
                                            var adjX = 0.0
                                            var adjY = 0.0

                                            val targetLeft = mutableListOf(margin)
                                            val targetRight = mutableListOf(sW - margin)
                                            val targetTop = mutableListOf(margin)
                                            val targetBottom = mutableListOf(sH - margin)

                                            mut.forEachIndexed { idx, other ->
                                                if (idx != singleIdx && !other.isGridCut) {
                                                    val ob = getPartBoundsMm(other)
                                                    targetLeft.add(ob[2] + gap); targetLeft.add(ob[0])
                                                    targetRight.add(ob[0] - gap); targetRight.add(ob[2])
                                                    targetTop.add(ob[3] + gap); targetTop.add(ob[1])
                                                    targetBottom.add(ob[1] - gap); targetBottom.add(ob[3])
                                                }
                                            }

                                            for (tx in targetLeft) if (abs(curBounds[0] - tx) < snapDist) { adjX = tx - curBounds[0]; snappedX = tx; break }
                                            if (snappedX == null) for (tx in targetRight) if (abs(curBounds[2] - tx) < snapDist) { adjX = tx - curBounds[2]; snappedX = tx; break }
                                            for (ty in targetTop) if (abs(curBounds[1] - ty) < snapDist) { adjY = ty - curBounds[1]; snappedY = ty; break }
                                            if (snappedY == null) for (ty in targetBottom) if (abs(curBounds[3] - ty) < snapDist) { adjY = ty - curBounds[3]; snappedY = ty; break }

                                            if (snappedX != null || snappedY != null) {
                                                val snappedCand = mut.toMutableList().apply {
                                                    this[singleIdx] = cur.copy(x = cur.x + adjX, y = cur.y + adjY)
                                                }
                                                if (!hasCollisionOrUnder1Mm(snappedCand, draggingIndices)) {
                                                    mut[singleIdx] = snappedCand[singleIdx]
                                                    val fb = getPartBoundsMm(mut[singleIdx])
                                                    snapTargetMm = Offset(
                                                        (snappedX ?: ((fb[0] + fb[2]) / 2.0)).toFloat(),
                                                        (snappedY ?: ((fb[1] + fb[3]) / 2.0)).toFloat()
                                                    )
                                                } else {
                                                    snapTargetMm = null
                                                }
                                            } else {
                                                snapTargetMm = null
                                            }
                                        } else {
                                            snapTargetMm = null
                                        }
                                        onPlacedPartsChange(mut)
                                    } else if (latestZoomScale > 1f) {
                                        onPanOffsetChange(latestPanOffset + delta)
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                        // === БЛОК 7: ЗАВЕРШЕНИЕ ЖЕСТА (ОТПУСКАНИЕ ПАЛЬЦА, РАМКА И КЛИК ВЫДЕЛЕНИЯ) ===
                        if (moved && draggingIndices.isNotEmpty() && isDraggingOverlapping) {
                            val movingList = draggingIndices.mapNotNull { latestPlacedParts.getOrNull(it) }
                            val freeShift = NesterEngine.findNearestFreeSpot(
                                movingParts = movingList,
                                allParts = latestPlacedParts,
                                movingIndices = draggingIndices,
                                config = currentCfg,
                                minGapMm = 1.0
                            )
                            if (freeShift != null) {
                                val resolved = latestPlacedParts.toMutableList()
                                draggingIndices.forEach { idx ->
                                    if (idx in resolved.indices) {
                                        val p = resolved[idx]
                                        resolved[idx] = p.copy(x = p.x + freeShift.first, y = p.y + freeShift.second)
                                    }
                                }
                                onPlacedPartsChange(resolved)
                            } else {
                                onPlacedPartsChange(initialListSnapshot)
                            }
                        }
                        isDraggingOverlapping = false
                        snapTargetMm = null

                        val bStart = selectionBoxStart; val bEnd = selectionBoxEnd
                        if (boxSelectMode && bStart != null && bEnd != null) {
                            val rx1 = minOf(bStart.x, bEnd.x).toDouble(); val ry1 = minOf(bStart.y, bEnd.y).toDouble()
                            val rx2 = maxOf(bStart.x, bEnd.x).toDouble(); val ry2 = maxOf(bStart.y, bEnd.y).toDouble()
                            if (rx2 - rx1 > 3.0 && ry2 - ry1 > 3.0) {
                                val inside = latestPlacedParts.indices.filter { i ->
                                    val b = getPartBoundsMm(latestPlacedParts[i])
                                    b[0] >= rx1 && b[2] <= rx2 && b[1] >= ry1 && b[3] <= ry2
                                }.toSet()
                                onSelectedIndicesChange(inside)
                            }
                            onBoxSelectModeChange(false)
                        } else if (!moved && !isMultiTouch && !longPressTriggered) {
                            val nowMs = System.currentTimeMillis()
                            if (nowMs - lastTapTimeMs < 280L) {
                                onZoomScaleChange(1f)
                                onPanOffsetChange(Offset.Zero)
                                lastTapTimeMs = 0L
                            } else {
                                lastTapTimeMs = nowMs
                                if (hitIdx != -1) {
                                    if (hatchTapMode) {
                                        val updatedPart = toggleHatchAtPoint(latestPlacedParts[hitIdx], startSheetX.toDouble(), startSheetY.toDouble(), stepMm = 0.5)
                                        val targetName = updatedPart.part.name
                                        onPlacedPartsChange(latestPlacedParts.map { p ->
                                            if (!p.isGridCut && p.part.name == targetName) p.copy(part = updatedPart.part) else p
                                        })
                                    } else if (contourEngraveMode) {
                                        val updatedPart = toggleContourEngravingAtPoint(latestPlacedParts[hitIdx], startSheetX.toDouble(), startSheetY.toDouble())
                                        val targetName = updatedPart.part.name
                                        onPlacedPartsChange(latestPlacedParts.map { p ->
                                            if (!p.isGridCut && p.part.name == targetName) p.copy(part = updatedPart.part) else p
                                        })
                                    } else if (multiSelectTapMode) {
                                        val nextSel = if (hitIdx in latestSelectedIndices) latestSelectedIndices - hitIdx else latestSelectedIndices + hitIdx
                                        onSelectedIndicesChange(nextSel)
                                    } else {
                                        onSelectedIndicesChange(if (latestSelectedIndices == setOf(hitIdx)) emptySet() else setOf(hitIdx))
                                    }
                                } else if (!multiSelectTapMode && !hatchTapMode && !contourEngraveMode) {
                                    onSelectedIndicesChange(emptySet())
                                }
                            }
                        }
                        selectionBoxStart = null
                        selectionBoxEnd = null
                    }
                }
        ) {

              // === БЛОК 8: БЫСТРАЯ ОТРИСОВКА ЛИСТА, СЕТКИ И 300+ ДЕТАЛЕЙ ЧЕРЕЗ КЭШ PATH ===
            val cachedSheetPaths = remember(placedParts) {
                val outerP = androidx.compose.ui.graphics.Path()
                val holeP = androidx.compose.ui.graphics.Path()
                val engraveP = androidx.compose.ui.graphics.Path()
                val gridP = androidx.compose.ui.graphics.Path()

                placedParts.forEachIndexed { index, placed ->
                    if (index in selectedIndices) return@forEachIndexed
                    val rad = Math.toRadians(placed.rotationAngle)
                    val cosA = cos(rad); val sinA = sin(rad)
                    val mx = if (placed.mirrorX) -1.0 else 1.0
                    val my = if (placed.mirrorY) -1.0 else 1.0

                    fun trMm(lx: Double, ly: Double): Offset {
                        val sx = lx * mx; val sy = ly * my
                        return Offset(
                            (placed.x + (sx * cosA - sy * sinA)).toFloat(),
                            (placed.y + (sx * sinA + sy * cosA)).toFloat()
                        )
                    }

                    placed.part.contours.forEach { contour ->
                        val targetPath = when {
                            placed.isGridCut -> gridP
                            contour.isEngraving -> engraveP
                            contour.isHole -> holeP
                            else -> outerP
                        }
                        contour.entities.forEach { entity ->
                            when (entity) {
                                is DxfEntity.Line -> {
                                    val p1 = trMm(entity.start.x, entity.start.y)
                                    val p2 = trMm(entity.end.x, entity.end.y)
                                    targetPath.moveTo(p1.x, p1.y)
                                    targetPath.lineTo(p2.x, p2.y)
                                }
                                is DxfEntity.Arc -> {
                                    val steps = if (entity.isFullCircle) 24 else 16
                                    val sweep = if (entity.isFullCircle) 360.0 else ((entity.endAngleDeg - entity.startAngleDeg + 360.0) % 360.0)
                                    val p0 = trMm(
                                        entity.center.x + entity.radius * cos(Math.toRadians(entity.startAngleDeg)),
                                        entity.center.y + entity.radius * sin(Math.toRadians(entity.startAngleDeg))
                                    )
                                    targetPath.moveTo(p0.x, p0.y)
                                    for (st in 1..steps) {
                                        val a = Math.toRadians(entity.startAngleDeg + sweep * st / steps)
                                        val pt = trMm(entity.center.x + entity.radius * cos(a), entity.center.y + entity.radius * sin(a))
                                        targetPath.lineTo(pt.x, pt.y)
                                    }
                                }
                            }
                        }
                    }
                }
                listOf(outerP, holeP, engraveP, gridP)
            }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = zoomScale,
                        scaleY = zoomScale,
                        translationX = panOffset.x,
                        translationY = panOffset.y,
                        transformOrigin = TransformOrigin(0f, 0f)
                    )
            ) {
                val scale = minOf(size.width / sW, size.height / sH)
                val sheetPxW = sW * scale
                val sheetPxH = sH * scale

                drawRect(color = Color(0xFF1E293B), topLeft = Offset.Zero, size = Size(sheetPxW, sheetPxH))

                val gridStepMm = 250f
                val gridColor = Color(0x2294A3B8)
                var gx = gridStepMm
                while (gx < sW) {
                    val px = gx * scale
                    drawLine(gridColor, Offset(px, 0f), Offset(px, sheetPxH), strokeWidth = 1f / zoomScale)
                    gx += gridStepMm
                }
                var gy = gridStepMm
                while (gy < sH) {
                    val py = gy * scale
                    drawLine(gridColor, Offset(0f, py), Offset(sheetPxW, py), strokeWidth = 1f / zoomScale)
                    gy += gridStepMm
                }

                drawRect(color = Color(0xFF64748B), topLeft = Offset.Zero, size = Size(sheetPxW, sheetPxH), style = Stroke(width = 2f / zoomScale))

                val mPx = (currentCfg.edgeMargin * scale).toFloat()
                if (sheetPxW > mPx * 2f && sheetPxH > mPx * 2f) {
                    drawRect(
                        color = Color(0x66EF4444),
                        topLeft = Offset(mPx, mPx),
                        size = Size(sheetPxW - mPx * 2f, sheetPxH - mPx * 2f),
                        style = Stroke(width = 1.2f / zoomScale, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f / zoomScale, 8f / zoomScale)))
                    )
                }

                val zeroPt = Offset(0f, sheetPxH)
                drawCircle(Color(0xFF10B981), radius = 7f / zoomScale, center = zeroPt)
                drawCircle(Color.White, radius = 3f / zoomScale, center = zeroPt)

                val baseSwMm = (1.7f / zoomScale) / scale.coerceAtLeast(0.01f)
                val gridDashMm = PathEffect.dashPathEffect(floatArrayOf((14f / zoomScale) / scale, (8f / zoomScale) / scale))
                androidx.compose.ui.graphics.drawscope.withTransform({
                    scale(scale, scale, Offset.Zero)
                }) {
                    drawPath(cachedSheetPaths[0], Color(0xFF10B981), style = Stroke(width = baseSwMm))
                    drawPath(cachedSheetPaths[1], Color(0xFF38BDF8), style = Stroke(width = baseSwMm))
                    drawPath(cachedSheetPaths[2], Color(0xFFFACC15), style = Stroke(width = baseSwMm))
                    drawPath(cachedSheetPaths[3], Color(0xFFEF4444), style = Stroke(width = baseSwMm, pathEffect = gridDashMm))
                }

                placedParts.forEachIndexed { index, placed ->
                    val isSelected = index in selectedIndices
                    val rad = Math.toRadians(placed.rotationAngle)
                    val cosA = cos(rad); val sinA = sin(rad)
                    val mx = if (placed.mirrorX) -1.0 else 1.0
                    val my = if (placed.mirrorY) -1.0 else 1.0

                    fun transform(lx: Double, ly: Double): Offset {
                        val sx = lx * mx; val sy = ly * my
                        val wx = placed.x + (sx * cosA - sy * sinA)
                        val wy = placed.y + (sx * sinA + sy * cosA)
                        return Offset((wx * scale).toFloat(), (wy * scale).toFloat())
                    }

                    if (isSelected) {
                        val strokeColor = if (isDraggingOverlapping) Color(0xFFEF4444) else Color(0xFFFB923C)
                        val sw = 2.6f / zoomScale
                        placed.part.contours.forEach { contour ->
                            contour.entities.forEach { entity ->
                                when (entity) {
                                    is DxfEntity.Line -> drawLine(strokeColor, transform(entity.start.x, entity.start.y), transform(entity.end.x, entity.end.y), sw)
                                    is DxfEntity.Arc -> {
                                        val steps = if (entity.isFullCircle) 24 else 16
                                        val sweep = if (entity.isFullCircle) 360.0 else ((entity.endAngleDeg - entity.startAngleDeg + 360.0) % 360.0)
                                        var prevPt = transform(
                                            entity.center.x + entity.radius * cos(Math.toRadians(entity.startAngleDeg)),
                                            entity.center.y + entity.radius * sin(Math.toRadians(entity.startAngleDeg))
                                        )
                                        for (st in 1..steps) {
                                            val a = Math.toRadians(entity.startAngleDeg + sweep * st / steps)
                                            val nextPt = transform(entity.center.x + entity.radius * cos(a), entity.center.y + entity.radius * sin(a))
                                            drawLine(strokeColor, prevPt, nextPt, sw)
                                            prevPt = nextPt
                                        }
                                    }
                                }
                            }
                        }
                    }

                    placed.part.contours.forEach { contour ->
                        // === END БЛОК 8 ===


                        // === БЛОК 9: ОТРИСОВКА ВРЕЗОК, МИКРОПЕРЕМЫЧЕК, ТРАЕКТОРИИ РЕЗКИ И МАГНИТА ===
                        if (showLeadIns && !placed.isGridCut && !contour.isEngraving && contour.entities.isNotEmpty()) {
                            val first = contour.entities.first()
                            val startPt = first.start
                            val leadLen = if (contour.isHole) currentCfg.holeLeadInLength else currentCfg.outerLeadInLength
                            val piercePt = if (first is DxfEntity.Arc && first.isFullCircle) {
                                val pr = if (contour.isHole) (first.radius - leadLen).coerceAtLeast(0.4) else (first.radius + leadLen)
                                Point2D(first.center.x + pr, first.center.y)
                            } else {
                                var area2 = 0.0
                                contour.entities.forEach { e -> area2 += (e.start.x * e.end.y - e.end.x * e.start.y) }
                                val isCcw = area2 >= 0.0
                                val dx = first.end.x - first.start.x; val dy = first.end.y - first.start.y
                                val len = hypot(dx, dy).takeIf { it > 1e-4 } ?: 1.0
                                val outX = (dy / len) * (if (isCcw) 1.0 else -1.0)
                                val outY = (-dx / len) * (if (isCcw) 1.0 else -1.0)
                                val sign = if (contour.isHole) -1.0 else 1.0
                                Point2D(startPt.x + outX * leadLen * sign, startPt.y + outY * leadLen * sign)
                            }
                            val pStartPx = transform(piercePt.x, piercePt.y)
                            val pEndPx = transform(startPt.x, startPt.y)
                            drawLine(Color(0xFF00E5FF), pStartPx, pEndPx, strokeWidth = (2.2f / zoomScale).coerceAtLeast(1f))
                            drawCircle(Color(0xFFFF1744), radius = (3.5f / zoomScale).coerceAtLeast(1.5f), center = pStartPx)
                        }

                        if (showMicrojointsOverlay && currentCfg.useMicrojoints && !placed.isGridCut && !contour.isHole && !contour.isEngraving && contour.entities.isNotEmpty()) {
                            val mjR = (4.5f / zoomScale).coerceAtLeast(2f)
                            val endPt = contour.entities.last().end
                            val endPx = transform(endPt.x, endPt.y)
                            drawCircle(Color(0xFF10B981), radius = mjR, center = endPx)
                            drawCircle(Color.White, radius = mjR, center = endPx, style = Stroke(width = 1.2f / zoomScale))

                            if (currentCfg.microjointPlacement == MicrojointPlacement.END_AND_OPPOSITE && contour.entities.size >= 2) {
                                val startPt = contour.entities.first().start
                                var bestEnt: DxfEntity? = null
                                var maxD = 0.0
                                contour.entities.dropLast(1).forEach { ent ->
                                    val mxPt = (ent.start.x + ent.end.x) * 0.5
                                    val myPt = (ent.start.y + ent.end.y) * 0.5
                                    val d = hypot(mxPt - startPt.x, myPt - startPt.y)
                                    if (d > maxD) { maxD = d; bestEnt = ent }
                                }
                                bestEnt?.let { opp ->
                                    val oppPx = transform((opp.start.x + opp.end.x) * 0.5, (opp.start.y + opp.end.y) * 0.5)
                                    drawCircle(Color(0xFF10B981), radius = mjR, center = oppPx)
                                    drawCircle(Color.White, radius = mjR, center = oppPx, style = Stroke(width = 1.2f / zoomScale))
                                }
                            }
                        }
                    }

                    if (isSelected) {
                        val b = getPartBoundsMm(placed)
                        val centerPx = Offset((((b[0] + b[2]) / 2.0) * scale).toFloat(), (((b[1] + b[3]) / 2.0) * scale).toFloat())
                        val rOuter = 16f / zoomScale; val crossLen = 22f / zoomScale; val sw = 2f / zoomScale
                        drawCircle(Color(0x33FF9800), rOuter, centerPx)
                        drawCircle(Color(0xFFFF9800), rOuter, centerPx, style = Stroke(width = sw))
                        drawLine(Color(0xFFFF9800), Offset(centerPx.x - crossLen, centerPx.y), Offset(centerPx.x + crossLen, centerPx.y), sw)
                        drawLine(Color(0xFFFF9800), Offset(centerPx.x, centerPx.y - crossLen), Offset(centerPx.x, centerPx.y + crossLen), sw)
                    }
                }

                if (showCutPath && placedParts.isNotEmpty()) {
                    val pathDash = PathEffect.dashPathEffect(floatArrayOf(10f / zoomScale, 6f / zoomScale), 0f)
                    val pathStroke = (2.2f / zoomScale).coerceAtLeast(1f)
                    val textPaint = Paint().apply {
                        color = android.graphics.Color.WHITE
                        textSize = (22f / zoomScale).coerceIn(8f, 36f)
                        textAlign = Paint.Align.CENTER
                        isAntiAlias = true
                        isFakeBoldText = true
                    }
                    var prevCenterPx = Offset(0f, sH * scale)
                    placedParts.forEachIndexed { idx, placed ->
                        val b = getPartBoundsMm(placed)
                        val curCenterPx = Offset((((b[0] + b[2]) / 2.0) * scale).toFloat(), (((b[1] + b[3]) / 2.0) * scale).toFloat())
                        drawLine(Color(0xFF00E5FF), prevCenterPx, curCenterPx, strokeWidth = pathStroke, pathEffect = pathDash)

                        val ang = atan2((curCenterPx.y - prevCenterPx.y).toDouble(), (curCenterPx.x - prevCenterPx.x).toDouble())
                        val arrowLen = (12f / zoomScale).coerceAtLeast(4f)
                        val a1 = Offset((curCenterPx.x - arrowLen * cos(ang - 0.45)).toFloat(), (curCenterPx.y - arrowLen * sin(ang - 0.45)).toFloat())
                        val a2 = Offset((curCenterPx.x - arrowLen * cos(ang + 0.45)).toFloat(), (curCenterPx.y - arrowLen * sin(ang + 0.45)).toFloat())
                        drawLine(Color(0xFF00E5FF), curCenterPx, a1, strokeWidth = pathStroke)
                        drawLine(Color(0xFF00E5FF), curCenterPx, a2, strokeWidth = pathStroke)

                        val badgeR = (14f / zoomScale).coerceAtLeast(6f)
                        drawCircle(Color(0xDD1565C0), radius = badgeR, center = curCenterPx)
                        drawContext.canvas.nativeCanvas.drawText("${idx + 1}", curCenterPx.x, curCenterPx.y + badgeR * 0.35f, textPaint)
                        prevCenterPx = curCenterPx
                    }
                }

                if (selectionBoxStart != null && selectionBoxEnd != null) {
                    val s1 = selectionBoxStart!!; val s2 = selectionBoxEnd!!
                    val bx = minOf(s1.x, s2.x) * scale; val by = minOf(s1.y, s2.y) * scale
                    val bw = abs(s2.x - s1.x) * scale; val bh = abs(s2.y - s1.y) * scale
                    drawRect(Color(0x3300E5FF), topLeft = Offset(bx, by), size = Size(bw, bh))
                    drawRect(Color(0xFF00E5FF), topLeft = Offset(bx, by), size = Size(bw, bh), style = Stroke(width = 2f / zoomScale))
                }

                snapTargetMm?.let { snapPt ->
                    val spx = Offset(snapPt.x * scale, snapPt.y * scale)
                    val rSnap = 14f / zoomScale; val sw = 2.5f / zoomScale
                    drawCircle(Color(0x5500E5FF), rSnap, spx)
                    drawCircle(Color(0xFF00E5FF), rSnap, spx, style = Stroke(width = sw))
                    drawLine(Color(0xFF00E5FF), Offset(spx.x - rSnap * 1.6f, spx.y), Offset(spx.x + rSnap * 1.6f, spx.y), sw)
                    drawLine(Color(0xFF00E5FF), Offset(spx.x, spx.y - rSnap * 1.6f), Offset(spx.x, spx.y + rSnap * 1.6f), sw)
                }
            }
        }
    }
    // === БЛОК 10: КОМПОНОВКА ХОЛСТА И ПАНЕЛИ ИКОНОК + МЕНЮ СВОЙСТВ ДЕТАЛИ ===
    val isLandscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val placeBarOnLeft = isFullScreenMode || isLandscape

    if (placeBarOnLeft) {
        Row(modifier = modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            toolsBar()
            sheetViewport(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(modifier = modifier.fillMaxWidth()) {
            sheetViewport(Modifier.weight(1f).fillMaxWidth())
            toolsBar()
        }
    }

    DropdownMenu(
        expanded = longPressMenuPartIndex in placedParts.indices,
        onDismissRequest = { longPressMenuPartIndex = -1 }
    ) {
        DropdownMenuItem(
            text = { Text("Дублировать (на ближайшее пустое место)") },
            onClick = {
                onSelectedIndicesChange(setOf(longPressMenuPartIndex))
                longPressMenuPartIndex = -1
                onDuplicateSelected()
            }
        )
        DropdownMenuItem(
            text = { Text("Заштриховать контур (шаг 0.5 мм)") },
            onClick = {
                val idx = longPressMenuPartIndex
                if (idx in placedParts.indices) {
                    val updatedPart = toggleHatchAtPoint(placedParts[idx], longPressSheetPt.x.toDouble(), longPressSheetPt.y.toDouble(), stepMm = 0.5)
                    val targetName = updatedPart.part.name
                    onPlacedPartsChange(placedParts.map { p ->
                        if (!p.isGridCut && p.part.name == targetName) p.copy(part = updatedPart.part) else p
                    })
                }
                longPressMenuPartIndex = -1
            }
        )
        DropdownMenuItem(
            text = { Text("Контур в гравировку / резку") },
            onClick = {
                val idx = longPressMenuPartIndex
                if (idx in placedParts.indices) {
                    val updatedPart = toggleContourEngravingAtPoint(placedParts[idx], longPressSheetPt.x.toDouble(), longPressSheetPt.y.toDouble())
                    val targetName = updatedPart.part.name
                    onPlacedPartsChange(placedParts.map { p ->
                        if (!p.isGridCut && p.part.name == targetName) p.copy(part = updatedPart.part) else p
                    })
                }
                longPressMenuPartIndex = -1
            }
        )
        DropdownMenuItem(
            text = { Text("Примагнитить на расстояние (мм)...") },
            onClick = {
                onSelectedIndicesChange(setOf(longPressMenuPartIndex))
                longPressMenuPartIndex = -1
                onOpenSnapDialog()
            }
        )
        DropdownMenuItem(
            text = { Text("Повернуть +90°") },
            onClick = {
                val idx = longPressMenuPartIndex
                if (idx in placedParts.indices) {
                    val p = placedParts[idx]
                    onPlacedPartsChange(placedParts.toMutableList().apply { this[idx] = p.copy(rotationAngle = (p.rotationAngle + 90.0) % 360.0) })
                }
                longPressMenuPartIndex = -1
            }
        )
        DropdownMenuItem(
            text = { Text("Удалить...", color = MaterialTheme.colorScheme.error) },
            onClick = {
                onRequestDeletePart(longPressMenuPartIndex)
                longPressMenuPartIndex = -1
            }
        )
    }
}

// === БЛОК 11: ПАНЕЛЬ ИКОНОК С ПРОКРУТКОЙ (ГОРИЗОНТАЛЬНО В ПОРТРЕТЕ / ВЕРТИКАЛЬНО В АЛЬБОМЕ) ===
@Composable
private fun NestToolsStrip(
    isFullScreenMode: Boolean,
    showExpandButton: Boolean,
    movePartsMode: Boolean,
    onMovePartsModeChange: (Boolean) -> Unit,
    showCutPath: Boolean,
    onShowCutPathChange: (Boolean) -> Unit,
    showLeadIns: Boolean,
    onShowLeadInsChange: (Boolean) -> Unit,
    hatchTapMode: Boolean,
    onHatchTapModeChange: (Boolean) -> Unit,
    contourEngraveMode: Boolean,
    onContourEngraveModeChange: (Boolean) -> Unit,
    showMicrojointsOverlay: Boolean,
    onShowMicrojointsOverlayChange: (Boolean) -> Unit,
    boxSelectMode: Boolean,
    onBoxSelectModeChange: (Boolean) -> Unit,
    multiSelectTapMode: Boolean,
    onMultiSelectTapModeChange: (Boolean) -> Unit,
    isPropsActive: Boolean,
    onOpenProps: () -> Unit,
    zoomScale: Float,
    onResetZoom: () -> Unit,
    onOpenFullScreen: () -> Unit
) {
    var expandedToolId by remember { mutableStateOf<String?>(null) }
    val activeGreen = Color(0xFF10B981)
    val idleBg = Color(0xFF1E293B)
    val isLandscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val verticalSidebar = isFullScreenMode || isLandscape
    @Composable
    fun ToolIconChip(
        id: String,
        label: String,
        isActive: Boolean,
        onClick: () -> Unit,
        drawGlyph: androidx.compose.ui.graphics.drawscope.DrawScope.(Color) -> Unit
    ) {
        val isExpanded = expandedToolId == id
        val bg = if (isActive) activeGreen else idleBg
        val fg = if (isActive) Color(0xFF090D16) else Color(0xFFE2E8F0)
        Surface(
            onClick = {
                expandedToolId = if (isExpanded) null else id
                onClick()
            },
            shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
            color = bg,
            border = androidx.compose.foundation.BorderStroke(1.dp, if (isActive) activeGreen else Color(0xFF334155))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Canvas(modifier = Modifier.size(15.dp)) { drawGlyph(fg) }
                androidx.compose.animation.AnimatedVisibility(visible = isExpanded) {
                    Text(
                        text = label,
                        color = fg,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }

    @Composable
    fun AllToolIcons() {
        if (!showExpandButton) {
            ToolIconChip("move", "Двигать", movePartsMode, {
                val next = !movePartsMode
                onMovePartsModeChange(next)
                if (next) { onBoxSelectModeChange(false); onMultiSelectTapModeChange(false); onHatchTapModeChange(false); onContourEngraveModeChange(false) }
            }) { c ->
                val cx = size.width * 0.5f; val cy = size.height * 0.5f
                drawLine(c, Offset(2f, cy), Offset(size.width - 2f, cy), strokeWidth = 1.8f)
                drawLine(c, Offset(cx, 2f), Offset(cx, size.height - 2f), strokeWidth = 1.8f)
            }
        }
        ToolIconChip("path", "Траектория", showCutPath, { onShowCutPathChange(!showCutPath) }) { c ->
            drawCircle(c, radius = 2.3f, center = Offset(3f, size.height - 3f))
            drawCircle(c, radius = 2.3f, center = Offset(size.width - 3f, 3f))
            drawLine(c, Offset(3f, size.height - 3f), Offset(size.width * 0.5f, size.height * 0.5f), strokeWidth = 1.8f)
            drawLine(c, Offset(size.width * 0.5f, size.height * 0.5f), Offset(size.width - 3f, 3f), strokeWidth = 1.8f)
        }
        ToolIconChip("lead", "Врезка", showLeadIns, { onShowLeadInsChange(!showLeadIns) }) { c ->
            drawCircle(c, radius = 4.8f, center = Offset(size.width * 0.65f, size.height * 0.5f), style = Stroke(1.8f))
            drawLine(c, Offset(2f, size.height - 2f), Offset(size.width * 0.45f, size.height * 0.55f), strokeWidth = 2f)
        }
        ToolIconChip("hatch", "Штрих", hatchTapMode, {
            val next = !hatchTapMode
            onHatchTapModeChange(next)
            if (next) { onBoxSelectModeChange(false); onMultiSelectTapModeChange(false); onContourEngraveModeChange(false); onMovePartsModeChange(false) }
        }) { c ->
            drawRect(c, style = Stroke(1.5f))
            drawLine(c, Offset(2f, size.height * 0.5f), Offset(size.width * 0.5f, 2f), strokeWidth = 1.5f)
            drawLine(c, Offset(2f, size.height - 2f), Offset(size.width - 2f, 2f), strokeWidth = 1.5f)
            drawLine(c, Offset(size.width * 0.5f, size.height - 2f), Offset(size.width - 2f, size.height * 0.5f), strokeWidth = 1.5f)
        }
        ToolIconChip("engrave", "Гравировка", contourEngraveMode, {
            val next = !contourEngraveMode
            onContourEngraveModeChange(next)
            if (next) { onBoxSelectModeChange(false); onMultiSelectTapModeChange(false); onHatchTapModeChange(false); onMovePartsModeChange(false) }
        }) { c ->
            drawLine(c, Offset(size.width * 0.5f, 1f), Offset(size.width * 0.5f, size.height * 0.65f), strokeWidth = 2f)
            drawLine(c, Offset(size.width * 0.3f, size.height * 0.45f), Offset(size.width * 0.5f, size.height * 0.68f), strokeWidth = 1.6f)
            drawLine(c, Offset(size.width * 0.7f, size.height * 0.45f), Offset(size.width * 0.5f, size.height * 0.68f), strokeWidth = 1.6f)
            drawLine(c, Offset(2f, size.height - 2f), Offset(size.width - 2f, size.height - 2f), strokeWidth = 1.8f)
        }
        ToolIconChip("mj", "Перемычки", showMicrojointsOverlay, { onShowMicrojointsOverlayChange(!showMicrojointsOverlay) }) { c ->
            drawLine(c, Offset(1f, size.height * 0.5f), Offset(size.width * 0.36f, size.height * 0.5f), strokeWidth = 2.2f)
            drawLine(c, Offset(size.width * 0.64f, size.height * 0.5f), Offset(size.width - 1f, size.height * 0.5f), strokeWidth = 2.2f)
            drawCircle(c, radius = 2f, center = Offset(size.width * 0.5f, size.height * 0.5f))
        }
        ToolIconChip("box", "Рамка", boxSelectMode, {
            val next = !boxSelectMode
            onBoxSelectModeChange(next)
            if (next) { onMultiSelectTapModeChange(false); onHatchTapModeChange(false); onContourEngraveModeChange(false); onMovePartsModeChange(false) }
        }) { c ->
            drawRect(c, topLeft = Offset(2f, 2f), size = Size(size.width - 4f, size.height - 4f), style = Stroke(width = 1.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f))))
        }
        ToolIconChip("multi", "Мульти", multiSelectTapMode, {
            val next = !multiSelectTapMode
            onMultiSelectTapModeChange(next)
            if (next) { onBoxSelectModeChange(false); onHatchTapModeChange(false); onContourEngraveModeChange(false); onMovePartsModeChange(false) }
        }) { c ->
            drawRect(c, topLeft = Offset(1.5f, 1.5f), size = Size(size.width * 0.58f, size.height * 0.58f), style = Stroke(1.6f))
            drawRect(c, topLeft = Offset(size.width * 0.36f, size.height * 0.36f), size = Size(size.width * 0.58f, size.height * 0.58f), style = Stroke(1.6f))
        }
        ToolIconChip("props", "Свойства", isPropsActive, onOpenProps) { c ->
            val rows = listOf(3.5f, size.height * 0.5f, size.height - 3.5f)
            rows.forEach { ry ->
                drawCircle(c, radius = 1.5f, center = Offset(2.5f, ry))
                drawLine(c, Offset(6f, ry), Offset(size.width - 2f, ry), strokeWidth = 1.8f)
            }
        }
        if (zoomScale > 1.05f) {
            Surface(
                onClick = onResetZoom,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                color = activeGreen
            ) {
                Text(
                    text = "${(zoomScale * 100).roundToInt()}%",
                    color = Color(0xFF090D16),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)
                )
            }
        }
        if (showExpandButton) {
            ToolIconChip("screen", "Экран", false, onOpenFullScreen) { c ->
                drawLine(c, Offset(2f, 2f), Offset(6f, 2f), strokeWidth = 1.8f)
                drawLine(c, Offset(2f, 2f), Offset(2f, 6f), strokeWidth = 1.8f)
                drawLine(c, Offset(size.width - 2f, size.height - 2f), Offset(size.width - 6f, size.height - 2f), strokeWidth = 1.8f)
                drawLine(c, Offset(size.width - 2f, size.height - 2f), Offset(size.width - 2f, size.height - 6f), strokeWidth = 1.8f)
            }
        }
    }

    if (verticalSidebar) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .background(Color(0xFF111827))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            horizontalAlignment = Alignment.Start
        ) {
            AllToolIcons()
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF111827))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AllToolIcons()
        }
    }
}
