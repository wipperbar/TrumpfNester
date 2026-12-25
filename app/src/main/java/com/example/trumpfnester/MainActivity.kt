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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

// === БЛОК 1: ТОЧКА ВХОДА, ТЁМНАЯ ПРОМЫШЛЕННАЯ ТЕМА CAD/CAM И СТАРТОВАЯ ЗАСТАВКА ===
private val IndustrialDarkColors = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF090D16),
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF10B981),
    onSecondary = Color(0xFF090D16),
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = Color(0xFFF1F5F9),
    tertiary = Color(0xFFF59E0B),
    tertiaryContainer = Color(0xFF1E293B),
    onTertiaryContainer = Color(0xFFFEF3C7),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = Color(0xFF475569),
    error = Color(0xFFEF4444),
    onError = Color.White
)

private val STEEL_THICKNESSES = listOf(0.8, 1.0, 1.2, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 8.0, 10.0, 12.0, 15.0, 16.0, 20.0)
private val STAINLESS_THICKNESSES = listOf(0.8, 1.0, 1.2, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 8.0, 10.0, 12.0)

class MainActivity : ComponentActivity() {
    var incomingUriState = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractIncomingUri(intent)?.let { incomingUriState.value = it }
        setContent {
            MaterialTheme(colorScheme = IndustrialDarkColors) {
                var showSplash by remember { mutableStateOf(true) }
                val versionName = remember {
                    try {
                        @Suppress("DEPRECATION")
                        packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"
                    } catch (_: Exception) {
                        "1.0"
                    }
                }
                if (showSplash) {
                    LaserSplashScreen(
                        versionName = versionName,
                        onFinished = { showSplash = false }
                    )
                } else {
                    NesterScreen(
                        incomingUri = incomingUriState.value,
                        onConsumeIncomingUri = { incomingUriState.value = null }
                    )
                }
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
        if (intent.action == Intent.ACTION_VIEW) return intent.data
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
// === БЛОК 2: СОСТОЯНИЕ ЭКРАНА И ВСЕ ТЕХНОЛОГИЧЕСКИЕ ПАРАМЕТРЫ TRUMPF ===
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NesterScreen(
    incomingUri: Uri? = null,
    onConsumeIncomingUri: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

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

    var libraryParts by remember { mutableStateOf<List<DxfPart>>(emptyList()) }
    var libraryQtyInputs by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var librarySpacingInputs by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var activeNestParts by remember { mutableStateOf<List<DxfPart>>(emptyList()) }
    var pendingAddParts by remember { mutableStateOf<List<DxfPart>>(emptyList()) }

    var sheetW by remember { mutableStateOf("2500") }
    var sheetH by remember { mutableStateOf("1250") }
    var selectedThickness by remember { mutableDoubleStateOf(2.0) }
    var partSpacing by remember { mutableStateOf("5.0") }
    var edgeMargin by remember { mutableStateOf("10.0") }
    var selectedMetal by remember { mutableStateOf(MetalType.BLACK_STEEL) }

    var selectedAlignment by remember { mutableStateOf(NestAlignment.BOTTOM_LEFT) }
    var selectedOrientation by remember { mutableStateOf(NestOrientation.AUTO) }
    var autoRotateForEconomy by remember { mutableStateOf(true) }
    var nestInScrapWindows by remember { mutableStateOf(true) }

    var outerLeadIn by remember { mutableStateOf("3.0") }
    var holeLeadIn by remember { mutableStateOf("2.0") }
    var arcLeadIn by remember { mutableStateOf(false) }
    var kerfCorrection by remember { mutableStateOf(false) }
    var filmEvaporation by remember { mutableStateOf(false) }
    var sprintLineCut by remember { mutableStateOf(false) }
    var selectedPierceMode by remember { mutableStateOf(PierceMode.NORMAL) }
    var selectedTransitionMode by remember { mutableStateOf(TransitionMode.LIFT_HEAD) }
    var posLevelInput by remember { mutableStateOf("40.0") }
    var useMicrojoints by remember { mutableStateOf(true) }
    var microjointWidthInput by remember { mutableStateOf("0.40") }
    var selectedMicrojointPlacement by remember { mutableStateOf(MicrojointPlacement.END_OF_CUT) }
    var prePierceAll by remember { mutableStateOf(true) }
    var autoLoadSheet by remember { mutableStateOf(true) }
    var sheetMeasure by remember { mutableStateOf(false) }
    var selectedLoadType by remember { mutableStateOf(SheetLoadType.AUTO_FULL) }
    var selectedMarkingMode by remember { mutableStateOf(MarkingMode.ENGRAVING) }

    var isNesting by remember { mutableStateOf(false) }
    var placedParts by remember { mutableStateOf<List<PlacedPart>>(emptyList()) }
    var unplacedPartsCount by remember { mutableIntStateOf(0) }
    var cachedStats by remember { mutableStateOf(NestingStats(0.0, 0.0, 0.0, 0.0, 0.0, 0, 0.0)) }

    var undoStack by remember { mutableStateOf<List<List<PlacedPart>>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<List<PlacedPart>>>(emptyList()) }

    var selectedIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var multiSelectTapMode by remember { mutableStateOf(false) }
    var boxSelectMode by remember { mutableStateOf(false) }
    var hatchTapMode by remember { mutableStateOf(false) }
    var contourEngraveMode by remember { mutableStateOf(false) }
    var movePartsMode by remember { mutableStateOf(false) }
    var showLeadIns by remember { mutableStateOf(false) }
    var showCutPath by remember { mutableStateOf(false) }
    var showMicrojointsOverlay by remember { mutableStateOf(false) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var isFullScreenCanvas by remember { mutableStateOf(false) }

    var showSnapDistanceDialog by remember { mutableStateOf(false) }
    var snapDistanceInput by remember { mutableStateOf("5.0") }

    var showDeleteChoiceDialog by remember { mutableStateOf(false) }
    var deleteTargetPartIndex by remember { mutableIntStateOf(-1) }
    var generatedPartForDxf by remember { mutableStateOf<DxfPart?>(null) }

    // === БЛОК 3: КОНФИГУРАЦИЯ СТАНКА, ПОЛНАЯ И ДОПОЛНИТЕЛЬНАЯ РАСКЛАДКА БЕЗ СБРОСА РУЧНОЙ ===
    val sW = (sheetW.toDoubleOrNull() ?: 2500.0).toFloat()
    val sH = (sheetH.toDoubleOrNull() ?: 1250.0).toFloat()

    val currentCfg = remember(
        sheetW, sheetH, selectedThickness, partSpacing, edgeMargin,
        selectedMetal, selectedAlignment, selectedOrientation, autoRotateForEconomy, nestInScrapWindows,
        outerLeadIn, holeLeadIn, arcLeadIn, kerfCorrection, filmEvaporation, sprintLineCut,
        selectedPierceMode, selectedTransitionMode, posLevelInput, useMicrojoints, microjointWidthInput,
        selectedMicrojointPlacement, prePierceAll, autoLoadSheet, sheetMeasure, selectedLoadType, selectedMarkingMode
    ) {
        SheetConfig(
            sheetWidth = sheetW.toDoubleOrNull() ?: 2500.0,
            sheetHeight = sheetH.toDoubleOrNull() ?: 1250.0,
            thickness = selectedThickness,
            metalType = selectedMetal,
            edgeMargin = edgeMargin.toDoubleOrNull() ?: 10.0,
            partSpacing = partSpacing.toDoubleOrNull() ?: 5.0,
            kerfCorrection = kerfCorrection,
            filmEvaporation = filmEvaporation,
            pierceMode = selectedPierceMode,
            sprintLineCut = sprintLineCut,
            outerLeadInLength = outerLeadIn.toDoubleOrNull() ?: 3.0,
            holeLeadInLength = holeLeadIn.toDoubleOrNull() ?: 2.0,
            arcLeadIn = arcLeadIn,
            transitionMode = selectedTransitionMode,
            posLevel = posLevelInput.toDoubleOrNull() ?: 40.0,
            useMicrojoints = useMicrojoints,
            microjointWidthMm = microjointWidthInput.replace(',', '.').toDoubleOrNull()?.coerceIn(0.1, 5.0) ?: 0.40,
            microjointPlacement = selectedMicrojointPlacement,
            prePierceAll = prePierceAll,
            sheetMeasure = sheetMeasure,
            autoLoadSheet = autoLoadSheet,
            loadType = selectedLoadType,
            autoRotateForEconomy = autoRotateForEconomy,
            nestInScrapWindows = nestInScrapWindows,
            markingMode = selectedMarkingMode,
            nestAlignment = selectedAlignment,
            nestOrientation = selectedOrientation
        )
    }

    LaunchedEffect(activeNestParts, currentCfg) {
        if (activeNestParts.isEmpty()) {
            isNesting = false
            return@LaunchedEffect
        }
        isNesting = true
        val res = withContext(Dispatchers.Default) {
            NesterEngine.nestWithStats(activeNestParts, currentCfg)
        }
        placedParts = res.placedParts
        unplacedPartsCount = res.unplacedCount
        undoStack = emptyList()
        redoStack = emptyList()
        selectedIndices = emptySet()
        zoomScale = 1f
        panOffset = Offset.Zero
        isNesting = false
    }

    // Добавление новой детали на свободное место БЕЗ сброса ручной расстановки
    LaunchedEffect(pendingAddParts) {
        if (pendingAddParts.isEmpty()) return@LaunchedEffect
        isNesting = true
        val toAdd = pendingAddParts
        pendingAddParts = emptyList()
        val snapshot = placedParts
        val res = withContext(Dispatchers.Default) {
            NesterEngine.nestAdditionalParts(snapshot, toAdd, currentCfg)
        }
        if (res.placedParts != snapshot) {
            undoStack = (undoStack + listOf(snapshot)).takeLast(30)
            redoStack = emptyList()
            placedParts = res.placedParts
        }
        unplacedPartsCount = res.unplacedCount
        isNesting = false
    }

    LaunchedEffect(placedParts, currentCfg) {
        if (placedParts.isEmpty()) {
            cachedStats = NestingStats(0.0, 0.0, 0.0, 0.0, 0.0, 0, 0.0)
        } else {
            cachedStats = withContext(Dispatchers.Default) {
                CuttingCalculator.calculate(currentCfg, placedParts)
            }
        }
    }

    fun applyPlacedPartsWithHistory(newList: List<PlacedPart>) {
        if (newList != placedParts) {
            undoStack = (undoStack + listOf(placedParts)).takeLast(30)
            redoStack = emptyList()
            placedParts = newList
        }
    }

    fun undoAction() {
        if (undoStack.isNotEmpty()) {
            val prev = undoStack.last()
            redoStack = redoStack + listOf(placedParts)
            undoStack = undoStack.dropLast(1)
            placedParts = prev
            selectedIndices = emptySet()
        }
    }

    fun redoAction() {
        if (redoStack.isNotEmpty()) {
            val next = redoStack.last()
            undoStack = undoStack + listOf(placedParts)
            redoStack = redoStack.dropLast(1)
            placedParts = next
            selectedIndices = emptySet()
        }
    }


    // === БЛОК 4: ФАЙЛОВЫЕ ДИАЛОГИ ИМПОРТА И ПРИЁМ ФАЙЛОВ ИЗ СИСТЕМЫ ===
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
                    selectedThickness = parsed.thickness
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
                    val hint = if (realName.lowercase().endsWith(".cdr") || realName.lowercase().endsWith(".dwg")) {
                        "Файл «$realName» использует закрытое сжатие — пересохраните в DXF или SVG"
                    } else {
                        "Контуры в файле «$realName» не найдены"
                    }
                    Toast.makeText(context, hint, Toast.LENGTH_LONG).show()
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
                    selectedThickness = parsed.thickness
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
    // === БЛОК 5: ОПЕРАЦИИ С ДЕТАЛЯМИ (ЗЕРКАЛО, ПОРЯДОК РЕЗКИ, УМНАЯ КОПИЯ, БЕЗОПАСНЫЙ МАГНИТ) ===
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
        val movingGroup = valid.map { placedParts[it] }
        val (dx, dy) = NesterEngine.computeSafeSnapShift(
            movingParts = movingGroup,
            allParts = placedParts,
            movingIndices = valid.toSet(),
            config = currentCfg,
            direction = direction,
            targetGapMm = distMm
        )
        if (abs(dx) < 0.05 && abs(dy) < 0.05) {
            Toast.makeText(context, "В эту сторону сдвиг невозможен (упор в контур или край)", Toast.LENGTH_SHORT).show()
            return
        }
        val mut = placedParts.toMutableList()
        valid.forEach { i ->
            val p = mut[i]
            mut[i] = p.copy(x = (p.x + dx).coerceIn(0.0, sW.toDouble()), y = (p.y + dy).coerceIn(0.0, sH.toDouble()))
        }
        applyPlacedPartsWithHistory(mut)
    }

    // === БЛОК 6: ВЫДВИЖНАЯ ПРАВАЯ ШТОРКА НАСТРОЕК (🔧) ===
    val availableThicknesses = if (selectedMetal == MetalType.BLACK_STEEL) STEEL_THICKNESSES else STAINLESS_THICKNESSES

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = drawerState.isOpen,
            drawerContent = {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    ModalDrawerSheet(
                        modifier = Modifier.fillMaxWidth(0.88f),
                        drawerContainerColor = Color(0xFF111827)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .padding(12.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("🔧 Настройки станка TRUMPF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFF38BDF8))
                                TextButton(onClick = { scope.launch { drawerState.close() } }) { Text("Закрыть ✕") }
                            }

                            Text("1. Лист, материал и толщина", style = MaterialTheme.typography.labelLarge, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("2500" to "1250", "3000" to "1500", "2000" to "1000").forEach { (pw, ph) ->
                                    OutlinedButton(
                                        onClick = { sheetW = pw; sheetH = ph },
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) { Text("${pw}×${ph}", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(value = sheetW, onValueChange = { sheetW = it }, label = { Text("Длина X") }, modifier = Modifier.weight(1f), singleLine = true)
                                OutlinedTextField(value = sheetH, onValueChange = { sheetH = it }, label = { Text("Ширина Y") }, modifier = Modifier.weight(1f), singleLine = true)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(value = partSpacing, onValueChange = { partSpacing = it }, label = { Text("Между дет. мм") }, modifier = Modifier.weight(1f), singleLine = true)
                                OutlinedTextField(value = edgeMargin, onValueChange = { edgeMargin = it }, label = { Text("Отступ края мм") }, modifier = Modifier.weight(1f), singleLine = true)
                            }

                            var metalExp by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { metalExp = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Материал: ${selectedMetal.displayName}", maxLines = 1)
                                }
                                DropdownMenu(expanded = metalExp, onDismissRequest = { metalExp = false }) {
                                    MetalType.entries.forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text("${m.displayName} (DIN ${m.isoGroup})") },
                                            onClick = {
                                                selectedMetal = m
                                                val maxT = if (m == MetalType.STAINLESS) 12.0 else 20.0
                                                if (selectedThickness > maxT) selectedThickness = maxT
                                                metalExp = false
                                            }
                                        )
                                    }
                                }
                            }

                            var thickExp by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { thickExp = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text(String.format(Locale.US, "Толщина листа: %.1f мм (%s)", selectedThickness, currentCfg.getTrumpfTechTable()), maxLines = 1, style = MaterialTheme.typography.labelSmall)
                                }
                                DropdownMenu(expanded = thickExp, onDismissRequest = { thickExp = false }) {
                                    availableThicknesses.forEach { tVal ->
                                        DropdownMenuItem(
                                            text = { Text(String.format(Locale.US, "%.1f мм", tVal)) },
                                            onClick = { selectedThickness = tVal; thickExp = false }
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = Color(0xFF1E293B))
                            Text("2. Укладка на лист", style = MaterialTheme.typography.labelLarge, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                            var alignExp by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { alignExp = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Прижатие: ${selectedAlignment.label}", maxLines = 1)
                                }
                                DropdownMenu(expanded = alignExp, onDismissRequest = { alignExp = false }) {
                                    NestAlignment.entries.forEach { al ->
                                        DropdownMenuItem(text = { Text(al.label) }, onClick = { selectedAlignment = al; alignExp = false })
                                    }
                                }
                            }
                            var orientExp by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { orientExp = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Ориентация: ${selectedOrientation.label}", maxLines = 1)
                                }
                                DropdownMenu(expanded = orientExp, onDismissRequest = { orientExp = false }) {
                                    NestOrientation.entries.forEach { or ->
                                        DropdownMenuItem(text = { Text(or.label) }, onClick = { selectedOrientation = or; orientExp = false })
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(selected = autoRotateForEconomy, onClick = { autoRotateForEconomy = !autoRotateForEconomy }, label = { Text("Авто (экономия)", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.weight(1f))
                                FilterChip(selected = nestInScrapWindows, onClick = { nestInScrapWindows = !nestInScrapWindows }, label = { Text("В карманы и окна", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.weight(1f))
                            }
                            HorizontalDivider(color = Color(0xFF1E293B))
                            Text("3. Лазер, пробивка и врезка", style = MaterialTheme.typography.labelLarge, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                            var pierceExp by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { pierceExp = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Пробивка: ${selectedPierceMode.label}", maxLines = 1)
                                }
                                DropdownMenu(expanded = pierceExp, onDismissRequest = { pierceExp = false }) {
                                    PierceMode.entries.forEach { pm ->
                                        DropdownMenuItem(text = { Text(pm.label) }, onClick = { selectedPierceMode = pm; pierceExp = false })
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(value = outerLeadIn, onValueChange = { outerLeadIn = it }, label = { Text("Врез нар. мм") }, modifier = Modifier.weight(1f), singleLine = true)
                                OutlinedTextField(value = holeLeadIn, onValueChange = { holeLeadIn = it }, label = { Text("Врез отв. мм") }, modifier = Modifier.weight(1f), singleLine = true)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(selected = arcLeadIn, onClick = { arcLeadIn = !arcLeadIn }, label = { Text("Врез по дуге", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.weight(1f))
                                FilterChip(selected = sprintLineCut, onClick = { sprintLineCut = !sprintLineCut }, label = { Text("SprintLine", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(selected = kerfCorrection, onClick = { kerfCorrection = !kerfCorrection }, label = { Text("Корр. реза (Kerf)", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.weight(1f))
                                FilterChip(selected = filmEvaporation, onClick = { filmEvaporation = !filmEvaporation }, label = { Text("Испар. плёнки", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.weight(1f))
                            }

                            HorizontalDivider(color = Color(0xFF1E293B))
                            Text("4. Перемычки, переходы и станок", style = MaterialTheme.typography.labelLarge, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(selected = useMicrojoints, onClick = { useMicrojoints = !useMicrojoints }, label = { Text("Микроперемычки", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = microjointWidthInput, onValueChange = { microjointWidthInput = it }, label = { Text("Перемычка мм") }, modifier = Modifier.weight(1f), singleLine = true)
                            }
                            var mjPlaceExp by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { mjPlaceExp = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Место перемычки: ${selectedMicrojointPlacement.label}", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                                }
                                DropdownMenu(expanded = mjPlaceExp, onDismissRequest = { mjPlaceExp = false }) {
                                    MicrojointPlacement.entries.forEach { mp ->
                                        DropdownMenuItem(text = { Text(mp.label) }, onClick = { selectedMicrojointPlacement = mp; mjPlaceExp = false })
                                    }
                                }
                            }

                            var transExp by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { transExp = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Переход: ${selectedTransitionMode.label}", maxLines = 1)
                                }
                                DropdownMenu(expanded = transExp, onDismissRequest = { transExp = false }) {
                                    TransitionMode.entries.forEach { tm ->
                                        DropdownMenuItem(text = { Text(tm.label) }, onClick = { selectedTransitionMode = tm; transExp = false })
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(value = posLevelInput, onValueChange = { posLevelInput = it }, label = { Text("Высота Z мм") }, modifier = Modifier.weight(1f), singleLine = true)
                                FilterChip(selected = prePierceAll, onClick = { prePierceAll = !prePierceAll }, label = { Text("Предпробивка", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(selected = sheetMeasure, onClick = { sheetMeasure = !sheetMeasure }, label = { Text("Обмер листа", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.weight(1f))
                                FilterChip(selected = autoLoadSheet, onClick = { autoLoadSheet = !autoLoadSheet }, label = { Text("Автозагрузка", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.weight(1f))
                            }
                            var loadExp by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { loadExp = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Тип загрузки: ${selectedLoadType.label}", maxLines = 1)
                                }
                                DropdownMenu(expanded = loadExp, onDismissRequest = { loadExp = false }) {
                                    SheetLoadType.entries.forEach { lt ->
                                        DropdownMenuItem(text = { Text(lt.label) }, onClick = { selectedLoadType = lt; loadExp = false })
                                    }
                                }
                            }
                            var markExp by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { markExp = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Маркировка: ${selectedMarkingMode.label}", maxLines = 1)
                                }
                                DropdownMenu(expanded = markExp, onDismissRequest = { markExp = false }) {
                                    MarkingMode.entries.forEach { mm ->
                                        DropdownMenuItem(text = { Text(mm.label) }, onClick = { selectedMarkingMode = mm; markExp = false })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {

                // === БЛОК 7: ШАПКА СТАНКА (🔧 И МЕНЮ ☰) И НИЖНЯЯ НАВИГАЦИЯ ===
                val scrollState = rememberScrollState()
                val scrollEnabled = zoomScale <= 1.05f && selectedIndices.isEmpty() && !boxSelectMode && !hatchTapMode && !contourEngraveMode

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        Surface(color = Color(0xFF111827), shadowElevation = 4.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Surface(color = Color(0xFF38BDF8), shape = RoundedCornerShape(6.dp)) {
                                            Text(
                                                text = "YVS TLN",
                                                color = Color(0xFF090D16),
                                                fontWeight = FontWeight.ExtraBold,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = "TruLaser 3030",
                                            color = Color(0xFFF8FAFC),
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                    }
                                    Text(
                                        text = String.format(Locale.US, "%s • %.1f мм • %s×%s", selectedMetal.isoGroup, selectedThickness, sheetW, sheetH),
                                        color = Color(0xFF38BDF8),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (selectedTab <= 1) {
                                        FilledTonalButton(
                                            onClick = { undoAction() },
                                            enabled = undoStack.isNotEmpty(),
                                            contentPadding = PaddingValues(horizontal = 8.dp),
                                            modifier = Modifier.height(34.dp)
                                        ) { Text("↶") }
                                        FilledTonalButton(
                                            onClick = { redoAction() },
                                            enabled = redoStack.isNotEmpty(),
                                            contentPadding = PaddingValues(horizontal = 8.dp),
                                            modifier = Modifier.height(34.dp)
                                        ) { Text("↷") }
                                    }

                                    OutlinedButton(
                                        onClick = { scope.launch { drawerState.open() } },
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, Color(0xFF10B981)),
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Text("🔧", style = MaterialTheme.typography.labelMedium)
                                    }

                                    Box {
                                        OutlinedButton(
                                            onClick = { showHelpMenu = true },
                                            shape = CircleShape,
                                            border = BorderStroke(1.dp, Color(0xFF38BDF8)),
                                            contentPadding = PaddingValues(0.dp),
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Text("☰", fontWeight = FontWeight.Bold, color = Color(0xFF38BDF8), style = MaterialTheme.typography.labelLarge)
                                        }
                                        DropdownMenu(expanded = showHelpMenu, onDismissRequest = { showHelpMenu = false }) {
                                            DropdownMenuItem(
                                                text = { Text("О программе") },
                                                onClick = { showHelpMenu = false; showAboutDialog = true }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Лицензия") },
                                                onClick = { showHelpMenu = false; showLicenseDialog = true }
                                            )
                                            HorizontalDivider(color = Color(0xFF334155))
                                            DropdownMenuItem(
                                                text = { Text("Выйти из программы", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold) },
                                                onClick = {
                                                    showHelpMenu = false
                                                    (context as? ComponentActivity)?.finishAndRemoveTask()
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },

                    bottomBar = {
                        NavigationBar(
                            containerColor = Color(0xFF111827),
                            tonalElevation = 8.dp
                        ) {
                            val tabs = listOf("Раскрой", "Редактор", "Конструктор", "Код .LST")
                            val badges = listOf("CAD", "LST", "2D", "NC")
                            tabs.forEachIndexed { idx, label ->
                                NavigationBarItem(
                                    selected = selectedTab == idx,
                                    onClick = { selectedTab = idx },
                                    icon = {
                                        Text(
                                            text = badges[idx],
                                            fontWeight = FontWeight.ExtraBold,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    label = { Text(label, maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = Color(0xFF090D16),
                                        selectedTextColor = Color(0xFF38BDF8),
                                        indicatorColor = Color(0xFF38BDF8),
                                        unselectedIconColor = Color(0xFF94A3B8),
                                        unselectedTextColor = Color(0xFF94A3B8)
                                    )
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    if (selectedTab == 2) {
                        Box(modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 10.dp, vertical = 6.dp)) {
                            ShapeDesignerTab(
                                selectedTab = selectedTab,
                                onSelectTab = { selectedTab = it },
                                onAddToLibrary = { shape ->
                                    val newIdx = libraryParts.size
                                    libraryParts = libraryParts + shape
                                    libraryQtyInputs = libraryQtyInputs + (newIdx to "1")
                                    librarySpacingInputs = librarySpacingInputs + (newIdx to partSpacing)
                                    selectedTab = 0
                                    Toast.makeText(context, "Деталь ${shape.name} добавлена в библиотеку", Toast.LENGTH_SHORT).show()
                                },
                                onExportDxf = { shape ->
                                    generatedPartForDxf = shape
                                    dxfExporter.launch("${shape.name}.dxf")
                                }
                            )
                        }
                    } else if (selectedTab == 3) {
                        Box(modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 10.dp, vertical = 6.dp)) {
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
                                    selectedThickness = parsed.thickness
                                    activeNestParts = emptyList()
                                    applyPlacedPartsWithHistory(parsed.placedParts)
                                    selectedTab = 1
                                },
                                onRequestSaveLst = { suggestedName -> lstSaver.launch(suggestedName) }
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .verticalScroll(scrollState, enabled = scrollEnabled),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // === БЛОК 8: ИМПОРТ ЧЕРТЕЖЕЙ, ПЛАШКА РЕЖИМА И БИБЛИОТЕКА ДЕТАЛЕЙ С ПРЕВЬЮ ===
                            if (selectedTab == 0) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { cadPicker.launch("*/*") },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8), contentColor = Color(0xFF090D16))
                                    ) {
                                        Text("+ DXF / DWG / CDR / SVG", maxLines = 1, fontWeight = FontWeight.Bold)
                                    }
                                    if (placedParts.isNotEmpty() || activeNestParts.isNotEmpty()) {
                                        OutlinedButton(
                                            onClick = {
                                                activeNestParts = emptyList()
                                                applyPlacedPartsWithHistory(emptyList())
                                                selectedIndices = emptySet()
                                            },
                                            border = BorderStroke(1.dp, Color(0xFF475569))
                                        ) { Text("Очистить лист", maxLines = 1) }
                                    }
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { lstOpener.launch("*/*") },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8), contentColor = Color(0xFF090D16))
                                    ) {
                                        Text("Открыть программу .LST", maxLines = 1, fontWeight = FontWeight.Bold)
                                    }
                                    if (placedParts.isNotEmpty()) {
                                        OutlinedButton(
                                            onClick = {
                                                placedParts = emptyList()
                                                activeNestParts = emptyList()
                                                selectedIndices = emptySet()
                                                loadedLstFileName = null
                                                undoStack = emptyList(); redoStack = emptyList()
                                            },
                                            border = BorderStroke(1.dp, Color(0xFF475569))
                                        ) { Text("Очистить лист", maxLines = 1) }
                                    }
                                }
                                loadedLstFileName?.let { fname ->
                                    Text("Активный .LST: $fname", style = MaterialTheme.typography.labelSmall, color = Color(0xFF10B981))
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { scope.launch { drawerState.open() } },
                                color = Color(0xFF162032),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, Color(0xFF334155))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${selectedMetal.displayName} • ${currentCfg.getTrumpfTechTable()} • Зазор ${partSpacing} мм",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFCBD5E1),
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "Настройки 🔧",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF10B981)
                                    )
                                }
                            }
                            if (selectedTab == 0 && libraryParts.isNotEmpty()) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    border = BorderStroke(1.dp, Color(0xFF334155)),
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFF162032))
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Библиотека (${libraryParts.size})",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            OutlinedButton(
                                                onClick = {
                                                    libraryParts = emptyList()
                                                    libraryQtyInputs = emptyMap()
                                                    librarySpacingInputs = emptyMap()
                                                    activeNestParts = emptyList()
                                                    placedParts = emptyList()
                                                    selectedIndices = emptySet()
                                                    undoStack = emptyList(); redoStack = emptyList()
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                                            ) {
                                                Text("Очистить все", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                            }
                                            Button(
                                                onClick = {
                                                    val list = libraryParts.mapIndexedNotNull { idx, p ->
                                                        val q = libraryQtyInputs[idx]?.toIntOrNull() ?: 0
                                                        if (q > 0) p.copy(quantity = q) else null
                                                    }
                                                    activeNestParts = list
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981), contentColor = Color(0xFF090D16))
                                            ) { Text("Разложить все", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall) }
                                        }

                                        libraryParts.forEachIndexed { idx, part ->
                                            val qVal = libraryQtyInputs[idx] ?: "1"
                                            val holesCount = part.contours.count { it.isHole }
                                            Surface(
                                                color = Color(0xFF0F172A),
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(1.dp, Color(0xFF1E293B))
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    PartPreviewThumbnail(part = part, modifier = Modifier.size(56.dp))

                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(part.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium, color = Color(0xFFF8FAFC), maxLines = 1)
                                                        Text(
                                                            text = String.format(Locale.US, "%.1f × %.1f мм\nОтв.: %d", part.width, part.height, holesCount),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color(0xFF94A3B8)
                                                        )
                                                    }
                                                    OutlinedTextField(
                                                        value = qVal,
                                                        onValueChange = { libraryQtyInputs = libraryQtyInputs + (idx to it) },
                                                        label = { Text("Шт.") },
                                                        singleLine = true,
                                                        modifier = Modifier.width(68.dp)
                                                    )
                                                    FilledTonalButton(
                                                        onClick = {
                                                            val q = qVal.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                                            val existing = activeNestParts.filter { it.name != part.name }
                                                            activeNestParts = existing + part.copy(quantity = q)
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 8.dp)
                                                    ) { Text("На лист", style = MaterialTheme.typography.labelSmall) }
                                                    IconButton(
                                                        onClick = {
                                                            val updatedLib = libraryParts.filterIndexed { i, _ -> i != idx }
                                                            libraryParts = updatedLib
                                                            activeNestParts = activeNestParts.filter { it.name != part.name }
                                                            applyPlacedPartsWithHistory(placedParts.filter { it.part.name != part.name })
                                                        },
                                                        modifier = Modifier.size(30.dp)
                                                    ) { Text("✕", color = MaterialTheme.colorScheme.error) }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // === БЛОК 9: РАБОЧИЙ ХОЛСТ РАСКРОЯ, ПАНЕЛЬ ДЕТАЛИ И СОХРАНЕНИЕ .LST ===
                            if (isNesting) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color(0xFF38BDF8))
                                    Text("Выполняется фигурная раскладка...", style = MaterialTheme.typography.labelSmall, color = Color(0xFF38BDF8))
                                }
                            }

                            if (unplacedPartsCount > 0) {
                                Surface(color = Color(0x33EF4444), shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, Color(0xFFEF4444))) {
                                    Text(
                                        text = "Внимание: не поместилось на лист — $unplacedPartsCount дет.",
                                        color = Color(0xFFFCA5A5),
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.fillMaxWidth().padding(8.dp)
                                    )
                                }
                            }

                            NestCanvasBox(
                                modifier = Modifier.fillMaxWidth().height(320.dp),
                                showExpandButton = true,
                                sW = sW, sH = sH, currentCfg = currentCfg,
                                placedParts = placedParts, onPlacedPartsChange = ::applyPlacedPartsWithHistory,
                                selectedIndices = selectedIndices, onSelectedIndicesChange = { selectedIndices = it },
                                multiSelectTapMode = multiSelectTapMode, onMultiSelectTapModeChange = { multiSelectTapMode = it },
                                boxSelectMode = boxSelectMode, onBoxSelectModeChange = { boxSelectMode = it },
                                hatchTapMode = hatchTapMode, onHatchTapModeChange = { hatchTapMode = it },
                                contourEngraveMode = contourEngraveMode, onContourEngraveModeChange = { contourEngraveMode = it },
                                movePartsMode = false,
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
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = {
                                            val hasGrid = placedParts.any { it.isGridCut }
                                            if (hasGrid) {
                                                applyPlacedPartsWithHistory(placedParts.filter { !it.isGridCut })
                                            } else {
                                                applyPlacedPartsWithHistory(NesterEngine.generateGridCuts(placedParts, currentCfg, 500.0))
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = if (placedParts.any { it.isGridCut }) "Убрать резы решётки" else "Резы решётки (500 мм)",
                                            maxLines = 1,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            val baseName = (loadedLstFileName?.substringBeforeLast('.') ?: "TRUMPF3030")
                                                .replace(Regex("[^A-Za-z0-9_]"), "_")
                                                .ifEmpty { "TRUMPF3030" }
                                            lstSaver.launch("$baseName.lst")
                                        },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981), contentColor = Color(0xFF090D16))
                                    ) {
                                        Text("Сохранить .LST", maxLines = 1, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            // === БЛОК 10: ТРИ КАРТОЧКИ ПОКАЗАТЕЛЕЙ (КИМ, ВЕС, ВРЕМЯ РЕЗКИ) ===
                            val realPartsCount = placedParts.count { !it.isGridCut }

                            if (placedParts.isNotEmpty()) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Card(
                                        modifier = Modifier.weight(1f),
                                        border = BorderStroke(1.dp, Color(0xFF334155)),
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF162032))
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("КИМ листа", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                            Text(
                                                text = String.format(Locale.US, "%.1f%%", cachedStats.utilizationPercent),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = Color(0xFF10B981)
                                            )
                                            Text("$realPartsCount дет.", style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                                        }
                                    }

                                    Card(
                                        modifier = Modifier.weight(1f),
                                        border = BorderStroke(1.dp, Color(0xFF334155)),
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF162032))
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("Вес деталей", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                            Text(
                                                text = String.format(Locale.US, "%.2f кг", cachedStats.partsWeightKg),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = Color(0xFF38BDF8)
                                            )
                                            Text(String.format(Locale.US, "Лист: %.1f кг", cachedStats.sheetWeightKg), style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                                        }
                                    }

                                    Card(
                                        modifier = Modifier.weight(1f),
                                        border = BorderStroke(1.dp, Color(0xFF334155)),
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF162032))
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("Время резки", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                            val totalSec = (cachedStats.estimatedMinutes * 60.0).toInt()
                                            val mins = totalSec / 60
                                            val secs = totalSec % 60
                                            Text(
                                                text = "${mins}м ${secs}с",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = Color(0xFFF59E0B)
                                            )
                                            Text("${cachedStats.totalPierces} врез.", style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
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

    // === БЛОК 11: ПОЛНОЭКРАННЫЙ ХОЛСТ РАСКРОЯ ===
    fun closeFullScreenAndUnlockScroll() {
        zoomScale = 1f
        panOffset = Offset.Zero
        selectedIndices = emptySet()
        boxSelectMode = false
        multiSelectTapMode = false
        hatchTapMode = false
        contourEngraveMode = false
        movePartsMode = false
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
                        movePartsMode = movePartsMode, onMovePartsModeChange = { movePartsMode = it },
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

    // === БЛОК 12: ДИАЛОГИ МАГНИТА, УДАЛЕНИЯ, О ПРОГРАММЕ И ЛИЦЕНЗИЯ ===
    if (showSnapDistanceDialog) {
        AlertDialog(
            onDismissRequest = { showSnapDistanceDialog = false },
            title = { Text("Примагнитить на расстояние") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = snapDistanceInput, onValueChange = { snapDistanceInput = it }, label = { Text("Зазор (мм)") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(onClick = { val d = snapDistanceInput.replace(',', '.').toDoubleOrNull() ?: 5.0; snapSelectedGroupByDistance(d, "LEFT"); showSnapDistanceDialog = false }, modifier = Modifier.weight(1f)) { Text("◀ Влево") }
                        FilledTonalButton(onClick = { val d = snapDistanceInput.replace(',', '.').toDoubleOrNull() ?: 5.0; snapSelectedGroupByDistance(d, "RIGHT"); showSnapDistanceDialog = false }, modifier = Modifier.weight(1f)) { Text("Вправо ▶") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(onClick = { val d = snapDistanceInput.replace(',', '.').toDoubleOrNull() ?: 5.0; snapSelectedGroupByDistance(d, "UP"); showSnapDistanceDialog = false }, modifier = Modifier.weight(1f)) { Text("▲ Вверх") }
                        FilledTonalButton(onClick = { val d = snapDistanceInput.replace(',', '.').toDoubleOrNull() ?: 5.0; snapSelectedGroupByDistance(d, "DOWN"); showSnapDistanceDialog = false }, modifier = Modifier.weight(1f)) { Text("▼ Вниз") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSnapDistanceDialog = false }) { Text("Закрыть") } }
        )
    }

    if (showDeleteChoiceDialog && deleteTargetPartIndex in placedParts.indices) {
        val targetPart = placedParts[deleteTargetPartIndex]
        AlertDialog(
            onDismissRequest = { showDeleteChoiceDialog = false },
            title = { Text("Удаление детали «${targetPart.part.name}»") },
            text = { Text("Удалить только выбранную деталь с листа или убрать её также из библиотеки?") },
            confirmButton = {
                Button(
                    onClick = {
                        applyPlacedPartsWithHistory(placedParts.filterIndexed { i, _ -> i != deleteTargetPartIndex })
                        selectedIndices = emptySet()
                        showDeleteChoiceDialog = false
                    }
                ) { Text("Только с листа") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            val delName = targetPart.part.name
                            applyPlacedPartsWithHistory(placedParts.filter { it.part.name != delName })
                            activeNestParts = activeNestParts.filter { it.name != delName }
                            libraryParts = libraryParts.filter { it.name != delName }
                            selectedIndices = emptySet()
                            showDeleteChoiceDialog = false
                        }
                    ) { Text("И из библиотеки", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { showDeleteChoiceDialog = false }) { Text("Отмена") }
                }
            }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("YVS Trumpf Laser Nester") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Версия: $appVersionName", fontWeight = FontWeight.Bold)
                    Text("Мобильная CAD/CAM-система раскроя листового металла и генерации программ для станков лазерной резки TRUMPF TruLaser 3030 (3200 Вт).")
                    Text("Автор и разработчик: YV Code Logic Lab", fontWeight = FontWeight.SemiBold)
                    Text("wipperbar@gmail.com", color = MaterialTheme.colorScheme.primary)
                }
            },
            confirmButton = { TextButton(onClick = { showAboutDialog = false }) { Text("Закрыть") } }
        )
    }

    if (showLicenseDialog) {
        AlertDialog(
            onDismissRequest = { showLicenseDialog = false },
            title = { Text("Лицензионное соглашение") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("© 2026 YV Code Logic Lab. Все права защищены.", fontWeight = FontWeight.Bold)
                    Text("Программное обеспечение YVS TLN распространяется «как есть» для инженерного раскроя и подготовки УП .LST.")
                }
            },
            confirmButton = { TextButton(onClick = { showLicenseDialog = false }) { Text("Принято") } }
        )
    }
}

// === БЛОК 13: МИНИАТЮРА-ПРЕВЬЮ КОНТУРА ДЕТАЛИ В БИБЛИОТЕКЕ ===
@Composable
fun PartPreviewThumbnail(part: DxfPart, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = Color(0xFF090D16),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, Color(0xFF334155))
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(5.dp)) {
            val pw = part.width.coerceAtLeast(0.1).toFloat()
            val ph = part.height.coerceAtLeast(0.1).toFloat()
            val sc = minOf(size.width / pw, size.height / ph)
            val offX = (size.width - pw * sc) / 2f
            val offY = (size.height - ph * sc) / 2f

            fun mapPt(x: Double, y: Double): Offset =
                Offset(offX + (x * sc).toFloat(), offY + ((part.height - y) * sc).toFloat())

            part.contours.forEach { c ->
                val col = when {
                    c.isEngraving -> Color(0xFFFACC15)
                    c.isHole -> Color(0xFF38BDF8)
                    else -> Color(0xFF10B981)
                }
                c.entities.forEach { ent ->
                    when (ent) {
                        is DxfEntity.Line -> drawLine(col, mapPt(ent.start.x, ent.start.y), mapPt(ent.end.x, ent.end.y), strokeWidth = 1.6f)
                        is DxfEntity.Arc -> {
                            val ctr = mapPt(ent.center.x, ent.center.y)
                            val rPx = (ent.radius * sc).toFloat()
                            if (ent.isFullCircle) {
                                drawCircle(col, radius = rPx, center = ctr, style = Stroke(width = 1.6f))
                            } else {
                                val sweep = ((ent.endAngleDeg - ent.startAngleDeg + 360.0) % 360.0).toFloat()
                                val start = (-ent.startAngleDeg).toFloat()
                                drawArc(col, startAngle = start, sweepAngle = -sweep, useCenter = false, topLeft = Offset(ctr.x - rPx, ctr.y - rPx), size = Size(rPx * 2f, rPx * 2f), style = Stroke(width = 1.6f))
                            }
                        }
                    }
                }
            }
        }
    }
}






