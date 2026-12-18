package com.example.trumpfnester

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                NesterScreen()
            }
        }
    }
}

@Composable
fun NesterScreen() {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var loadedLstFileName by remember { mutableStateOf<String?>(null) }

    var selectedMetal by remember { mutableStateOf(MetalType.BLACK_STEEL) }
    var sheetW by remember { mutableStateOf("2500") }
    var sheetH by remember { mutableStateOf("1250") }
    var thickness by remember { mutableStateOf("2.0") }
    var edgeMargin by remember { mutableStateOf("10") }
    var partSpacing by remember { mutableStateOf("5") }

    var showTechSettings by remember { mutableStateOf(false) }
    var kerfCorrection by remember { mutableStateOf(false) }
    var filmEvaporation by remember { mutableStateOf(false) }
    var pierceMode by remember { mutableStateOf(PierceMode.NORMAL) }
    var sprintLineCut by remember { mutableStateOf(false) }
    var outerLeadIn by remember { mutableStateOf("3.0") }
    var holeLeadIn by remember { mutableStateOf("2.0") }
    var arcLeadIn by remember { mutableStateOf(false) }
    var transitionMode by remember { mutableStateOf(TransitionMode.LIFT_HEAD) }
    var posLevel by remember { mutableStateOf("40.0") }
    var useMicrojoints by remember { mutableStateOf(true) }
    var prePierceAll by remember { mutableStateOf(true) }
    var sheetMeasure by remember { mutableStateOf(true) }
    var autoLoadSheet by remember { mutableStateOf(true) }

    var libraryParts by remember { mutableStateOf<List<DxfPart>>(emptyList()) }
    var libraryQtyInputs by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var librarySpacingInputs by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }

    var activeNestParts by remember { mutableStateOf<List<DxfPart>>(emptyList()) }
    var placedParts by remember { mutableStateOf<List<PlacedPart>>(emptyList()) }
    var showPlacedList by remember { mutableStateOf(false) }

    var showShapeDialog by remember { mutableStateOf(false) }
    var generatedPartForDxf by remember { mutableStateOf<DxfPart?>(null) }
    var isFullScreenCanvas by remember { mutableStateOf(false) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var selectedPartIndex by remember { mutableIntStateOf(-1) }
    var snapTargetMm by remember { mutableStateOf<Offset?>(null) }
    fun parseNum(text: String, fallback: Double): Double =
        text.replace(',', '.').trim().toDoubleOrNull() ?: fallback

    fun buildConfig() = SheetConfig(
        sheetWidth = parseNum(sheetW, 2500.0),
        sheetHeight = parseNum(sheetH, 1250.0),
        thickness = parseNum(thickness, 2.0),
        metalType = selectedMetal,
        edgeMargin = parseNum(edgeMargin, 10.0),
        partSpacing = parseNum(partSpacing, 5.0),
        kerfCorrection = kerfCorrection,
        filmEvaporation = filmEvaporation,
        pierceMode = pierceMode,
        sprintLineCut = sprintLineCut,
        outerLeadInLength = parseNum(outerLeadIn, 3.0),
        holeLeadInLength = parseNum(holeLeadIn, 2.0),
        arcLeadIn = arcLeadIn,
        transitionMode = transitionMode,
        posLevel = parseNum(posLevel, 40.0),
        useMicrojoints = useMicrojoints,
        prePierceAll = prePierceAll,
        sheetMeasure = sheetMeasure,
        autoLoadSheet = autoLoadSheet
    )

    val sW = parseNum(sheetW, 2500.0).toFloat().takeIf { it > 0f } ?: 2500f
    val sH = parseNum(sheetH, 1250.0).toFloat().takeIf { it > 0f } ?: 1250f
    val currentCfg = buildConfig()

    LaunchedEffect(sheetW, sheetH, edgeMargin, partSpacing, activeNestParts) {
        selectedPartIndex = -1
        if (activeNestParts.isNotEmpty()) {
            placedParts = NesterEngine.nest(activeNestParts, buildConfig())
        } else if (selectedTab == 0) {
            placedParts = emptyList()
        }
    }

    val dxfPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            var realName = "part_${libraryParts.size + 1}.dxf"
            context.contentResolver.query(it, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIdx != -1) realName = cursor.getString(nameIdx)
            }
            context.contentResolver.openInputStream(it)?.use { stream ->
                val foundParts = DxfParser.parseAll(stream, realName, 1)
                if (foundParts.isNotEmpty()) {
                    val startIdx = libraryParts.size
                    libraryParts = libraryParts + foundParts
                    val newQty = libraryQtyInputs.toMutableMap()
                    val newSpc = librarySpacingInputs.toMutableMap()
                    foundParts.indices.forEach { offset ->
                        newQty[startIdx + offset] = "1"
                        newSpc[startIdx + offset] = partSpacing
                    }
                    libraryQtyInputs = newQty
                    librarySpacingInputs = newSpc
                    Toast.makeText(context, "Загружено в библиотеку: ${foundParts.size} дет.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Контуры в DXF не найдены", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val lstOpener = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            var realName = "program.lst"
            context.contentResolver.query(it, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIdx != -1) realName = cursor.getString(nameIdx)
            }
            context.contentResolver.openInputStream(it)?.use { stream ->
                val parsed = LstParser.parse(stream, realName)
                if (parsed.placedParts.isNotEmpty()) {
                    selectedMetal = parsed.metalType
                    sheetW = String.format(Locale.US, "%.0f", parsed.sheetWidth)
                    sheetH = String.format(Locale.US, "%.0f", parsed.sheetHeight)
                    thickness = String.format(Locale.US, "%.1f", parsed.thickness)
                    libraryParts = parsed.parts
                    val newQ = mutableMapOf<Int, String>(); val newS = mutableMapOf<Int, String>()
                    parsed.parts.forEachIndexed { i, p -> newQ[i] = p.quantity.toString(); newS[i] = partSpacing }
                    libraryQtyInputs = newQ; librarySpacingInputs = newS
                    activeNestParts = emptyList()
                    placedParts = parsed.placedParts
                    loadedLstFileName = realName
                    zoomScale = 1f; panOffset = Offset.Zero
                    Toast.makeText(context, "Открыт .LST: ${parsed.placedParts.size} дет.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Детали в файле .LST не найдены", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val dxfExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        uri?.let {
            generatedPartForDxf?.let { part ->
                val dxfText = ShapeGenerator.exportToDxf(part)
                context.contentResolver.openOutputStream(it)?.use { out -> out.write(dxfText.toByteArray()) }
                Toast.makeText(context, "Чертёж .DXF сохранён!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // MIME-тип application/octet-stream гарантирует сохранение строго с расширением .lst без добавления .txt
    val lstSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        uri?.let {
            val progName = placedParts.firstOrNull()?.part?.name?.take(12) ?: "TRUMPF_3030"
            val lstContent = TrumpfLstGenerator.generateLst(progName, currentCfg, activeNestParts, placedParts)
            context.contentResolver.openOutputStream(it)?.use { out -> out.write(lstContent.toByteArray()) }
            Toast.makeText(context, "Файл .LST сохранен!", Toast.LENGTH_SHORT).show()
        }
    }

    fun getPartBoundsMm(p: PlacedPart): List<Double> {
        val rad = Math.toRadians(p.rotationAngle)
        val cosA = cos(rad); val sinA = sin(rad)
        val mx = if (p.mirrorX) -1.0 else 1.0; val my = if (p.mirrorY) -1.0 else 1.0
        val corners = listOf(
            0.0 to 0.0, p.part.width * mx to 0.0, 0.0 to p.part.height * my, p.part.width * mx to p.part.height * my
        ).map { (cx, cy) -> (p.x + cx * cosA - cy * sinA) to (p.y + cx * sinA + cy * cosA) }
        return listOf(corners.minOf { it.first }, corners.minOf { it.second }, corners.maxOf { it.first }, corners.maxOf { it.second })
    }

    @Composable
    fun PartPreviewThumb(part: DxfPart, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.background(Color(0xFF1E1E1E)).padding(4.dp)) {
            val pw = part.width.toFloat().takeIf { it > 0f } ?: 1f
            val ph = part.height.toFloat().takeIf { it > 0f } ?: 1f
            val sc = minOf(size.width / pw, size.height / ph)
            val offX = (size.width - pw * sc) / 2f
            val offY = (size.height - ph * sc) / 2f

            part.contours.forEach { contour ->
                val cColor = if (contour.isHole) Color.Yellow else Color.Green
                contour.entities.forEach { entity ->
                    when (entity) {
                        is DxfEntity.Line -> drawLine(
                            color = cColor,
                            start = Offset(offX + entity.start.x.toFloat() * sc, offY + entity.start.y.toFloat() * sc),
                            end = Offset(offX + entity.end.x.toFloat() * sc, offY + entity.end.y.toFloat() * sc),
                            strokeWidth = 2f
                        )
                        is DxfEntity.Arc -> {
                            if (entity.isFullCircle) {
                                drawCircle(
                                    color = cColor,
                                    radius = entity.radius.toFloat() * sc,
                                    center = Offset(offX + entity.center.x.toFloat() * sc, offY + entity.center.y.toFloat() * sc),
                                    style = Stroke(width = 2f)
                                )
                            } else {
                                val sweep = ((entity.endAngleDeg - entity.startAngleDeg + 360.0) % 360.0).toFloat()
                                val tl = Offset(offX + (entity.center.x - entity.radius).toFloat() * sc, offY + (entity.center.y - entity.radius).toFloat() * sc)
                                val d = entity.radius.toFloat() * 2f * sc
                                drawArc(cColor, entity.startAngleDeg.toFloat(), sweep, false, tl, Size(d, d), style = Stroke(width = 2f))
                            }
                        }
                    }
                }
            }
        }
    }
    @Composable
    fun SelectedPartControls() {
        if (selectedPartIndex in placedParts.indices) {
            val sel = placedParts[selectedPartIndex]
            var customAngleText by remember(selectedPartIndex, sel.rotationAngle) {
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
                                "%s (X:%.1f, Y:%.1f | %.1f°%s%s)",
                                sel.part.name, sel.x, sel.y, sel.rotationAngle,
                                if (sel.mirrorX) " | Зерк.X" else "",
                                if (sel.mirrorY) " | Зерк.Y" else ""
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { selectedPartIndex = -1; snapTargetMm = null },
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) { Text("Снять выбор", style = MaterialTheme.typography.labelSmall) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = customAngleText,
                            onValueChange = { txt ->
                                customAngleText = txt
                                val deg = parseNum(txt, sel.rotationAngle) % 360.0
                                placedParts = placedParts.toMutableList().apply { this[selectedPartIndex] = sel.copy(rotationAngle = deg) }
                            },
                            label = { Text("Угол (°)") },
                            singleLine = true,
                            modifier = Modifier.weight(1.1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                val nextDeg = (sel.rotationAngle + 45.0) % 360.0
                                placedParts = placedParts.toMutableList().apply { this[selectedPartIndex] = sel.copy(rotationAngle = nextDeg) }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) { Text("+45°") }
                        FilledTonalButton(
                            onClick = {
                                val nextDeg = (sel.rotationAngle + 90.0) % 360.0
                                placedParts = placedParts.toMutableList().apply { this[selectedPartIndex] = sel.copy(rotationAngle = nextDeg) }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) { Text("+90°") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = sel.mirrorX,
                            onClick = {
                                val newMx = !sel.mirrorX
                                val shiftX = if (newMx) sel.part.width else -sel.part.width
                                placedParts = placedParts.toMutableList().apply {
                                    this[selectedPartIndex] = sel.copy(x = (sel.x + shiftX).coerceIn(0.0, sW.toDouble()), mirrorX = newMx)
                                }
                            },
                            label = { Text("Зерк. X", maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = sel.mirrorY,
                            onClick = {
                                val newMy = !sel.mirrorY
                                val shiftY = if (newMy) sel.part.height else -sel.part.height
                                placedParts = placedParts.toMutableList().apply {
                                    this[selectedPartIndex] = sel.copy(y = (sel.y + shiftY).coerceIn(0.0, sH.toDouble()), mirrorY = newMy)
                                }
                            },
                            label = { Text("Зерк. Y", maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                placedParts = placedParts.toMutableList().apply { removeAt(selectedPartIndex) }
                                selectedPartIndex = -1
                                snapTargetMm = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) { Text("Удалить", maxLines = 1) }
                    }
                }
            }
        }
    }
    @Composable
    fun NestCanvasBox(modifier: Modifier, showExpandButton: Boolean) {
        var lastTapTimeMs by remember { mutableLongStateOf(0L) }

        Box(
            modifier = modifier
                .background(Color(0xFF181818))
                .clipToBounds()
                .pointerInput(sW, sH, currentCfg) {
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val downPos = firstDown.position
                        var moved = false
                        var isMultiTouch = false

                        val baseScale = minOf(size.width / sW, size.height / sH)
                        val startSheetX = ((downPos.x - panOffset.x) / zoomScale) / baseScale
                        val startSheetY = ((downPos.y - panOffset.y) / zoomScale) / baseScale

                        var draggingPartIdx = -1
                        if (selectedPartIndex in placedParts.indices) {
                            val b = getPartBoundsMm(placedParts[selectedPartIndex])
                            val cx = (b[0] + b[2]) / 2.0
                            val cy = (b[1] + b[3]) / 2.0
                            if (hypot(startSheetX - cx, startSheetY - cy) <= 45.0 / zoomScale ||
                                (startSheetX in (b[0] - 15.0)..(b[2] + 15.0) && startSheetY in (b[1] - 15.0)..(b[3] + 15.0))
                            ) {
                                draggingPartIdx = selectedPartIndex
                            }
                        }
                        if (draggingPartIdx == -1) {
                            draggingPartIdx = placedParts.indexOfLast { p ->
                                val b = getPartBoundsMm(p)
                                startSheetX in (b[0] - 12.0)..(b[2] + 12.0) && startSheetY in (b[1] - 12.0)..(b[3] + 12.0)
                            }
                        }
                        do {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.count { it.pressed }

                            if (activePointers >= 2) {
                                isMultiTouch = true
                                moved = true
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val newScale = (zoomScale * zoomChange).coerceIn(1f, 8f)
                                zoomScale = newScale
                                if (newScale > 1f) panOffset += panChange else panOffset = Offset.Zero
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (activePointers == 1 && !isMultiTouch) {
                                val change = event.changes.first()
                                val delta = change.position - change.previousPosition
                                if (hypot(change.position.x - downPos.x, change.position.y - downPos.y) > 8f) {
                                    moved = true
                                }

                                if (moved) {
                                    change.consume()
                                    if (draggingPartIdx in placedParts.indices) {
                                        selectedPartIndex = draggingPartIdx
                                        val dxMm = (delta.x / zoomScale) / baseScale
                                        val dyMm = (delta.y / zoomScale) / baseScale
                                        val cur = placedParts[draggingPartIdx]

                                        var candX = (cur.x + dxMm).coerceIn(0.0, sW.toDouble())
                                        var candY = (cur.y + dyMm).coerceIn(0.0, sH.toDouble())

                                        val curBounds = getPartBoundsMm(cur.copy(x = candX, y = candY))
                                        val offsetLeft = candX - curBounds[0]
                                        val offsetRight = curBounds[2] - candX
                                        val offsetTop = candY - curBounds[1]
                                        val offsetBottom = curBounds[3] - candY

                                        val snapDist = 12.0 / zoomScale
                                        val margin = currentCfg.edgeMargin
                                        val gap = currentCfg.partSpacing
                                        var snappedX: Double? = null
                                        var snappedY: Double? = null

                                        val targetLeft = mutableListOf(margin)
                                        val targetRight = mutableListOf(sW - margin)
                                        val targetTop = mutableListOf(margin)
                                        val targetBottom = mutableListOf(sH - margin)

                                        placedParts.forEachIndexed { idx, other ->
                                            if (idx != draggingPartIdx) {
                                                val ob = getPartBoundsMm(other)
                                                targetLeft.add(ob[2] + gap); targetLeft.add(ob[0])
                                                targetRight.add(ob[0] - gap); targetRight.add(ob[2])
                                                targetTop.add(ob[3] + gap); targetTop.add(ob[1])
                                                targetBottom.add(ob[1] - gap); targetBottom.add(ob[3])
                                            }
                                        }

                                        for (tx in targetLeft) if (abs(curBounds[0] - tx) < snapDist) { candX = tx + offsetLeft; snappedX = tx; break }
                                        if (snappedX == null) for (tx in targetRight) if (abs(curBounds[2] - tx) < snapDist) { candX = tx - offsetRight; snappedX = tx; break }
                                        for (ty in targetTop) if (abs(curBounds[1] - ty) < snapDist) { candY = ty + offsetTop; snappedY = ty; break }
                                        if (snappedY == null) for (ty in targetBottom) if (abs(curBounds[3] - ty) < snapDist) { candY = ty - offsetBottom; snappedY = ty; break }

                                        val finalBounds = getPartBoundsMm(cur.copy(x = candX, y = candY))
                                        snapTargetMm = if (snappedX != null || snappedY != null) {
                                            Offset(
                                                (snappedX ?: ((finalBounds[0] + finalBounds[2]) / 2.0)).toFloat(),
                                                (snappedY ?: ((finalBounds[1] + finalBounds[3]) / 2.0)).toFloat()
                                            )
                                        } else null

                                        placedParts = placedParts.toMutableList().apply { this[draggingPartIdx] = cur.copy(x = candX, y = candY) }
                                    } else if (zoomScale > 1f) {
                                        panOffset += delta
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        snapTargetMm = null

                        if (!moved && !isMultiTouch) {
                            val now = System.currentTimeMillis()
                            if (draggingPartIdx != -1) {
                                selectedPartIndex = draggingPartIdx
                            } else {
                                selectedPartIndex = -1
                                if (now - lastTapTimeMs < 300L) {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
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

                    val isSelected = (idx == selectedPartIndex)
                    val partColor = when {
                        isSelected -> Color(0xFFFF9800)
                        placed.rotationAngle == 0.0 && !placed.mirrorX && !placed.mirrorY -> Color.Green
                        else -> Color.Cyan
                    }
                    val lineStroke = ((if (isSelected) 3.5f else 2f) / zoomScale).coerceAtLeast(0.5f)

                    placed.part.contours.forEach { contour ->
                        contour.entities.forEach { entity ->
                            when (entity) {
                                is DxfEntity.Line -> drawLine(partColor, transform(entity.start.x, entity.start.y), transform(entity.end.x, entity.end.y), lineStroke)
                                is DxfEntity.Arc -> {
                                    if (entity.isFullCircle) {
                                        drawCircle(if (isSelected) Color(0xFFFF9800) else Color.Yellow, (entity.radius * scale).toFloat(), transform(entity.center.x, entity.center.y), style = Stroke(width = lineStroke))
                                    } else {
                                        val sweep = ((entity.endAngleDeg - entity.startAngleDeg + 360.0) % 360.0).toFloat()
                                        val topLeft = transform(entity.center.x - entity.radius, entity.center.y - entity.radius)
                                        val d = (entity.radius * 2 * scale).toFloat()
                                        drawArc(partColor, (entity.startAngleDeg + placed.rotationAngle).toFloat(), sweep, false, topLeft, Size(d, d), style = Stroke(width = lineStroke))
                                    }
                                }
                            }
                        }
                    }

                    if (isSelected) {
                        val b = getPartBoundsMm(placed)
                        val centerPx = Offset(
                            (((b[0] + b[2]) / 2.0) * scale).toFloat(),
                            (((b[1] + b[3]) / 2.0) * scale).toFloat()
                        )
                        val rOuter = 18f / zoomScale; val rInner = 8f / zoomScale; val crossLen = 26f / zoomScale; val sw = 2f / zoomScale
                        drawCircle(Color(0x33FF9800), rOuter, centerPx)
                        drawCircle(Color(0xFFFF9800), rOuter, centerPx, style = Stroke(width = sw))
                        drawCircle(Color(0xFFFF9800), rInner, centerPx, style = Stroke(width = sw))
                        drawLine(Color(0xFFFF9800), Offset(centerPx.x - crossLen, centerPx.y), Offset(centerPx.x + crossLen, centerPx.y), sw)
                        drawLine(Color(0xFFFF9800), Offset(centerPx.x, centerPx.y - crossLen), Offset(centerPx.x, centerPx.y + crossLen), sw)
                    }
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
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (zoomScale > 1.05f) {
                    SmallFloatingActionButton(onClick = { zoomScale = 1f; panOffset = Offset.Zero }) {
                        Text("100%", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp))
                    }
                }
                if (showExpandButton) {
                    SmallFloatingActionButton(onClick = { zoomScale = 1f; panOffset = Offset.Zero; isFullScreenCanvas = true }) {
                        Text("Во весь экран", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp))
                    }
                }
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState(), enabled = selectedPartIndex == -1),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("TRUMPF TruLaser 3030 (3200 Вт)", style = MaterialTheme.typography.titleLarge)
        Text("Автор: Василий Трумпф", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)

        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Новый раскрой (DXF)") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Редактор .LST") })
        }

        if (selectedTab == 1) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = loadedLstFileName?.let { "Открыт файл: $it" } ?: "Откройте готовый файл .LST для редактирования раскладки",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Button(onClick = { lstOpener.launch("*/*") }, modifier = Modifier.fillMaxWidth()) {
                        Text("Открыть готовый .LST")
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetalType.entries.forEach { metal ->
                FilterChip(
                    selected = selectedMetal == metal,
                    onClick = {
                        selectedMetal = metal
                        if (metal == MetalType.STAINLESS && parseNum(thickness, 2.0) > 12.7) thickness = "2.0"
                    },
                    label = { Text(metal.displayName) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        val availableThicknesses = when (selectedMetal) {
            MetalType.STAINLESS -> listOf("1.0", "1.3", "1.5", "2.0", "2.5", "3.0", "3.5", "4.0", "4.5", "5.0", "6.0", "8.0", "10.0", "12.0", "12.7")
            MetalType.BLACK_STEEL -> listOf("1.0", "1.3", "1.5", "2.0", "2.5", "3.0", "3.5", "4.0", "4.5", "5.0", "6.0", "8.0", "10.0", "12.0", "12.7", "15.0", "16.0", "19.0", "20.0")
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            availableThicknesses.forEach { thickItem ->
                FilterChip(selected = thickness == thickItem, onClick = { thickness = thickItem }, label = { Text("$thickItem мм") })
            }
        }

        Text(
            text = "Технология станка: ${currentCfg.getTrumpfTechTable()}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )
        OutlinedButton(onClick = { showTechSettings = !showTechSettings }, modifier = Modifier.fillMaxWidth()) {
            Text(if (showTechSettings) "▲ Скрыть настройки технологии" else "▼ Настройки технологии (Врезка, Прожиг, Выпаривание)")
        }

        if (showTechSettings) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Корректировка траектории (TC_LASERCORR)", modifier = Modifier.weight(1f))
                        Switch(checked = kerfCorrection, onCheckedChange = { kerfCorrection = it })
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Выпаривание плёнки (ABDAMPFEN 400)", modifier = Modifier.weight(1f))
                        Switch(checked = filmEvaporation, onCheckedChange = { filmEvaporation = it })
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Скоростной режим (SprintLine 110)", modifier = Modifier.weight(1f))
                        Switch(checked = sprintLineCut, onCheckedChange = { sprintLineCut = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PierceMode.entries.forEach { mode ->
                            FilterChip(selected = pierceMode == mode, onClick = { pierceMode = mode }, label = { Text(mode.label, maxLines = 1) }, modifier = Modifier.weight(1f))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = outerLeadIn, onValueChange = { outerLeadIn = it }, label = { Text("Наруж. (мм)") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = holeLeadIn, onValueChange = { holeLeadIn = it }, label = { Text("Отверст. (мм)") }, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Дуговая врезка G02", modifier = Modifier.weight(1f))
                        Switch(checked = arcLeadIn, onCheckedChange = { arcLeadIn = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TransitionMode.entries.forEach { tMode ->
                            FilterChip(selected = transitionMode == tMode, onClick = { transitionMode = tMode }, label = { Text(tMode.label, maxLines = 1) }, modifier = Modifier.weight(1f))
                        }
                    }
                    OutlinedTextField(value = posLevel, onValueChange = { posLevel = it }, label = { Text("Высота подъема головы TC_POS_LEVEL (мм)") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Микроперемычки (MIJO-1)", modifier = Modifier.weight(1f))
                        Switch(checked = useMicrojoints, onCheckedChange = { useMicrojoints = it })
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Предварительный прожиг (TC_PCS_PIERCE)", modifier = Modifier.weight(1f))
                        Switch(checked = prePierceAll, onCheckedChange = { prePierceAll = it })
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Обмер листа по упорам (BLECHLAGE)", modifier = Modifier.weight(1f))
                        Switch(checked = sheetMeasure, onCheckedChange = { sheetMeasure = it })
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Автозагрузка листа (TC_SHEET_LOAD)", modifier = Modifier.weight(1f))
                        Switch(checked = autoLoadSheet, onCheckedChange = { autoLoadSheet = it })
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = sheetW, onValueChange = { sheetW = it }, label = { Text("Лист X (мм)") }, modifier = Modifier.weight(1f))
            OutlinedTextField(value = sheetH, onValueChange = { sheetH = it }, label = { Text("Лист Y (мм)") }, modifier = Modifier.weight(1f))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = edgeMargin, onValueChange = { edgeMargin = it }, label = { Text("Отступ край (мм)") }, modifier = Modifier.weight(1f))
            OutlinedTextField(value = partSpacing, onValueChange = { partSpacing = it }, label = { Text("Между дет. (мм)") }, modifier = Modifier.weight(1f))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { dxfPicker.launch("*/*") }, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.weight(1f)) {
                Text("+ DXF в список", maxLines = 1)
            }
            Button(onClick = { showShapeDialog = true }, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.weight(1f)) {
                Text("+ Фигура", maxLines = 1)
            }
            OutlinedButton(
                onClick = {
                    activeNestParts = emptyList(); placedParts = emptyList(); selectedPartIndex = -1
                    loadedLstFileName = null; zoomScale = 1f; panOffset = Offset.Zero
                },
                contentPadding = PaddingValues(horizontal = 6.dp)
            ) { Text("Очистить лист", maxLines = 1) }
        }

        if (libraryParts.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Библиотека деталей:", style = MaterialTheme.typography.labelMedium)
                    libraryParts.forEachIndexed { idx, libPart ->
                        val qtyStr = libraryQtyInputs[idx] ?: "1"
                        val spcStr = librarySpacingInputs[idx] ?: partSpacing
                        val holesCnt = libPart.contours.count { it.isHole }

                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    PartPreviewThumb(part = libPart, modifier = Modifier.size(56.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(libPart.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                        Text(
                                            text = String.format(Locale.US, "Размер: %.1f × %.1f мм | Отв.: %d", libPart.width, libPart.height, holesCnt),
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            libraryParts = libraryParts.toMutableList().apply { removeAt(idx) }
                                            val newQ = mutableMapOf<Int, String>(); val newS = mutableMapOf<Int, String>()
                                            libraryParts.indices.forEach { ni ->
                                                val oi = if (ni < idx) ni else ni + 1
                                                newQ[ni] = libraryQtyInputs[oi] ?: "1"
                                                newS[ni] = librarySpacingInputs[oi] ?: partSpacing
                                            }
                                            libraryQtyInputs = newQ; librarySpacingInputs = newS
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) { Text("✕") }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedTextField(
                                        value = qtyStr,
                                        onValueChange = { txt -> libraryQtyInputs = libraryQtyInputs + (idx to txt) },
                                        label = { Text("Кол-во") },
                                        singleLine = true,
                                        modifier = Modifier.weight(0.9f)
                                    )
                                    OutlinedTextField(
                                        value = spcStr,
                                        onValueChange = { txt -> librarySpacingInputs = librarySpacingInputs + (idx to txt) },
                                        label = { Text("Отступ (мм)") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = {
                                            val q = qtyStr.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                            if (spcStr.isNotBlank()) partSpacing = spcStr
                                            if (selectedTab == 1 && placedParts.isNotEmpty()) {
                                                val extra = NesterEngine.nest(listOf(libPart.copy(quantity = q)), buildConfig())
                                                placedParts = placedParts + extra
                                            } else {
                                                val existingIdx = activeNestParts.indexOfFirst { it.name == libPart.name }
                                                activeNestParts = if (existingIdx != -1) {
                                                    activeNestParts.toMutableList().apply {
                                                        val old = this[existingIdx]
                                                        this[existingIdx] = old.copy(quantity = old.quantity + q)
                                                    }
                                                } else {
                                                    activeNestParts + libPart.copy(quantity = q)
                                                }
                                            }
                                            zoomScale = 1f; panOffset = Offset.Zero
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp),
                                        modifier = Modifier.weight(1.1f)
                                    ) { Text("+ На лист", maxLines = 1) }
                                }
                            }
                        }
                    }
                }
            }
        }
        Button(
            onClick = {
                val baseName = loadedLstFileName?.substringBeforeLast(".")
                    ?: "${placedParts.firstOrNull()?.part?.name ?: "nest"}_${currentCfg.getTrumpfTechTable().take(5)}"
                lstSaver.launch("$baseName.lst")
            },
            enabled = placedParts.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Выгрузить .LST (${placedParts.size} шт. на листе)")
        }

        NestCanvasBox(modifier = Modifier.fillMaxWidth().height(280.dp), showExpandButton = true)
        SelectedPartControls()

        if (placedParts.isNotEmpty()) {
            OutlinedButton(
                onClick = { showPlacedList = !showPlacedList },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (showPlacedList) "▲ Скрыть список деталей на листе" else "▼ Детали на листе (${placedParts.size} шт.) — удалить нужную")
            }

            if (showPlacedList) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        placedParts.forEachIndexed { idx, p ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = String.format(Locale.US, "#%d %s (X:%.0f, Y:%.0f, %.0f°)", idx + 1, p.part.name, p.x, p.y, p.rotationAngle),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        placedParts = placedParts.toMutableList().apply { removeAt(idx) }
                                        if (selectedPartIndex == idx) selectedPartIndex = -1
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp)
                                ) {
                                    Text("Удалить ✕", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }

            val stats = CuttingCalculator.calculate(currentCfg, placedParts)
            val mins = stats.estimatedMinutes.toInt()
            val secs = ((stats.estimatedMinutes - mins) * 60).toInt()

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Расчет раскроя (${currentCfg.metalType.materialCode}, ${currentCfg.thickness} мм)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Вес целого листа:", style = MaterialTheme.typography.bodySmall)
                        Text(String.format(Locale.US, "%.2f кг", stats.sheetWeightKg), style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Чистый вес деталей:", style = MaterialTheme.typography.bodySmall)
                        Text(String.format(Locale.US, "%.2f кг (КИМ: %.1f%%)", stats.partsWeightKg, stats.utilizationPercent), style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Остаток / отходы:", style = MaterialTheme.typography.bodySmall)
                        Text(String.format(Locale.US, "%.2f кг", stats.scrapWeightKg), style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Длина реза / врезок:", style = MaterialTheme.typography.bodySmall)
                        Text(String.format(Locale.US, "%.2f м / %d шт.", stats.totalCutLengthM, stats.totalPierces), style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Расчетное время резки:", style = MaterialTheme.typography.bodyMedium)
                        Text(text = "~ $mins мин $secs сек", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
    if (isFullScreenCanvas) {
        Dialog(
            onDismissRequest = { isFullScreenCanvas = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Раскрой (${placedParts.size} шт.) — 2 пальца: зум, 1 палец: деталь", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                        Button(
                            onClick = { zoomScale = 1f; panOffset = Offset.Zero; isFullScreenCanvas = false },
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) { Text("Свернуть", maxLines = 1) }
                    }

                    NestCanvasBox(modifier = Modifier.fillMaxWidth().weight(1f), showExpandButton = false)
                    SelectedPartControls()
                }
            }
        }
    }

    if (showShapeDialog) {
        var shapeType by remember { mutableStateOf(ParametricShapeType.RECTANGLE) }
        var dimA by remember { mutableStateOf("200") }
        var dimB by remember { mutableStateOf("100") }
        var holeD by remember { mutableStateOf("0") }
        var cornerD by remember { mutableStateOf("0") }
        var cornerOff by remember { mutableStateOf("15") }
        var boltCnt by remember { mutableStateOf("4") }
        var pcdD by remember { mutableStateOf("150") }
        var polySides by remember { mutableStateOf("6") }

        fun buildCurrentShape(): DxfPart {
            val a = parseNum(dimA, 100.0).coerceAtLeast(1.0)
            val b = parseNum(dimB, 100.0).coerceAtLeast(1.0)
            val hd = parseNum(holeD, 0.0).coerceAtLeast(0.0)
            return when (shapeType) {
                ParametricShapeType.RECTANGLE -> ShapeGenerator.createRectangle(a, b, parseNum(cornerD, 0.0), parseNum(cornerOff, 15.0), hd, 1)
                ParametricShapeType.FLANGE -> ShapeGenerator.createFlange(a, hd, boltCnt.toIntOrNull() ?: 0, parseNum(cornerD, 0.0), parseNum(pcdD, a * 0.75), 1)
                ParametricShapeType.GUSSET -> ShapeGenerator.createGusset(a, b, hd, 1)
                ParametricShapeType.POLYGON -> ShapeGenerator.createPolygon(polySides.toIntOrNull() ?: 6, a, hd, 1)
            }
        }
        AlertDialog(
            onDismissRequest = { showShapeDialog = false },
            title = { Text("Конструктор детали") },
            text = {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ParametricShapeType.entries.forEach { t ->
                            FilterChip(selected = shapeType == t, onClick = { shapeType = t }, label = { Text(t.label) })
                        }
                    }
                    when (shapeType) {
                        ParametricShapeType.RECTANGLE -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = dimA, onValueChange = { dimA = it }, label = { Text("Ширина X (мм)") }, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = dimB, onValueChange = { dimB = it }, label = { Text("Высота Y (мм)") }, modifier = Modifier.weight(1f))
                            }
                            OutlinedTextField(value = holeD, onValueChange = { holeD = it }, label = { Text("Центр. отверстие Ø (мм, 0=нет)") }, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = cornerD, onValueChange = { cornerD = it }, label = { Text("Угл. отв. Ø (мм)") }, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = cornerOff, onValueChange = { cornerOff = it }, label = { Text("Отступ от угла") }, modifier = Modifier.weight(1f))
                            }
                        }
                        ParametricShapeType.FLANGE -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = dimA, onValueChange = { dimA = it }, label = { Text("Наруж. Ø (мм)") }, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = holeD, onValueChange = { holeD = it }, label = { Text("Внутр. Ø (мм)") }, modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = boltCnt, onValueChange = { boltCnt = it }, label = { Text("Кол-во отв.") }, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = cornerD, onValueChange = { cornerD = it }, label = { Text("Отв. Ø (мм)") }, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = pcdD, onValueChange = { pcdD = it }, label = { Text("Ø центров") }, modifier = Modifier.weight(1f))
                            }
                        }
                        ParametricShapeType.GUSSET -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = dimA, onValueChange = { dimA = it }, label = { Text("Катет X (мм)") }, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = dimB, onValueChange = { dimB = it }, label = { Text("Катет Y (мм)") }, modifier = Modifier.weight(1f))
                            }
                            OutlinedTextField(value = holeD, onValueChange = { holeD = it }, label = { Text("Отверстие Ø (мм, 0=нет)") }, modifier = Modifier.fillMaxWidth())
                        }
                        ParametricShapeType.POLYGON -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = polySides, onValueChange = { polySides = it }, label = { Text("Кол-во граней (N)") }, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = dimA, onValueChange = { dimA = it }, label = { Text("Опис. Ø (мм)") }, modifier = Modifier.weight(1f))
                            }
                            OutlinedTextField(value = holeD, onValueChange = { holeD = it }, label = { Text("Центр. отверстие Ø (мм)") }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val p = buildCurrentShape()
                            generatedPartForDxf = p
                            dxfExporter.launch("${p.name}.dxf")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Сохранить чертёж в .DXF") }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val newPart = buildCurrentShape()
                    val newIdx = libraryParts.size
                    libraryParts = libraryParts + newPart
                    libraryQtyInputs = libraryQtyInputs + (newIdx to "1")
                    librarySpacingInputs = librarySpacingInputs + (newIdx to partSpacing)
                    showShapeDialog = false
                }) { Text("+ В библиотеку") }
            },
            dismissButton = { TextButton(onClick = { showShapeDialog = false }) { Text("Отмена") } }
        )
    }
}
