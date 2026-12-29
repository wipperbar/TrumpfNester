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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.*

// === БЛОК 1: ТОЧНЫЙ РАСЧЁТ ГАБАРИТОВ ДЕТАЛИ С УЧЁТОМ ПОВОРОТА, ЗЕРКАЛА И НАПРАВЛЕНИЯ ДУГ ===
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
        val sy = (placed.part.height - ly) * my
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
                        val sweep = if (e.isClockwise) {
                            ((e.startAngleDeg - e.endAngleDeg + 360.0) % 360.0)
                        } else {
                            ((e.endAngleDeg - e.startAngleDeg + 360.0) % 360.0)
                        }
                        val dir = if (e.isClockwise) -1.0 else 1.0
                        for (k in 0..12) {
                            val a = Math.toRadians(e.startAngleDeg + dir * sweep * k / 12.0)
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

// === БЛОК 2: ПАНЕЛЬ УПРАВЛЕНИЯ ВЫДЕЛЕННОЙ ДЕТАЛЬЮ (КООРДИНАТЫ, ПОВОРОТ, ЗЕРКАЛО, ОЧЕРЕДЬ) ===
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
    val validSel = selectedIndices.filter { it in placedParts.indices && !placedParts[it].isGridCut }
    if (validSel.isEmpty()) return

    val firstIdx = validSel.first()
    val firstPart = placedParts[firstIdx]
    var angleInput by remember(firstIdx, firstPart.rotationAngle) {
        mutableStateOf(String.format(Locale.US, "%.0f", firstPart.rotationAngle))
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, Color(0xFF38BDF8)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF162032))
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (validSel.size == 1) "#${firstIdx + 1} ${firstPart.part.name} • X:${String.format(Locale.US, "%.0f", firstPart.x)} Y:${String.format(Locale.US, "%.0f", firstPart.y)}"
                    else "Выбрано деталей: ${validSel.size}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF38BDF8),
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { onSelectedIndicesChange(emptySet()) }, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.height(26.dp)) {
                    Text("Снять ✕", style = MaterialTheme.typography.labelSmall)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = angleInput,
                    onValueChange = { txt ->
                        angleInput = txt
                        txt.replace(',', '.').toDoubleOrNull()?.let { deg ->
                            val norm = ((deg % 360.0) + 360.0) % 360.0
                            val mut = placedParts.toMutableList()
                            validSel.forEach { i -> mut[i] = mut[i].copy(rotationAngle = norm) }
                            onPlacedPartsChange(mut)
                        }
                    },
                    label = { Text("Угол°") },
                    singleLine = true,
                    modifier = Modifier.width(74.dp)
                )
                FilledTonalButton(
                    onClick = {
                        val mut = placedParts.toMutableList()
                        validSel.forEach { i -> mut[i] = mut[i].copy(rotationAngle = (mut[i].rotationAngle + 45.0) % 360.0) }
                        onPlacedPartsChange(mut)
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) { Text("+45°", style = MaterialTheme.typography.labelSmall) }
                FilledTonalButton(
                    onClick = {
                        val mut = placedParts.toMutableList()
                        validSel.forEach { i -> mut[i] = mut[i].copy(rotationAngle = (mut[i].rotationAngle + 90.0) % 360.0) }
                        onPlacedPartsChange(mut)
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) { Text("+90°", style = MaterialTheme.typography.labelSmall) }
                FilledTonalButton(onClick = { onToggleMirror(firstIdx, true) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Зерк.X", style = MaterialTheme.typography.labelSmall)
                }
                FilledTonalButton(onClick = { onToggleMirror(firstIdx, false) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Зерк.Y", style = MaterialTheme.typography.labelSmall)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (validSel.size == 1) {
                    FilledTonalButton(onClick = { onMoveCutOrder(firstIdx, -1) }, enabled = firstIdx > 0, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("▲ Раньше", style = MaterialTheme.typography.labelSmall)
                    }
                    FilledTonalButton(onClick = { onMoveCutOrder(firstIdx, 1) }, enabled = firstIdx < placedParts.lastIndex, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("▼ Позже", style = MaterialTheme.typography.labelSmall)
                    }
                }
                FilledTonalButton(onClick = onDuplicateSelected, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Копия", style = MaterialTheme.typography.labelSmall)
                }
                FilledTonalButton(onClick = onOpenSnapDialog, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Магнит", style = MaterialTheme.typography.labelSmall)
                }
                Button(
                    onClick = { onRequestDeletePart(firstIdx) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) { Text("Удалить", style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
}
// === END БЛОК 2 ===

// === БЛОК 3: ПРОВЕРКА КОЛЛИЗИЙ И ЗАЗОРА 1 ММ МЕЖДУ ДЕТАЛЯМИ ===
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
// === END БЛОК 3 ===

// === БЛОК 4: ШТРИХОВКА КОНТУРА И ПЕРЕВОД В ГРАВИРОВКУ ПО КАСАНИЮ ===
private fun worldToLocalPt(placed: PlacedPart, wx: Double, wy: Double): Point2D {
    val dx = wx - placed.x
    val dy = wy - placed.y
    val rad = Math.toRadians(-placed.rotationAngle)
    val rx = dx * cos(rad) - dy * sin(rad)
    val ry = dx * sin(rad) + dy * cos(rad)
    val lx = if (placed.mirrorX) -rx else rx
    val sy = if (placed.mirrorY) -ry else ry
    val ly = placed.part.height - sy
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
// === END БЛОК 4 ===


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
        BoxWithConstraints(
            modifier = vpMod
                .clipToBounds()
                .background(Color(0xFF0B1120))
                .pointerInput(sW, sH, boxSelectMode, multiSelectTapMode, hatchTapMode, contourEngraveMode) {
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val startPos = firstDown.position
                        val baseScale = minOf(size.width / sW, size.height / sH)
                        val startSheetX = (startPos.x - latestPanOffset.x) / (baseScale * latestZoomScale)
                        val startSheetY = (startPos.y - latestPanOffset.y) / (baseScale * latestZoomScale)

                        var hitIdx = -1
                        for (i in latestPlacedParts.indices.reversed()) {
                            val p = latestPlacedParts[i]
                            if (p.isGridCut) continue
                            val b = getPartBoundsMm(p)
                            if (startSheetX >= b[0] - 4.0 && startSheetX <= b[2] + 4.0 &&
                                startSheetY >= b[1] - 4.0 && startSheetY <= b[3] + 4.0
                            ) {
                                hitIdx = i
                                break
                            }
                        }

                        var draggingIndices: Set<Int> = emptySet()
                        val initialListSnapshot = latestPlacedParts
                        if (!boxSelectMode && !multiSelectTapMode && !hatchTapMode && !contourEngraveMode && hitIdx != -1) {
                            if (latestMovePartsMode || !isFullScreenMode || hitIdx in latestSelectedIndices) {
                                draggingIndices = if (hitIdx in latestSelectedIndices) latestSelectedIndices else setOf(hitIdx)
                                if (hitIdx !in latestSelectedIndices) onSelectedIndicesChange(setOf(hitIdx))
                            }
                        } else if (boxSelectMode) {
                            selectionBoxStart = Offset(startSheetX, startSheetY)
                            selectionBoxEnd = Offset(startSheetX, startSheetY)
                        }

                        var moved = false
                        var isMultiTouch = false
                        var longPressTriggered = false
                        val pressStartTime = System.currentTimeMillis()

                        while (true) {
                            val event = awaitPointerEvent()
                            val activeChanges = event.changes.filter { it.pressed }
                            if (activeChanges.isEmpty()) break

                            if (activeChanges.size >= 2) {
                                isMultiTouch = true
                                draggingIndices = emptySet()
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = activeChanges.map { it.position }.reduce { a, b -> a + b } / activeChanges.size.toFloat()
                                val oldZoom = latestZoomScale
                                val newZoom = (oldZoom * zoomChange).coerceIn(1f, 30f)
                                val ratio = newZoom / oldZoom
                                val newPan = Offset(
                                    x = centroid.x - (centroid.x - latestPanOffset.x) * ratio + panChange.x,
                                    y = centroid.y - (centroid.y - latestPanOffset.y) * ratio + panChange.y
                                )
                                onZoomScaleChange(newZoom)
                                onPanOffsetChange(newPan)
                                activeChanges.forEach { it.consume() }
                                continue
                            }

                            val change = activeChanges.first()
                            if (!change.positionChanged()) {
                                if (!moved && !isMultiTouch && !longPressTriggered && hitIdx != -1 &&
                                    System.currentTimeMillis() - pressStartTime > 520L
                                ) {
                                    longPressTriggered = true
                                    draggingIndices = emptySet()
                                    onSelectedIndicesChange(setOf(hitIdx))
                                    longPressSheetPt = Offset(startSheetX, startSheetY)
                                    longPressMenuPartIndex = hitIdx
                                }
                                continue
                            }

                            change.consume()
                            val curPos = change.position
                            val curSheetX = (curPos.x - latestPanOffset.x) / (baseScale * latestZoomScale)
                            val curSheetY = (curPos.y - latestPanOffset.y) / (baseScale * latestZoomScale)
                            // === END БЛОК 5 ===


                               // === БЛОК 6: ПЕРЕТАСКИВАНИЕ ДЕТАЛЕЙ С ЖЁСТКИМ ОГРАНИЧИТЕЛЕМ ПО ЛИСТУ И МАГНИТОМ ЗАЗОРА ===
                            if (draggingIndices.isNotEmpty()) {
                                val totalDxMm = (curPos.x - startPos.x) / (baseScale * latestZoomScale)
                                val totalDyMm = (curPos.y - startPos.y) / (baseScale * latestZoomScale)
                                if (!moved && hypot(curPos.x - startPos.x, curPos.y - startPos.y) > 8f) {
                                    moved = true
                                }
                                if (moved) {
                                    var effDx = totalDxMm.toDouble()
                                    var effDy = totalDyMm.toDouble()

                                    val movingBounds = draggingIndices.mapNotNull { idx ->
                                        initialListSnapshot.getOrNull(idx)?.let { getPartBoundsMm(it) }
                                    }
                                    if (movingBounds.isNotEmpty()) {
                                        val margin = currentCfg.edgeMargin.coerceAtLeast(0.0)
                                        val minAllowedX = margin
                                        val minAllowedY = margin
                                        val maxAllowedX = (sW.toDouble() - margin).coerceAtLeast(minAllowedX + 1.0)
                                        val maxAllowedY = (sH.toDouble() - margin).coerceAtLeast(minAllowedY + 1.0)

                                        val gMinX = movingBounds.minOf { it[0] }
                                        val gMinY = movingBounds.minOf { it[1] }
                                        val gMaxX = movingBounds.maxOf { it[2] }
                                        val gMaxY = movingBounds.maxOf { it[3] }

                                        if (gMinX + effDx < minAllowedX) effDx = minAllowedX - gMinX
                                        if (gMaxX + effDx > maxAllowedX) effDx = maxAllowedX - gMaxX
                                        if (gMinY + effDy < minAllowedY) effDy = minAllowedY - gMinY
                                        if (gMaxY + effDy > maxAllowedY) effDy = maxAllowedY - gMaxY
                                    }

                                    val gap = currentCfg.partSpacing.coerceAtLeast(1.0)
                                    val snapThreshold = 4.5
                                    var snappedPt: Offset? = null

                                    if (draggingIndices.size == 1 && movingBounds.isNotEmpty()) {
                                        val mIdx = draggingIndices.first()
                                        val mb0 = movingBounds.first()
                                        val cx1 = mb0[0] + effDx; val cy1 = mb0[1] + effDy
                                        val cx2 = mb0[2] + effDx; val cy2 = mb0[3] + effDy

                                        var bestSnapX = 0.0; var minDistX = snapThreshold
                                        var bestSnapY = 0.0; var minDistY = snapThreshold

                                        initialListSnapshot.forEachIndexed { oIdx, op ->
                                            if (oIdx != mIdx && !op.isGridCut) {
                                                val ob = getPartBoundsMm(op)
                                                val dLeft = (ob[2] + gap) - cx1
                                                if (abs(dLeft) < minDistX) { minDistX = abs(dLeft); bestSnapX = dLeft }
                                                val dRight = (ob[0] - gap) - cx2
                                                if (abs(dRight) < minDistX) { minDistX = abs(dRight); bestSnapX = dRight }
                                                val dAlignL = ob[0] - cx1
                                                if (abs(dAlignL) < minDistX) { minDistX = abs(dAlignL); bestSnapX = dAlignL }

                                                val dTop = (ob[3] + gap) - cy1
                                                if (abs(dTop) < minDistY) { minDistY = abs(dTop); bestSnapY = dTop }
                                                val dBottom = (ob[1] - gap) - cy2
                                                if (abs(dBottom) < minDistY) { minDistY = abs(dBottom); bestSnapY = dBottom }
                                                val dAlignT = ob[1] - cy1
                                                if (abs(dAlignT) < minDistY) { minDistY = abs(dAlignT); bestSnapY = dAlignT }
                                            }
                                        }
                                        if (bestSnapX != 0.0 || bestSnapY != 0.0) {
                                            effDx += bestSnapX
                                            effDy += bestSnapY
                                            snappedPt = Offset((mb0[0] + effDx).toFloat(), (mb0[1] + effDy).toFloat())
                                        }
                                    }

                                    snapTargetMm = snappedPt
                                    val updated = initialListSnapshot.mapIndexed { idx, p ->
                                        if (idx in draggingIndices) p.copy(x = p.x + effDx, y = p.y + effDy) else p
                                    }
                                    isDraggingOverlapping = hasCollisionOrUnder1Mm(updated, draggingIndices)
                                    onPlacedPartsChange(updated)
                                }
                            } else if (boxSelectMode && selectionBoxStart != null) {
                                moved = true
                                selectionBoxEnd = Offset(curSheetX, curSheetY)
                            } else {
                                if (hypot(curPos.x - startPos.x, curPos.y - startPos.y) > 8f) moved = true
                                val pan = change.position - change.previousPosition
                                onPanOffsetChange(Offset(latestPanOffset.x + pan.x, latestPanOffset.y + pan.y))
                            }
                            // === END БЛОК 6 ===
                        }


                        // === БЛОК 7: ЗАВЕРШЕНИЕ ЖЕСТА (ОТПУСКАНИЕ ПАЛЬЦА, РАМКА И КЛИК / ДВОЙНОЙ ТАП НА ДЕТАЛЬ) ===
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
                                lastTapTimeMs = 0L
                                if (isFullScreenMode && hitIdx != -1) {
                                    val b = getPartBoundsMm(latestPlacedParts[hitIdx])
                                    val pwMm = (b[2] - b[0]).coerceAtLeast(5.0).toFloat()
                                    val phMm = (b[3] - b[1]).coerceAtLeast(5.0).toFloat()
                                    val targetZoom = minOf(
                                        (size.width * 0.78f) / (pwMm * baseScale),
                                        (size.height * 0.78f) / (phMm * baseScale)
                                    ).coerceIn(1.2f, 25f)
                                    val cxPx = (((b[0] + b[2]) * 0.5).toFloat()) * baseScale
                                    val cyPx = (((b[1] + b[3]) * 0.5).toFloat()) * baseScale
                                    onSelectedIndicesChange(setOf(hitIdx))
                                    onZoomScaleChange(targetZoom)
                                    onPanOffsetChange(Offset(size.width * 0.5f - cxPx * targetZoom, size.height * 0.5f - cyPx * targetZoom))
                                } else {
                                    onZoomScaleChange(1f)
                                    onPanOffsetChange(Offset.Zero)
                                }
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
            // === END БЛОК 7 ===


            // === БЛОК 8: БЫСТРАЯ ОТРИСОВКА ЛИСТА, СЕТКИ И 300+ ДЕТАЛЕЙ ЧЕРЕЗ КЭШ PATH ===
            val cachedSheetPaths = remember(placedParts, selectedIndices) {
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
                        val sx = lx * mx
                        val sy = (placed.part.height - ly) * my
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
                                    val sweep = if (entity.isFullCircle) {
                                        360.0
                                    } else if (entity.isClockwise) {
                                        ((entity.startAngleDeg - entity.endAngleDeg + 360.0) % 360.0)
                                    } else {
                                        ((entity.endAngleDeg - entity.startAngleDeg + 360.0) % 360.0)
                                    }
                                    val dir = if (!entity.isFullCircle && entity.isClockwise) -1.0 else 1.0
                                    val p0 = trMm(
                                        entity.center.x + entity.radius * cos(Math.toRadians(entity.startAngleDeg)),
                                        entity.center.y + entity.radius * sin(Math.toRadians(entity.startAngleDeg))
                                    )
                                    targetPath.moveTo(p0.x, p0.y)
                                    for (st in 1..steps) {
                                        val a = Math.toRadians(entity.startAngleDeg + dir * sweep * st / steps)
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

                drawContext.canvas.save()
                drawContext.canvas.scale(scale, scale)
                drawPath(cachedSheetPaths[0], Color(0xFF10B981), style = Stroke(width = baseSwMm))
                drawPath(cachedSheetPaths[1], Color(0xFF38BDF8), style = Stroke(width = baseSwMm))
                drawPath(cachedSheetPaths[2], Color(0xFFFACC15), style = Stroke(width = baseSwMm))
                drawPath(cachedSheetPaths[3], Color(0xFFEF4444), style = Stroke(width = baseSwMm, pathEffect = gridDashMm))
                drawContext.canvas.restore()

                placedParts.forEachIndexed { index, placed ->
                    val isSelected = index in selectedIndices
                    val rad = Math.toRadians(placed.rotationAngle)
                    val cosA = cos(rad); val sinA = sin(rad)
                    val mx = if (placed.mirrorX) -1.0 else 1.0
                    val my = if (placed.mirrorY) -1.0 else 1.0

                    fun transform(lx: Double, ly: Double): Offset {
                        val sx = lx * mx
                        val sy = (placed.part.height - ly) * my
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
                                        val sweep = if (entity.isFullCircle) {
                                            360.0
                                        } else if (entity.isClockwise) {
                                            ((entity.startAngleDeg - entity.endAngleDeg + 360.0) % 360.0)
                                        } else {
                                            ((entity.endAngleDeg - entity.startAngleDeg + 360.0) % 360.0)
                                        }
                                        val dir = if (!entity.isFullCircle && entity.isClockwise) -1.0 else 1.0
                                        var prevPt = transform(
                                            entity.center.x + entity.radius * cos(Math.toRadians(entity.startAngleDeg)),
                                            entity.center.y + entity.radius * sin(Math.toRadians(entity.startAngleDeg))
                                        )
                                        for (st in 1..steps) {
                                            val a = Math.toRadians(entity.startAngleDeg + dir * sweep * st / steps)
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

                        
                        // === БЛОК 9: ОТРИСОВКА ВРЕЗОК (ПО ПРЯМОЙ И ПО ДУГЕ В СЕРЕДИНУ ГРАНИ), ПЕРЕМЫЧЕК, ТРАЕКТОРИИ И МАГНИТА ===
                        if (showLeadIns && !placed.isGridCut && !contour.isEngraving && contour.entities.isNotEmpty()) {
                            val first = contour.entities.first()
                            val rawLeadLen = if (contour.isHole) currentCfg.holeLeadInLength else currentCfg.outerLeadInLength
                            val leadSw = (2.2f / zoomScale).coerceAtLeast(1f)
                            val dotR = (3.5f / zoomScale).coerceAtLeast(1.5f)

                            if (first is DxfEntity.Arc && first.isFullCircle) {
                                val isMicroThickHole = contour.isHole && currentCfg.thickness >= 6.0 && (first.radius * 2.0) < currentCfg.thickness
                                val effLead = if (isMicroThickHole) first.radius else rawLeadLen.coerceAtMost(first.radius * 0.85)
                                val pr = if (contour.isHole) (first.radius - effLead).coerceAtLeast(0.0) else (first.radius + effLead)
                                val pStartPx = transform(first.center.x + pr, first.center.y)
                                val pEndPx = transform(first.center.x + first.radius, first.center.y)
                                if (currentCfg.arcLeadIn && effLead > 0.3 && !isMicroThickHole) {
                                    val arcSteps = 10
                                    val arcR = effLead * 0.5
                                    val arcCx = first.center.x + (if (contour.isHole) first.radius - arcR else first.radius + arcR)
                                    val arcCy = first.center.y - arcR
                                    var prevA = transform(arcCx - arcR, arcCy)
                                    for (st in 1..arcSteps) {
                                        val a = Math.toRadians(180.0 - 90.0 * st / arcSteps)
                                        val nextA = transform(arcCx + arcR * cos(a), arcCy + arcR * sin(a))
                                        drawLine(Color(0xFF00E5FF), prevA, nextA, strokeWidth = leadSw)
                                        prevA = nextA
                                    }
                                    drawCircle(Color(0xFFFF1744), radius = dotR, center = transform(arcCx - arcR, arcCy))
                                } else {
                                    drawLine(Color(0xFF00E5FF), pStartPx, pEndPx, strokeWidth = leadSw)
                                    drawCircle(Color(0xFFFF1744), radius = dotR, center = pStartPx)
                                }
                            } else {
                                var area2 = 0.0
                                contour.entities.forEach { e -> area2 += (e.start.x * e.end.y - e.end.x * e.start.y) }
                                val isCcw = area2 >= 0.0
                                val longestLine = contour.entities.filterIsInstance<DxfEntity.Line>()
                                    .maxByOrNull { hypot(it.end.x - it.start.x, it.end.y - it.start.y) }

                                if (longestLine != null) {
                                    val dx = longestLine.end.x - longestLine.start.x
                                    val dy = longestLine.end.y - longestLine.start.y
                                    val segLen = hypot(dx, dy).coerceAtLeast(1e-4)
                                    val tx = dx / segLen
                                    val ty = dy / segLen
                                    val outX = ty * (if (isCcw) 1.0 else -1.0)
                                    val outY = -tx * (if (isCcw) 1.0 else -1.0)
                                    val sideSign = if (contour.isHole) -1.0 else 1.0
                                    val nx = outX * sideSign
                                    val ny = outY * sideSign

                                    val entryX = (longestLine.start.x + longestLine.end.x) * 0.5
                                    val entryY = (longestLine.start.y + longestLine.end.y) * 0.5
                                    val effLead = rawLeadLen.coerceAtMost(segLen * 0.42).coerceAtLeast(0.4)

                                    if (currentCfg.arcLeadIn && effLead >= 0.6) {
                                        val rArc = effLead
                                        val arcCenterX = entryX + nx * rArc
                                        val arcCenterY = entryY + ny * rArc
                                        val pPierce = Point2D(arcCenterX - tx * rArc, arcCenterY - ty * rArc)
                                        val arcSteps = 10
                                        var prevPt = transform(pPierce.x, pPierce.y)
                                        for (st in 1..arcSteps) {
                                            val ang = Math.toRadians(90.0 * st / arcSteps)
                                            val px = arcCenterX - tx * rArc * cos(ang) - nx * rArc * sin(ang)
                                            val py = arcCenterY - ty * rArc * cos(ang) - ny * rArc * sin(ang)
                                            val curPt = transform(px, py)
                                            drawLine(Color(0xFF00E5FF), prevPt, curPt, strokeWidth = leadSw)
                                            prevPt = curPt
                                        }
                                        drawCircle(Color(0xFFFF1744), radius = dotR, center = transform(pPierce.x, pPierce.y))
                                    } else {
                                        val pPierce = Point2D(entryX + nx * effLead, entryY + ny * effLead)
                                        val pStartPx = transform(pPierce.x, pPierce.y)
                                        val pEndPx = transform(entryX, entryY)
                                        drawLine(Color(0xFF00E5FF), pStartPx, pEndPx, strokeWidth = leadSw)
                                        drawCircle(Color(0xFFFF1744), radius = dotR, center = pStartPx)
                                    }
                                }
                            }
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
    // === END БЛОК 9 ===



                        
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

// === БЛОК 11: ПАНЕЛЬ ИКОНОК С ПРОКРУТКОЙ (КНОПКА ЭКРАНА ПЕРВАЯ СЛЕВА + УВЕЛИЧЕННЫЙ В 3 РАЗА РАЗМЕР) ===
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
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            color = bg,
            border = androidx.compose.foundation.BorderStroke(1.5.dp, if (isActive) activeGreen else Color(0xFF334155))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Canvas(modifier = Modifier.size(36.dp)) { drawGlyph(fg) }
                androidx.compose.animation.AnimatedVisibility(visible = isExpanded) {
                    Text(
                        text = label,
                        color = fg,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
    @Composable
    fun AllToolIcons() {
        if (showExpandButton) {
            ToolIconChip("screen", "На весь экран", false, onOpenFullScreen) { c ->
                val sw = 3.2f
                drawLine(c, Offset(4f, 4f), Offset(14f, 4f), strokeWidth = sw)
                drawLine(c, Offset(4f, 4f), Offset(4f, 14f), strokeWidth = sw)
                drawLine(c, Offset(size.width - 4f, 4f), Offset(size.width - 14f, 4f), strokeWidth = sw)
                drawLine(c, Offset(size.width - 4f, 4f), Offset(size.width - 4f, 14f), strokeWidth = sw)
                drawLine(c, Offset(4f, size.height - 4f), Offset(14f, size.height - 4f), strokeWidth = sw)
                drawLine(c, Offset(4f, size.height - 4f), Offset(4f, size.height - 14f), strokeWidth = sw)
                drawLine(c, Offset(size.width - 4f, size.height - 4f), Offset(size.width - 14f, size.height - 4f), strokeWidth = sw)
                drawLine(c, Offset(size.width - 4f, size.height - 4f), Offset(size.width - 4f, size.height - 14f), strokeWidth = sw)
            }
        }
        if (zoomScale > 1.05f) {
            Surface(
                onClick = onResetZoom,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                color = activeGreen
            ) {
                Text(
                    text = "${(zoomScale * 100).roundToInt()}%",
                    color = Color(0xFF090D16),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp)
                )
            }
        }
        if (!showExpandButton) {
            ToolIconChip("move", "Двигать", movePartsMode, {
                val next = !movePartsMode
                onMovePartsModeChange(next)
                if (next) { onBoxSelectModeChange(false); onMultiSelectTapModeChange(false); onHatchTapModeChange(false); onContourEngraveModeChange(false) }
            }) { c ->
                val cx = size.width * 0.5f; val cy = size.height * 0.5f
                drawLine(c, Offset(4f, cy), Offset(size.width - 4f, cy), strokeWidth = 3.2f)
                drawLine(c, Offset(cx, 4f), Offset(cx, size.height - 4f), strokeWidth = 3.2f)
            }
        }
        ToolIconChip("path", "Траектория", showCutPath, { onShowCutPathChange(!showCutPath) }) { c ->
            drawCircle(c, radius = 4.5f, center = Offset(6f, size.height - 6f))
            drawCircle(c, radius = 4.5f, center = Offset(size.width - 6f, 6f))
            drawLine(c, Offset(6f, size.height - 6f), Offset(size.width * 0.5f, size.height * 0.5f), strokeWidth = 3.2f)
            drawLine(c, Offset(size.width * 0.5f, size.height * 0.5f), Offset(size.width - 6f, 6f), strokeWidth = 3.2f)
        }
        ToolIconChip("lead", "Врезка", showLeadIns, { onShowLeadInsChange(!showLeadIns) }) { c ->
            drawCircle(c, radius = 10f, center = Offset(size.width * 0.65f, size.height * 0.5f), style = Stroke(3.2f))
            drawLine(c, Offset(4f, size.height - 4f), Offset(size.width * 0.45f, size.height * 0.55f), strokeWidth = 3.4f)
        }
        ToolIconChip("hatch", "Штрих", hatchTapMode, {
            val next = !hatchTapMode
            onHatchTapModeChange(next)
            if (next) { onBoxSelectModeChange(false); onMultiSelectTapModeChange(false); onContourEngraveModeChange(false); onMovePartsModeChange(false) }
        }) { c ->
            drawRect(c, style = Stroke(2.8f))
            drawLine(c, Offset(4f, size.height * 0.5f), Offset(size.width * 0.5f, 4f), strokeWidth = 2.8f)
            drawLine(c, Offset(4f, size.height - 4f), Offset(size.width - 4f, 4f), strokeWidth = 2.8f)
            drawLine(c, Offset(size.width * 0.5f, size.height - 4f), Offset(size.width - 4f, size.height * 0.5f), strokeWidth = 2.8f)
        }
        ToolIconChip("engrave", "Гравировка", contourEngraveMode, {
            val next = !contourEngraveMode
            onContourEngraveModeChange(next)
            if (next) { onBoxSelectModeChange(false); onMultiSelectTapModeChange(false); onHatchTapModeChange(false); onMovePartsModeChange(false) }
        }) { c ->
            drawLine(c, Offset(size.width * 0.5f, 3f), Offset(size.width * 0.5f, size.height * 0.65f), strokeWidth = 3.4f)
            drawLine(c, Offset(size.width * 0.3f, size.height * 0.45f), Offset(size.width * 0.5f, size.height * 0.68f), strokeWidth = 3.0f)
            drawLine(c, Offset(size.width * 0.7f, size.height * 0.45f), Offset(size.width * 0.5f, size.height * 0.68f), strokeWidth = 3.0f)
            drawLine(c, Offset(4f, size.height - 4f), Offset(size.width - 4f, size.height - 4f), strokeWidth = 3.2f)
        }
        ToolIconChip("mj", "Перемычки", showMicrojointsOverlay, { onShowMicrojointsOverlayChange(!showMicrojointsOverlay) }) { c ->
            drawLine(c, Offset(3f, size.height * 0.5f), Offset(size.width * 0.36f, size.height * 0.5f), strokeWidth = 3.6f)
            drawLine(c, Offset(size.width * 0.64f, size.height * 0.5f), Offset(size.width - 3f, size.height * 0.5f), strokeWidth = 3.6f)
            drawCircle(c, radius = 4f, center = Offset(size.width * 0.5f, size.height * 0.5f))
        }
        ToolIconChip("box", "Рамка", boxSelectMode, {
            val next = !boxSelectMode
            onBoxSelectModeChange(next)
            if (next) { onMultiSelectTapModeChange(false); onHatchTapModeChange(false); onContourEngraveModeChange(false); onMovePartsModeChange(false) }
        }) { c ->
            drawRect(c, topLeft = Offset(4f, 4f), size = Size(size.width - 8f, size.height - 8f), style = Stroke(width = 3.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
        }
        ToolIconChip("multi", "Мульти", multiSelectTapMode, {
            val next = !multiSelectTapMode
            onMultiSelectTapModeChange(next)
            if (next) { onBoxSelectModeChange(false); onHatchTapModeChange(false); onContourEngraveModeChange(false); onMovePartsModeChange(false) }
        }) { c ->
            drawRect(c, topLeft = Offset(3f, 3f), size = Size(size.width * 0.58f, size.height * 0.58f), style = Stroke(3.0f))
            drawRect(c, topLeft = Offset(size.width * 0.36f, size.height * 0.36f), size = Size(size.width * 0.58f, size.height * 0.58f), style = Stroke(3.0f))
        }
        ToolIconChip("props", "Свойства", isPropsActive, onOpenProps) { c ->
            val rows = listOf(7f, size.height * 0.5f, size.height - 7f)
            rows.forEach { ry ->
                drawCircle(c, radius = 3.2f, center = Offset(5f, ry))
                drawLine(c, Offset(12f, ry), Offset(size.width - 4f, ry), strokeWidth = 3.2f)
            }
        }
    }

    if (verticalSidebar) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .background(Color(0xFF111827))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AllToolIcons()
        }
    }
}
// === END БЛОК 11 ===
