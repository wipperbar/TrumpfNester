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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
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
    var placedParts by remember { mutableStateOf<List<PlacedPart>>(emptyList()) }
    fun buildConfig() = SheetConfig(
        sheetWidth = sheetW.toDoubleOrNull() ?: 2500.0,
        sheetHeight = sheetH.toDoubleOrNull() ?: 1250.0,
        thickness = thickness.toDoubleOrNull() ?: 2.0,
        metalType = selectedMetal,
        edgeMargin = edgeMargin.toDoubleOrNull() ?: 10.0,
        partSpacing = partSpacing.toDoubleOrNull() ?: 5.0,
        kerfCorrection = kerfCorrection,
        filmEvaporation = filmEvaporation,
        pierceMode = pierceMode,
        sprintLineCut = sprintLineCut,
        outerLeadInLength = outerLeadIn.toDoubleOrNull() ?: 3.0,
        holeLeadInLength = holeLeadIn.toDoubleOrNull() ?: 2.0,
        arcLeadIn = arcLeadIn,
        transitionMode = transitionMode,
        posLevel = posLevel.toDoubleOrNull() ?: 40.0,
        useMicrojoints = useMicrojoints,
        prePierceAll = prePierceAll,
        sheetMeasure = sheetMeasure,
        autoLoadSheet = autoLoadSheet
    )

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
                val part = DxfParser.parse(stream, realName, partQty.toIntOrNull() ?: 1)
                loadedParts = loadedParts + part
                placedParts = NesterEngine.nest(loadedParts, buildConfig())
            }
        }
    }

    val lstSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        uri?.let {
            val cfg = buildConfig()
            val progName = loadedParts.firstOrNull()?.name?.take(12) ?: "TRUMPF_3030"
            val lstContent = TrumpfLstGenerator.generateLst(progName, cfg, loadedParts, placedParts)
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

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { dxfPicker.launch("*/*") }, modifier = Modifier.weight(1f)) {
                Text("+ DXF деталь")
            }
            Button(
                onClick = { placedParts = NesterEngine.nest(loadedParts, buildConfig()) },
                modifier = Modifier.weight(1f)
            ) {
                Text("Пересчитать")
            }
            OutlinedButton(
                onClick = { loadedParts = emptyList(); placedParts = emptyList() }
            ) {
                Text("Сброс")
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

        val sW = sheetW.toFloatOrNull() ?: 2500f
        val sH = sheetH.toFloatOrNull() ?: 1250f
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .background(Color(0xFF181818))
        ) {
            val scale = minOf(size.width / sW, size.height / sH)
            drawRect(
                color = Color.Gray,
                size = Size(sW * scale, sH * scale),
                style = Stroke(width = 2f)
            )

            placedParts.forEach { placed ->
                val rad = Math.toRadians(placed.rotationAngle)
                val cosA = kotlin.math.cos(rad)
                val sinA = kotlin.math.sin(rad)

                fun transform(px: Double, py: Double): Offset {
                    val rx = px * cosA - py * sinA
                    val ry = px * sinA + py * cosA
                    return Offset(
                        ((placed.x + rx) * scale).toFloat(),
                        ((placed.y + ry) * scale).toFloat()
                    )
                }

                val partColor = if (placed.rotationAngle == 0.0) Color.Green else Color.Cyan

                placed.part.contours.forEach { contour ->
                    contour.entities.forEach { entity ->
                        when (entity) {
                            is DxfEntity.Line -> drawLine(
                                color = partColor,
                                start = transform(entity.start.x, entity.start.y),
                                end = transform(entity.end.x, entity.end.y),
                                strokeWidth = 2f
                            )
                            is DxfEntity.Arc -> {
                                if (entity.isFullCircle) {
                                    drawCircle(
                                        color = Color.Yellow,
                                        radius = (entity.radius * scale).toFloat(),
                                        center = transform(entity.center.x, entity.center.y),
                                        style = Stroke(width = 2f)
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
                                        style = Stroke(width = 2f)
                                    )
                                }
                            }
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
