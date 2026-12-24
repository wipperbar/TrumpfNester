package com.example.trumpfnester

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// === БЛОК 1: ЗАГРУЗОЧНАЯ ЗАСТАВКА YVS TRUMPF LASER NESTER (SPLASH SCREEN) ===
@Composable
fun LaserSplashScreen(
    versionName: String,
    onFinished: () -> Unit
) {
    var startAnim by remember { mutableStateOf(false) }

    val cutProgress by animateFloatAsState(
        targetValue = if (startAnim) 1f else 0f,
        animationSpec = tween(durationMillis = 1450, easing = FastOutSlowInEasing),
        label = "laserCutProgress"
    )

    val titleAlpha by animateFloatAsState(
        targetValue = if (startAnim) 1f else 0f,
        animationSpec = tween(durationMillis = 900, delayMillis = 250),
        label = "splashTitleAlpha"
    )

    LaunchedEffect(Unit) {
        startAnim = true
        delay(1850L)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF090D16),
                        Color(0xFF0F172A),
                        Color(0xFF0B1120)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // === БЛОК 2: ОТРИСОВКА СЕТКИ СТАНКА, ЛАЗЕРНОГО ЛУЧА И ЛОГОТИПА ===
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 42.dp.toPx()
            val gridColor = Color(0x1838BDF8)
            var gx = 0f
            while (gx < size.width) {
                drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                gx += step
            }
            var gy = 0f
            while (gy < size.height) {
                drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                gy += step
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(168.dp)
                    .background(Color(0xFF111827), RoundedCornerShape(24.dp))
                    .border(1.5.dp, Color(0xFF1E293B), RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(136.dp)) {
                    val w = size.width
                    val h = size.height
                    // Вершины стилизованной детали со скосами
                    val pts = listOf(
                        Offset(w * 0.22f, h * 0.16f),
                        Offset(w * 0.78f, h * 0.16f),
                        Offset(w * 0.88f, h * 0.34f),
                        Offset(w * 0.88f, h * 0.78f),
                        Offset(w * 0.72f, h * 0.86f),
                        Offset(w * 0.28f, h * 0.86f),
                        Offset(w * 0.12f, h * 0.78f),
                        Offset(w * 0.12f, h * 0.34f),
                        Offset(w * 0.22f, h * 0.16f)
                    )

                    // Бледный предпросмотр контура
                    val ghostPath = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        pts.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(ghostPath, color = Color(0x2838BDF8), style = Stroke(width = 3f))

                    // Прорезанный лазером зелёный контур
                    val totalSegs = pts.size - 1
                    val exactPos = cutProgress * totalSegs
                    val fullSegs = exactPos.toInt().coerceIn(0, totalSegs)
                    val frac = exactPos - fullSegs

                    val cutPath = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 0 until fullSegs) {
                            lineTo(pts[i + 1].x, pts[i + 1].y)
                        }
                    }
                    var headPt = pts.first()
                    if (fullSegs < totalSegs) {
                        val a = pts[fullSegs]
                        val b = pts[fullSegs + 1]
                        headPt = Offset(a.x + (b.x - a.x) * frac, a.y + (b.y - a.y) * frac)
                        cutPath.lineTo(headPt.x, headPt.y)
                    } else {
                        headPt = pts.last()
                    }

                    drawPath(
                        path = cutPath,
                        color = Color(0xFF10B981),
                        style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )

                    // Внутреннее отверстие детали
                    val holeR = (w * 0.16f) * cutProgress
                    if (holeR > 1f) {
                        drawCircle(
                            color = Color(0xFF38BDF8),
                            radius = holeR,
                            center = Offset(w * 0.5f, h * 0.52f),
                            style = Stroke(width = 3.5f)
                        )
                    }

                    // Точка врезки (Piercing) и лазерный луч сверху
                    drawCircle(color = Color(0xFFFF1744), radius = 5f, center = pts.first())
                    if (cutProgress < 0.99f) {
                        drawLine(
                            color = Color(0x8800E5FF),
                            start = Offset(headPt.x, 0f),
                            end = headPt,
                            strokeWidth = 3f
                        )
                        drawCircle(color = Color(0xFFFFEA00), radius = 7.5f, center = headPt)
                        drawCircle(color = Color.White, radius = 3.5f, center = headPt)
                    }
                }
            }

            Column(
                modifier = Modifier.alpha(titleAlpha),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "YVS TLN",
                    color = Color(0xFFF8FAFC),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 3.sp
                )
                Text(
                    text = "TRUMPF TruLaser 3030 • CAD/CAM Nester",
                    color = Color(0xFF38BDF8),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Версия $versionName • YV Code Logic Lab",
                    color = Color(0xFF94A3B8),
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .alpha(titleAlpha),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LinearProgressIndicator(
                    progress = { cutProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp),
                    color = Color(0xFF10B981),
                    trackColor = Color(0xFF1E293B)
                )
                Text(
                    text = "Загрузка технологических таблиц резки...",
                    color = Color(0xFF64748B),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

