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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale
import kotlin.math.*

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

    // 0 = Раскрой (DXF/SVG/DWG), 1 = Редактор .LST, 2 = Конструктор деталей, 3 = Код .LST
    var selectedTab by remember { mutableIntStateOf(0) }
    var loadedLstFileName by remember { mutableStateOf<String?>(null) }
    var lstCodeText by remember { mutableStateOf("") }

    var selectedMetal by remember { mutableStateOf(MetalType.BLACK_STEEL) }
    var sheetW by remember { mutableStateOf("2500") }
    var sheetH by remember { mutableStateOf("1250") }
    var thickness by remember { mutableStateOf("2.0") }
    var edgeMargin by remember { mutableStateOf("10") }
    var partSpacing by remember { mutableStateOf("5") }

    var showTechSettings by remember { mutableStateOf(false) }
    var kerfCorrection by remember { mutableStateOf(true) }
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

    var generatedPartForDxf by remember { mutableStateOf<DxfPart?>(null) }
    var isFullScreenCanvas by remember { mutableStateOf(false) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    // Множественное выделение, рамка выделения и долгое нажатие
    var selectedIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var isMultiSelectTapMode by remember { mutableStateOf(false) }
    var isBoxSelectMode by remember { mutableStateOf(false) }
    var selectionBoxStartMm by remember { mutableStateOf<Offset?>(null) }
    var selectionBoxEndMm by remember { mutableStateOf<Offset?>(null) }

    var longPressMenuIndex by remember { mutableIntStateOf(-1) }
    var showMagnetDistanceDialog by remember { mutableStateOf(false) }
    var magnetDistanceInput by remember { mutableStateOf("5.0") }
    var showDeleteChoiceDialog by remember { mutableStateOf(false) }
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
                val foundParts = CadFileParser.parseAll(stream, realName, 1)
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
                lstCodeText = rawText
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
                    Toast.makeText(context, "Открыт .LST: ${parsed.placedParts.size} конт.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Детали в .LST не распознаны (доступно в Код .LST)", Toast.LENGTH_SHORT).show()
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
            val contentToSave = if (selectedTab == 3 && lstCodeText.isNotBlank()) {
                lstCodeText
            } else {
                val progName = placedParts.firstOrNull { !it.isGridCut }?.part?.name?.take(12) ?: "TRUMPF_3030"
                TrumpfLstGenerator.generateLst(progName, currentCfg, activeNestParts, placedParts)
            }
            context.contentResolver.openOutputStream(it)?.use { out -> out.write(contentToSave.toByteArray()) }
            Toast.makeText(context, "Файл .LST сохранён!", Toast.LENGTH_SHORT).show()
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

    // Корректное зеркалирование детали относительно центра её габаритной рамки
    fun toggleMirrorPart(p: PlacedPart, axisX: Boolean): PlacedPart {
        val oldBounds = getPartBoundsMm(p)
        val updated = if (axisX) p.copy(mirrorX = !p.mirrorX) else p.copy(mirrorY = !p.mirrorY)
        val newBounds = getPartBoundsMm(updated)
        return updated.copy(
            x = (updated.x + (oldBounds[0] - newBounds[0])).coerceIn(0.0, sW.toDouble()),
            y = (updated.y + (oldBounds[1] - newBounds[1])).coerceIn(0.0, sH.toDouble())
        )
    }

    // Примагнитить выделенную деталь или группу на заданное расстояние (мм) к ближайшей детали или краю листа
    fun snapSelectionWithDistance(distMm: Double) {
        if (selectedIndices.isEmpty()) return
        val selBoundsList = selectedIndices.mapNotNull { placedParts.getOrNull(it)?.let { p -> getPartBoundsMm(p) } }
        if (selBoundsList.isEmpty()) return

        val gMinX = selBoundsList.minOf { it[0] }
        val gMinY = selBoundsList.minOf { it[1] }
        val gMaxX = selBoundsList.maxOf { it[2] }
        val gMaxY = selBoundsList.maxOf { it[3] }

        var bestDx = 0.0
        var bestDistX = Double.MAX_VALUE
        var bestDy = 0.0
        var bestDistY = Double.MAX_VALUE

        // Кандидаты по X (левый край листа + правые/левые кромки остальных деталей)
        val candX = mutableListOf(currentCfg.edgeMargin - gMinX)
        val candY = mutableListOf((sH - currentCfg.edgeMargin) - gMaxY, currentCfg.edgeMargin - gMinY)

        placedParts.forEachIndexed { idx, other ->
            if (idx !in selectedIndices && !other.isGridCut) {
                val ob = getPartBoundsMm(other)
                candX.add((ob[2] + distMm) - gMinX)
                candX.add((ob[0] - distMm) - gMaxX)
                candY.add((ob[3] + distMm) - gMinY)
                candY.add((ob[1] - distMm) - gMaxY)
            }
        }

        for (dx in candX) {
            if (gMinX + dx >= -0.1 && gMaxX + dx <= sW + 0.1 && abs(dx) < bestDistX) {
                bestDistX = abs(dx); bestDx = dx
            }
        }
        for (dy in candY) {
            if (gMinY + dy >= -0.1 && gMaxY + dy <= sH + 0.1 && abs(dy) < bestDistY) {
                bestDistY = abs(dy); bestDy = dy
            }
        }

        placedParts = placedParts.mapIndexed { idx, p ->
            if (idx in selectedIndices) p.copy(x = p.x + bestDx, y = p.y + bestDy) else p
        }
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
                // Строго зелёный цвет для резки и строго жёлтый для гравировки
                val cColor = if (contour.isEngraving) Color.Yellow else Color.Green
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

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (validSel.size > 1) {
                    // Панель управления группой выделенных деталей
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Выделена группа: ${validSel.size} шт. (тяните пальцем по листу)", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { selectedIndices = emptySet() }) { Text("Снять") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(
                            onClick = {
                                magnetDistanceInput = partSpacing
                                showMagnetDistanceDialog = true
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Примагнитить (мм)", maxLines = 1) }

                        Button(
                            onClick = {
                                placedParts = placedParts.filterIndexed { idx, _ -> idx !in validSel }
                                selectedIndices = emptySet()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.weight(1f)
                        ) { Text("Удалить группу", maxLines = 1) }
                    }
                } else {
                    // Панель управления одной выбранной деталью
                    val idx = validSel.first()
                    val sel = placedParts[idx]
                    var customAngleText by remember(idx, sel.rotationAngle) {
                        mutableStateOf(String.format(Locale.US, "%.0f", sel.rotationAngle))
                    }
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
                        TextButton(onClick = { selectedIndices = emptySet(); snapTargetMm = null }) {
                            Text("Снять выбор", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = customAngleText,
                            onValueChange = { txt ->
                                customAngleText = txt
                                val deg = parseNum(txt, sel.rotationAngle) % 360.0
                                placedParts = placedParts.toMutableList().apply { this[idx] = sel.copy(rotationAngle = deg) }
                            },
                            label = { Text("Угол (°)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(onClick = {
                            val nextDeg = (sel.rotationAngle + 45.0) % 360.0
                            placedParts = placedParts.toMutableList().apply { this[idx] = sel.copy(rotationAngle = nextDeg) }
                        }) { Text("+45°") }
                        FilledTonalButton(onClick = {
                            val nextDeg = (sel.rotationAngle + 90.0) % 360.0
                            placedParts = placedParts.toMutableList().apply { this[idx] = sel.copy(rotationAngle = nextDeg) }
                        }) { Text("+90°") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = sel.mirrorX,
                            onClick = {
                                placedParts = placedParts.toMutableList().apply { this[idx] = toggleMirrorPart(sel, axisX = true) }
                            },
                            label = { Text("Зерк. X", maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = sel.mirrorY,
                            onClick = {
                                placedParts = placedParts.toMutableList().apply { this[idx] = toggleMirrorPart(sel, axisX = false) }
                            },
                            label = { Text("Зерк. Y", maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                magnetDistanceInput = partSpacing
                                showMagnetDistanceDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) { Text("Магнит", maxLines = 1) }
                        Button(
                            onClick = { showDeleteChoiceDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            contentPadding = PaddingValues(horizontal = 8.dp)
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
                .pointerInput(sW, sH, currentCfg, isBoxSelectMode, isMultiSelectTapMode) {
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

                        // Поиск детали под пальцем
                        var hitPartIdx = selectedIndices.firstOrNull { idx ->
                            idx in placedParts.indices && run {
                                val b = getPartBoundsMm(placedParts[idx])
                                val cx = (b[0] + b[2]) / 2.0
                                val cy = (b[1] + b[3]) / 2.0
                                hypot(startSheetX - cx, startSheetY - cy) <= 45.0 / zoomScale ||
                                    (startSheetX in (b[0] - 12.0)..(b[2] + 12.0) && startSheetY in (b[1] - 12.0)..(b[3] + 12.0))
                            }
                        } ?: -1

                        if (hitPartIdx == -1) {
                            hitPartIdx = placedParts.indexOfLast { p ->
                                val b = getPartBoundsMm(p)
                                startSheetX in (b[0] - 10.0)..(b[2] + 10.0) && startSheetY in (b[1] - 10.0)..(b[3] + 10.0)
                            }
                        }

                        if (isBoxSelectMode) {
                            selectionBoxStartMm = Offset(startSheetX, startSheetY)
                            selectionBoxEndMm = Offset(startSheetX, startSheetY)
                        }
                        do {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.count { it.pressed }

                            if (activePointers >= 2) {
                                isMultiTouch = true
                                moved = true
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                // Увеличенный масштаб до 25x
                                val newScale = (zoomScale * zoomChange).coerceIn(1f, 25f)
                                zoomScale = newScale
                                if (newScale > 1f) panOffset += panChange else panOffset = Offset.Zero
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (activePointers == 1 && !isMultiTouch) {
                                val change = event.changes.first()
                                val delta = change.position - change.previousPosition
                                val totalDist = hypot(change.position.x - downPos.x, change.position.y - downPos.y)
                                if (totalDist > 8f) moved = true

                                // Проверка долгого нажатия (от 550 мс без сдвига)
                                if (!moved && !longPressTriggered && hitPartIdx != -1 &&
                                    System.currentTimeMillis() - downTimeMs > 550L
                                ) {
                                    longPressTriggered = true
                                    selectedIndices = setOf(hitPartIdx)
                                    longPressMenuIndex = hitPartIdx
                                    change.consume()
                                }

                                if (moved && !longPressTriggered) {
                                    change.consume()
                                    val curSheetX = ((change.position.x - panOffset.x) / zoomScale) / baseScale
                                    val curSheetY = ((change.position.y - panOffset.y) / zoomScale) / baseScale

                                    if (isBoxSelectMode) {
                                        selectionBoxEndMm = Offset(curSheetX, curSheetY)
                                    } else if (hitPartIdx in placedParts.indices) {
                                        val movingGroup = if (hitPartIdx in selectedIndices) selectedIndices else setOf(hitPartIdx)
                                        selectedIndices = movingGroup

                                        val dxMm = (delta.x / zoomScale) / baseScale
                                        val dyMm = (delta.y / zoomScale) / baseScale

                                        if (movingGroup.size == 1) {
                                            val cur = placedParts[hitPartIdx]
                                            var candX = (cur.x + dxMm).coerceIn(0.0, sW.toDouble())
                                            var candY = (cur.y + dyMm).coerceIn(0.0, sH.toDouble())

                                            val curBounds = getPartBoundsMm(cur.copy(x = candX, y = candY))
                                            val offsetLeft = candX - curBounds[0]; val offsetRight = curBounds[2] - candX
                                            val offsetTop = candY - curBounds[1]; val offsetBottom = curBounds[3] - candY

                                            val snapDist = 10.0 / zoomScale
                                            val margin = currentCfg.edgeMargin; val gap = currentCfg.partSpacing
                                            var snappedX: Double? = null; var snappedY: Double? = null

                                            val targetLeft = mutableListOf(margin); val targetRight = mutableListOf(sW - margin)
                                            val targetTop = mutableListOf(margin); val targetBottom = mutableListOf(sH - margin)

                                            placedParts.forEachIndexed { idx, other ->
                                                if (idx != hitPartIdx && !other.isGridCut) {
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
                                                Offset((snappedX ?: ((finalBounds[0] + finalBounds[2]) / 2.0)).toFloat(), (snappedY ?: ((finalBounds[1] + finalBounds[3]) / 2.0)).toFloat())
                                            } else null

                                            placedParts = placedParts.toMutableList().apply { this[hitPartIdx] = cur.copy(x = candX, y = candY) }
                                        } else {
                                            // Перенос всей выделенной группы
                                            placedParts = placedParts.mapIndexed { idx, p ->
                                                if (idx in movingGroup) {
                                                    p.copy(
                                                        x = (p.x + dxMm).coerceIn(0.0, sW.toDouble()),
                                                        y = (p.y + dyMm).coerceIn(0.0, sH.toDouble())
                                                    )
                                                } else p
                                            }
                                        }
                                    } else if (zoomScale > 1f) {
                                        panOffset += delta
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        snapTargetMm = null

                        // Завершение обводной рамки выделения
                        if (isBoxSelectMode && selectionBoxStartMm != null && selectionBoxEndMm != null) {
                            val bStart = selectionBoxStartMm!!
                            val bEnd = selectionBoxEndMm!!
                            val rx1 = minOf(bStart.x, bEnd.x).toDouble()
                            val ry1 = minOf(bStart.y, bEnd.y).toDouble()
                            val rx2 = maxOf(bStart.x, bEnd.x).toDouble()
                            val ry2 = maxOf(bStart.y, bEnd.y).toDouble()
                            if (rx2 - rx1 > 5.0 && ry2 - ry1 > 5.0) {
                                val boxed = placedParts.indices.filter { idx ->
                                    val pb = getPartBoundsMm(placedParts[idx])
                                    pb[0] <= rx2 && pb[2] >= rx1 && pb[1] <= ry2 && pb[3] >= ry1
                                }.toSet()
                                selectedIndices = boxed
                            }
                            selectionBoxStartMm = null
                            selectionBoxEndMm = null
                            isBoxSelectMode = false
                        } else if (!moved && !isMultiTouch && !longPressTriggered) {
                            val now = System.currentTimeMillis()
                            if (hitPartIdx != -1) {
                                if (isMultiSelectTapMode) {
                                    selectedIndices = if (hitPartIdx in selectedIndices) selectedIndices - hitPartIdx else selectedIndices + hitPartIdx
                                } else {
                                    selectedIndices = setOf(hitPartIdx)
                                    // При нажатии на деталь активируется магнитная привязка к ближайшему соседу/краю
                                    snapSelectionWithDistance(parseNum(partSpacing, 5.0))
                                }
                            } else {
                                selectedIndices = emptySet()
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
                    val lineStroke = ((if (isSelected) 3.5f else 2f) / zoomScale).coerceAtLeast(0.4f)

                    placed.part.contours.forEach { contour ->
                        // Контуры резки строго зелёные, гравировки — строго жёлтые (выделение подсвечивается оранжевым)
                        val cColor = when {
                            isSelected -> Color(0xFFFF9800)
                            placed.isGridCut -> Color(0xFF00E676)
                            contour.isEngraving -> Color.Yellow
                            else -> Color.Green
                        }
                        contour.entities.forEach { entity ->
                            when (entity) {
                                is DxfEntity.Line -> drawLine(cColor, transform(entity.start.x, entity.start.y), transform(entity.end.x, entity.end.y), lineStroke)
                                is DxfEntity.Arc -> {
                                    if (entity.isFullCircle) {
                                        drawCircle(cColor, (entity.radius * scale).toFloat(), transform(entity.center.x, entity.center.y), style = Stroke(width = lineStroke))
                                    } else {
                                        val sweep = ((entity.endAngleDeg - entity.startAngleDeg + 360.0) % 360.0).toFloat()
                                        val topLeft = transform(entity.center.x - entity.radius, entity.center.y - entity.radius)
                                        val d = (entity.radius * 2 * scale).toFloat()
                                        drawArc(cColor, (entity.startAngleDeg + placed.rotationAngle).toFloat(), sweep, false, topLeft, Size(d, d), style = Stroke(width = lineStroke))
                                    }
                                }
                            }
                        }
                    }

                    if (isSelected) {
                        val b = getPartBoundsMm(placed)
                        val centerPx = Offset((((b[0] + b[2]) / 2.0) * scale).toFloat(), (((b[1] + b[3]) / 2.0) * scale).toFloat())
                        val rOuter = 16f / zoomScale; val sw = 2f / zoomScale
                        drawCircle(Color(0x33FF9800), rOuter, centerPx)
                        drawCircle(Color(0xFFFF9800), rOuter, centerPx, style = Stroke(width = sw))
                    }
                }

                // Отрисовка обводной рамки массового выделения
                if (selectionBoxStartMm != null && selectionBoxEndMm != null) {
                    val s = selectionBoxStartMm!!; val e = selectionBoxEndMm!!
                    val x1 = minOf(s.x, e.x) * scale; val y1 = minOf(s.y, e.y) * scale
                    val w = abs(e.x - s.x) * scale; val h = abs(e.y - s.y) * scale
                    drawRect(Color(0x3300E5FF), topLeft = Offset(x1, y1), size = Size(w, h))
                    drawRect(Color(0xFF00E5FF), topLeft = Offset(x1, y1), size = Size(w, h), style = Stroke(width = 2f / zoomScale))
                }

                snapTargetMm?.let { snapPt ->
                    val spx = Offset(snapPt.x * scale, snapPt.y * scale)
                    val rSnap = 14f / zoomScale; val sw = 2.5f / zoomScale
                    drawCircle(Color(0x5500E5FF), rSnap, spx)
                    drawCircle(Color(0xFF00E5FF), rSnap, spx, style = Stroke(width = sw))
                }
            }

            // Верхние кнопки управления режимами выделения и масштаба на холсте
            Row(
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = isBoxSelectMode,
                    onClick = { isBoxSelectMode = !isBoxSelectMode; if (isBoxSelectMode) isMultiSelectTapMode = false },
                    label = { Text("Рамка", style = MaterialTheme.typography.labelSmall) }
                )
                FilterChip(
                    selected = isMultiSelectTapMode,
                    onClick = { isMultiSelectTapMode = !isMultiSelectTapMode; if (isMultiSelectTapMode) isBoxSelectMode = false },
                    label = { Text("Мульти-тап", style = MaterialTheme.typography.labelSmall) }
                )
                if (zoomScale > 1.05f) {
                    SmallFloatingActionButton(onClick = { zoomScale = 1f; panOffset = Offset.Zero }) {
                        Text("${String.format(Locale.US, "%.1f", zoomScale)}x", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp))
                    }
                }
                if (showExpandButton) {
                    SmallFloatingActionButton(onClick = { zoomScale = 1f; panOffset = Offset.Zero; isFullScreenCanvas = true }) {
                        Text("Экран", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp))
                    }
                }
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp)
            .verticalScroll(rememberScrollState(), enabled = selectedIndices.isEmpty() && !isBoxSelectMode),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("TRUMPF TruLaser 3030 (3200 Вт)", style = MaterialTheme.typography.titleLarge)
        Text("Автор: Василий Трумпф", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)

        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 0.dp) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Раскрой") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Редактор .LST") })
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Конструктор") })
            Tab(
                selected = selectedTab == 3,
                onClick = {
                    if (placedParts.isNotEmpty()) {
                        val progName = loadedLstFileName?.substringBeforeLast(".")
                            ?: placedParts.firstOrNull { !it.isGridCut }?.part?.name?.take(12) ?: "TRUMPF_3030"
                        lstCodeText = TrumpfLstGenerator.generateLst(progName, currentCfg, activeNestParts, placedParts)
                    }
                    selectedTab = 3
                },
                text = { Text("Код .LST") }
            )
        }

        // Вкладка 2: Редактор готового .LST
        if (selectedTab == 1) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = loadedLstFileName?.let { "Открыт .LST: $it" } ?: "Загрузите готовый .LST с TruTops для редактирования деталей и решётки",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Button(onClick = { lstOpener.launch("*/*") }, modifier = Modifier.fillMaxWidth()) {
                        Text("Открыть готовый .LST")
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

            fun buildPreviewShape(): DxfPart {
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

            val previewPart = buildPreviewShape()

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Конструктор параметрической детали", style = MaterialTheme.typography.titleMedium)

                    // Живая визуализация детали сразу при вводе параметров
                    PartPreviewThumb(part = previewPart, modifier = Modifier.fillMaxWidth().height(180.dp))
                    Text(
                        text = String.format(Locale.US, "Габарит: %.1f × %.1f мм | Контуров: %d", previewPart.width, previewPart.height, previewPart.contours.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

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

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val newIdx = libraryParts.size
                                libraryParts = libraryParts + previewPart
                                libraryQtyInputs = libraryQtyInputs + (newIdx to "1")
                                librarySpacingInputs = librarySpacingInputs + (newIdx to partSpacing)
                                Toast.makeText(context, "Добавлено в библиотеку!", Toast.LENGTH_SHORT).show()
                                selectedTab = 0
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("+ В библиотеку") }

                        OutlinedButton(
                            onClick = {
                                generatedPartForDxf = previewPart
                                dxfExporter.launch("${previewPart.name}.dxf")
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Сохранить .DXF") }
                    }
                }
            }
        }
        if (selectedTab == 3) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Редактор управляющей программы (.LST)", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { lstOpener.launch("*/*") },
                            modifier = Modifier.weight(1f)
                        ) { Text("Открыть .LST") }

                        Button(
                            onClick = {
                                val baseName = loadedLstFileName?.substringBeforeLast(".") ?: "edited_trumpf"
                                lstSaver.launch("$baseName.lst")
                            },
                            enabled = lstCodeText.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) { Text("Сохранить .LST") }
                    }

                    OutlinedTextField(
                        value = lstCodeText,
                        onValueChange = { lstCodeText = it },
                        label = { Text("Код программы Sinumerik 840D / TruTops") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth().height(420.dp)
                    )
                }
            }
        }
        if (selectedTab == 0 || selectedTab == 1) {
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
                text = String.format(
                    Locale.US,
                    "Таблица: %s | Рез: %.3f мм",
                    currentCfg.getTrumpfTechTable(),
                    currentCfg.getKerfWidthMm()
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )

            OutlinedButton(onClick = { showTechSettings = !showTechSettings }, modifier = Modifier.fillMaxWidth()) {
                Text(if (showTechSettings) "▲ Скрыть настройки технологии и раскладки" else "▼ Настройки технологии, загрузки и раскладки")
            }

            if (showTechSettings) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Автоповорот для экономии места", modifier = Modifier.weight(1f))
                            Switch(checked = autoRotateEconomy, onCheckedChange = { autoRotateEconomy = it })
                        }
                        Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Укладка деталей в отход/окна", modifier = Modifier.weight(1f))
                            Switch(checked = nestInScrapWindows, onCheckedChange = { nestInScrapWindows = it })
                        }
                        Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Коррекция траектории (T_LEFT)", modifier = Modifier.weight(1f))
                            Switch(checked = kerfCorrection, onCheckedChange = { kerfCorrection = it })
                        }
                        Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Выпаривание плёнки (ABDAMPFEN)", modifier = Modifier.weight(1f))
                            Switch(checked = filmEvaporation, onCheckedChange = { filmEvaporation = it })
                        }
                        Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Скоростной режим (SprintLine 110)", modifier = Modifier.weight(1f))
                            Switch(checked = sprintLineCut, onCheckedChange = { sprintLineCut = it })
                        }
                        Text("Вид загрузки листа (LoadingType):", style = MaterialTheme.typography.labelMedium)
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SheetLoadType.entries.forEach { lt ->
                                FilterChip(selected = loadType == lt, onClick = { loadType = lt }, label = { Text(lt.label) })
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("TRUMPF TruLaser 3030 — Редактор кода .LST", style = MaterialTheme.typography.titleMedium)
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Раскрой") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Редактор .LST") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Конструктор") })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Код .LST") })
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = {
                        val progName = placedParts.firstOrNull { !it.isGridCut }?.part?.name?.take(12) ?: "TRUMPF_3030"
                        rawLstCodeText = TrumpfLstGenerator.generateLst(progName, currentCfg, activeNestParts, placedParts)
                        Toast.makeText(context, "Код .LST обновлён из раскроя", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Сформировать из раскроя", maxLines = 1) }

                Button(
                    onClick = {
                        val parsed = LstParser.parse(rawLstCodeText.byteInputStream(), loadedLstFileName ?: "edited.lst")
                        if (parsed.placedParts.isNotEmpty()) {
                            selectedMetal = parsed.metalType
                            sheetW = String.format(Locale.US, "%.0f", parsed.sheetWidth)
                            sheetH = String.format(Locale.US, "%.0f", parsed.sheetHeight)
                            thickness = String.format(Locale.US, "%.1f", parsed.thickness)
                            activeNestParts = emptyList()
                            placedParts = parsed.placedParts
                            selectedTab = 1
                            Toast.makeText(context, "Применено на лист: ${parsed.placedParts.count { !it.isGridCut }} дет.", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Контуры деталей в коде не найдены", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Применить на лист", maxLines = 1) }
            }

            Button(
                onClick = {
                    val baseName = loadedLstFileName?.substringBeforeLast(".") ?: "edited_program"
                    lstSaver.launch("$baseName.lst")
                },
                enabled = rawLstCodeText.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Сохранить код в .LST") }

            OutlinedTextField(
                value = rawLstCodeText,
                onValueChange = { rawLstCodeText = it },
                label = { Text("Управляющая программа TRUMPF (.LST)") },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}
