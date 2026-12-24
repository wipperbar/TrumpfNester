package com.example.trumpfnester

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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

@Composable
fun PartPreviewThumb(part: DxfPart, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.background(Color(0xFF1E1E1E))) {
        val pw = part.width.toFloat().takeIf { it > 0f } ?: 1f
        val ph = part.height.toFloat().takeIf { it > 0f } ?: 1f
        val pad = 4f
        val availW = (size.width - pad * 2).coerceAtLeast(1f)
        val availH = (size.height - pad * 2).coerceAtLeast(1f)
        val sc = minOf(availW / pw, availH / ph)
        val offX = (size.width - pw * sc) / 2f
        val offY = (size.height - ph * sc) / 2f

        part.contours.forEach { contour ->
            val col = if (contour.isEngraving) Color.Yellow else Color(0xFF00E676)
            contour.entities.forEach { e ->
                when (e) {
                    is DxfEntity.Line -> drawLine(
                        color = col,
                        start = Offset(offX + e.start.x.toFloat() * sc, offY + e.start.y.toFloat() * sc),
                        end = Offset(offX + e.end.x.toFloat() * sc, offY + e.end.y.toFloat() * sc),
                        strokeWidth = 1.5f
                    )
                    is DxfEntity.Arc -> {
                        if (e.isFullCircle) {
                            drawCircle(
                                color = col,
                                radius = e.radius.toFloat() * sc,
                                center = Offset(offX + e.center.x.toFloat() * sc, offY + e.center.y.toFloat() * sc),
                                style = Stroke(width = 1.5f)
                            )
                        } else {
                            val sweep = ((e.endAngleDeg - e.startAngleDeg + 360.0) % 360.0).toFloat()
                            val tl = Offset(
                                offX + (e.center.x - e.radius).toFloat() * sc,
                                offY + (e.center.y - e.radius).toFloat() * sc
                            )
                            val d = (e.radius * 2.0).toFloat() * sc
                            drawArc(col, e.startAngleDeg.toFloat(), sweep, false, tl, Size(d, d), style = Stroke(width = 1.5f))
                        }
                    }
                }
            }
        }
    }
}
@Composable
fun ShapeDesignerTab(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onAddToLibrary: (DxfPart) -> Unit,
    onExportDxf: (DxfPart) -> Unit
) {
    val context = LocalContext.current
    var shapeType by remember { mutableStateOf(ParametricShapeType.RECTANGLE) }
    var dimA by remember { mutableStateOf("200") }
    var dimB by remember { mutableStateOf("100") }
    var holeMainD by remember { mutableStateOf("0") }
    var cornerHoleD by remember { mutableStateOf("0") }
    var cornerOffset by remember { mutableStateOf("15") }
    var boltCount by remember { mutableStateOf("4") }
    var boltPcd by remember { mutableStateOf("150") }
    var polySides by remember { mutableStateOf("6") }

    var cornerTreatment by remember { mutableStateOf(CornerTreatment.NONE) }
    var cornerValueStr by remember { mutableStateOf("5") }

    var customHoles by remember { mutableStateOf<List<CustomHole>>(emptyList()) }
    var holeCenterXStr by remember { mutableStateOf("50") }
    var holeCenterYStr by remember { mutableStateOf("50") }
    var holeDiamStr by remember { mutableStateOf("10") }

    fun pNum(t: String, def: Double): Double = t.replace(',', '.').trim().toDoubleOrNull() ?: def

    val previewShape = remember(
        shapeType, dimA, dimB, holeMainD, cornerHoleD, cornerOffset,
        boltCount, boltPcd, polySides, cornerTreatment, cornerValueStr, customHoles
    ) {
        val cv = pNum(cornerValueStr, 0.0)
        when (shapeType) {
            ParametricShapeType.RECTANGLE -> ShapeGenerator.createRectangle(
                width = pNum(dimA, 200.0),
                height = pNum(dimB, 100.0),
                cornerHoleD = pNum(cornerHoleD, 0.0),
                cornerOffset = pNum(cornerOffset, 15.0),
                centerHoleD = pNum(holeMainD, 0.0),
                quantity = 1,
                cornerTreatment = cornerTreatment,
                cornerValue = cv,
                customHoles = customHoles
            )
            ParametricShapeType.FLANGE -> ShapeGenerator.createFlange(
                outerD = pNum(dimA, 200.0),
                innerD = pNum(holeMainD, 80.0),
                boltCount = boltCount.toIntOrNull() ?: 4,
                boltD = pNum(cornerHoleD, 12.0),
                pcd = pNum(boltPcd, 150.0),
                quantity = 1,
                customHoles = customHoles
            )
            ParametricShapeType.GUSSET -> ShapeGenerator.createGusset(
                cathetX = pNum(dimA, 150.0),
                cathetY = pNum(dimB, 150.0),
                holeD = pNum(holeMainD, 0.0),
                quantity = 1,
                cornerTreatment = cornerTreatment,
                cornerValue = cv,
                customHoles = customHoles
            )
            ParametricShapeType.POLYGON -> ShapeGenerator.createPolygon(
                sides = polySides.toIntOrNull() ?: 6,
                outerD = pNum(dimA, 120.0),
                holeD = pNum(holeMainD, 0.0),
                quantity = 1,
                customHoles = customHoles
            )
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("TRUMPF TruLaser 3030 (3200 Вт)", style = MaterialTheme.typography.titleLarge)
        Text("Конструктор параметрических деталей", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)

        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { onSelectTab(0) }, text = { Text("Раскрой") })
            Tab(selected = selectedTab == 1, onClick = { onSelectTab(1) }, text = { Text("Редактор .LST") })
            Tab(selected = selectedTab == 2, onClick = { onSelectTab(2) }, text = { Text("Конструктор") })
            Tab(selected = selectedTab == 3, onClick = { onSelectTab(3) }, text = { Text("Код .LST") })
        }

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ParametricShapeType.entries.forEach { st ->
                FilterChip(
                    selected = shapeType == st,
                    onClick = { shapeType = st; customHoles = emptyList() },
                    label = { Text(st.label, maxLines = 1) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        when (shapeType) {
            ParametricShapeType.RECTANGLE -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = dimA, onValueChange = { dimA = it }, label = { Text("Ширина X (мм)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = dimB, onValueChange = { dimB = it }, label = { Text("Высота Y (мм)") }, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CornerTreatment.entries.forEach { ct ->
                        FilterChip(
                            selected = cornerTreatment == ct,
                            onClick = { cornerTreatment = ct },
                            label = { Text(ct.label, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (cornerTreatment != CornerTreatment.NONE) {
                    OutlinedTextField(
                        value = cornerValueStr,
                        onValueChange = { cornerValueStr = it },
                        label = { Text(if (cornerTreatment == CornerTreatment.RADIUS) "Радиус скругления R (мм)" else "Размер фаски C (мм)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = holeMainD, onValueChange = { holeMainD = it }, label = { Text("Центр. отв. Ø (мм)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = cornerHoleD, onValueChange = { cornerHoleD = it }, label = { Text("Угловые 4 отв. Ø") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = cornerOffset, onValueChange = { cornerOffset = it }, label = { Text("Отступ угл.") }, modifier = Modifier.weight(1f))
                }
            }
            ParametricShapeType.FLANGE -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = dimA, onValueChange = { dimA = it }, label = { Text("Наруж. Ø (мм)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = holeMainD, onValueChange = { holeMainD = it }, label = { Text("Внутр. Ø (мм)") }, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = boltCount, onValueChange = { boltCount = it }, label = { Text("Кол-во отв.") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = cornerHoleD, onValueChange = { cornerHoleD = it }, label = { Text("Ø отв. (мм)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = boltPcd, onValueChange = { boltPcd = it }, label = { Text("Ø центров") }, modifier = Modifier.weight(1f))
                }
            }
            ParametricShapeType.GUSSET -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = dimA, onValueChange = { dimA = it }, label = { Text("Катет X (мм)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = dimB, onValueChange = { dimB = it }, label = { Text("Катет Y (мм)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = holeMainD, onValueChange = { holeMainD = it }, label = { Text("Отв. Ø (мм)") }, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CornerTreatment.entries.forEach { ct ->
                        FilterChip(
                            selected = cornerTreatment == ct,
                            onClick = { cornerTreatment = ct },
                            label = { Text(ct.label, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (cornerTreatment != CornerTreatment.NONE) {
                    OutlinedTextField(
                        value = cornerValueStr,
                        onValueChange = { cornerValueStr = it },
                        label = { Text(if (cornerTreatment == CornerTreatment.RADIUS) "Радиус R (мм)" else "Фаска C (мм)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            ParametricShapeType.POLYGON -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = polySides, onValueChange = { polySides = it }, label = { Text("Граней (3..24)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = dimA, onValueChange = { dimA = it }, label = { Text("Опис. Ø (мм)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = holeMainD, onValueChange = { holeMainD = it }, label = { Text("Центр. Ø (мм)") }, modifier = Modifier.weight(1f))
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Добавить отверстие по координатам центра (от левого нижнего угла 0,0):", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = holeCenterXStr, onValueChange = { holeCenterXStr = it }, label = { Text("Центр X") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = holeCenterYStr, onValueChange = { holeCenterYStr = it }, label = { Text("Центр Y") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = holeDiamStr, onValueChange = { holeDiamStr = it }, label = { Text("Ø (мм)") }, singleLine = true, modifier = Modifier.weight(1f))
                    Button(
                        onClick = {
                            val hx = pNum(holeCenterXStr, 0.0)
                            val hy = pNum(holeCenterYStr, 0.0)
                            val hd = pNum(holeDiamStr, 0.0)
                            if (hd > 0.2) {
                                customHoles = customHoles + CustomHole(hx, hy, hd)
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) { Text("+ Отв.") }
                }
                if (customHoles.isNotEmpty()) {
                    customHoles.forEachIndexed { hIdx, h ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(String.format(Locale.US, "Отв. #%d: X=%.1f, Y=%.1f, Ø%.1f мм", hIdx + 1, h.x, h.y, h.diameter), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { customHoles = customHoles.toMutableList().apply { removeAt(hIdx) } }) {
                                Text("Удалить ✕", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        PartPreviewThumb(part = previewShape, modifier = Modifier.fillMaxWidth().height(190.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    onAddToLibrary(previewShape)
                    Toast.makeText(context, "Деталь «${previewShape.name}» добавлена в библиотеку", Toast.LENGTH_SHORT).show()
                    onSelectTab(0)
                },
                modifier = Modifier.weight(1f)
            ) { Text("В библиотеку раскроя") }
            OutlinedButton(onClick = { onExportDxf(previewShape) }, modifier = Modifier.weight(1f)) {
                Text("Сохранить .DXF")
            }
        }
    }
}
