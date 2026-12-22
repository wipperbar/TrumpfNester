package com.example.trumpfnester

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

fun getPartBoundsMm(p: PlacedPart): List<Double> {
    val rad = Math.toRadians(p.rotationAngle)
    val cosA = cos(rad)
    val sinA = sin(rad)
    val mx = if (p.mirrorX) -1.0 else 1.0
    val my = if (p.mirrorY) -1.0 else 1.0
    val corners = listOf(
        0.0 to 0.0,
        p.part.width * mx to 0.0,
        0.0 to p.part.height * my,
        p.part.width * mx to p.part.height * my
    ).map { (cx, cy) -> (p.x + cx * cosA - cy * sinA) to (p.y + cx * sinA + cy * cosA) }
    return listOf(
        corners.minOf { it.first },
        corners.minOf { it.second },
        corners.maxOf { it.first },
        corners.maxOf { it.second }
    )
}

// Генерирует жёлтые линии штриховки внутри замкнутого контура по клику
fun buildHatchContourForClosedContour(contour: DxfContour, stepMm: Double = 4.0): DxfContour? {
    if (contour.entities.isEmpty()) return null
    val poly = mutableListOf<Point2D>()
    contour.entities.forEach { ent ->
        when (ent) {
            is DxfEntity.Line -> {
                if (poly.isEmpty()) poly.add(ent.start)
                poly.add(ent.end)
            }
            is DxfEntity.Arc -> {
                val steps = if (ent.isFullCircle) 36 else 12
                val startRad = Math.toRadians(ent.startAngleDeg)
                val sweepDeg = if (ent.isFullCircle) 360.0 else ((ent.endAngleDeg - ent.startAngleDeg + 360.0) % 360.0)
                for (i in 0..steps) {
                    val a = startRad + Math.toRadians(sweepDeg * i / steps)
                    poly.add(Point2D(ent.center.x + ent.radius * cos(a), ent.center.y + ent.radius * sin(a)))
                }
            }
        }
    }
    if (poly.size < 3) return null
    val minX = poly.minOf { it.x }
    val maxX = poly.maxOf { it.x }
    val minY = poly.minOf { it.y }
    val maxY = poly.maxOf { it.y }
    if (maxX - minX < 1.0 || maxY - minY < 1.0) return null

    val hatchLines = mutableListOf<DxfEntity>()
    var y = minY + stepMm
    while (y < maxY - 0.5) {
        val xs = mutableListOf<Double>()
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            if ((a.y <= y && b.y > y) || (b.y <= y && a.y > y)) {
                val t = (y - a.y) / (b.y - a.y)
                xs.add(a.x + t * (b.x - a.x))
            }
        }
        xs.sort()
        var k = 0
        while (k + 1 < xs.size) {
            val x1 = xs[k] + 0.4
            val x2 = xs[k + 1] - 0.4
            if (x2 - x1 > 0.8) {
                hatchLines.add(DxfEntity.Line(Point2D(x1, y), Point2D(x2, y)))
            }
            k += 2
        }
        y += stepMm
    }
    return if (hatchLines.isNotEmpty()) DxfContour(entities = hatchLines, isHole = false, isEngraving = true) else null
}

// Находит закрытый контур внутри детали по точке клика на листе и добавляет/убирает жёлтую штриховку
fun toggleHatchAtPoint(placed: PlacedPart, sheetX: Double, sheetY: Double): PlacedPart {
    val rad = Math.toRadians(placed.rotationAngle)
    val cosA = cos(rad)
    val sinA = sin(rad)
    val mx = if (placed.mirrorX) -1.0 else 1.0
    val my = if (placed.mirrorY) -1.0 else 1.0

    val dx = sheetX - placed.x
    val dy = sheetY - placed.y
    val localX = (dx * cosA + dy * sinA) * mx
    val localY = (-dx * sinA + dy * cosA) * my

    // Ищем самый маленький замкнутый контур резки, содержащий точку клика
    var bestIdx = -1
    var bestArea = Double.MAX_VALUE
    placed.part.contours.forEachIndexed { idx, c ->
        if (!c.isEngraving && c.entities.isNotEmpty()) {
            val pts = c.entities.flatMap { listOf(it.start, it.end) } +
                c.entities.filterIsInstance<DxfEntity.Arc>().flatMap {
                    listOf(Point2D(it.center.x - it.radius, it.center.y - it.radius), Point2D(it.center.x + it.radius, it.center.y + it.radius))
                }
            val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }
            val minY = pts.minOf { it.y }; val maxY = pts.maxOf { it.y }
            if (localX in minX..maxX && localY in minY..maxY) {
                val area = (maxX - minX) * (maxY - minY)
                if (area < bestArea) {
                    bestArea = area
                    bestIdx = idx
                }
            }
        }
    }

    if (bestIdx == -1) return placed
    val targetContour = placed.part.contours[bestIdx]
    val hatch = buildHatchContourForClosedContour(targetContour) ?: return placed

    val newContours = placed.part.contours.toMutableList()
    // Если внутри этого контура уже есть штриховка — убираем её (переключатель), иначе добавляем
    val existingHatchIdx = newContours.indexOfFirst { c ->
        c.isEngraving && c.entities.isNotEmpty() && run {
            val firstPt = c.entities.first().start
            val targetPts = targetContour.entities.flatMap { listOf(it.start, it.end) } +
                targetContour.entities.filterIsInstance<DxfEntity.Arc>().flatMap {
                    listOf(Point2D(it.center.x - it.radius, it.center.y - it.radius), Point2D(it.center.x + it.radius, it.center.y + it.radius))
                }
            firstPt.x in targetPts.minOf { it.x }..targetPts.maxOf { it.x } &&
                firstPt.y in targetPts.minOf { it.y }..targetPts.maxOf { it.y }
        }
    }

    if (existingHatchIdx != -1) {
        newContours.removeAt(existingHatchIdx)
    } else {
        newContours.add(hatch)
    }
    return placed.copy(part = placed.part.copy(contours = newContours))
}
@Composable
fun SelectedPartControls(
    placedParts: List<PlacedPart>,
    selectedIndices: Set<Int>,
    onPlacedPartsChange: (List<PlacedPart>) -> Unit,
    onSelectedIndicesChange: (Set<Int>) -> Unit,
    onToggleMirror: (Int, Boolean) -> Unit,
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
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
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
                            "%s (X:%.1f, Y:%.1f | %.0f°)",
                            sel.part.name, sel.x, sel.y, sel.rotationAngle
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { onSelectedIndicesChange(emptySet()) },
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) { Text("Снять выбор", style = MaterialTheme.typography.labelSmall) }
                }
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
                        modifier = Modifier.weight(1.1f)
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
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = sel.mirrorX,
                        onClick = { onToggleMirror(selIdx, true) },
                        label = { Text("Зерк. X", maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = sel.mirrorY,
                        onClick = { onToggleMirror(selIdx, false) },
                        label = { Text("Зерк. Y", maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = onOpenSnapDialog,
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("Магнит (мм)", maxLines = 1) }
                    Button(
                        onClick = { onRequestDeletePart(selIdx) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) { Text("Удалить", maxLines = 1) }
                }
            }
        }
    } else {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Выделена группа: ${validSel.size} шт. (тяните пальцем по листу)", style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = { onSelectedIndicesChange(emptySet()) }) { Text("Снять") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = onOpenSnapDialog,
                        modifier = Modifier.weight(1f)
                    ) { Text("Примагнитить на расстояние", maxLines = 1) }
                    Button(
                        onClick = {
                            val toRemove = validSel.toSet()
                            onPlacedPartsChange(placedParts.filterIndexed { i, _ -> i !in toRemove })
                            onSelectedIndicesChange(emptySet())
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) { Text("Удалить группу", maxLines = 1) }
                }
            }
        }
    }
}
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
    zoomScale: Float,
    onZoomScaleChange: (Float) -> Unit,
    panOffset: Offset,
    onPanOffsetChange: (Offset) -> Unit,
    onOpenFullScreen: () -> Unit,
    onOpenSnapDialog: () -> Unit,
    onRequestDeletePart: (Int) -> Unit
) {
    var lastTapTimeMs by remember { mutableLongStateOf(0L) }
    var selectionBoxStart by remember { mutableStateOf<Offset?>(null) }
    var selectionBoxEnd by remember { mutableStateOf<Offset?>(null) }
    var snapTargetMm by remember { mutableStateOf<Offset?>(null) }
    var longPressMenuPartIndex by remember { mutableIntStateOf(-1) }
    var longPressSheetPt by remember { mutableStateOf(Offset.Zero) }

    val latestPlacedParts by rememberUpdatedState(placedParts)
    val latestSelectedIndices by rememberUpdatedState(selectedIndices)
    val latestZoomScale by rememberUpdatedState(zoomScale)
    val latestPanOffset by rememberUpdatedState(panOffset)

    Box(
        modifier = modifier
            .background(Color(0xFF181818))
            .clipToBounds()
            .pointerInput(sW, sH, currentCfg, multiSelectTapMode, boxSelectMode, hatchTapMode) {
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

                    var draggingIndices: Set<Int> = emptySet()
                    if (!boxSelectMode && !hatchTapMode) {
                        if (hitIdx != -1 && hitIdx in latestSelectedIndices) {
                            draggingIndices = latestSelectedIndices
                        } else if (hitIdx != -1) {
                            draggingIndices = setOf(hitIdx)
                        }
                    }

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

                            if (!moved && !longPressTriggered && hitIdx != -1 && !boxSelectMode && !hatchTapMode &&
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
                                    val dxMm = (delta.x / latestZoomScale) / baseScale
                                    val dyMm = (delta.y / latestZoomScale) / baseScale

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

                                    if (draggingIndices.size == 1) {
                                        val singleIdx = draggingIndices.first()
                                        val cur = mut[singleIdx]
                                        val curBounds = getPartBoundsMm(cur)
                                        val snapDist = 10.0 / latestZoomScale
                                        val margin = currentCfg.edgeMargin
                                        val gap = currentCfg.partSpacing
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
                                            mut[singleIdx] = cur.copy(x = cur.x + adjX, y = cur.y + adjY)
                                            val fb = getPartBoundsMm(mut[singleIdx])
                                            snapTargetMm = Offset(
                                                (snappedX ?: ((fb[0] + fb[2]) / 2.0)).toFloat(),
                                                (snappedY ?: ((fb[1] + fb[3]) / 2.0)).toFloat()
                                            )
                                        } else {
                                            snapTargetMm = null
                                        }
                                    }
                                    onPlacedPartsChange(mut)
                                } else if (latestZoomScale > 1f) {
                                    onPanOffsetChange(latestPanOffset + delta)
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    snapTargetMm = null

                    if (boxSelectMode && selectionBoxStart != null && selectionBoxEnd != null) {
                        val s1 = selectionBoxStart!!
                        val s2 = selectionBoxEnd!!
                        val rx1 = minOf(s1.x, s2.x); val rx2 = maxOf(s1.x, s2.x)
                        val ry1 = minOf(s1.y, s2.y); val ry2 = maxOf(s1.y, s2.y)
                        val inside = latestPlacedParts.indices.filter { idx ->
                            !latestPlacedParts[idx].isGridCut && run {
                                val b = getPartBoundsMm(latestPlacedParts[idx])
                                val cx = (b[0] + b[2]) / 2.0
                                val cy = (b[1] + b[3]) / 2.0
                                cx in rx1..rx2 && cy in ry1..ry2
                            }
                        }.toSet()
                        onSelectedIndicesChange(inside)
                        selectionBoxStart = null
                        selectionBoxEnd = null
                        onBoxSelectModeChange(false)
                    } else if (!moved && !isMultiTouch && !longPressTriggered) {
                        val now = System.currentTimeMillis()
                        if (hitIdx != -1) {
                            if (hatchTapMode) {
                                val updatedPart = toggleHatchAtPoint(latestPlacedParts[hitIdx], startSheetX.toDouble(), startSheetY.toDouble())
                                val targetName = updatedPart.part.name
                                onPlacedPartsChange(latestPlacedParts.map { p ->
                                    if (!p.isGridCut && p.part.name == targetName) p.copy(part = updatedPart.part) else p
                                })
                            } else if (multiSelectTapMode) {
                                onSelectedIndicesChange(
                                    if (hitIdx in latestSelectedIndices) latestSelectedIndices - hitIdx else latestSelectedIndices + hitIdx
                                )
                            } else {
                                onSelectedIndicesChange(setOf(hitIdx))
                            }
                        } else {
                            if (!multiSelectTapMode && !hatchTapMode) onSelectedIndicesChange(emptySet())
                            if (now - lastTapTimeMs < 300L) {
                                onZoomScaleChange(1f)
                                onPanOffsetChange(Offset.Zero)
                            }
                        }
                        lastTapTimeMs = now
                    }
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    transformOrigin = TransformOrigin(0f, 0f),
                    scaleX = zoomScale,
                    scaleY = zoomScale,
                    translationX = panOffset.x,
                    translationY = panOffset.y
                )
        ) {
            val scale = minOf(size.width / sW, size.height / sH)
            drawRect(color = Color.Gray, size = Size(sW * scale, sH * scale), style = Stroke(width = 2f / zoomScale))

            val marginPx = (currentCfg.edgeMargin.toFloat() * scale)
            if (marginPx > 0f && sW * scale > 2 * marginPx && sH * scale > 2 * marginPx) {
                drawRect(
                    color = Color(0x55FF9800),
                    topLeft = Offset(marginPx, marginPx),
                    size = Size((sW * scale) - 2 * marginPx, (sH * scale) - 2 * marginPx),
                    style = Stroke(width = 1.5f / zoomScale)
                )
            }

            placedParts.forEachIndexed { idx, placed ->
                val rad = Math.toRadians(placed.rotationAngle)
                val cosA = cos(rad); val sinA = sin(rad)
                val mx = if (placed.mirrorX) -1.0 else 1.0; val my = if (placed.mirrorY) -1.0 else 1.0

                fun transform(px: Double, py: Double): Offset {
                    val sx = px * mx; val sy = py * my
                    return Offset(((placed.x + sx * cosA - sy * sinA) * scale).toFloat(), ((placed.y + sx * sinA + sy * cosA) * scale).toFloat())
                }

                val isSelected = idx in selectedIndices
                val lineStroke = ((if (isSelected) 3.5f else 2f) / zoomScale).coerceAtLeast(0.5f)

                placed.part.contours.forEach { contour ->
                    val strokeColor = when {
                        placed.isGridCut -> Color(0xFFFF5252)
                        contour.isEngraving -> Color.Yellow
                        isSelected -> Color(0xFFFF9800)
                        else -> Color(0xFF00E676)
                    }
                    val dashEffect = if (placed.isGridCut) {
                        PathEffect.dashPathEffect(floatArrayOf(12f / zoomScale, 8f / zoomScale), 0f)
                    } else null

                    contour.entities.forEach { entity ->
                        when (entity) {
                            is DxfEntity.Line -> drawLine(
                                color = strokeColor,
                                start = transform(entity.start.x, entity.start.y),
                                end = transform(entity.end.x, entity.end.y),
                                strokeWidth = lineStroke,
                                pathEffect = dashEffect
                            )
                            is DxfEntity.Arc -> {
                                if (entity.isFullCircle) {
                                    drawCircle(
                                        color = strokeColor,
                                        radius = (entity.radius * scale).toFloat(),
                                        center = transform(entity.center.x, entity.center.y),
                                        style = Stroke(width = lineStroke, pathEffect = dashEffect)
                                    )
                                } else {
                                    val sweep = ((entity.endAngleDeg - entity.startAngleDeg + 360.0) % 360.0).toFloat()
                                    val topLeft = transform(entity.center.x - entity.radius, entity.center.y - entity.radius)
                                    val d = (entity.radius * 2 * scale).toFloat()
                                    drawArc(
                                        color = strokeColor,
                                        startAngle = (entity.startAngleDeg + placed.rotationAngle).toFloat(),
                                        sweepAngle = sweep,
                                        useCenter = false,
                                        topLeft = topLeft,
                                        size = Size(d, d),
                                        style = Stroke(width = lineStroke, pathEffect = dashEffect)
                                    )
                                }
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

            if (selectionBoxStart != null && selectionBoxEnd != null) {
                val s1 = selectionBoxStart!!
                val s2 = selectionBoxEnd!!
                val bx = minOf(s1.x, s2.x) * scale
                val by = minOf(s1.y, s2.y) * scale
                val bw = abs(s2.x - s1.x) * scale
                val bh = abs(s2.y - s1.y) * scale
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
        Row(
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SmallFloatingActionButton(
                onClick = {
                    val next = !hatchTapMode
                    onHatchTapModeChange(next)
                    if (next) { onBoxSelectModeChange(false); onMultiSelectTapModeChange(false) }
                },
                containerColor = if (hatchTapMode) Color(0xFFFFD600) else MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    text = "Штрих",
                    color = if (hatchTapMode) Color.Black else MaterialTheme.colorScheme.onSecondaryContainer,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }

            SmallFloatingActionButton(
                onClick = {
                    val next = !boxSelectMode
                    onBoxSelectModeChange(next)
                    if (next) { onMultiSelectTapModeChange(false); onHatchTapModeChange(false) }
                },
                containerColor = if (boxSelectMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
            ) { Text("Рамка", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp)) }

            SmallFloatingActionButton(
                onClick = {
                    val next = !multiSelectTapMode
                    onMultiSelectTapModeChange(next)
                    if (next) { onBoxSelectModeChange(false); onHatchTapModeChange(false) }
                },
                containerColor = if (multiSelectTapMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
            ) { Text("Мульти", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp)) }

            if (zoomScale > 1.05f) {
                SmallFloatingActionButton(onClick = { onZoomScaleChange(1f); onPanOffsetChange(Offset.Zero) }) {
                    Text("${(zoomScale * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp))
                }
            }
            if (showExpandButton) {
                SmallFloatingActionButton(onClick = { onZoomScaleChange(1f); onPanOffsetChange(Offset.Zero); onOpenFullScreen() }) {
                    Text("Экран", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp))
                }
            }
        }

        DropdownMenu(
            expanded = longPressMenuPartIndex in placedParts.indices,
            onDismissRequest = { longPressMenuPartIndex = -1 }
        ) {
            DropdownMenuItem(
                text = { Text("Перетащить (выделить)") },
                onClick = {
                    onSelectedIndicesChange(setOf(longPressMenuPartIndex))
                    longPressMenuPartIndex = -1
                }
            )
            DropdownMenuItem(
                text = { Text("Заштриховать контур (маркировка)") },
                onClick = {
                    val idx = longPressMenuPartIndex
                    if (idx in placedParts.indices) {
                        val updatedPart = toggleHatchAtPoint(placedParts[idx], longPressSheetPt.x.toDouble(), longPressSheetPt.y.toDouble())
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
}
