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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.Locale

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
    var selectedMetal by remember { mutableStateOf(MetalType.BLACK_STEEL) }
    var sheetW by remember { mutableStateOf("2500") }
    var sheetH by remember { mutableStateOf("1250") }
    var thickness by remember { mutableStateOf("2.0") }
    var edgeMargin by remember { mutableStateOf("10") }
    var partSpacing by remember { mutableStateOf("5") }
    var partQty by remember { mutableStateOf("10") }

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

    var loadedParts by remember { mutableStateOf<List<DxfPart>>(emptyList()) }
    var candidateParts by remember { mutableStateOf<List<DxfPart>>(emptyList()) }
    var placedParts by remember { mutableStateOf<List<PlacedPart>>(emptyList()) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var isDragPartsMode by remember { mutableStateOf(false) }
    var selectedPartIndex by remember { mutableIntStateOf(-1) }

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

    LaunchedEffect(sheetW, sheetH, edgeMargin, partSpacing, partQty, loadedParts) {
        selectedPartIndex = -1
        if (loadedParts.isNotEmpty()) {
            val newQty = partQty.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val updated = loadedParts.dropLast(1) + loadedParts.last().copy(quantity = newQty)
            placedParts = NesterEngine.nest(updated, buildConfig())
        } else {
            placedParts = emptyList()
        }
    }
    val dxfPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            var realName = "part_${loadedParts.size + 1}.dxf"
            context.contentResolver.query(it, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIdx != -1) {
                    realName = cursor.getString(nameIdx)
                }
            }
            context.contentResolver.openInputStream(it)?.use { stream ->
                val foundParts = DxfParser.parseAll(stream, realName, partQty.toIntOrNull()?.coerceAtLeast(1) ?: 1)
                if (foundParts.size == 1) {
                    loadedParts = loadedParts + foundParts.first()
                    zoomScale = 1f
                    panOffset = Offset.Zero
                } else if (foundParts.size > 1) {
                    candidateParts = foundParts
                } else {
                    Toast.makeText(context, "Контуры в DXF не найдены", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    if (candidateParts.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { candidateParts = emptyList() },
            title = { Text("Найдено деталей в DXF: ${candidateParts.size}") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Выберите деталь для вставки на лист:", style = MaterialTheme.typography.bodySmall)
                    candidateParts.forEachIndexed { idx, part ->
                        val holesCount = part.contours.count { it.isHole }
                        OutlinedButton(
                            onClick = {
                                val qty = partQty.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                loadedParts = loadedParts + part.copy(quantity = qty)
                                candidateParts = emptyList()
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text("Деталь #${idx + 1}: ${part.name}", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = String.format(Locale.US, "Размер: %.1f × %.1f мм | Отверстий: %d", part.width, part.height, holesCount),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val qty = partQty.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    loadedParts = loadedParts + candidateParts.map { it.copy(quantity = qty) }
                    candidateParts = emptyList()
                }) {
                    Text("Вставить все")
                }
            },
            dismissButton = {
                TextButton(onClick = { candidateParts = emptyList() }) {
                    Text("Отмена")
                }
            }
        )
    }

    val lstSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        uri?.let {
            val cfg = buildConfig()
            val newQty = partQty.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val finalParts = if (loadedParts.isNotEmpty()) {
                loadedParts.dropLast(1) + loadedParts.last().copy(quantity = newQty)
            } else loadedParts
            val progName = finalParts.firstOrNull()?.name?.take(12) ?: "TRUMPF_3030"
            val lstContent = TrumpfLstGenerator.generateLst(progName, cfg, finalParts, placedParts)
            context.contentResolver.openOutputStream(it)?.use { out ->
                out.write(lstContent.toByteArray())
            }
            Toast.makeText(context, "Файл .LST сохранен!", Toast.LENGTH_SHORT).show()
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("TRUMPF TruLaser 3030 (3200 Вт)", style = MaterialTheme.typography.titleLarge)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetalType.entries.forEach { metal ->
                FilterChip(
                    selected = selectedMetal == metal,
                    onClick = {
                        selectedMetal = metal
                        if (metal == MetalType.STAINLESS && (thickness.toDoubleOrNull() ?: 2.0) > 12.7) {
                            thickness = "2.0"
                        }
                    },
                    label = { Text(metal.displayName) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        val availableThicknesses = when (selectedMetal) {
            MetalType.STAINLESS -> listOf(
                "1.0", "1.3", "1.5", "2.0", "2.5", "3.0", "3.5", "4.0", "4.5", "5.0", "6.0", "8.0", "10.0", "12.0", "12.7"
            )
            MetalType.BLACK_STEEL -> listOf(
                "1.0", "1.3", "1.5", "2.0", "2.5", "3.0", "3.5", "4.0", "4.5", "5.0", "6.0", "8.0", "10.0", "12.0", "12.7", "15.0", "16.0", "19.0", "20.0"
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            availableThicknesses.forEach { thickItem ->
                FilterChip(
                    selected = thickness == thickItem,
                    onClick = { thickness = thickItem },
                    label = { Text("$thickItem мм") }
                )
            }
        }

        val currentCfg = buildConfig()
        Text(
            text = "Технология станка: ${currentCfg.getTrumpfTechTable()}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )

        OutlinedButton(
            onClick = { showTechSettings = !showTechSettings },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (showTechSettings) "▲ Скрыть настройки технологии TRUMPF" else "▼ Настройки технологии TRUMPF (Врезка, Прожиг, Выпаривание)")
        }

        if (showTechSettings) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Режимы лазера и траектории", style = MaterialTheme.typography.titleSmall)

                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Корректировка траектории (TC_LASERCORR)", modifier = Modifier.weight(1f))
                        Switch(checked = kerfCorrection, onCheckedChange = { kerfCorrection = it })
                    }

                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Выпаривание плёнки / окалины (ABDAMPFEN 400)", modifier = Modifier.weight(1f))
                        Switch(checked = filmEvaporation, onCheckedChange = { filmEvaporation = it })
                    }

                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Скоростной режим контура (SprintLine 110)", modifier = Modifier.weight(1f))
                        Switch(checked = sprintLineCut, onCheckedChange = { sprintLineCut = it })
                    }

                    Text("Тип прожига (TC_LASER_ON):", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PierceMode.entries.forEach { mode ->
                            FilterChip(
                                selected = pierceMode == mode,
                                onClick = { pierceMode = mode },
                                label = { Text(mode.label) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Text("Врезка (подход к контуру):", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = outerLeadIn, onValueChange = { outerLeadIn = it }, label = { Text("Наруж. (мм)") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = holeLeadIn, onValueChange = { holeLeadIn = it }, label = { Text("Отверст. (мм)") }, modifier = Modifier.weight(1f))
                    }

                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Дуговая врезка G02 (вместо прямой)", modifier = Modifier.weight(1f))
                        Switch(checked = arcLeadIn, onCheckedChange = { arcLeadIn = it })
                    }

                    Text("Переезды и циклы листа:", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TransitionMode.entries.forEach { tMode ->
                            FilterChip(
                                selected = transitionMode == tMode,
                                onClick = { transitionMode = tMode },
                                label = { Text(tMode.label) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    OutlinedTextField(value = posLevel, onValueChange = { posLevel = it }, label = { Text("Высота подъема головы TC_POS_LEVEL (мм)") }, modifier = Modifier.fillMaxWidth())

                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Микроперемычки (TC_MICROJOINT)", modifier = Modifier.weight(1f))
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
            OutlinedTextField(value = partQty, onValueChange = { partQty = it }, label = { Text("Кол-во") }, modifier = Modifier.weight(1f))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = { dxfPicker.launch("*/*") },
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("+ DXF", maxLines = 1)
            }
            Button(
                onClick = {
                    val newQty = partQty.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    val updated = if (loadedParts.isNotEmpty()) {
                        loadedParts.dropLast(1) + loadedParts.last().copy(quantity = newQty)
                    } else loadedParts
                    loadedParts = updated
                    selectedPartIndex = -1
                    placedParts = NesterEngine.nest(updated, buildConfig())
                },
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.weight(1.2f)
            ) {
                Text("Пересчитать", maxLines = 1)
            }
            OutlinedButton(
                onClick = {
                    loadedParts = emptyList()
                    placedParts = emptyList()
                    selectedPartIndex = -1
                    zoomScale = 1f
                    panOffset = Offset.Zero
                },
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Text("Сброс", maxLines = 1)
            }
        }

        Button(
            onClick = {
                val defaultName = "${loadedParts.firstOrNull()?.name ?: "nest"}_${currentCfg.getTrumpfTechTable().take(5)}.lst"
                lstSaver.launch(defaultName)
            },
            enabled = placedParts.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Выгрузить .LST (${placedParts.size} шт. на листе)")
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !isDragPartsMode,
                onClick = { isDragPartsMode = false; selectedPartIndex = -1 },
                label = { Text("Обзор (Зум / Сдвиг)", maxLines = 1) },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = isDragPartsMode,
                onClick = { isDragPartsMode = true },
                label = { Text("Двигать детали", maxLines = 1) },
                modifier = Modifier.weight(1f)
            )
        }

        val sW = parseNum(sheetW, 2500.0).toFloat().takeIf { it > 0f } ?: 2500f
        val sH = parseNum(sheetH, 1250.0).toFloat().takeIf { it > 0f } ?: 1250f
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .background(Color(0xFF181818))
                .clipToBounds()
                .pointerInput(isDragPartsMode) {
                    if (!isDragPartsMode) {
                        detectTapGestures(
                            onDoubleTap = {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            }
                        )
                    }
                }
                .pointerInput(isDragPartsMode) {
                    if (!isDragPartsMode) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (zoomScale * zoom).coerceIn(1f, 8f)
                            zoomScale = newScale
                            if (newScale > 1f) panOffset += pan else panOffset = Offset.Zero
                        }
                    }
                }
                .pointerInput(isDragPartsMode, zoomScale, panOffset, sW, sH) {
                    if (isDragPartsMode) {
                        detectDragGestures(
                            onDragStart = { touchOffset ->
                                val baseScale = minOf(size.width / sW, size.height / sH)
                                val sheetX = ((touchOffset.x - panOffset.x) / zoomScale) / baseScale
                                val sheetY = ((touchOffset.y - panOffset.y) / zoomScale) / baseScale

                                val hitIdx = placedParts.indexOfLast { p ->
                                    val rad = Math.toRadians(p.rotationAngle)
                                    val cosA = kotlin.math.cos(rad)
                                    val sinA = kotlin.math.sin(rad)
                                    val mx = if (p.mirrorX) -1.0 else 1.0
                                    val my = if (p.mirrorY) -1.0 else 1.0

                                    val corners = listOf(
                                        0.0 to 0.0,
                                        p.part.width * mx to 0.0,
                                        0.0 to p.part.height * my,
                                        p.part.width * mx to p.part.height * my
                                    ).map { (cx, cy) ->
                                        (p.x + cx * cosA - cy * sinA) to (p.y + cx * sinA + cy * cosA)
                                    }

                                    val minX = corners.minOf { it.first } - 8.0
                                    val maxX = corners.maxOf { it.first } + 8.0
                                    val minY = corners.minOf { it.second } - 8.0
                                    val maxY = corners.maxOf { it.second } + 8.0
                                    sheetX in minX..maxX && sheetY in minY..maxY
                                }
                                selectedPartIndex = hitIdx
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                if (selectedPartIndex in placedParts.indices) {
                                    val baseScale = minOf(size.width / sW, size.height / sH)
                                    val dxMm = (dragAmount.x / zoomScale) / baseScale
                                    val dyMm = (dragAmount.y / zoomScale) / baseScale
                                    val cur = placedParts[selectedPartIndex]
                                    val newX = (cur.x + dxMm).coerceIn(0.0, sW.toDouble())
                                    val newY = (cur.y + dyMm).coerceIn(0.0, sH.toDouble())
                                    placedParts = placedParts.toMutableList().apply {
                                        this[selectedPartIndex] = cur.copy(x = newX, y = newY)
                                    }
                                }
                            }
                        )
                    }
                }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = zoomScale,
                        scaleY = zoomScale,
                        translationX = panOffset.x,
                        translationY = panOffset.y
                    )
            ) {
                val scale = minOf(size.width / sW, size.height / sH)
                drawRect(
                    color = Color.Gray,
                    size = Size(sW * scale, sH * scale),
                    style = Stroke(width = 2f / zoomScale)
                )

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
                    val cosA = kotlin.math.cos(rad)
                    val sinA = kotlin.math.sin(rad)
                    val mx = if (placed.mirrorX) -1.0 else 1.0
                    val my = if (placed.mirrorY) -1.0 else 1.0

                    fun transform(px: Double, py: Double): Offset {
                        val sx = px * mx
                        val sy = py * my
                        val rx = sx * cosA - sy * sinA
                        val ry = sx * sinA + sy * cosA
                        return Offset(
                            ((placed.x + rx) * scale).toFloat(),
                            ((placed.y + ry) * scale).toFloat()
                        )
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
                                is DxfEntity.Line -> drawLine(
                                    color = partColor,
                                    start = transform(entity.start.x, entity.start.y),
                                    end = transform(entity.end.x, entity.end.y),
                                    strokeWidth = lineStroke
                                )
                                is DxfEntity.Arc -> {
                                    if (entity.isFullCircle) {
                                        drawCircle(
                                            color = if (isSelected) Color(0xFFFF9800) else Color.Yellow,
                                            radius = (entity.radius * scale).toFloat(),
                                            center = transform(entity.center.x, entity.center.y),
                                            style = Stroke(width = lineStroke)
                                        )
                                    } else {
                                        val sweep = ((entity.endAngleDeg - entity.startAngleDeg + 360.0) % 360.0).toFloat()
                                        val topLeft = transform(entity.center.x - entity.radius, entity.center.y - entity.radius)
                                        val diameter = (entity.radius * 2 * scale).toFloat()
                                        drawArc(
                                            color = partColor,
                                            startAngle = (entity.startAngleDeg + placed.rotationAngle).toFloat(),
                                            sweepAngle = sweep,
                                            useCenter = false,
                                            topLeft = topLeft,
                                            size = Size(diameter, diameter),
                                            style = Stroke(width = lineStroke)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (zoomScale > 1.05f) {
                SmallFloatingActionButton(
                    onClick = { zoomScale = 1f; panOffset = Offset.Zero },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                ) {
                    Text("100%", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp))
                }
            }
        }
        if (isDragPartsMode && selectedPartIndex in placedParts.indices) {
            val sel = placedParts[selectedPartIndex]
            var customAngleText by remember(selectedPartIndex, sel.rotationAngle) {
                mutableStateOf(String.format(Locale.US, "%.0f", sel.rotationAngle))
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "Выбрана: %s (X: %.1f, Y: %.1f | Угол: %.1f°%s%s)",
                            sel.part.name, sel.x, sel.y, sel.rotationAngle,
                            if (sel.mirrorX) " | Зерк.X" else "",
                            if (sel.mirrorY) " | Зерк.Y" else ""
                        ),
                        style = MaterialTheme.typography.labelMedium
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = customAngleText,
                            onValueChange = { txt ->
                                customAngleText = txt
                                val deg = parseNum(txt, sel.rotationAngle) % 360.0
                                placedParts = placedParts.toMutableList().apply {
                                    this[selectedPartIndex] = sel.copy(rotationAngle = deg)
                                }
                            },
                            label = { Text("Угол (°)") },
                            singleLine = true,
                            modifier = Modifier.weight(1.1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                val nextDeg = (sel.rotationAngle + 45.0) % 360.0
                                placedParts = placedParts.toMutableList().apply {
                                    this[selectedPartIndex] = sel.copy(rotationAngle = nextDeg)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text("+45°")
                        }
                        FilledTonalButton(
                            onClick = {
                                val nextDeg = (sel.rotationAngle + 90.0) % 360.0
                                placedParts = placedParts.toMutableList().apply {
                                    this[selectedPartIndex] = sel.copy(rotationAngle = nextDeg)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text("+90°")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = sel.mirrorX,
                            onClick = {
                                val newMx = !sel.mirrorX
                                val shiftX = if (newMx) sel.part.width else -sel.part.width
                                placedParts = placedParts.toMutableList().apply {
                                    this[selectedPartIndex] = sel.copy(
                                        x = (sel.x + shiftX).coerceIn(0.0, sW.toDouble()),
                                        mirrorX = newMx
                                    )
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
                                    this[selectedPartIndex] = sel.copy(
                                        y = (sel.y + shiftY).coerceIn(0.0, sH.toDouble()),
                                        mirrorY = newMy
                                    )
                                }
                            },
                            label = { Text("Зерк. Y", maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                placedParts = placedParts.toMutableList().apply { removeAt(selectedPartIndex) }
                                selectedPartIndex = -1
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text("Удалить", maxLines = 1)
                        }
                    }
                }
            }
        }

        if (placedParts.isNotEmpty()) {
            val stats = CuttingCalculator.calculate(currentCfg, placedParts)
            val mins = stats.estimatedMinutes.toInt()
            val secs = ((stats.estimatedMinutes - mins) * 60).toInt()

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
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
                        Text(
                            text = "~ $mins мин $secs сек",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
