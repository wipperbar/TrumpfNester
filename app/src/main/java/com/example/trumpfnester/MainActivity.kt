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
