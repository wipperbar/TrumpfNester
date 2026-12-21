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
import androidx.compose.ui.graphics.PathEffect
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
import kotlin.math.roundToInt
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
    var rawLstCodeText by remember { mutableStateOf("") }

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
    var loadType by remember { mutableStateOf(SheetLoadType.AUTO_FULL) }
    var autoRotateEconomy by remember { mutableStateOf(true) }
    var nestInScrapWindows by remember { mutableStateOf(true) }
    var gridStepMm by remember { mutableStateOf("500") }

    var libraryParts by remember { mutableStateOf<List<DxfPart>>(emptyList()) }
    var libraryQtyInputs by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var librarySpacingInputs by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }

    var activeNestParts by remember { mutableStateOf<List<DxfPart>>(emptyList()) }
    var placedParts by remember { mutableStateOf<List<PlacedPart>>(emptyList()) }
    var showPlacedList by remember { mutableStateOf(false) }
    var isFullScreenCanvas by remember { mutableStateOf(false) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var selectedIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var multiSelectTapMode by remember { mutableStateOf(false) }
    var boxSelectMode by remember { mutableStateOf(false) }
    var selectionBoxStart by remember { mutableStateOf<Offset?>(null) }
    var selectionBoxEnd by remember { mutableStateOf<Offset?>(null) }
    var snapTargetMm by remember { mutableStateOf<Offset?>(null) }

    var longPressMenuPartIndex by remember { mutableIntStateOf(-1) }
    var showSnapDistanceDialog by remember { mutableStateOf(false) }
    var showDeleteChoiceDialog by remember { mutableStateOf(false) }
    var deleteTargetPartIndex by remember { mutableIntStateOf(-1) }
    var generatedPartForDxf by remember { mutableStateOf<DxfPart?>(null) }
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
        autoLoadSheet = autoLoadSheet,
        loadType = loadType,
        autoRotateForEconomy = autoRotateEconomy,
        nestInScrapWindows = nestInScrapWindows
    )

    val sW = parseNum(sheetW, 2500.0).toFloat().takeIf { it > 0f } ?: 2500f
    val sH = parseNum(sheetH, 1250.0).toFloat().takeIf { it > 0f } ?: 1250f
    val currentCfg = buildConfig()

    LaunchedEffect(sheetW, sheetH, edgeMargin, partSpacing, activeNestParts, autoRotateEconomy, nestInScrapWindows) {
        selectedIndices = emptySet()
        if (activeNestParts.isNotEmpty()) {
            placedParts = NesterEngine.nest(activeNestParts, buildConfig())
        } else if (selectedTab == 0) {
            placedParts = emptyList()
        }
    }
    val cadPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            var realName = "part_${libraryParts.size + 1}.dxf"
            context.contentResolver.query(it, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIdx != -1) realName = cursor.getString(nameIdx)
            }
            context.contentResolver.openInputStream(it)?.use { stream ->
                val foundParts: List<DxfPart> = CadFileParser.parseAll(stream, realName, 1)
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
                    Toast.makeText(context, "Загружено: ${foundParts.size} дет.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Контуры в файле не найдены", Toast.LENGTH_SHORT).show()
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
                val rawText = stream.bufferedReader().readText()
                rawLstCodeText = rawText
                val parsed = LstParser.parse(rawText.byteInputStream(), realName)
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
                    selectedIndices = emptySet()
                    zoomScale = 1f; panOffset = Offset.Zero
                    Toast.makeText(context, "Открыт .LST: ${parsed.placedParts.count { !it.isGridCut }} дет.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Детали в .LST не найдены (код открыт во вкладке Код .LST)", Toast.LENGTH_SHORT).show()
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

    val lstSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        uri?.let {
            val progName = placedParts.firstOrNull { !it.isGridCut }?.part?.name?.take(12) ?: "TRUMPF_3030"
            val lstContent = if (selectedTab == 3 && rawLstCodeText.isNotBlank()) {
                rawLstCodeText
            } else {
                TrumpfLstGenerator.generateLst(progName, currentCfg, activeNestParts, placedParts)
            }
            context.contentResolver.openOutputStream(it)?.use { out -> out.write(lstContent.toByteArray()) }
            Toast.makeText(context, "Файл .LST сохранён!", Toast.LENGTH_SHORT).show()
        }
    }

    fun getPartBoundsMm(p: PlacedPart): List<Double> {
        val rad = Math.toRadians(p.rotationAngle)
        val cosA = cos(rad); val sinA = sin(rad)
        val mx = if (p.mirrorX) -1.0 else 1.0
        val my = if (p.mirrorY) -1.0 else 1.0
        val corners = listOf(
            0.0 to 0.0,
            p.part.width * mx to 0.0,
            0.0 to p.part.height * my,
            p.part.width * mx to p.part.height * my
        ).map { (cx, cy) -> (p.x + cx * cosA - cy * sinA) to (p.y + cx * sinA + cy * cosA) }
        return listOf(corners.minOf { it.first }, corners.minOf { it.second }, corners.maxOf { it.first }, corners.maxOf { it.second })
    }

    fun toggleMirrorPart(idx: Int, axisX: Boolean) {
        if (idx !in placedParts.indices) return
        val cur = placedParts[idx]
        val oldBounds = getPartBoundsMm(cur)
        val updated = if (axisX) cur.copy(mirrorX = !cur.mirrorX) else cur.copy(mirrorY = !cur.mirrorY)
        val newBounds = getPartBoundsMm(updated)
        val shiftX = oldBounds[0] - newBounds[0]
        val shiftY = oldBounds[1] - newBounds[1]
        val finalPart = updated.copy(
            x = (updated.x + shiftX).coerceIn(0.0, sW.toDouble()),
            y = (updated.y + shiftY).coerceIn(0.0, sH.toDouble())
        )
        placedParts = placedParts.toMutableList().apply { this[idx] = finalPart }
    }
    fun snapSelectedGroupByDistance(distMm: Double, direction: String) {
        val valid = selectedIndices.filter { it in placedParts.indices }
        if (valid.isEmpty()) return
        val groupBounds = valid.map { getPartBoundsMm(placedParts[it]) }
        val gMinX = groupBounds.minOf { it[0] }
        val gMinY = groupBounds.minOf { it[1] }
        val gMaxX = groupBounds.maxOf { it[2] }
        val gMaxY = groupBounds.maxOf { it[3] }

        val others = placedParts.indices.filter { it !in valid && !placedParts[it].isGridCut }
            .map { getPartBoundsMm(placedParts[it]) }

        var dx = 0.0
        var dy = 0.0
        when (direction) {
            "LEFT" -> {
                val leftObstacles = others.filter { it[1] < gMaxY && it[3] > gMinY && it[2] <= gMinX + 0.1 }
                val targetX = (leftObstacles.maxOfOrNull { it[2] } ?: currentCfg.edgeMargin) + distMm
                dx = targetX - gMinX
            }
            "RIGHT" -> {
                val rightObstacles = others.filter { it[1] < gMaxY && it[3] > gMinY && it[0] >= gMaxX - 0.1 }
                val targetX = (rightObstacles.minOfOrNull { it[0] } ?: (sW - currentCfg.edgeMargin)) - distMm
                dx = targetX - gMaxX
            }
            "DOWN" -> {
                val downObstacles = others.filter { it[0] < gMaxX && it[2] > gMinX && it[1] >= gMaxY - 0.1 }
                val targetY = (downObstacles.minOfOrNull { it[1] } ?: (sH - currentCfg.edgeMargin)) - distMm
                dy = targetY - gMaxY
            }
            "UP" -> {
                val upObstacles = others.filter { it[0] < gMaxX && it[2] > gMinX && it[3] <= gMinY + 0.1 }
                val targetY = (upObstacles.maxOfOrNull { it[3] } ?: currentCfg.edgeMargin) + distMm
                dy = targetY - gMinY
            }
        }

        val mut = placedParts.toMutableList()
        valid.forEach { i ->
            val p = mut[i]
            mut[i] = p.copy(x = (p.x + dx).coerceIn(0.0, sW.toDouble()), y = (p.y + dy).coerceIn(0.0, sH.toDouble()))
        }
        placedParts = mut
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
                val cColor = if (contour.isEngraving) Color.Yellow else Color(0xFF00E676)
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
                            onClick = { selectedIndices = emptySet(); snapTargetMm = null },
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) { Text("Снять выбор", style = MaterialTheme.typography.labelSmall) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = customAngleText,
                            onValueChange = { txt ->
                                customAngleText = txt
                                val deg = parseNum(txt, sel.rotationAngle) % 360.0
                                placedParts = placedParts.toMutableList().apply { this[selIdx] = sel.copy(rotationAngle = deg) }
                            },
                            label = { Text("Угол (°)") },
                            singleLine = true,
                            modifier = Modifier.weight(1.1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                val nextDeg = (sel.rotationAngle + 45.0) % 360.0
                                placedParts = placedParts.toMutableList().apply { this[selIdx] = sel.copy(rotationAngle = nextDeg) }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) { Text("+45°") }
                        FilledTonalButton(
                            onClick = {
                                val nextDeg = (sel.rotationAngle + 90.0) % 360.0
                                placedParts = placedParts.toMutableList().apply { this[selIdx] = sel.copy(rotationAngle = nextDeg) }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) { Text("+90°") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = sel.mirrorX,
                            onClick = { toggleMirrorPart(selIdx, axisX = true) },
                            label = { Text("Зерк. X", maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = sel.mirrorY,
                            onClick = { toggleMirrorPart(selIdx, axisX = false) },
                            label = { Text("Зерк. Y", maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = { showSnapDistanceDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) { Text("Магнит (мм)", maxLines = 1) }
                        Button(
                            onClick = {
                                deleteTargetPartIndex = selIdx
                                showDeleteChoiceDialog = true
                            },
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
                        TextButton(onClick = { selectedIndices = emptySet() }) { Text("Снять") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(
                            onClick = { showSnapDistanceDialog = true },
                            modifier = Modifier.weight(1f)
                        ) { Text("Примагнитить на расстояние", maxLines = 1) }
                        Button(
                            onClick = {
                                val toRemove = validSel.toSet()
                                placedParts = placedParts.filterIndexed { i, _ -> i !in toRemove }
                                selectedIndices = emptySet()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) { Text("Удалить группу", maxLines = 1) }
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
                .pointerInput(sW, sH, currentCfg, multiSelectTapMode, boxSelectMode) {
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val downPos = firstDown.position
                        val downTimeMs = System.currentTimeMillis()
                        var moved = false
                        var isMultiTouch = false
                        var longPressTriggered = false

                        val baseScale = minOf(size.width / sW, size.height / sH)
                        val startSheetX = ((downPos.x - panOffset.x) / zoomScale) / baseScale
                        val startSheetY = ((downPos.y - panOffset.y) / zoomScale) / baseScale

                        val hitIdx = placedParts.indexOfLast { p ->
                            val b = getPartBoundsMm(p)
                            startSheetX in (b[0] - 12.0)..(b[2] + 12.0) && startSheetY in (b[1] - 12.0)..(b[3] + 12.0)
                        }

                        var draggingIndices: Set<Int> = emptySet()
                        if (!boxSelectMode) {
                            if (hitIdx != -1 && hitIdx in selectedIndices) {
                                draggingIndices = selectedIndices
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
                                val newScale = (zoomScale * zoomChange).coerceIn(1f, 25f)
                                zoomScale = newScale
                                if (newScale > 1f) panOffset += panChange else panOffset = Offset.Zero
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (activePointers == 1 && !isMultiTouch) {
                                val change = event.changes.first()
                                val delta = change.position - change.previousPosition
                                val distPx = hypot(change.position.x - downPos.x, change.position.y - downPos.y)

                                if (!moved && !longPressTriggered && hitIdx != -1 && !boxSelectMode &&
                                    System.currentTimeMillis() - downTimeMs > 420L && distPx <= 10f
                                ) {
                                    longPressTriggered = true
                                    selectedIndices = setOf(hitIdx)
                                    longPressMenuPartIndex = hitIdx
                                    change.consume()
                                    break
                                }
                                if (distPx > 8f) moved = true

                                if (moved && !longPressTriggered) {
                                    change.consume()
                                    if (boxSelectMode) {
                                        val curSx = ((change.position.x - panOffset.x) / zoomScale) / baseScale
                                        val curSy = ((change.position.y - panOffset.y) / zoomScale) / baseScale
                                        selectionBoxEnd = Offset(curSx, curSy)
                                    } else if (draggingIndices.isNotEmpty()) {
                                        if (selectedIndices != draggingIndices) selectedIndices = draggingIndices
                                        val dxMm = (delta.x / zoomScale) / baseScale
                                        val dyMm = (delta.y / zoomScale) / baseScale

                                        val mut = placedParts.toMutableList()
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
                                            val snapDist = 10.0 / zoomScale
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
                                        placedParts = mut
                                    } else if (zoomScale > 1f) {
                                        panOffset += delta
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
                            val inside = placedParts.indices.filter { idx ->
                                !placedParts[idx].isGridCut && run {
                                    val b = getPartBoundsMm(placedParts[idx])
                                    val cx = (b[0] + b[2]) / 2.0
                                    val cy = (b[1] + b[3]) / 2.0
                                    cx in rx1..rx2 && cy in ry1..ry2
                                }
                            }.toSet()
                            selectedIndices = inside
                            selectionBoxStart = null
                            selectionBoxEnd = null
                            boxSelectMode = false
                        } else if (!moved && !isMultiTouch && !longPressTriggered) {
                            val now = System.currentTimeMillis()
                            if (hitIdx != -1) {
                                if (multiSelectTapMode) {
                                    selectedIndices = if (hitIdx in selectedIndices) selectedIndices - hitIdx else selectedIndices + hitIdx
                                } else {
                                    selectedIndices = setOf(hitIdx)
                                }
                            } else {
                                if (!multiSelectTapMode) selectedIndices = emptySet()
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

                    val isSelected = idx in selectedIndices
                    val lineStroke = ((if (isSelected) 3.5f else 2f) / zoomScale).coerceAtLeast(0.5f)

                    placed.part.contours.forEach { contour ->
                        val strokeColor = when {
                            placed.isGridCut -> Color(0xFFFF5252)
                            isSelected -> Color(0xFFFF9800)
                            contour.isEngraving -> Color.Yellow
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
                    onClick = { boxSelectMode = !boxSelectMode; if (boxSelectMode) multiSelectTapMode = false },
                    containerColor = if (boxSelectMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
                ) { Text("Рамка", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp)) }

                SmallFloatingActionButton(
                    onClick = { multiSelectTapMode = !multiSelectTapMode; if (multiSelectTapMode) boxSelectMode = false },
                    containerColor = if (multiSelectTapMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
                ) { Text("Мульти", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp)) }

                if (zoomScale > 1.05f) {
                    SmallFloatingActionButton(onClick = { zoomScale = 1f; panOffset = Offset.Zero }) {
                        Text("${(zoomScale * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp))
                    }
                }
                if (showExpandButton) {
                    SmallFloatingActionButton(onClick = { zoomScale = 1f; panOffset = Offset.Zero; isFullScreenCanvas = true }) {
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
                        selectedIndices = setOf(longPressMenuPartIndex)
                        longPressMenuPartIndex = -1
                    }
                )
                DropdownMenuItem(
                    text = { Text("Примагнитить на расстояние (мм)...") },
                    onClick = {
                        selectedIndices = setOf(longPressMenuPartIndex)
                        longPressMenuPartIndex = -1
                        showSnapDistanceDialog = true
                    }
                )
                DropdownMenuItem(
                    text = { Text("Повернуть +90°") },
                    onClick = {
                        val idx = longPressMenuPartIndex
                        if (idx in placedParts.indices) {
                            val p = placedParts[idx]
                            placedParts = placedParts.toMutableList().apply { this[idx] = p.copy(rotationAngle = (p.rotationAngle + 90.0) % 360.0) }
                        }
                        longPressMenuPartIndex = -1
                    }
                )
                DropdownMenuItem(
                    text = { Text("Удалить...", color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        deleteTargetPartIndex = longPressMenuPartIndex
                        longPressMenuPartIndex = -1
                        showDeleteChoiceDialog = true
                    }
                )
            }
        }
    }
    if (selectedTab == 0 || selectedTab == 1) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState(), enabled = selectedIndices.isEmpty() && !boxSelectMode),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("TRUMPF TruLaser 3030 (3200 Вт)", style = MaterialTheme.typography.titleLarge)
            Text("Автор: Василий Трумпф", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)

            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Раскрой") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Редактор .LST") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Конструктор") })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Код .LST") })
            }

            if (selectedTab == 1) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = loadedLstFileName?.let { "Открыт файл: $it" } ?: "Откройте готовый файл .LST со станка / TruTops",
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
                MetalType.STAINLESS -> listOf("0.8", "1.0", "1.2", "1.3", "1.5", "2.0", "2.5", "3.0", "3.5", "4.0", "4.5", "5.0", "6.0", "8.0", "10.0", "12.0", "12.7")
                MetalType.BLACK_STEEL -> listOf("0.8", "1.0", "1.3", "1.5", "2.0", "2.5", "3.0", "3.5", "4.0", "4.5", "5.0", "6.0", "8.0", "10.0", "12.0", "12.7", "15.0", "16.0", "19.0", "20.0")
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
                text = String.format(Locale.US, "Технология: %s | Ширина реза: %.3f мм", currentCfg.getTrumpfTechTable(), currentCfg.getKerfWidthMm()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )

            OutlinedButton(onClick = { showTechSettings = !showTechSettings }, modifier = Modifier.fillMaxWidth()) {
                Text(if (showTechSettings) "▲ Скрыть настройки технологии и раскроя" else "▼ Настройки технологии, загрузки и раскроя")
            }

            if (showTechSettings) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Автоповорот деталей для экономии места", modifier = Modifier.weight(1f))
                            Switch(checked = autoRotateEconomy, onCheckedChange = { autoRotateEconomy = it })
                        }
                        Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Укладка мелких деталей в окна/отходы", modifier = Modifier.weight(1f))
                            Switch(checked = nestInScrapWindows, onCheckedChange = { nestInScrapWindows = it })
                        }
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
                        Text("Вид загрузки листа (BEGIN_SHEET_LOAD_DATA):", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            SheetLoadType.entries.forEach { lt ->
                                FilterChip(selected = loadType == lt, onClick = { loadType = lt }, label = { Text(lt.label, maxLines = 1) }, modifier = Modifier.weight(1f))
                            }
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
                            Text("Дуговая врезка", modifier = Modifier.weight(1f))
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

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = gridStepMm,
                    onValueChange = { gridStepMm = it },
                    label = { Text("Шаг решётки (мм)") },
                    singleLine = true,
                    modifier = Modifier.weight(0.9f)
                )
                FilledTonalButton(
                    onClick = {
                        val step = parseNum(gridStepMm, 500.0).coerceAtLeast(100.0)
                        placedParts = NesterEngine.generateGridCuts(placedParts, currentCfg, step)
                        Toast.makeText(context, "Решётка разделена на части", Toast.LENGTH_SHORT).show()
                    },
                    enabled = placedParts.any { !it.isGridCut },
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.weight(1.1f)
                ) { Text("Разделить решётку", maxLines = 1) }

                if (placedParts.any { it.isGridCut }) {
                    TextButton(
                        onClick = { placedParts = placedParts.filter { !it.isGridCut } },
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) { Text("Убрать резы") }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { cadPicker.launch("*/*") }, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.weight(1f)) {
                    Text("+ DXF / SVG / DWG", maxLines = 1)
                }
                Button(onClick = { selectedTab = 2 }, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.weight(1f)) {
                    Text("+ Конструктор", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        activeNestParts = emptyList(); placedParts = emptyList(); selectedIndices = emptySet()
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Библиотека деталей (${libraryParts.size} шт.):", style = MaterialTheme.typography.labelMedium)
                            TextButton(
                                onClick = {
                                    libraryParts = emptyList()
                                    libraryQtyInputs = emptyMap()
                                    librarySpacingInputs = emptyMap()
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp)
                            ) {
                                Text("Удалить все", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        libraryParts.forEachIndexed { idx, libPart ->
                            val qtyStr = libraryQtyInputs[idx] ?: "1"
                            val spcStr = librarySpacingInputs[idx] ?: partSpacing
                            val holesCnt = libPart.contours.count { it.isHole && !it.isEngraving }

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
                        ?: "${placedParts.firstOrNull { !it.isGridCut }?.part?.name ?: "nest"}_${currentCfg.getTrumpfTechTable().take(5)}"
                    lstSaver.launch("$baseName.lst")
                },
                enabled = placedParts.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Выгрузить .LST (${placedParts.count { !it.isGridCut }} дет. на листе)")
            }

            NestCanvasBox(modifier = Modifier.fillMaxWidth().height(290.dp), showExpandButton = true)
            SelectedPartControls()

            if (placedParts.isNotEmpty()) {
                OutlinedButton(
                    onClick = { showPlacedList = !showPlacedList },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (showPlacedList) "▲ Скрыть список деталей на листе" else "▼ Детали на листе (${placedParts.count { !it.isGridCut }} шт.)")
                }

                if (showPlacedList) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            placedParts.forEachIndexed { idx, p ->
                                if (!p.isGridCut) {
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
                                                deleteTargetPartIndex = idx
                                                showDeleteChoiceDialog = true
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
    }
    if (showSnapDistanceDialog) {
        var distInput by remember { mutableStateOf(partSpacing) }
        var snapDir by remember { mutableStateOf("LEFT") }
        AlertDialog(
            onDismissRequest = { showSnapDistanceDialog = false },
            title = { Text("Примагнитить на расстояние") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = distInput,
                        onValueChange = { distInput = it },
                        label = { Text("Расстояние (мм)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Направление прижатия:", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("LEFT" to "Влево", "RIGHT" to "Вправо", "DOWN" to "Вниз", "UP" to "Вверх").forEach { (dirKey, dirLabel) ->
                            FilterChip(
                                selected = snapDir == dirKey,
                                onClick = { snapDir = dirKey },
                                label = { Text(dirLabel, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val d = parseNum(distInput, 5.0).coerceAtLeast(0.0)
                    snapSelectedGroupByDistance(d, snapDir)
                    showSnapDistanceDialog = false
                }) { Text("Примагнитить") }
            },
            dismissButton = {
                TextButton(onClick = { showSnapDistanceDialog = false }) { Text("Отмена") }
            }
        )
    }

    if (showDeleteChoiceDialog && deleteTargetPartIndex in placedParts.indices) {
        val targetPart = placedParts[deleteTargetPartIndex]
        val sameCount = placedParts.count { !it.isGridCut && it.part.name == targetPart.part.name }
        AlertDialog(
            onDismissRequest = { showDeleteChoiceDialog = false },
            title = { Text("Удаление детали") },
            text = {
                Text("Деталь «${targetPart.part.name}» (на листе: $sameCount шт.). Выберите действие:")
            },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            placedParts = placedParts.toMutableList().apply { removeAt(deleteTargetPartIndex) }
                            selectedIndices = emptySet()
                            deleteTargetPartIndex = -1
                            showDeleteChoiceDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Удалить одну") }
                    if (sameCount > 1) {
                        Button(
                            onClick = {
                                val targetName = targetPart.part.name
                                placedParts = placedParts.filter { it.isGridCut || it.part.name != targetName }
                                selectedIndices = emptySet()
                                deleteTargetPartIndex = -1
                                showDeleteChoiceDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Удалить все одинаковые ($sameCount шт.)") }
                    }
                    TextButton(
                        onClick = { showDeleteChoiceDialog = false },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Отмена") }
                }
            }
        )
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
                        Text(
                            text = "Раскрой (${placedParts.count { !it.isGridCut }} дет.) — долгое нажатие: меню, 2 пальца: зум",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.weight(1f)
                        )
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
    if (selectedTab == 2) {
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

        val previewShape = buildCurrentShape()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("TRUMPF TruLaser 3030 — Конструктор деталей", style = MaterialTheme.typography.titleMedium)
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Раскрой") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Редактор .LST") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Конструктор") })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Код .LST") })
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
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

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "Визуализация: %s (%.1f × %.1f мм | Отв.: %d)",
                            previewShape.name, previewShape.width, previewShape.height, previewShape.contours.count { it.isHole }
                        ),
                        style = MaterialTheme.typography.labelMedium
                    )
                    PartPreviewThumb(part = previewShape, modifier = Modifier.fillMaxWidth().height(200.dp))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val newIdx = libraryParts.size
                        libraryParts = libraryParts + previewShape
                        libraryQtyInputs = libraryQtyInputs + (newIdx to "1")
                        librarySpacingInputs = librarySpacingInputs + (newIdx to partSpacing)
                        selectedTab = 0
                        Toast.makeText(context, "Деталь добавлена в библиотеку", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("+ В библиотеку") }

                OutlinedButton(
                    onClick = {
                        generatedPartForDxf = previewShape
                        dxfExporter.launch("${previewShape.name}.dxf")
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Сохранить .DXF") }
            }
        }
    }
    if (selectedTab == 3) {
        var codeSubTabIndex by remember { mutableIntStateOf(0) }
        var hpBlockText by remember { mutableStateOf("") }
        var partSubBlocks by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
        var activeManualEntry by remember { mutableStateOf<ManualEntry?>(null) }
        var showFullManualDialog by remember { mutableStateOf(false) }

        LaunchedEffect(selectedTab, rawLstCodeText) {
            val sourceLst = rawLstCodeText.ifBlank {
                val progName = placedParts.firstOrNull { !it.isGridCut }?.part?.name?.take(12) ?: "TRUMPF_3030"
                TrumpfLstGenerator.generateLst(progName, currentCfg, activeNestParts, placedParts).also {
                    rawLstCodeText = it
                }
            }
            val blocks = TrumpfLstGenerator.extractEditableBlocks(sourceLst)
            hpBlockText = blocks.mainHpCode
            partSubBlocks = blocks.partSubCodes
        }

        val partTabNames = partSubBlocks.keys.toList()
        val allSubTabs = listOf("Раскладка (HP)") + partTabNames
        if (codeSubTabIndex >= allSubTabs.size) codeSubTabIndex = 0

        val currentEditorText = if (codeSubTabIndex == 0) {
            hpBlockText
        } else {
            val activePartName = partTabNames.getOrNull(codeSubTabIndex - 1) ?: ""
            partSubBlocks[activePartName] ?: ""
        }

        val detectedCommands = remember(currentEditorText) {
            TrumpfManualData.findCommandsInCode(currentEditorText)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("TRUMPF TruLaser 3030 — Код .LST", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                FilledTonalButton(
                    onClick = { activeManualEntry = null; showFullManualDialog = true },
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) { Text("Справочник УП", maxLines = 1) }
            }

            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Раскрой") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Редактор .LST") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Конструктор") })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Код .LST") })
            }

            ScrollableTabRow(
                selectedTabIndex = codeSubTabIndex,
                edgePadding = 0.dp
            ) {
                allSubTabs.forEachIndexed { idx, tabTitle ->
                    Tab(
                        selected = codeSubTabIndex == idx,
                        onClick = { codeSubTabIndex = idx },
                        text = { Text(tabTitle, maxLines = 1) }
                    )
                }
            }

            if (detectedCommands.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Команды в коде (нажмите для открытия страницы справочника):",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        detectedCommands.forEach { cmdEntry ->
                            SuggestionChip(
                                onClick = {
                                    activeManualEntry = cmdEntry
                                    showFullManualDialog = true
                                },
                                label = {
                                    Text(
                                        text = cmdEntry.command,
                                        color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = {
                        val progName = placedParts.firstOrNull { !it.isGridCut }?.part?.name?.take(12) ?: "TRUMPF_3030"
                        val fresh = TrumpfLstGenerator.generateLst(progName, currentCfg, activeNestParts, placedParts)
                        rawLstCodeText = fresh
                        val blocks = TrumpfLstGenerator.extractEditableBlocks(fresh)
                        hpBlockText = blocks.mainHpCode
                        partSubBlocks = blocks.partSubCodes
                        Toast.makeText(context, "Код обновлён из раскроя", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Из раскроя", maxLines = 1) }

                Button(
                    onClick = {
                        val base = rawLstCodeText.ifBlank {
                            val progName = placedParts.firstOrNull { !it.isGridCut }?.part?.name?.take(12) ?: "TRUMPF_3030"
                            TrumpfLstGenerator.generateLst(progName, currentCfg, activeNestParts, placedParts)
                        }
                        val merged = TrumpfLstGenerator.mergeEditedBlocks(base, hpBlockText, partSubBlocks)
                        rawLstCodeText = merged
                        val parsed = LstParser.parse(merged.byteInputStream(), loadedLstFileName ?: "edited.lst")
                        if (parsed.placedParts.isNotEmpty()) {
                            selectedMetal = parsed.metalType
                            sheetW = String.format(Locale.US, "%.0f", parsed.sheetWidth)
                            sheetH = String.format(Locale.US, "%.0f", parsed.sheetHeight)
                            thickness = String.format(Locale.US, "%.1f", parsed.thickness)
                            activeNestParts = emptyList()
                            placedParts = parsed.placedParts
                            selectedTab = 1
                            Toast.makeText(context, "Правки применены на лист!", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Код сохранён в буфер программы", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Применить на лист", maxLines = 1) }
            }

            Button(
                onClick = {
                    val base = rawLstCodeText.ifBlank {
                        val progName = placedParts.firstOrNull { !it.isGridCut }?.part?.name?.take(12) ?: "TRUMPF_3030"
                        TrumpfLstGenerator.generateLst(progName, currentCfg, activeNestParts, placedParts)
                    }
                    rawLstCodeText = TrumpfLstGenerator.mergeEditedBlocks(base, hpBlockText, partSubBlocks)
                    val baseName = loadedLstFileName?.substringBeforeLast(".") ?: "edited_program"
                    lstSaver.launch("$baseName.lst")
                },
                enabled = hpBlockText.isNotBlank() || partSubBlocks.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Сохранить в .LST") }

            if (codeSubTabIndex == 0) {
                OutlinedTextField(
                    value = hpBlockText,
                    onValueChange = { hpBlockText = it },
                    label = { Text("Раскладка на листе и основные команды (HP)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            } else {
                val activePartName = partTabNames.getOrNull(codeSubTabIndex - 1) ?: ""
                val activePartCode = partSubBlocks[activePartName] ?: ""
                OutlinedTextField(
                    value = activePartCode,
                    onValueChange = { updated ->
                        partSubBlocks = partSubBlocks + (activePartName to updated)
                    },
                    label = { Text("Код резки детали: $activePartName") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
        if (showFullManualDialog) {
            var manualSearch by remember { mutableStateOf("") }
            var selectedCat by remember { mutableStateOf(ManualCategory.ALL) }

            val filteredEntries = TrumpfManualData.entries.filter { entry ->
                val catMatch = selectedCat == ManualCategory.ALL || entry.category == selectedCat
                val q = manualSearch.trim().lowercase()
                val textMatch = q.isEmpty() ||
                    entry.command.lowercase().contains(q) ||
                    entry.title.lowercase().contains(q) ||
                    entry.description.lowercase().contains(q)
                catMatch && textMatch
            }

            Dialog(
                onDismissRequest = { showFullManualDialog = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Справочник программирования TRUMPF (Sinumerik 840D)",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { showFullManualDialog = false },
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) { Text("Закрыть") }
                        }

                        OutlinedTextField(
                            value = manualSearch,
                            onValueChange = { manualSearch = it },
                            label = { Text("Поиск по команде или описанию (например, TC_LASER_ON, прожиг)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ManualCategory.entries.forEach { cat ->
                                FilterChip(
                                    selected = selectedCat == cat,
                                    onClick = { selectedCat = cat },
                                    label = { Text(cat.label) }
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            activeManualEntry?.let { highlighted ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Выбранная команда: ${highlighted.command}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                            TextButton(onClick = { activeManualEntry = null }) { Text("Показать все") }
                                        }
                                        Text(highlighted.title, style = MaterialTheme.typography.titleSmall)
                                        Text("Синтаксис: ${highlighted.syntax}", style = MaterialTheme.typography.labelMedium)
                                        Text(highlighted.description, style = MaterialTheme.typography.bodySmall)
                                        Text("Параметры:\n${highlighted.parameters}", style = MaterialTheme.typography.bodySmall)
                                        Text("Пример в УП:\n${highlighted.example}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                    }
                                }
                            }

                            filteredEntries.forEach { entry ->
                                if (entry.command != activeManualEntry?.command) {
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("${entry.command} — ${entry.title}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                            Text("Синтаксис: ${entry.syntax}", style = MaterialTheme.typography.labelMedium)
                                            Text(entry.description, style = MaterialTheme.typography.bodySmall)
                                            Text("Параметры:\n${entry.parameters}", style = MaterialTheme.typography.bodySmall)
                                            Text("Пример:\n${entry.example}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


