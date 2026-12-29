package com.example.trumpfnester

import android.content.Intent
import android.content.pm.ActivityInfo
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
import androidx.compose.foundation.horizontalScroll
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

// === БЛОК 1: ЗАВОДСКИЕ ТОЛЩИНЫ TRUMPF, ТЁМНАЯ CAD/CAM ТЕМА И ТОЧКА ВХОДА ===
private val STEEL_THICKNESSES = listOf(0.8, 1.0, 1.2, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 8.0, 10.0, 12.0, 15.0, 16.0, 20.0)
private val STAINLESS_THICKNESSES = listOf(0.8, 1.0, 1.2, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 8.0, 10.0, 12.0)

private val TrumpfDarkColorScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF090D16),
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF10B981),
    onSecondary = Color(0xFF090D16),
    secondaryContainer = Color(0xFF064E3B),
    onSecondaryContainer = Color(0xFFD1FAE5),
    tertiary = Color(0xFFF59E0B),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    error = Color(0xFFEF4444)
)

class MainActivity : ComponentActivity() {
    private var incomingFileUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        incomingFileUri = extractIncomingUri(intent)
        setContent {
            MaterialTheme(colorScheme = TrumpfDarkColorScheme) {
                var showSplash by remember { mutableStateOf(true) }
                val splashVersion = remember {
                    try {
                        @Suppress("DEPRECATION")
                        packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"
                    } catch (_: Exception) {
                        "1.0"
                    }
                }
                if (showSplash) {
                    LaserSplashScreen(
                        versionName = splashVersion,
                        onFinished = { showSplash = false }
                    )
                } else {
                    NesterScreen(
                        incomingUri = incomingFileUri,
                        onConsumeIncomingUri = { incomingFileUri = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIncomingUri(intent)?.let { incomingFileUri = it }
    }

    private fun extractIncomingUri(intent: Intent?): Uri? {
        if (intent == null) return null
        if (intent.action == Intent.ACTION_VIEW && intent.data != null) return intent.data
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
// === END БЛОК 1 ===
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
    var kerfCorrection by remember { mutableStateOf(true) }
    var filmEvaporation by remember { mutableStateOf(false) }
    var sprintLineCut by remember { mutableStateOf(false) }
    var cornerCooling by remember { mutableStateOf(false) }
    var optionalStopFirstPart by remember { mutableStateOf(false) }
    var selectedPierceMode by remember { mutableStateOf(PierceMode.NORMAL) }
    var selectedTransitionMode by remember { mutableStateOf(TransitionMode.LIFT_HEAD) }
    var posLevelInput by remember { mutableStateOf("40.0") }
    var useMicrojoints by remember { mutableStateOf(false) }
    var microjointWidthInput by remember { mutableStateOf("0.40") }
    var selectedMicrojointPlacement by remember { mutableStateOf(MicrojointPlacement.END_OF_CUT) }
    var prePierceAll by remember { mutableStateOf(true) }
    var autoLoadSheet by remember { mutableStateOf(true) }
    var sheetMeasure by remember { mutableStateOf(false) }
    var selectedLoadType by remember { mutableStateOf(SheetLoadType.AUTO_FULL) }
    var selectedMarkingMode by remember { mutableStateOf(MarkingMode.ENGRAVING) }
    var selectedContourDirection by remember { mutableStateOf(ContourCutDirection.AUTO) }
    var selectedCutSequenceMode by remember { mutableStateOf(PartCutSequenceMode.SNAKE_Y) }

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
    // === END БЛОК 2 ===

       // === БЛОК 3: КОНФИГУРАЦИЯ СТАНКА, ПОЛНАЯ И ДОПОЛНИТЕЛЬНАЯ РАСКЛАДКА БЕЗ СБРОСА РУЧНОЙ ===
    val sW = (sheetW.toDoubleOrNull() ?: 2500.0).toFloat()
    val sH = (sheetH.toDoubleOrNull() ?: 1250.0).toFloat()

    val currentCfg = remember(
        sheetW, sheetH, selectedThickness, partSpacing, edgeMargin,
        selectedMetal, selectedAlignment, selectedOrientation, autoRotateForEconomy, nestInScrapWindows,
        outerLeadIn, holeLeadIn, arcLeadIn, kerfCorrection, filmEvaporation, sprintLineCut,
        cornerCooling, optionalStopFirstPart,
        selectedPierceMode, selectedTransitionMode, posLevelInput, useMicrojoints, microjointWidthInput,
        selectedMicrojointPlacement, prePierceAll, autoLoadSheet, sheetMeasure, selectedLoadType, selectedMarkingMode,
        selectedContourDirection, selectedCutSequenceMode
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
            cornerCooling = cornerCooling,
            optionalStopFirstPart = optionalStopFirstPart,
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
            nestOrientation = selectedOrientation,
            contourDirection = selectedContourDirection,
            cutSequenceMode = selectedCutSequenceMode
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
        placedParts = NesterEngine.sortPartsForCutting(res.placedParts, currentCfg)
        unplacedPartsCount = res.unplacedCount
        undoStack = emptyList()
        redoStack = emptyList()
        selectedIndices = emptySet()
        zoomScale = 1f
        panOffset = Offset.Zero
        isNesting = false
    }

    LaunchedEffect(selectedCutSequenceMode) {
        if (placedParts.isNotEmpty()) {
            placedParts = NesterEngine.sortPartsForCutting(placedParts, currentCfg)
        }
    }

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
            placedParts = NesterEngine.sortPartsForCutting(res.placedParts, currentCfg)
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
    // === END БЛОК 3 ===



    // === БЛОК 4: ФУНКЦИИ МАНИПУЛЯЦИИ С ВЫДЕЛЕННЫМИ ДЕТАЛЯМИ ===
    fun duplicateSelectedParts() {
        val sel = selectedIndices.filter { it in placedParts.indices && !placedParts[it].isGridCut }
        if (sel.isEmpty()) return
        val moving = sel.map { placedParts[it] }
        val shift = NesterEngine.findNearestFreeSpot(moving, placedParts, emptySet(), currentCfg, 1.0)
        if (shift != null) {
            val clones = moving.map { p -> p.copy(x = p.x + shift.first, y = p.y + shift.second) }
            val startNewIdx = placedParts.size
            applyPlacedPartsWithHistory(placedParts + clones)
            selectedIndices = (startNewIdx until (startNewIdx + clones.size)).toSet()
        } else {
            Toast.makeText(context, "Нет свободного места на листе для копии", Toast.LENGTH_SHORT).show()
        }
    }

    fun toggleMirrorPart(idx: Int, mirrorXAxis: Boolean) {
        if (idx !in placedParts.indices || placedParts[idx].isGridCut) return
        val updated = placedParts.toMutableList()
        val p = updated[idx]
        val oldB = getPartBoundsMm(p)
        val cand = if (mirrorXAxis) p.copy(mirrorX = !p.mirrorX) else p.copy(mirrorY = !p.mirrorY)
        val newB = getPartBoundsMm(cand)
        updated[idx] = cand.copy(
            x = (cand.x + (oldB[0] - newB[0])).coerceIn(0.0, sW.toDouble()),
            y = (cand.y + (oldB[1] - newB[1])).coerceIn(0.0, sH.toDouble())
        )
        applyPlacedPartsWithHistory(updated)
    }

    fun movePartCutOrder(idx: Int, delta: Int) {
        if (idx !in placedParts.indices) return
        val target = idx + delta
        if (target !in placedParts.indices) return
        val mut = placedParts.toMutableList()
        val item = mut.removeAt(idx)
        mut.add(target, item)
        applyPlacedPartsWithHistory(mut)
        selectedIndices = setOf(target)
    }

    fun snapSelectedGroupByDistance(distMm: Double, direction: String) {
        val sel = selectedIndices.filter { it in placedParts.indices && !placedParts[it].isGridCut }.toSet()
        if (sel.isEmpty()) return
        val moving = sel.map { placedParts[it] }
        val (dx, dy) = NesterEngine.computeSafeSnapShift(moving, placedParts, sel, currentCfg, direction, distMm)
        if (dx != 0.0 || dy != 0.0) {
            val mut = placedParts.toMutableList()
            sel.forEach { idx ->
                val p = mut[idx]
                mut[idx] = p.copy(x = p.x + dx, y = p.y + dy)
            }
            applyPlacedPartsWithHistory(mut)
        } else {
            Toast.makeText(context, "Дальше примагнитить нельзя (граница листа или деталь)", Toast.LENGTH_SHORT).show()
        }
    }

    // === БЛОК 5: ТРАНСЛИТЕРАЦИЯ КИРИЛЛИЦЫ, ЗАГРУЗКА И ЭКСПОРТ ФАЙЛОВ (.DXF, .DWG, .CDR, .SVG, .LST) ===
    fun transliterateCyrillicToAscii(input: String): String {
        val map = mapOf(
            'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "yo",
            'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m",
            'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u",
            'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "shch",
            'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya",
            'і' to "i", 'ў' to "u",
            'А' to "A", 'Б' to "B", 'В' to "V", 'Г' to "G", 'Д' to "D", 'Е' to "E", 'Ё' to "Yo",
            'Ж' to "Zh", 'З' to "Z", 'И' to "I", 'Й' to "Y", 'К' to "K", 'Л' to "L", 'М' to "M",
            'Н' to "N", 'О' to "O", 'П' to "P", 'Р' to "R", 'С' to "S", 'Т' to "T", 'У' to "U",
            'Ф' to "F", 'Х' to "Kh", 'Ц' to "Ts", 'Ч' to "Ch", 'Ш' to "Sh", 'Щ' to "Shch",
            'Ъ' to "", 'Ы' to "Y", 'Ь' to "", 'Э' to "E", 'Ю' to "Yu", 'Я' to "Ya",
            'І' to "I", 'Ў' to "U"
        )
        val sb = StringBuilder()
        for (ch in input) {
            sb.append(map[ch] ?: ch)
        }
        return sb.toString()
            .replace(Regex("[^A-Za-z0-9_.-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
            .ifEmpty { "TRUMPF3030" }
    }

    fun resolveDisplayName(uri: Uri): String {
        var name = ""
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) name = cursor.getString(idx) ?: ""
            }
        } catch (_: Exception) {}
        return name.ifEmpty { uri.lastPathSegment?.substringAfterLast('/') ?: "file.dxf" }
    }

    fun handleOpenedUri(uri: Uri) {
        val fileName = resolveDisplayName(uri)
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        try {
            if (ext == "lst") {
                val rawText = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return
                val parsed = LstParser.parse(rawText.byteInputStream(), fileName)
                loadedLstFileName = fileName
                rawLstCodeText = rawText
                selectedMetal = parsed.metalType
                sheetW = String.format(Locale.US, "%.0f", parsed.sheetWidth)
                sheetH = String.format(Locale.US, "%.0f", parsed.sheetHeight)
                selectedThickness = parsed.thickness
                activeNestParts = emptyList()
                applyPlacedPartsWithHistory(parsed.placedParts)
                selectedIndices = emptySet()
                selectedTab = 1
                Toast.makeText(context, "Загружен .LST: $fileName (${parsed.placedParts.count { !it.isGridCut }} дет.)", Toast.LENGTH_SHORT).show()
            } else {
                val parsedParts = context.contentResolver.openInputStream(uri)?.use { stream ->
                    CadFileParser.parseAll(stream, fileName, 1)
                }.orEmpty()
                if (parsedParts.isNotEmpty()) {
                    if (loadedLstFileName == null) {
                        loadedLstFileName = fileName
                    }
                    val startIdx = libraryParts.size
                    libraryParts = libraryParts + parsedParts
                    val newQty = libraryQtyInputs.toMutableMap()
                    val newSp = librarySpacingInputs.toMutableMap()
                    parsedParts.forEachIndexed { i, p ->
                        newQty[startIdx + i] = p.quantity.coerceAtLeast(1).toString()
                        newSp[startIdx + i] = partSpacing
                    }
                    libraryQtyInputs = newQty
                    librarySpacingInputs = newSp
                    selectedTab = 0
                    Toast.makeText(context, "Загружено деталей: ${parsedParts.size} ($fileName)", Toast.LENGTH_SHORT).show()
                } else {
                    val msg = if (ext == "dwg") {
                        "Файл .DWG в сжатом формате AutoCAD R2004+. Пересохраните в .DXF (или R2000 .DWG)"
                    } else {
                        "Не удалось распознать замкнутые контуры в файле $fileName"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            }
        } catch (e: Exception) {
            Toast.makeText(context, "Ошибка открытия файла: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            handleOpenedUri(incomingUri)
            onConsumeIncomingUri()
        }
    }

    val cadPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) handleOpenedUri(uri)
    }
    val lstOpener = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) handleOpenedUri(uri)
    }
    val lstSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) {
            try {
                val rawOutName = resolveDisplayName(uri)
                val stem = transliterateCyrillicToAscii(rawOutName.substringBeforeLast('.'))
                val safeOutName = "$stem.lst"
                val baseLst = if (selectedTab == 3 && rawLstCodeText.isNotBlank()) {
                    rawLstCodeText
                } else {
                    TrumpfLstGenerator.generateLst(stem, currentCfg, activeNestParts, placedParts)
                }
                val finalLst = TrumpfLstGenerator.applySavedFileName(baseLst, safeOutName)
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(finalLst) }
                Toast.makeText(context, "Сохранено: $safeOutName", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Ошибка сохранения .LST: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
    val dxfExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/dxf")) { uri ->
        val p = generatedPartForDxf
        if (uri != null && p != null) {
            try {
                val dxfText = ShapeGenerator.exportToDxf(p)
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(dxfText) }
                Toast.makeText(context, "DXF экспортирован", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Ошибка экспорта DXF: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }


    // === БЛОК 6: ВЫДВИЖНАЯ ПРАВАЯ ШТОРКА НАСТРОЕК (🔧) И СТАТИСТИКИ РЕЗКИ ===
    val availableThicknesses = if (selectedMetal == MetalType.BLACK_STEEL) STEEL_THICKNESSES else STAINLESS_THICKNESSES

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = drawerState.isOpen,
            drawerContent = {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    ModalDrawerSheet(
                        modifier = Modifier.fillMaxWidth(0.90f),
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
                                Text("Параметры TRUMPF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFF38BDF8))
                                Button(
                                    onClick = { scope.launch { drawerState.close() } },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B), contentColor = Color(0xFFF1F5F9)),
                                    border = BorderStroke(1.dp, Color(0xFF38BDF8))
                                ) {
                                    Text("Закрыть ✕", fontWeight = FontWeight.Bold)
                                }
                            }

                            val realPartsCount = placedParts.count { !it.isGridCut }
                            if (placedParts.isNotEmpty()) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Card(
                                        modifier = Modifier.weight(1f),
                                        border = BorderStroke(1.dp, Color(0xFF334155)),
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF162032))
                                    ) {
                                        Column(modifier = Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("КИМ листа", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                            Text(String.format(Locale.US, "%.1f%%", cachedStats.utilizationPercent), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = Color(0xFF10B981))
                                            Text("$realPartsCount дет.", style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                                        }
                                    }
                                    Card(
                                        modifier = Modifier.weight(1f),
                                        border = BorderStroke(1.dp, Color(0xFF334155)),
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF162032))
                                    ) {
                                        Column(modifier = Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("Вес деталей", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                            Text(String.format(Locale.US, "%.2f кг", cachedStats.partsWeightKg), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = Color(0xFF38BDF8))
                                            Text(String.format(Locale.US, "Лист: %.1f кг", cachedStats.sheetWeightKg), style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                                        }
                                    }
                                    Card(
                                        modifier = Modifier.weight(1f),
                                        border = BorderStroke(1.dp, Color(0xFF334155)),
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF162032))
                                    ) {
                                        Column(modifier = Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("Время резки", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                            val totalSec = (cachedStats.estimatedMinutes * 60.0).toInt()
                                            Text("${totalSec / 60}м ${totalSec % 60}с", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = Color(0xFFF59E0B))
                                            Text("${cachedStats.totalPierces} врез.", style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                                        }
                                    }
                                }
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
                            Text("3. Лазер, пробивка и направление резки", style = MaterialTheme.typography.labelLarge, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                            var dirExp by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { dirExp = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Обход контура: ${selectedContourDirection.label}", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                                }
                                DropdownMenu(expanded = dirExp, onDismissRequest = { dirExp = false }) {
                                    ContourCutDirection.entries.forEach { cd ->
                                        DropdownMenuItem(text = { Text(cd.label) }, onClick = { selectedContourDirection = cd; dirExp = false })
                                    }
                                }
                            }
                            var seqExp by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { seqExp = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Порядок резки: ${selectedCutSequenceMode.label}", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                                }
                                DropdownMenu(expanded = seqExp, onDismissRequest = { seqExp = false }) {
                                    PartCutSequenceMode.entries.forEach { sm ->
                                        DropdownMenuItem(text = { Text(sm.label) }, onClick = { selectedCutSequenceMode = sm; seqExp = false })
                                    }
                                }
                            }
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
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(selected = cornerCooling, onClick = { cornerCooling = !cornerCooling }, label = { Text("Охлажд. углов (TC_WAIT)", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.weight(1f))
                                FilterChip(selected = optionalStopFirstPart, onClick = { optionalStopFirstPart = !optionalStopFirstPart }, label = { Text("Стоп после 1-й (M01)", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.weight(1f))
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

                            Spacer(modifier = Modifier.height(6.dp))
                            Button(
                                onClick = { scope.launch { drawerState.close() } },
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981), contentColor = Color(0xFF090D16))
                            ) {
                                Text("Применить и закрыть", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                // === END БЛОК 6 ===


    
                // === БЛОК 7: ВЕРХНЯЯ ШАПКА СТАНКА, МЕНЮ ВЫХОДА И НИЖНЯЯ НАВИГАЦИЯ ===
                Scaffold(
                    topBar = {
                        Surface(color = Color(0xFF111827), tonalElevation = 4.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(color = Color(0xFF10B981), shape = RoundedCornerShape(6.dp)) {
                                    Text(
                                        text = "YVS TLN",
                                        color = Color(0xFF090D16),
                                        fontWeight = FontWeight.ExtraBold,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "TruLaser 3030",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Text(
                                        text = String.format(Locale.US, "%s • %.1f мм • %s×%s", selectedMetal.isoGroup, selectedThickness, sheetW, sheetH),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF94A3B8),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }

                                FilledTonalButton(
                                    onClick = { undoAction() },
                                    enabled = undoStack.isNotEmpty(),
                                    contentPadding = PaddingValues(horizontal = 6.dp),
                                    modifier = Modifier.height(32.dp).defaultMinSize(minWidth = 34.dp)
                                ) { Text("↶", maxLines = 1) }

                                FilledTonalButton(
                                    onClick = { redoAction() },
                                    enabled = redoStack.isNotEmpty(),
                                    contentPadding = PaddingValues(horizontal = 6.dp),
                                    modifier = Modifier.height(32.dp).defaultMinSize(minWidth = 34.dp)
                                ) { Text("↷", maxLines = 1) }

                                Surface(
                                    onClick = { scope.launch { drawerState.open() } },
                                    shape = CircleShape,
                                    color = Color(0xFF1E293B),
                                    border = BorderStroke(1.dp, Color(0xFF38BDF8)),
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("🔧", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                Box {
                                    Surface(
                                        onClick = { showHelpMenu = true },
                                        shape = CircleShape,
                                        color = Color(0xFF1E293B),
                                        border = BorderStroke(1.dp, Color(0xFF334155)),
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text("☰", style = MaterialTheme.typography.bodySmall, color = Color(0xFFF1F5F9))
                                        }
                                    }
                                    DropdownMenu(expanded = showHelpMenu, onDismissRequest = { showHelpMenu = false }) {
                                        DropdownMenuItem(text = { Text("О программе") }, onClick = { showHelpMenu = false; showAboutDialog = true })
                                        DropdownMenuItem(text = { Text("Лицензия") }, onClick = { showHelpMenu = false; showLicenseDialog = true })
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text("Выйти из программы", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold) },
                                            onClick = { showHelpMenu = false; (context as? ComponentActivity)?.finishAffinity() }
                                        )
                                    }
                                }
                            }
                        }
                    },
                    bottomBar = {
                        NavigationBar(containerColor = Color(0xFF111827), tonalElevation = 8.dp) {
                            val tabs = listOf(
                                Triple(0, "Раскрой", "CAD"),
                                Triple(1, "Редактор", "LST"),
                                Triple(2, "Конструктор", "2D"),
                                Triple(3, "Код .LST", "NC")
                            )
                            tabs.forEach { (idx, title, badge) ->
                                NavigationBarItem(
                                    selected = selectedTab == idx,
                                    onClick = { selectedTab = idx },
                                    icon = { Text(text = badge, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelMedium) },
                                    label = { Text(title, maxLines = 1, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        if (selectedTab == 2) {
                            Box(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                                ShapeDesignerTab(
                                    selectedTab = selectedTab,
                                    onSelectTab = { selectedTab = it },
                                    onAddToLibrary = { newPart ->
                                        val idx = libraryParts.size
                                        libraryParts = libraryParts + newPart
                                        libraryQtyInputs = libraryQtyInputs + (idx to "1")
                                        librarySpacingInputs = librarySpacingInputs + (idx to partSpacing)
                                    },
                                    onExportDxf = { part ->
                                        generatedPartForDxf = part
                                        val safe = part.name.replace(Regex("[^A-Za-z0-9_]"), "_").ifEmpty { "part" }
                                        dxfExporter.launch("$safe.dxf")
                                    }
                                )
                            }
                        } else if (selectedTab == 3) {
                            Box(modifier = Modifier.fillMaxSize().padding(10.dp)) {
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
                                        selectedIndices = emptySet()
                                    },
                                    onRequestSaveLst = { suggestedName -> lstSaver.launch(suggestedName) }
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // === END БЛОК 7 ===


     
                                      // === БЛОК 8: ИМПОРТ ЧЕРТЕЖЕЙ, УДОБНАЯ ПЛАШКА НАСТРОЕК И БИБЛИОТЕКА ДЕТАЛЕЙ ===
                                if (selectedTab == 0) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { cadPicker.launch("*/*") },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8), contentColor = Color(0xFF090D16))
                                        ) { Text("+ DXF / DWG / CDR / SVG", maxLines = 1, fontWeight = FontWeight.Bold) }
                                        if (placedParts.isNotEmpty() || activeNestParts.isNotEmpty()) {
                                            OutlinedButton(
                                                onClick = {
                                                    isNesting = false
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
                                        ) { Text("Открыть программу .LST", maxLines = 1, fontWeight = FontWeight.Bold) }
                                        if (placedParts.isNotEmpty()) {
                                            OutlinedButton(
                                                onClick = {
                                                    isNesting = false
                                                    placedParts = emptyList(); activeNestParts = emptyList(); selectedIndices = emptySet()
                                                    loadedLstFileName = null; undoStack = emptyList(); redoStack = emptyList()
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
                                    modifier = Modifier.fillMaxWidth().clickable { scope.launch { drawerState.open() } },
                                    color = Color(0xFF162032),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, Color(0xFF38BDF8))
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = "${selectedMetal.displayName} • ${selectedThickness} мм",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFFF1F5F9),
                                                maxLines = 1
                                            )
                                            Text(
                                                text = "${currentCfg.getTrumpfTechTable()} • Зазор ${partSpacing} мм • Край ${edgeMargin} мм",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color(0xFF94A3B8),
                                                maxLines = 1
                                            )
                                        }
                                        FilledTonalButton(
                                            onClick = { scope.launch { drawerState.open() } },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                            colors = ButtonDefaults.filledTonalButtonColors(
                                                containerColor = Color(0xFF064E3B),
                                                contentColor = Color(0xFF10B981)
                                            )
                                        ) {
                                            Text("Настроить 🔧", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                if (selectedTab == 1 && placedParts.any { !it.isGridCut }) {
                                    val lstGroups = placedParts.filter { !it.isGridCut }.groupBy { it.part.name }
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        border = BorderStroke(1.dp, Color(0xFF334155)),
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF162032))
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("Найденные детали в .LST (${lstGroups.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                            lstGroups.forEach { (pName, items) ->
                                                val sample = items.first().part
                                                Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, Color(0xFF1E293B))) {
                                                    Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        PartPreviewThumbnail(part = sample, modifier = Modifier.size(56.dp))
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(pName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium, color = Color(0xFFF8FAFC), maxLines = 1)
                                                            Text(String.format(Locale.US, "Габариты: %.1f × %.1f мм", sample.width, sample.height), style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                                        }
                                                        Surface(color = Color(0xFF1E293B), shape = RoundedCornerShape(6.dp)) {
                                                            Text("${items.size} шт.", fontWeight = FontWeight.Bold, color = Color(0xFF10B981), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (selectedTab == 0 && libraryParts.isNotEmpty()) {
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        border = BorderStroke(1.dp, Color(0xFF334155)),
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF162032))
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text("Библиотека (${libraryParts.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                                OutlinedButton(
                                                    onClick = {
                                                        libraryParts = emptyList()
                                                        libraryQtyInputs = emptyMap()
                                                        librarySpacingInputs = emptyMap()
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                                                ) { Text("Очистить все", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall) }
                                                Button(
                                                    onClick = {
                                                        activeNestParts = libraryParts.mapIndexedNotNull { idx, p ->
                                                            val q = libraryQtyInputs[idx]?.toIntOrNull() ?: 0
                                                            if (q > 0) p.copy(quantity = q) else null
                                                        }
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981), contentColor = Color(0xFF090D16))
                                                ) { Text("Разложить все", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall) }
                                            }
                                            libraryParts.forEachIndexed { idx, part ->
                                                val qVal = libraryQtyInputs[idx] ?: "1"
                                                val holesCount = part.contours.count { it.isHole }
                                                Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, Color(0xFF1E293B))) {
                                                    Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        PartPreviewThumbnail(part = part, modifier = Modifier.size(56.dp))
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(part.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium, color = Color(0xFFF8FAFC), maxLines = 1)
                                                            Text(String.format(Locale.US, "%.1f × %.1f мм\nОтв.: %d", part.width, part.height, holesCount), style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                                        }
                                                        OutlinedTextField(value = qVal, onValueChange = { libraryQtyInputs = libraryQtyInputs + (idx to it) }, label = { Text("Шт.") }, singleLine = true, modifier = Modifier.width(68.dp))
                                                        FilledTonalButton(
                                                            onClick = {
                                                                val q = qVal.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                                                val toAdd = listOf(part.copy(quantity = q))
                                                                scope.launch {
                                                                    isNesting = true
                                                                    try {
                                                                        val snapshot = placedParts
                                                                        val res = withContext(Dispatchers.Default) {
                                                                            NesterEngine.nestAdditionalParts(snapshot, toAdd, currentCfg)
                                                                        }
                                                                        if (res.placedParts != snapshot) {
                                                                            applyPlacedPartsWithHistory(res.placedParts)
                                                                        }
                                                                        unplacedPartsCount = res.unplacedCount
                                                                    } finally {
                                                                        isNesting = false
                                                                    }
                                                                }
                                                            },
                                                            contentPadding = PaddingValues(horizontal = 8.dp)
                                                        ) { Text("На лист", style = MaterialTheme.typography.labelSmall) }
                                                        IconButton(onClick = { libraryParts = libraryParts.filterIndexed { i, _ -> i != idx } }, modifier = Modifier.size(30.dp)) {
                                                            Text("✕", color = MaterialTheme.colorScheme.error)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                // === END БЛОК 8 ===




                                         // === БЛОК 9: РАБОЧИЙ ХОЛСТ РАСКРОЯ, ПАНЕЛЬ ДЕТАЛИ И СОХРАНЕНИЕ .LST ===
                                if (isNesting) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color(0xFF38BDF8))
                                        Text("Выполняется фигурная раскладка...", style = MaterialTheme.typography.labelSmall, color = Color(0xFF38BDF8))
                                    }
                                }
                                if (unplacedPartsCount > 0) {
                                    Surface(color = Color(0x33EF4444), shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, Color(0xFFEF4444))) {
                                        Text("Внимание: не поместилось на лист — $unplacedPartsCount дет.", color = Color(0xFFFCA5A5), style = MaterialTheme.typography.labelSmall, modifier = Modifier.fillMaxWidth().padding(8.dp))
                                    }
                                }
                                NestCanvasBox(
                                    modifier = Modifier.fillMaxWidth().height(340.dp),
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
                                    showMicrojointsOverlay = showMicrojointsOverlay, onShowMicrojointsOverlayChange = { showMicrojointsOverlay = it },
                                    zoomScale = zoomScale, onZoomScaleChange = { zoomScale = it },
                                    panOffset = panOffset, onPanOffsetChange = { panOffset = it },
                                    onOpenFullScreen = {
                                        (context as? ComponentActivity)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                                        isFullScreenCanvas = true
                                    },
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
                                                if (hasGrid) applyPlacedPartsWithHistory(placedParts.filter { !it.isGridCut })
                                                else applyPlacedPartsWithHistory(NesterEngine.generateGridCuts(placedParts, currentCfg, 500.0))
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(if (placedParts.any { it.isGridCut }) "Убрать резы решётки" else "Резы решётки (500 мм)", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                                        }
                                        Button(
                                            onClick = {
                                                val rawBase = loadedLstFileName?.substringBeforeLast('.')
                                                    ?: placedParts.firstOrNull { !it.isGridCut }?.part?.name
                                                    ?: "TRUMPF3030"
                                                val safeBase = transliterateCyrillicToAscii(rawBase)
                                                lstSaver.launch("$safeBase.lst")
                                            },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981), contentColor = Color(0xFF090D16))
                                        ) { Text("Сохранить .LST", maxLines = 1, fontWeight = FontWeight.Bold) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // === END БЛОК 9 ===


    // === БЛОК 10: ПОЛНОЭКРАННЫЙ ХОЛСТ РАСКРОЯ (СНИЗУ В ВЕРТИКАЛЬНОЙ / ВЕРХНЕЙ ПОЛОСОЙ В ГОРИЗОНТАЛЬНОЙ ОРИЕНТАЦИИ) ===
    var showFullScreenPartDrawer by remember { mutableStateOf(false) }

    LaunchedEffect(selectedIndices) {
        if (isFullScreenCanvas) {
            showFullScreenPartDrawer = selectedIndices.any { it in placedParts.indices && !placedParts[it].isGridCut }
        }
    }

    fun closeFullScreenAndUnlockScroll() {
        zoomScale = 1f; panOffset = Offset.Zero; selectedIndices = emptySet()
        boxSelectMode = false; multiSelectTapMode = false; hatchTapMode = false; contourEngraveMode = false; movePartsMode = false
        showFullScreenPartDrawer = false
        isFullScreenCanvas = false
        (context as? ComponentActivity)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    if (isFullScreenCanvas) {
        val isFullLandscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        Dialog(onDismissRequest = { closeFullScreenAndUnlockScroll() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(modifier = Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(String.format(Locale.US, "Раскрой (%d дет. • КИМ %.1f%%)", placedParts.count { !it.isGridCut }, cachedStats.utilizationPercent), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilledTonalButton(onClick = { undoAction() }, enabled = undoStack.isNotEmpty(), contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.height(30.dp)) { Text("↶") }
                            FilledTonalButton(onClick = { redoAction() }, enabled = redoStack.isNotEmpty(), contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.height(30.dp)) { Text("↷") }
                            Button(onClick = { closeFullScreenAndUnlockScroll() }, contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(30.dp)) { Text("Свернуть", maxLines = 1, style = MaterialTheme.typography.labelSmall) }
                            Surface(
                                onClick = { showFullScreenPartDrawer = !showFullScreenPartDrawer },
                                shape = RoundedCornerShape(8.dp),
                                color = if (showFullScreenPartDrawer) Color(0xFF10B981) else Color(0xFF1E293B),
                                border = BorderStroke(1.dp, Color(0xFF38BDF8)),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                                    Text("☰", color = if (showFullScreenPartDrawer) Color(0xFF090D16) else Color(0xFFF1F5F9), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        NestCanvasBox(
                            modifier = Modifier.fillMaxSize(),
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
                            showMicrojointsOverlay = showMicrojointsOverlay, onShowMicrojointsOverlayChange = { showMicrojointsOverlay = it },
                            zoomScale = zoomScale, onZoomScaleChange = { zoomScale = it },
                            panOffset = panOffset, onPanOffsetChange = { panOffset = it },
                            onOpenFullScreen = {},
                            onOpenSnapDialog = { showSnapDistanceDialog = true },
                            onDuplicateSelected = ::duplicateSelectedParts,
                            onRequestDeletePart = { deleteTargetPartIndex = it; showDeleteChoiceDialog = true }
                        )

                        if (isFullLandscape) {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = showFullScreenPartDrawer,
                                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
                            ) {
                                val firstSelIdx = selectedIndices.firstOrNull { it in placedParts.indices && !placedParts[it].isGridCut }
                                val selPart = firstSelIdx?.let { placedParts[it] }
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = Color(0xF0111827),
                                    shape = RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp),
                                    border = BorderStroke(1.dp, Color(0xFF38BDF8))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(horizontal = 8.dp, vertical = 5.dp),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (selPart != null && firstSelIdx != null) {
                                            Text(
                                                text = "#${firstSelIdx + 1} ${selPart.part.name} (${selPart.rotationAngle.toInt()}°)",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF38BDF8),
                                                maxLines = 1
                                            )
                                            FilledTonalButton(
                                                onClick = {
                                                    val mut = placedParts.toMutableList()
                                                    selectedIndices.filter { it in mut.indices && !mut[it].isGridCut }.forEach { i ->
                                                        mut[i] = mut[i].copy(rotationAngle = (mut[i].rotationAngle + 45.0) % 360.0)
                                                    }
                                                    applyPlacedPartsWithHistory(mut)
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                                modifier = Modifier.height(28.dp)
                                            ) { Text("+45°", style = MaterialTheme.typography.labelSmall) }
                                            FilledTonalButton(
                                                onClick = {
                                                    val mut = placedParts.toMutableList()
                                                    selectedIndices.filter { it in mut.indices && !mut[it].isGridCut }.forEach { i ->
                                                        mut[i] = mut[i].copy(rotationAngle = (mut[i].rotationAngle + 90.0) % 360.0)
                                                    }
                                                    applyPlacedPartsWithHistory(mut)
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                                modifier = Modifier.height(28.dp)
                                            ) { Text("+90°", style = MaterialTheme.typography.labelSmall) }
                                            FilledTonalButton(
                                                onClick = { toggleMirrorPart(firstSelIdx, true) },
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                                modifier = Modifier.height(28.dp)
                                            ) { Text("Зерк. X", style = MaterialTheme.typography.labelSmall) }
                                            FilledTonalButton(
                                                onClick = { toggleMirrorPart(firstSelIdx, false) },
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                                modifier = Modifier.height(28.dp)
                                            ) { Text("Зерк. Y", style = MaterialTheme.typography.labelSmall) }

                                            FilledTonalButton(
                                                onClick = { movePartCutOrder(firstSelIdx, -1) },
                                                enabled = firstSelIdx > 0,
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                                modifier = Modifier.height(28.dp)
                                            ) { Text("▲ Раньше", style = MaterialTheme.typography.labelSmall) }
                                            FilledTonalButton(
                                                onClick = { movePartCutOrder(firstSelIdx, 1) },
                                                enabled = firstSelIdx < placedParts.lastIndex,
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                                modifier = Modifier.height(28.dp)
                                            ) { Text("▼ Позже", style = MaterialTheme.typography.labelSmall) }
                                            FilledTonalButton(
                                                onClick = { duplicateSelectedParts() },
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                                modifier = Modifier.height(28.dp)
                                            ) { Text("Копия", style = MaterialTheme.typography.labelSmall) }
                                            FilledTonalButton(
                                                onClick = { showSnapDistanceDialog = true },
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                                modifier = Modifier.height(28.dp)
                                            ) { Text("Магнит", style = MaterialTheme.typography.labelSmall) }
                                            Button(
                                                onClick = { deleteTargetPartIndex = firstSelIdx; showDeleteChoiceDialog = true },
                                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                                modifier = Modifier.height(28.dp)
                                            ) { Text("Удалить", style = MaterialTheme.typography.labelSmall) }
                                        } else {
                                            Text("Выберите деталь на листе для управления", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                        }
                                        TextButton(
                                            onClick = { showFullScreenPartDrawer = false },
                                            contentPadding = PaddingValues(horizontal = 6.dp),
                                            modifier = Modifier.height(28.dp)
                                        ) { Text("✕", color = Color(0xFFF1F5F9)) }
                                    }
                                }
                            }
                        } else {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = showFullScreenPartDrawer,
                                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            ) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                                    color = Color(0xF2111827),
                                    shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                                    border = BorderStroke(1.dp, Color(0xFF38BDF8))
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(8.dp).verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text("Свойства детали", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color(0xFF38BDF8))
                                            TextButton(onClick = { showFullScreenPartDrawer = false }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Скрыть ✕") }
                                        }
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
                    }
                }
            }
        }
    }
    // === END БЛОК 10 ===


   // === БЛОК 11: ПРЕВЬЮ ДЕТАЛИ В БИБЛИОТЕКЕ И АНИМИРОВАННЫЙ ЭКРАН ЗАПУСКА ===
@Composable
fun PartPreviewThumbnail(part: DxfPart, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = Color(0xFF0B1120),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, Color(0xFF334155))
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(5.dp)) {
            val pw = part.width.toFloat().coerceAtLeast(1f)
            val ph = part.height.toFloat().coerceAtLeast(1f)
            val scale = minOf(size.width / pw, size.height / ph)
            val offX = (size.width - pw * scale) * 0.5f
            val offY = (size.height - ph * scale) * 0.5f

            fun toScreen(x: Double, y: Double): Offset =
                Offset((offX + x * scale).toFloat(), (offY + (part.height - y) * scale).toFloat())

            part.contours.forEach { contour ->
                val col = when {
                    contour.isEngraving -> Color(0xFFFACC15)
                    contour.isHole -> Color(0xFF38BDF8)
                    else -> Color(0xFF10B981)
                }
                contour.entities.forEach { entity ->
                    when (entity) {
                        is DxfEntity.Line -> drawLine(col, toScreen(entity.start.x, entity.start.y), toScreen(entity.end.x, entity.end.y), strokeWidth = 1.6f)
                        is DxfEntity.Arc -> {
                            val steps = if (entity.isFullCircle) 24 else 16
                            val sweep = if (entity.isFullCircle) {
                                360.0
                            } else if (entity.isClockwise) {
                                ((entity.startAngleDeg - entity.endAngleDeg + 360.0) % 360.0)
                            } else {
                                ((entity.endAngleDeg - entity.startAngleDeg + 360.0) % 360.0)
                            }
                            val dir = if (!entity.isFullCircle && entity.isClockwise) -1.0 else 1.0
                            var prev = toScreen(
                                entity.center.x + entity.radius * cos(Math.toRadians(entity.startAngleDeg)),
                                entity.center.y + entity.radius * sin(Math.toRadians(entity.startAngleDeg))
                            )
                            for (st in 1..steps) {
                                val a = Math.toRadians(entity.startAngleDeg + dir * sweep * st / steps)
                                val next = toScreen(entity.center.x + entity.radius * cos(a), entity.center.y + entity.radius * sin(a))
                                drawLine(col, prev, next, strokeWidth = 1.6f)
                                prev = next
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LaserSplashScreen(
    versionName: String,
    onFinished: () -> Unit
) {
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1900, easing = FastOutSlowInEasing)
        )
        delay(220)
        onFinished()
    }

    val p = progress.value
    val titleAlpha = ((p - 0.15f) / 0.45f).coerceIn(0f, 1f)
    val subAlpha = ((p - 0.50f) / 0.40f).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070B14)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val gridStep = 48.dp.toPx()
            var gx = 0f
            while (gx < w) {
                drawLine(Color(0x1138BDF8), Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                gx += gridStep
            }
            var gy = 0f
            while (gy < h) {
                drawLine(Color(0x1138BDF8), Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                gy += gridStep
            }

            val cx = w * 0.5f
            val cy = h * 0.42f
            val boxW = minOf(w * 0.72f, 290.dp.toPx())
            val boxH = 128.dp.toPx()
            val left = cx - boxW * 0.5f
            val right = cx + boxW * 0.5f
            val top = cy - boxH * 0.5f
            val bottom = cy + boxH * 0.5f

            val perimeter = 2f * (boxW + boxH)
            val cutDist = perimeter * (p / 0.85f).coerceIn(0f, 1f)

            var headPt = Offset(left, top)
            val path = Path().apply { moveTo(left, top) }
            var rem = cutDist

            if (rem > 0f) {
                val seg = minOf(rem, boxW)
                headPt = Offset(left + seg, top)
                path.lineTo(headPt.x, headPt.y)
                rem -= seg
            }
            if (rem > 0f) {
                val seg = minOf(rem, boxH)
                headPt = Offset(right, top + seg)
                path.lineTo(headPt.x, headPt.y)
                rem -= seg
            }
            if (rem > 0f) {
                val seg = minOf(rem, boxW)
                headPt = Offset(right - seg, bottom)
                path.lineTo(headPt.x, headPt.y)
                rem -= seg
            }
            if (rem > 0f) {
                val seg = minOf(rem, boxH)
                headPt = Offset(left, bottom - seg)
                path.lineTo(headPt.x, headPt.y)
            }

            drawPath(
                path = path,
                color = Color(0x4438BDF8),
                style = Stroke(width = 6.dp.toPx())
            )
            drawPath(
                path = path,
                color = Color(0xFF38BDF8),
                style = Stroke(width = 2.2.dp.toPx())
            )

            if (p < 0.92f) {
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0x8838BDF8), Color(0xFF7DD3FC)),
                        startY = top - 110.dp.toPx(),
                        endY = headPt.y
                    ),
                    start = Offset(headPt.x, top - 110.dp.toPx()),
                    end = headPt,
                    strokeWidth = 2.5.dp.toPx()
                )
                drawCircle(
                    color = Color(0x55F59E0B),
                    radius = 16.dp.toPx(),
                    center = headPt
                )
                drawCircle(
                    color = Color(0xFFFBBF24),
                    radius = 6.dp.toPx(),
                    center = headPt
                )
                drawCircle(
                    color = Color.White,
                    radius = 2.5.dp.toPx(),
                    center = headPt
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.offset(y = (-44).dp)
        ) {
            Text(
                text = "YVS TLN",
                fontSize = 36.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 4.sp,
                color = Color(0xFFF8FAFC).copy(alpha = titleAlpha)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "TRUMPF TruLaser 3030 CAD/CAM",
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 1.2.sp,
                color = Color(0xFF10B981).copy(alpha = subAlpha)
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Автор: Vasiliy Trumpf",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = Color(0xFF94A3B8).copy(alpha = subAlpha)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Версия $versionName",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF64748B).copy(alpha = subAlpha)
            )
        }
    }
}
// === END БЛОК 11 ===


// === БЛОК 12: МИНИАТЮРА-ПРЕВЬЮ КОНТУРА ДЕТАЛИ В БИБЛИОТЕКЕ ===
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
