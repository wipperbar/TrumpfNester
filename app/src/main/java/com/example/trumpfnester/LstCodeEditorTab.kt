package com.example.trumpfnester

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun LstCodeEditorTab(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    rawLstCodeText: String,
    onRawLstCodeChange: (String) -> Unit,
    currentCfg: SheetConfig,
    activeNestParts: List<DxfPart>,
    placedParts: List<PlacedPart>,
    loadedLstFileName: String?,
    onApplyParsedLst: (ParsedLstProgram) -> Unit,
    onRequestSaveLst: (String) -> Unit
) {
    val context = LocalContext.current
    var codeSubTabIndex by remember { mutableIntStateOf(0) }
    var hpBlockText by remember { mutableStateOf("") }
    var partSubBlocks by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var activeManualEntry by remember { mutableStateOf<ManualEntry?>(null) }
    var showFullManualDialog by remember { mutableStateOf(false) }

    // Пересобираем блоки при каждом изменении настроек (выпаривание, коррекция, прожиг и т.д.) или раскладки
    LaunchedEffect(selectedTab, rawLstCodeText, currentCfg, placedParts) {
        val sourceLst = rawLstCodeText.ifBlank {
            val progName = placedParts.firstOrNull { !it.isGridCut }?.part?.name?.take(12) ?: "TRUMPF_3030"
            TrumpfLstGenerator.generateLst(progName, currentCfg, activeNestParts, placedParts).also {
                onRawLstCodeChange(it)
            }
        }
        val blocks = TrumpfLstGenerator.extractEditableBlocks(sourceLst)
        hpBlockText = blocks.mainHpCode
        partSubBlocks = blocks.partSubCodes
    }

    val partTabNames = partSubBlocks.keys.toList()
    val allSubTabs = listOf("Раскладка (HP)") + partTabNames
    if (codeSubTabIndex >= allSubTabs.size) codeSubTabIndex = 0

    val currentEditorText = if (codeSubTabIndex == 0) {
        hpBlockText
    } else {
        val activePartName = partTabNames.getOrNull(codeSubTabIndex - 1) ?: ""
        partSubBlocks[activePartName] ?: ""
    }

    val detectedCommands = remember(currentEditorText) {
        TrumpfManualData.findCommandsInCode(currentEditorText)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("TRUMPF TruLaser 3030 — Код .LST", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            FilledTonalButton(
                onClick = { activeManualEntry = null; showFullManualDialog = true },
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) { Text("Справочник УП", maxLines = 1) }
        }

        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { onSelectTab(0) }, text = { Text("Раскрой") })
            Tab(selected = selectedTab == 1, onClick = { onSelectTab(1) }, text = { Text("Редактор .LST") })
            Tab(selected = selectedTab == 2, onClick = { onSelectTab(2) }, text = { Text("Конструктор") })
            Tab(selected = selectedTab == 3, onClick = { onSelectTab(3) }, text = { Text("Код .LST") })
        }

        ScrollableTabRow(
            selectedTabIndex = codeSubTabIndex,
            edgePadding = 0.dp
        ) {
            allSubTabs.forEachIndexed { idx, tabTitle ->
                Tab(
                    selected = codeSubTabIndex == idx,
                    onClick = { codeSubTabIndex = idx },
                    text = { Text(tabTitle, maxLines = 1) }
                )
            }
        }

        if (detectedCommands.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Команды в коде (нажмите для открытия страницы справочника):",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    detectedCommands.forEach { cmdEntry ->
                        SuggestionChip(
                            onClick = {
                                activeManualEntry = cmdEntry
                                showFullManualDialog = true
                            },
                            label = {
                                Text(
                                    text = cmdEntry.command,
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = {
                    val progName = placedParts.firstOrNull { !it.isGridCut }?.part?.name?.take(12) ?: "TRUMPF_3030"
                    val fresh = TrumpfLstGenerator.generateLst(progName, currentCfg, activeNestParts, placedParts)
                    onRawLstCodeChange(fresh)
                    val blocks = TrumpfLstGenerator.extractEditableBlocks(fresh)
                    hpBlockText = blocks.mainHpCode
                    partSubBlocks = blocks.partSubCodes
                    Toast.makeText(context, "Код обновлён из раскроя", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f)
            ) { Text("Из раскроя", maxLines = 1) }

            Button(
                onClick = {
                    val base = rawLstCodeText.ifBlank {
                        val progName = placedParts.firstOrNull { !it.isGridCut }?.part?.name?.take(12) ?: "TRUMPF_3030"
                        TrumpfLstGenerator.generateLst(progName, currentCfg, activeNestParts, placedParts)
                    }
                    val merged = TrumpfLstGenerator.mergeEditedBlocks(base, hpBlockText, partSubBlocks)
                    onRawLstCodeChange(merged)
                    val parsed = LstParser.parse(merged.byteInputStream(), loadedLstFileName ?: "edited.lst")
                    if (parsed.placedParts.isNotEmpty()) {
                        onApplyParsedLst(parsed)
                        onSelectTab(1)
                        Toast.makeText(context, "Правки применены на лист!", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Код сохранён в буфер программы", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text("Применить на лист", maxLines = 1) }
        }

        Button(
            onClick = {
                val base = rawLstCodeText.ifBlank {
                    val progName = placedParts.firstOrNull { !it.isGridCut }?.part?.name?.take(12) ?: "TRUMPF_3030"
                    TrumpfLstGenerator.generateLst(progName, currentCfg, activeNestParts, placedParts)
                }
                val merged = TrumpfLstGenerator.mergeEditedBlocks(base, hpBlockText, partSubBlocks)
                onRawLstCodeChange(merged)
                val baseName = loadedLstFileName?.substringBeforeLast(".") ?: "edited_program"
                onRequestSaveLst("$baseName.lst")
            },
            enabled = hpBlockText.isNotBlank() || partSubBlocks.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Сохранить в .LST") }

        if (codeSubTabIndex == 0) {
            OutlinedTextField(
                value = hpBlockText,
                onValueChange = { hpBlockText = it },
                label = { Text("Раскладка на листе и основные команды (HP)") },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        } else {
            val activePartName = partTabNames.getOrNull(codeSubTabIndex - 1) ?: ""
            val activePartCode = partSubBlocks[activePartName] ?: ""
            OutlinedTextField(
                value = activePartCode,
                onValueChange = { updated ->
                    partSubBlocks = partSubBlocks + (activePartName to updated)
                },
                label = { Text("Код резки детали: $activePartName") },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
    if (showFullManualDialog) {
        var manualSearch by remember { mutableStateOf("") }
        var selectedCat by remember { mutableStateOf(ManualCategory.ALL) }

        val filteredEntries = TrumpfManualData.entries.filter { entry ->
            val catMatch = selectedCat == ManualCategory.ALL || entry.category == selectedCat
            val q = manualSearch.trim().lowercase()
            val textMatch = q.isEmpty() ||
                entry.command.lowercase().contains(q) ||
                entry.title.lowercase().contains(q) ||
                entry.description.lowercase().contains(q)
            catMatch && textMatch
        }

        Dialog(
            onDismissRequest = { showFullManualDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Справочник программирования TRUMPF (Sinumerik 840D)",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { showFullManualDialog = false },
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) { Text("Закрыть") }
                    }

                    OutlinedTextField(
                        value = manualSearch,
                        onValueChange = { manualSearch = it },
                        label = { Text("Поиск по команде или описанию (например, TC_LASER_ON, прожиг)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ManualCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = selectedCat == cat,
                                onClick = { selectedCat = cat },
                                label = { Text(cat.label) }
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        activeManualEntry?.let { highlighted ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Выбранная команда: ${highlighted.command}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                        TextButton(onClick = { activeManualEntry = null }) { Text("Показать все") }
                                    }
                                    Text(highlighted.title, style = MaterialTheme.typography.titleSmall)
                                    Text("Синтаксис: ${highlighted.syntax}", style = MaterialTheme.typography.labelMedium)
                                    Text(highlighted.description, style = MaterialTheme.typography.bodySmall)
                                    Text("Параметры:\n${highlighted.parameters}", style = MaterialTheme.typography.bodySmall)
                                    Text("Пример в УП:\n${highlighted.example}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                }
                            }
                        }

                        filteredEntries.forEach { entry ->
                            if (entry.command != activeManualEntry?.command) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${entry.command} — ${entry.title}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                        Text("Синтаксис: ${entry.syntax}", style = MaterialTheme.typography.labelMedium)
                                        Text(entry.description, style = MaterialTheme.typography.bodySmall)
                                        Text("Параметры:\n${entry.parameters}", style = MaterialTheme.typography.bodySmall)
                                        Text("Пример:\n${entry.example}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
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



