package com.example.trumpfnester

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
    var holeD by remember { mutableStateOf("0") }
    var cornerD by remember { mutableStateOf("0") }
    var cornerOff by remember { mutableStateOf("15") }
    var boltCnt by remember { mutableStateOf("4") }
    var pcdD by remember { mutableStateOf("150") }
    var polySides by remember { mutableStateOf("6") }

    fun num(s: String, def: Double): Double = s.replace(',', '.').trim().toDoubleOrNull() ?: def

    fun buildCurrentShape(): DxfPart {
        val a = num(dimA, 100.0).coerceAtLeast(1.0)
        val b = num(dimB, 100.0).coerceAtLeast(1.0)
        val hd = num(holeD, 0.0).coerceAtLeast(0.0)
        return when (shapeType) {
            ParametricShapeType.RECTANGLE -> ShapeGenerator.createRectangle(a, b, num(cornerD, 0.0), num(cornerOff, 15.0), hd, 1)
            ParametricShapeType.FLANGE -> ShapeGenerator.createFlange(a, hd, boltCnt.toIntOrNull() ?: 0, num(cornerD, 0.0), num(pcdD, a * 0.75), 1)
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
            Tab(selected = selectedTab == 0, onClick = { onSelectTab(0) }, text = { Text("Раскрой") })
            Tab(selected = selectedTab == 1, onClick = { onSelectTab(1) }, text = { Text("Редактор .LST") })
            Tab(selected = selectedTab == 2, onClick = { onSelectTab(2) }, text = { Text("Конструктор") })
            Tab(selected = selectedTab == 3, onClick = { onSelectTab(3) }, text = { Text("Код .LST") })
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
                    onAddToLibrary(previewShape)
                    onSelectTab(0)
                    Toast.makeText(context, "Деталь добавлена в библиотеку", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f)
            ) { Text("+ В библиотеку") }

            OutlinedButton(
                onClick = { onExportDxf(previewShape) },
                modifier = Modifier.weight(1f)
            ) { Text("Сохранить .DXF") }
        }
    }
}
