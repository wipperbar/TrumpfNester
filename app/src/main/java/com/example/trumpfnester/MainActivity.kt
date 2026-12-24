package com.example.trumpfnester

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

// === БЛОК 1: ТОЧКА ВХОДА ПРИЛОЖЕНИЯ, ПРИЁМ ВНЕШНИХ ФАЙЛОВ И ВЕРСИЯ ===
class MainActivity : ComponentActivity() {
    var incomingUriState = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractIncomingUri(intent)?.let { incomingUriState.value = it }
        setContent {
            MaterialTheme {
                NesterScreen(
                    incomingUri = incomingUriState.value,
                    onConsumeIncomingUri = { incomingUriState.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIncomingUri(intent)?.let { incomingUriState.value = it }
    }

    private fun extractIncomingUri(intent: Intent?): Uri? {
        if (intent == null) return null
        if (intent.action == Intent.ACTION_VIEW) {
            return intent.data
        }
        if (intent.action == Intent.ACTION_SEND) {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
        }
        return null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NesterScreen(
    incomingUri: Uri? = null,
    onConsumeIncomingUri: () -> Unit = {}
) {
    val context = LocalContext.current
    val appVersionName = remember {
        try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var loadedLstFileName by remember { mutableStateOf<String?>(null) }
    var rawLstCodeText by remember { mutableStateOf("") }

    var showHelpMenu by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showLicenseDialog by remember { mutableStateOf(false) }


 
// === БЛОК 2: СОСТОЯНИЯ ПАРАМЕТРОВ ЛИСТА, ТЕХНОЛОГИИ И ХОЛСТА ===
    var selectedMetal by remember { mutableStateOf(MetalType.BLACK_STEEL) }
    var sheetW by remember { mutableStateOf("2500") }
    var sheetH by remember { mutableStateOf("1250") }
    var thickness by remember { mutableStateOf("2.0") }
    var thicknessMenuExpanded by remember { mutableStateOf(false) }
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
    var sheetMeasure by remember { mutableStateOf(false) }
    var autoLoadSheet by remember { mutableStateOf(true) }
    var loadType by remember { mutableStateOf(SheetLoadType.AUTO_FULL) }
    var autoRotateEconomy by remember { mutableStateOf(true) }
    var nestInScrapWindows by remember { mutableStateOf(true) }
    var markingMode by remember { mutableStateOf(MarkingMode.ENGRAVING) }
    var nestAlignment by remember { mutableStateOf(NestAlignment.BOTTOM_LEFT) }
    var nestOrientation by remember { mutableStateOf(NestOrientation.AUTO) }
    var alignMenuExpanded by remember { mutableStateOf(false) }
    var orientMenuExpanded by remember { mutableStateOf(false) }
    var gridStepMm by remember { mutableStateOf("500") }

    var libraryParts by remember { mutableStateOf<List<DxfPart>>(emptyList()) }
    var libraryQtyInputs by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var librarySpacingInputs by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }

    var activeNestParts by remember { mutableStateOf<List<DxfPart>>(emptyList()) }
    var placedParts by remember { mutableStateOf<List<PlacedPart>>(emptyList()) }
    var unplacedPartsCount by remember { mutableIntStateOf(0) }
    var isNestingRunning by remember { mutableStateOf(false) }
    var undoStack by remember { mutableStateOf<List<List<PlacedPart>>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<List<PlacedPart>>>(emptyList()) }

    var showPlacedList by remember { mutableStateOf(false) }
    var isFullScreenCanvas by remember { mutableStateOf(false) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var selectedIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var multiSelectTapMode by remember { mutableStateOf(false) }
    var boxSelectMode by remember { mutableStateOf(false) }
    var hatchTapMode by remember { mutableStateOf(false) }
    var contourEngraveMode by remember { mutableStateOf(false) }
    var showLeadIns by remember { mutableStateOf(false) }
    var showCutPath by remember { mutableStateOf(false) }

    var showSnapDistanceDialog by remember { mutableStateOf(false) }
    var showDeleteChoiceDialog by remember { mutableStateOf(false) }
    var deleteTargetPartIndex by remember { mutableIntStateOf(-1) }
    var generatedPartForDxf by remember { mutableStateOf<DxfPart?>(null) }
   
 // === БЛОК 3: ИСТОРИЯ ОТМЕНЫ ДЕЙСТВИЙ И ФОНОВЫЙ ЗАПУСК РАСКЛАДКИ ===
    fun applyPlacedPartsWithHistory(next: List<PlacedPart>) {
        if (next != placedParts) {
            undoStack = (undoStack + listOf(placedParts)).takeLast(30)
            redoStack = emptyList()
            placedParts = next
        }
    }

    fun undoAction() {
        if (undoStack.isNotEmpty()) {
            val prev = undoStack.last()
            redoStack = (redoStack + listOf(placedParts)).takeLast(30)
            undoStack = undoStack.dropLast(1)
            placedParts = prev
            selectedIndices = emptySet()
        }
    }

    fun redoAction() {
        if (redoStack.isNotEmpty()) {
            val next = redoStack.last()
            undoStack = (undoStack + listOf(placedParts)).takeLast(30)
            redoStack = redoStack.dropLast(1)
            placedParts = next
            selectedIndices = emptySet()
        }
    }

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
        nestInScrapWindows = nestInScrapWindows,
        markingMode = markingMode,
        nestAlignment = nestAlignment,
        nestOrientation = nestOrientation
    )

    val sW = parseNum(sheetW, 2500.0).toFloat().takeIf { it > 0f } ?: 2500f
    val sH = parseNum(sheetH, 1250.0).toFloat().takeIf { it > 0f } ?: 1250f
    val currentCfg = buildConfig()

    LaunchedEffect(
        sheetW, sheetH, edgeMargin, partSpacing, activeNestParts,
        autoRotateEconomy, nestInScrapWindows, nestAlignment, nestOrientation
    ) {
        selectedIndices = emptySet()
        if (activeNestParts.isNotEmpty()) {
            isNestingRunning = true
            val cfgSnap = buildConfig()
            val partsSnap = activeNestParts.toList()
            val res = withContext(Dispatchers.Default) {
                NesterEngine.nestWithStats(partsSnap, cfgSnap)
            }
            placedParts = res.placedParts
            unplacedPartsCount = res.unplacedCount
            undoStack = emptyList()
            redoStack = emptyList()
            isNestingRunning = false
        } else if (selectedTab == 0) {
            placedParts = emptyList()
            unplacedPartsCount = 0
            undoStack = emptyList()
            redoStack = emptyList()
        }
    }

    LaunchedEffect(currentCfg, placedParts) {
        rawLstCodeText = ""
    }
    // === БЛОК 4: ФАЙЛОВЫЕ ДИАЛОГИ ИМПОРТА И ПРИЁМ ФАЙЛОВ ИЗ СИСТЕМЫ (VIBER / TELEGRAM / ПРОВОДНИК) ===
    fun importExternalFileUri(uri: Uri, autoPlaceIfEmpty: Boolean = false) {
        var realName = "part_${libraryParts.size + 1}.dxf"
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameIdx != -1) realName = cursor.getString(nameIdx)
        }
        if (realName == "part_${libraryParts.size + 1}.dxf") {
            uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.contains('.') }?.let { realName = it }
        }

        val isLstFile = realName.lowercase().endsWith(".lst")
        context.contentResolver.openInputStream(uri)?.use { stream ->
            if (isLstFile) {
                val rawText = stream.bufferedReader().readText()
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
                    unplacedPartsCount = 0
                    undoStack = emptyList(); redoStack = emptyList()
                    loadedLstFileName = realName
                    rawLstCodeText = rawText
                    selectedIndices = emptySet()
                    zoomScale = 1f; panOffset = Offset.Zero
                    selectedTab = 1
                    Toast.makeText(context, "Открыт .LST: ${parsed.placedParts.count { !it.isGridCut }} дет.", Toast.LENGTH_SHORT).show()
                } else {
                    rawLstCodeText = rawText
                    selectedTab = 3
                    Toast.makeText(context, "Код .LST открыт во вкладке Код .LST", Toast.LENGTH_SHORT).show()
                }
            } else {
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
                    if (autoPlaceIfEmpty && activeNestParts.isEmpty() && placedParts.isEmpty()) {
                        activeNestParts = foundParts.map { it.copy(quantity = 1) }
                    }
                    selectedTab = 0
                    Toast.makeText(context, "Загружено ($realName): ${foundParts.size} дет.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Контуры в файле «$realName» не найдены", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            runCatching { importExternalFileUri(incomingUri, autoPlaceIfEmpty = true) }
                .onFailure { Toast.makeText(context, "Ошибка чтения файла", Toast.LENGTH_SHORT).show() }
            onConsumeIncomingUri()
        }
    }

    val cadPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { importExternalFileUri(it, autoPlaceIfEmpty = false) }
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
                    unplacedPartsCount = 0
                    undoStack = emptyList(); redoStack = emptyList()
                    loadedLstFileName = realName
                    rawLstCodeText = rawText
                    selectedIndices = emptySet()
                    zoomScale = 1f; panOffset = Offset.Zero
                    Toast.makeText(context, "Открыт .LST: ${parsed.placedParts.count { !it.isGridCut }} дет.", Toast.LENGTH_SHORT).show()
                } else {
                    rawLstCodeText = rawText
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
            var savedFileName = "TRUMPF3030.lst"
            context.contentResolver.query(it, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIdx != -1) savedFileName = cursor.getString(nameIdx)
            }
            val baseProgName = savedFileName.substringBeforeLast(".")
                .replace(Regex("[^A-Za-z0-9_]"), "_")
                .trim('_')
                .take(20)
                .ifEmpty { "TRUMPF3030" }

            val rawContent = if (selectedTab == 3 && rawLstCodeText.isNotBlank()) {
                rawLstCodeText
            } else {
                TrumpfLstGenerator.generateLst(baseProgName, currentCfg, activeNestParts, placedParts)
            }
            val finalLstContent = TrumpfLstGenerator.applySavedFileName(rawContent, savedFileName)
            context.contentResolver.openOutputStream(it)?.use { out -> out.write(finalLstContent.toByteArray()) }
            Toast.makeText(context, "Сохранено для станка: $baseProgName.lst", Toast.LENGTH_SHORT).show()
        }
    }


    // === БЛОК 5: ОПЕРАЦИИ С ДЕТАЛЯМИ (ЗЕРКАЛО, УМНОЕ ДУБЛИРОВАНИЕ, ПОРЯДОК РЕЗКИ, МАГНИТ) ===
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
        applyPlacedPartsWithHistory(placedParts.toMutableList().apply { this[idx] = finalPart })
    }

    fun movePartCutOrder(idx: Int, delta: Int) {
        val targetIdx = idx + delta
        if (idx !in placedParts.indices || targetIdx !in placedParts.indices) return
        val mut = placedParts.toMutableList()
        val item = mut.removeAt(idx)
        mut.add(targetIdx, item)
        applyPlacedPartsWithHistory(mut)
        selectedIndices = setOf(targetIdx)
    }

    fun duplicateSelectedParts() {
        val valid = selectedIndices.filter { it in placedParts.indices && !placedParts[it].isGridCut }
        if (valid.isEmpty()) return
        val sourceGroup = valid.map { placedParts[it] }
        val minGap = maxOf(currentCfg.partSpacing, 1.0)
        val freeShift = NesterEngine.findNearestFreeSpot(
            movingParts = sourceGroup,
            allParts = placedParts,
            movingIndices = emptySet(),
            config = currentCfg,
            minGapMm = minGap
        )
        if (freeShift == null) {
            Toast.makeText(context, "На листе нет свободного места для копии", Toast.LENGTH_SHORT).show()
            return
        }
        val startNewIdx = placedParts.size
        val copies = sourceGroup.map { p ->
            p.copy(x = p.x + freeShift.first, y = p.y + freeShift.second)
        }
        applyPlacedPartsWithHistory(placedParts + copies)
        selectedIndices = (startNewIdx until (startNewIdx + copies.size)).toSet()
        Toast.makeText(context, "Скопировано на свободное место: ${copies.size} дет.", Toast.LENGTH_SHORT).show()
    }

    fun snapSelectedGroupByDistance(distMm: Double, direction: String) {
        val valid = selectedIndices.filter { it in placedParts.indices }
        if (valid.isEmpty()) return
        val groupBounds = valid.map { getPartBoundsMm(placedParts[it]) }
        val gMinX = groupBounds.minOf { it[0] }; val gMinY = groupBounds.minOf { it[1] }
        val gMaxX = groupBounds.maxOf { it[2] }; val gMaxY = groupBounds.maxOf { it[3] }
        val others = placedParts.indices.filter { it !in valid && !placedParts[it].isGridCut }
            .map { getPartBoundsMm(placedParts[it]) }

        var dx = 0.0; var dy = 0.0
        when (direction) {
            "LEFT" -> {
                val obs = others.filter { it[1] < gMaxY && it[3] > gMinY && it[2] <= gMinX + 0.1 }
                dx = ((obs.maxOfOrNull { it[2] } ?: currentCfg.edgeMargin) + distMm) - gMinX
            }
            "RIGHT" -> {
                val obs = others.filter { it[1] < gMaxY && it[3] > gMinY && it[0] >= gMaxX - 0.1 }
                dx = ((obs.minOfOrNull { it[0] } ?: (sW - currentCfg.edgeMargin)) - distMm) - gMaxX
            }
            "DOWN" -> {
                val obs = others.filter { it[0] < gMaxX && it[2] > gMinX && it[1] >= gMaxY - 0.1 }
                dy = ((obs.minOfOrNull { it[1] } ?: (sH - currentCfg.edgeMargin)) - distMm) - gMaxY
            }
            "UP" -> {
                val obs = others.filter { it[0] < gMaxX && it[2] > gMinX && it[3] <= gMinY + 0.1 }
                dy = ((obs.maxOfOrNull { it[3] } ?: currentCfg.edgeMargin) + distMm) - gMinY
            }
        }
        val mut = placedParts.toMutableList()
        valid.forEach { i ->
            val p = mut[i]
            mut[i] = p.copy(x = (p.x + dx).coerceIn(0.0, sW.toDouble()), y = (p.y + dy).coerceIn(0.0, sH.toDouble()))
        }
        applyPlacedPartsWithHistory(mut)
    }

    // === БЛОК 6: ШАПКА ПРОГРАММЫ, МЕНЮ (?) В КРУГЕ И ПАРАМЕТРЫ МЕТАЛЛА ===
    if (selectedTab == 0 || selectedTab == 1) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState(), enabled = selectedIndices.isEmpty() && !boxSelectMode),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("YVS Trumpf Laser Nester", style = MaterialTheme.typography.titleLarge)
                    Text("TRUMPF TruLaser 3030 (3200 Вт)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(onClick = { undoAction() }, enabled = undoStack.isNotEmpty(), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("↶") }
                    FilledTonalButton(onClick = { redoAction() }, enabled = redoStack.isNotEmpty(), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("↷") }
                    Box {
                        OutlinedIconButton(
                            onClick = { showHelpMenu = true },
                            shape = CircleShape,
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Text("?", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        DropdownMenu(expanded = showHelpMenu, onDismissRequest = { showHelpMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Настройки") },
                                onClick = {
                                    showHelpMenu = false
                                    showTechSettings = !showTechSettings
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("О программе") },
                                onClick = {
                                    showHelpMenu = false
                                    showAboutDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Лицензия") },
                                onClick = {
                                    showHelpMenu = false
                                    showLicenseDialog = true
                                }
                            )
                        }
                    }
                }
            }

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

            ExposedDropdownMenuBox(
                expanded = thicknessMenuExpanded,
                onExpandedChange = { thicknessMenuExpanded = !thicknessMenuExpanded },
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = "$thickness мм",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Толщина металла") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = thicknessMenuExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth()
                )
                ExposedDropdownMenu(expanded = thicknessMenuExpanded, onDismissRequest = { thicknessMenuExpanded = false }) {
                    availableThicknesses.forEach { thickItem ->
                        DropdownMenuItem(
                            text = { Text("$thickItem мм") },
                            onClick = { thickness = thickItem; thicknessMenuExpanded = false }
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExposedDropdownMenuBox(
                    expanded = alignMenuExpanded,
                    onExpandedChange = { alignMenuExpanded = !alignMenuExpanded },
                    modifier = Modifier.weight(1f)
                ) {
                    OutlinedTextField(
                        value = nestAlignment.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Прижатие") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = alignMenuExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = alignMenuExpanded, onDismissRequest = { alignMenuExpanded = false }) {
                        NestAlignment.entries.forEach { al ->
                            DropdownMenuItem(
                                text = { Text(al.label) },
                                onClick = { nestAlignment = al; alignMenuExpanded = false }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = orientMenuExpanded,
                    onExpandedChange = { orientMenuExpanded = !orientMenuExpanded },
                    modifier = Modifier.weight(1f)
                ) {
                    OutlinedTextField(
                        value = nestOrientation.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Ориентация") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = orientMenuExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = orientMenuExpanded, onDismissRequest = { orientMenuExpanded = false }) {
                        NestOrientation.entries.forEach { or ->
                            DropdownMenuItem(
                                text = { Text(or.label) },
                                onClick = { nestOrientation = or; orientMenuExpanded = false }
                            )
                        }
                    }
                }
            }

            Text(
                text = String.format(Locale.US, "Технология: %s | Ширина реза: %.3f мм", currentCfg.getTrumpfTechTable(), currentCfg.getKerfWidthMm()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            // === БЛОК 7: НАСТРОЙКИ ТЕХНОЛОГИИ, ГАБАРИТЫ ЛИСТА И РАЗДЕЛЕНИЕ РЕШЁТКИ ===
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
                        Text("Режим жёлтых контуров и штриховки:", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MarkingMode.entries.forEach { mMode ->
                                FilterChip(
                                    selected = markingMode == mMode,
                                    onClick = { markingMode = mMode },
                                    label = { Text(mMode.label, maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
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
                        applyPlacedPartsWithHistory(NesterEngine.generateGridCuts(placedParts, currentCfg, step))
                        Toast.makeText(context, "Решётка разделена на части", Toast.LENGTH_SHORT).show()
                    },
                    enabled = placedParts.any { !it.isGridCut },
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.weight(1.1f)
                ) { Text("Разделить решётку", maxLines = 1) }

                if (placedParts.any { it.isGridCut }) {
                    TextButton(
                        onClick = { applyPlacedPartsWithHistory(placedParts.filter { !it.isGridCut }) },
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) { Text("Убрать резы") }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { cadPicker.launch("*/*") }, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.weight(1f)) {
                    Text("+ Чертёж (DXF/DWG/CDR)", maxLines = 1)
                }
                Button(onClick = { selectedTab = 2 }, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.weight(1f)) {
                    Text("+ Конструктор", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        activeNestParts = emptyList()
                        applyPlacedPartsWithHistory(emptyList())
                        unplacedPartsCount = 0
                        selectedIndices = emptySet()
                        loadedLstFileName = null; zoomScale = 1f; panOffset = Offset.Zero
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) { Text("Очистить лист", maxLines = 1) }
            }
            // === БЛОК 8: БИБЛИОТЕКА ДЕТАЛЕЙ И ВЫГРУЗКА .LST ===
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
                                                    newQ[ni] = libraryQtyInputs[oi] ?: "1"; newS[ni] = librarySpacingInputs[oi] ?: partSpacing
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
                                            onValueChange = { libraryQtyInputs = libraryQtyInputs + (idx to it) },
                                            label = { Text("Кол-во") },
                                            singleLine = true,
                                            modifier = Modifier.weight(0.9f)
                                        )
                                        OutlinedTextField(
                                            value = spcStr,
                                            onValueChange = { librarySpacingInputs = librarySpacingInputs + (idx to it) },
                                            label = { Text("Отступ (мм)") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Button(
                                            onClick = {
                                                val q = qtyStr.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                                if (spcStr.isNotBlank()) partSpacing = spcStr
                                                if (selectedTab == 1 && placedParts.isNotEmpty()) {
                                                    val res = NesterEngine.nestWithStats(listOf(libPart.copy(quantity = q)), buildConfig())
                                                    applyPlacedPartsWithHistory(placedParts + res.placedParts)
                                                    unplacedPartsCount += res.unplacedCount
                                                } else {
                                                    val existingIdx = activeNestParts.indexOfFirst { it.name == libPart.name }
                                                    activeNestParts = if (existingIdx != -1) {
                                                        activeNestParts.toMutableList().apply {
                                                            this[existingIdx] = this[existingIdx].copy(quantity = this[existingIdx].quantity + q)
                                                        }
                                                    } else activeNestParts + libPart.copy(quantity = q)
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
                enabled = placedParts.isNotEmpty() && !isNestingRunning,
                modifier = Modifier.fillMaxWidth()
            ) {
                val placedReal = placedParts.count { !it.isGridCut }
                Text(if (isNestingRunning) "Выполняется раскладка..." else "Выгрузить .LST ($placedReal дет. на листе)")
            }

      // === БЛОК 9: СЧЁТЧИК ВМЕСТИМОСТИ, ХОЛСТ РАСКРОЯ И КАРТОЧКА СТАТИСТИКИ ===
            val placedRealCount = placedParts.count { !it.isGridCut }
            if (placedRealCount > 0 || unplacedPartsCount > 0) {
                Text(
                    text = "Вместилось в лист: $placedRealCount дет. | Не вместилось: $unplacedPartsCount дет.",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (unplacedPartsCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }

            NestCanvasBox(
                modifier = Modifier.fillMaxWidth().height(290.dp),
                showExpandButton = true,
                sW = sW, sH = sH, currentCfg = currentCfg,
                placedParts = placedParts, onPlacedPartsChange = ::applyPlacedPartsWithHistory,
                selectedIndices = selectedIndices, onSelectedIndicesChange = { selectedIndices = it },
                multiSelectTapMode = multiSelectTapMode, onMultiSelectTapModeChange = { multiSelectTapMode = it },
                boxSelectMode = boxSelectMode, onBoxSelectModeChange = { boxSelectMode = it },
                hatchTapMode = hatchTapMode, onHatchTapModeChange = { hatchTapMode = it },
                contourEngraveMode = contourEngraveMode, onContourEngraveModeChange = { contourEngraveMode = it },
                showLeadIns = showLeadIns, onShowLeadInsChange = { showLeadIns = it },
                showCutPath = showCutPath, onShowCutPathChange = { showCutPath = it },
                zoomScale = zoomScale, onZoomScaleChange = { zoomScale = it },
                panOffset = panOffset, onPanOffsetChange = { panOffset = it },
                onOpenFullScreen = { isFullScreenCanvas = true },
                onOpenSnapDialog = { showSnapDistanceDialog = true },
                onDuplicateSelected = ::duplicateSelectedParts,
                onRequestDeletePart = { deleteTargetPartIndex = it; showDeleteChoiceDialog = true }
            )

            SelectedPartControls(
                placedParts = placedParts, selectedIndices = selectedIndices,
                onPlacedPartsChange = ::applyPlacedPartsWithHistory, onSelectedIndicesChange = { selectedIndices = it },
                onToggleMirror = ::toggleMirrorPart,
                onDuplicateSelected = ::duplicateSelectedParts,
                onMoveCutOrder = ::movePartCutOrder,
                onOpenSnapDialog = { showSnapDistanceDialog = true },
                onRequestDeletePart = { deleteTargetPartIndex = it; showDeleteChoiceDialog = true }
            )
            if (placedParts.isNotEmpty()) {
                OutlinedButton(onClick = { showPlacedList = !showPlacedList }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (showPlacedList) "▲ Скрыть список деталей на листе" else "▼ Детали на листе ($placedRealCount шт.)")
                }
                if (showPlacedList) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            placedParts.forEachIndexed { idx, p ->
                                if (!p.isGridCut) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = String.format(Locale.US, "#%d %s (X:%.0f, Y:%.0f, %.0f°)", idx + 1, p.part.name, p.x, p.y, p.rotationAngle),
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = { deleteTargetPartIndex = idx; showDeleteChoiceDialog = true },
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
                Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Расчет раскроя (${currentCfg.metalType.materialCode}, ${currentCfg.thickness} мм)", style = MaterialTheme.typography.titleSmall)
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
                            Text("~ $mins мин $secs сек", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    // === БЛОК 10: ДИАЛОГИ (О ПРОГРАММЕ, ЛИЦЕНЗИЯ, МАГНИТ И УДАЛЕНИЕ) ===
    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("О программе") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("YVS Trumpf Laser Nester (YVS TLN)", fontWeight = FontWeight.Bold)
                    Text("Версия программы: $appVersionName", style = MaterialTheme.typography.bodyMedium)
                    Text("Назначение: раскрой листового металла и генерация управляющих программ .LST для станков TRUMPF TruLaser 3030.", style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                    Text("Разработчик: YV Code Logic Lab", fontWeight = FontWeight.Medium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Контакты: ", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "wipperbar@gmail.com",
                            color = MaterialTheme.colorScheme.primary,
                            textDecoration = TextDecoration.Underline,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.clickable {
                                val mailIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:wipperbar@gmail.com"))
                                runCatching { context.startActivity(mailIntent) }
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text("Закрыть") }
            }
        )
    }

    if (showLicenseDialog) {
        AlertDialog(
            onDismissRequest = { showLicenseDialog = false },
            title = { Text("Лицензионное соглашение") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("YVS Trumpf Laser Nester (YVS TLN)", fontWeight = FontWeight.Bold)
                    Text("© YV Code Logic Lab. Все права защищены.", style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = "Программное обеспечение предоставляется для подготовки карт раскроя и управляющих программ лазерной резки. Перед запуском обработки на станке оператор обязан проверить технологические режимы, отступы и траектории врезки.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicenseDialog = false }) { Text("Принять") }
            }
        )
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
                    snapSelectedGroupByDistance(parseNum(distInput, 5.0).coerceAtLeast(0.0), snapDir)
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
            text = { Text("Деталь «${targetPart.part.name}» (на листе: $sameCount шт.). Выберите действие:") },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            applyPlacedPartsWithHistory(placedParts.toMutableList().apply { removeAt(deleteTargetPartIndex) })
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
                                applyPlacedPartsWithHistory(placedParts.filter { it.isGridCut || it.part.name != targetName })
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
    // === БЛОК 11: ПОЛНОЭКРАННЫЙ РЕЖИМ ХОЛСТА РАСКРОЯ ===
    fun closeFullScreenAndUnlockScroll() {
        zoomScale = 1f
        panOffset = Offset.Zero
        selectedIndices = emptySet()
        boxSelectMode = false
        multiSelectTapMode = false
        hatchTapMode = false
        contourEngraveMode = false
        isFullScreenCanvas = false
    }

    if (isFullScreenCanvas) {
        Dialog(onDismissRequest = { closeFullScreenAndUnlockScroll() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Раскрой (${placedParts.count { !it.isGridCut }} дет.)", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilledTonalButton(onClick = { undoAction() }, enabled = undoStack.isNotEmpty(), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("↶") }
                            FilledTonalButton(onClick = { redoAction() }, enabled = redoStack.isNotEmpty(), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("↷") }
                            Button(onClick = { closeFullScreenAndUnlockScroll() }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Свернуть", maxLines = 1) }
                        }
                    }
                    NestCanvasBox(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        showExpandButton = false,
                        sW = sW, sH = sH, currentCfg = currentCfg,
                        placedParts = placedParts, onPlacedPartsChange = ::applyPlacedPartsWithHistory,
                        selectedIndices = selectedIndices, onSelectedIndicesChange = { selectedIndices = it },
                        multiSelectTapMode = multiSelectTapMode, onMultiSelectTapModeChange = { multiSelectTapMode = it },
                        boxSelectMode = boxSelectMode, onBoxSelectModeChange = { boxSelectMode = it },
                        hatchTapMode = hatchTapMode, onHatchTapModeChange = { hatchTapMode = it },
                        contourEngraveMode = contourEngraveMode, onContourEngraveModeChange = { contourEngraveMode = it },
                        showLeadIns = showLeadIns, onShowLeadInsChange = { showLeadIns = it },
                        showCutPath = showCutPath, onShowCutPathChange = { showCutPath = it },
                        zoomScale = zoomScale, onZoomScaleChange = { zoomScale = it },
                        panOffset = panOffset, onPanOffsetChange = { panOffset = it },
                        onOpenFullScreen = {},
                        onOpenSnapDialog = { showSnapDistanceDialog = true },
                        onDuplicateSelected = ::duplicateSelectedParts,
                        onRequestDeletePart = { deleteTargetPartIndex = it; showDeleteChoiceDialog = true }
                    )
                    SelectedPartControls(
                        placedParts = placedParts, selectedIndices = selectedIndices,
                        onPlacedPartsChange = ::applyPlacedPartsWithHistory, onSelectedIndicesChange = { selectedIndices = it },
                        onToggleMirror = ::toggleMirrorPart,
                        onDuplicateSelected = ::duplicateSelectedParts,
                        onMoveCutOrder = ::movePartCutOrder,
                        onOpenSnapDialog = { showSnapDistanceDialog = true },
                        onRequestDeletePart = { deleteTargetPartIndex = it; showDeleteChoiceDialog = true }
                    )
                }
            }
        }
    }
    // === БЛОК 12: ВКЛАДКИ КОНСТРУКТОР И РЕДАКТОР КОДА .LST ===
    if (selectedTab == 2) {
        ShapeDesignerTab(
            selectedTab = selectedTab,
            onSelectTab = { selectedTab = it },
            onAddToLibrary = { shape ->
                val newIdx = libraryParts.size
                libraryParts = libraryParts + shape
                libraryQtyInputs = libraryQtyInputs + (newIdx to "1")
                librarySpacingInputs = librarySpacingInputs + (newIdx to partSpacing)
            },
            onExportDxf = { shape ->
                generatedPartForDxf = shape
                dxfExporter.launch("${shape.name}.dxf")
            }
        )
    }

    if (selectedTab == 3) {
        LstCodeEditorTab(
            selectedTab = selectedTab,
            onSelectTab = { selectedTab = it },
            rawLstCodeText = rawLstCodeText,
            onRawLstCodeChange = { rawLstCodeText = it },
            currentCfg = currentCfg,
            activeNestParts = activeNestParts,
            placedParts = placedParts,
            loadedLstFileName = loadedLstFileName,
            onApplyParsedLst = { parsed ->
                selectedMetal = parsed.metalType
                sheetW = String.format(Locale.US, "%.0f", parsed.sheetWidth)
                sheetH = String.format(Locale.US, "%.0f", parsed.sheetHeight)
                thickness = String.format(Locale.US, "%.1f", parsed.thickness)
                activeNestParts = emptyList()
                applyPlacedPartsWithHistory(parsed.placedParts)
            },
            onRequestSaveLst = { suggestedName -> lstSaver.launch(suggestedName) }
        )
    }
}



