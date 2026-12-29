package com.example.trumpfnester

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

// === БЛОК 1: ГЕНЕРАЦИЯ ЗАГОЛОВКА .LST, ПАРАМЕТРОВ ЛИСТА И ТАБЛИЦЫ ДЕТАЛЕЙ ===
object TrumpfLstGenerator {

    private data class PartTemplateKey(
        val name: String,
        val rotHundredths: Int,
        val mirrorX: Boolean,
        val mirrorY: Boolean,
        val isGrid: Boolean
    )

    private fun makeTemplateKey(p: PlacedPart): PartTemplateKey = PartTemplateKey(
        name = p.part.name,
        rotHundredths = (p.rotationAngle * 100.0).roundToInt(),
        mirrorX = p.mirrorX,
        mirrorY = p.mirrorY,
        isGrid = p.isGridCut
    )

    fun generateLst(
        programName: String,
        config: SheetConfig,
        parts: List<DxfPart>,
        placedParts: List<PlacedPart>
    ): String {
        val sb = StringBuilder()
        fun f2(v: Double) = String.format(Locale.US, "%.2f", v)
        fun f3(v: Double) = String.format(Locale.US, "%.3f", v)

        val dateStr = SimpleDateFormat("dd.MM.yyyy", Locale.US).format(Date())
        val cleanMainName = programName.replace(Regex("[^A-Za-z0-9_]"), "_").trim('_').take(24).ifEmpty { "TRUMPF3030" }
        val techTable = config.getTrumpfTechTable()
        val stats = CuttingCalculator.calculate(config, placedParts)
        val estMin = stats.estimatedMinutes.coerceAtLeast(0.01)
        val cutLenMm = stats.totalCutLengthM * 1000.0
        val thickTenths = (config.thickness * 10.0).roundToInt()
        val matGrade = "${config.metalType.materialCode}-$thickTenths"
        val sheetHdrThick = config.getSheetHeaderThickness()

        val orderedParts = NesterEngine.sortPartsForCutting(placedParts, config)
        val realPlaced = orderedParts.filter { !it.isGridCut }

        val uniqueKeys = orderedParts.map { makeTemplateKey(it) }.distinct()
        val subprogramMap = uniqueKeys.mapIndexed { idx, key ->
            val shortP = key.name.replace(Regex("[^A-Za-z0-9_]"), "").take(14).ifEmpty { "PART" }
            val subName = if (key.isGrid) "GRID_${idx + 1}" else "SP${idx + 1}$shortP"
            key to (subName to (101 + idx))
        }.toMap()

        sb.appendLine("BD")
        sb.appendLine("SET_METRIC")
        sb.appendLine("C")
        sb.appendLine("BEGIN_EINRICHTEPLAN_INFO")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,28")
        sb.appendLine("MM,AT,1,  10,1,1,,'Maschine'                              ,,'',T")
        sb.appendLine("MM,AT,1,  20,1,1,,'Typ'                                   ,,'',Z")
        sb.appendLine("MM,AT,1,  30,1,1,,'Steuerung'                             ,,'',T")
        sb.appendLine("MM,AT,1,  40,1,1,,'Variante'                              ,,'',Z")
        sb.appendLine("MM,AT,1,  50,1,1,,'Firma'                                 ,,'',T")
        sb.appendLine("MM,AT,1,  60,1,1,,'Programmnummer'                        ,,'',T")
        sb.appendLine("MM,AT,1,  70,1,1,,'Bearbeiter'                            ,,'',T")
        sb.appendLine("MM,AT,1,  80,1,1,,'Datum'                                 ,,'',T")
        sb.appendLine("MM,AT,1,  90,1,1,,'Auftragsname'                          ,,'',T")
        sb.appendLine("MM,AT,1, 100,1,1,,'Anzahl der Programmdurchlaeufe'        ,,'',Z")
        sb.appendLine("MM,AT,1, 110,1,1,,'Tafelname'                             ,,'',T")
        sb.appendLine("MM,AT,1, 120,1,1,,'Speicherbedarf'                        ,,'',Z")
        sb.appendLine("MM,AT,1, 130,1,1,,'Material-ID'                           ,,'',T")
        sb.appendLine("MM,AT,1, 140,1,1,,'Tafelgewicht'                          ,,'kg',Z")
        sb.appendLine("MM,AT,1, 150,1,1,,'Maschinenzeit'                         ,,'min',Z")
        sb.appendLine("MM,AT,1, 160,1,1,,'Bemerkung'                             ,,'',T")
        sb.appendLine("MM,AT,1, 170,1,1,,'Flag Automatisiert'                    ,,'Bool',Z")
        sb.appendLine("MM,AT,1, 180,1,1,,'Flag ToPsxxx-Programm'                 ,,'Bool',Z")
        sb.appendLine("MM,AT,1, 190,1,1,,'Einrichteplanfilename'                 ,,'',T")
        sb.appendLine("MM,AT,1, 200,1,1,,'Lagergutbezeichnung'                   ,,'',T")
        sb.appendLine("MM,AT,1, 210,1,1,,'Palettierungsflag'                     ,,'Bool',Z")
        sb.appendLine("MM,AT,1, 220,1,1,,'Palettierungmodus'                     ,,'',Z")
        sb.appendLine("MM,AT,1, 230,1,1,,'Palette putzen'                        ,,'Bool',Z")
        sb.appendLine("MM,AT,1, 240,1,1,,'Sauger putzen'                         ,,'Bool',Z")
        sb.appendLine("MM,AT,1, 250,1,1,,'SystemPalletType'                      ,,'',T")
        sb.appendLine("MM,AT,1, 260,1,1,,'Bearbeitungszeit PierceLine'           ,,'min',Z")
        sb.appendLine("MM,AT,1, 270,1,1,,'Schneidlaenge'                          ,,'mm',Z")
        sb.appendLine("MM,AT,1, 280,1,1,,'viewer name machine'                   ,,'',T")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'L20',1,'Sin 840D',1,'Vasiliy Trumpf','$cleanMainName','Vasiliy Trumpf','$dateStr',' ',")
        sb.appendLine("*  1,'C:\\dh\\topsmanu.dir\\$cleanMainName.lst',15000,'$matGrade',")
        sb.appendLine("*  ${f2(stats.sheetWeightKg)},${f2(estMin)},'  ',0,1,'','',0,1,1,1,'',${f2(estMin)},${f2(cutLenMm)},")
        sb.appendLine("*  'TruLaser 3030 (L20)'")
        sb.appendLine("C")
        sb.appendLine("ENDE_EINRICHTEPLAN_INFO")
        sb.appendLine("C")
        sb.appendLine("BEGIN_SHEET_TECH")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,14")
        sb.appendLine("MM,AT,1,  10,1,1,,'Tabellenidentifikator'                 ,,'',T")
        sb.appendLine("MM,AT,1,  20,1,1,,'Blechmass X'                           ,,'mm',Z")
        sb.appendLine("MM,AT,1,  30,1,1,,'Blechmass Y'                           ,,'mm',Z")
        sb.appendLine("MM,AT,1,  40,1,1,,'Blechmass Z'                           ,,'mm',Z")
        sb.appendLine("MM,AT,1, 200,1,1,,'TRUMPF-Kennung'                        ,,'',Z")
        sb.appendLine("MM,AT,1, 220,1,1,,'Blechmass X real'                      ,,'mm',Z")
        sb.appendLine("MM,AT,1, 230,1,1,,'Blechmass Y real'                      ,,'mm',Z")
        sb.appendLine("MM,AT,1, 240,1,1,,'Materialkennung'                       ,,'',T")
        sb.appendLine("MM,AT,1, 260,1,1,,'Werkstoffdichte'                       ,,'kg/dm3',Z")
        sb.appendLine("MM,AT,1, 280,1,1,,'Dynamikstufe'                          ,,'',Z")
        sb.appendLine("MM,AT,1, 290,1,1,,'Werkstoffkennung'                      ,,'',T")
        sb.appendLine("MM,AT,1, 370,1,1,,'AdvancedEvaporateSwitch'               ,,'',Z")
        sb.appendLine("MM,AT,1, 380,1,1,,'AdvancedEvaporateCircleRadius'         ,,'mm',Z")
        sb.appendLine("MM,AT,1, 390,1,1,,'Surface Optical Reflection Property'   ,,'',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'SHT-1',${f2(config.sheetWidth)},${f2(config.sheetHeight)},${f2(sheetHdrThick)},1,${f2(config.sheetWidth)},${f2(config.sheetHeight)},'$matGrade',${f3(config.metalType.density)},0.0,")
        sb.appendLine("*  '${config.metalType.isoGroup}',${if (config.filmEvaporation) 1 else 0},0.00,2")
        sb.appendLine("C")
        sb.appendLine("ENDE_SHEET_TECH")
        sb.appendLine("C")

        val measRangeX = if (config.loadType == SheetLoadType.VACUUM_WIDE) 150 else 50
        sb.appendLine("BEGIN_MACHINE_LOAD_DATA")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,9")
        sb.appendLine("MM,AT,1,  10,1,1,,'Load Name'                             ,,'',T")
        sb.appendLine("MM,AT,1,  50,1,1,,'Loading Type'                          ,,'',Z")
        sb.appendLine("MM,AT,1,  60,1,1,,'Calibration Active'                    ,,'Bool',Z")
        sb.appendLine("MM,AT,1, 100,1,1,,'Pallet Changer Type'                   ,,'',Z")
        sb.appendLine("MM,AT,1, 110,1,1,,'Sheet Stop'                            ,,'',Z")
        sb.appendLine("MM,AT,1, 120,1,1,,'Measure Sheet Position'                ,,'',Z")
        sb.appendLine("MM,AT,1, 130,1,1,,'Measuring Range X'                     ,,'mm',Z")
        sb.appendLine("MM,AT,1, 140,1,1,,'Measuring Range Y'                     ,,'mm',Z")
        sb.appendLine("MM,AT,1, 150,1,1,,'Measuring Corner'                      ,,'',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'SHL-1',1,1,1,1,${if (config.sheetMeasure) 1 else 0},$measRangeX.00,50.00,1")
        sb.appendLine("C")
        sb.appendLine("ENDE_MACHINE_LOAD_DATA")
        sb.appendLine("C")

        val mjActive = if (config.useMicrojoints) 1 else 0
        val mjSize = f2(config.microjointWidthMm)
        sb.appendLine("BEGIN_MICROJOINT")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,11")
        sb.appendLine("MM,AT,1,  10,1,1,,'DataSetName'                           ,,'',T")
        sb.appendLine("MM,AT,1, 100,1,1,,'MicroJointProgramActive'               ,,'Bool',Z")
        sb.appendLine("MM,AT,1, 110,1,1,,'AutomaticMicrojointActive'             ,,'Bool',Z")
        sb.appendLine("MM,AT,1, 120,1,1,,'MicroJointSizeSmallContour'            ,,'mm',Z")
        sb.appendLine("MM,AT,1, 130,1,1,,'MicroJointSizeMediumContour'           ,,'mm',Z")
        sb.appendLine("MM,AT,1, 140,1,1,,'MicroJointSizeLargeContour'            ,,'mm',Z")
        sb.appendLine("MM,AT,1, 150,1,1,,'AutomaticMicrojointMinimumContourExtensionInX',,'mm',Z")
        sb.appendLine("MM,AT,1, 160,1,1,,'AutomaticMicrojointMaximumContourExtensionInX',,'mm',Z")
        sb.appendLine("MM,AT,1, 170,1,1,,'AutomaticMicrojointMinimumContourExtensionInY',,'mm',Z")
        sb.appendLine("MM,AT,1, 180,1,1,,'AutomaticMicrojointMaximumContourExtensionInY',,'mm',Z")
        sb.appendLine("MM,AT,1, 190,1,1,,'PiercingTypeAfterMicrojoint'           ,,'',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'MIJO-1',$mjActive,0,$mjSize,$mjSize,$mjSize,-1,-1,-1,-1,11")
        sb.appendLine("C")
        sb.appendLine("ENDE_MICROJOINT")
        sb.appendLine("C")

        sb.appendLine("BEGIN_LTT_CALLS")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,1")
        sb.appendLine("MM,AT,1,  10,1,1,,'Tabellenidentifikator'            ,,'',T")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'$techTable'")
        sb.appendLine("C")
        sb.appendLine("ENDE_LTT_CALLS")
        sb.appendLine("C")

        val realUniqueKeys = realPlaced.map { makeTemplateKey(it) }.distinct()
        sb.appendLine("BEGIN_PARTS_IN_PROGRAM")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,8")
        sb.appendLine("MM,AT,1,  10,1,1,,'Hauptprogrammname'                     ,,'',T")
        sb.appendLine("MM,AT,1,  30,1,1,,'Part ID number'                        ,,'',Z")
        sb.appendLine("MM,AT,1,  50,1,1,,'Geometriedateiname'                    ,,'',T")
        sb.appendLine("MM,AT,1,  60,1,1,,'Anzahl'                                ,,'',Z")
        sb.appendLine("MM,AT,1,  70,1,1,,'Geometriedateiname (einfache Anzeige)' ,,'',T")
        sb.appendLine("MM,AT,1,  80,1,1,,'Bearbeitungszeit'                      ,,'min',Z")
        sb.appendLine("MM,AT,1, 130,1,1,,'Abmessung X'                           ,,'mm',Z")
        sb.appendLine("MM,AT,1, 140,1,1,,'Abmessung Y'                           ,,'mm',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,${realUniqueKeys.size}")
        realUniqueKeys.forEach { key ->
            val (subName, pId) = subprogramMap[key] ?: return@forEach
            val sample = realPlaced.first { makeTemplateKey(it) == key }
            val count = realPlaced.count { makeTemplateKey(it) == key }
            sb.appendLine("DA,'$cleanMainName',$pId,'$subName',$count,'${sample.part.name}',${f2(estMin / realPlaced.size.coerceAtLeast(1))},${f2(sample.part.width)},${f2(sample.part.height)}")
        }
        sb.appendLine("C")
        sb.appendLine("ENDE_PARTS_IN_PROGRAM")
        sb.appendLine("C")

        writeMainProgram(sb, cleanMainName, config, orderedParts, subprogramMap)
        return sb.toString()
    }
    // === END БЛОК 1 ===



    // === БЛОК 2: ГЛАВНАЯ ПРОГРАММА (HP) С ОСТАНОВОМ M01 И ВСТРОЕННОЙ ТАБЛИЦЕЙ LTT ===
    private fun writeMainProgram(
        sb: StringBuilder,
        progName: String,
        config: SheetConfig,
        orderedParts: List<PlacedPart>,
        subprogramMap: Map<PartTemplateKey, Pair<String, Int>>
    ) {
        fun f2(v: Double) = String.format(Locale.US, "%.2f", v)
        fun f3(v: Double) = String.format(Locale.US, "%.3f", v)

        sb.appendLine("BEGIN_PROGRAMM")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,7")
        sb.appendLine("MM,AT,1,  10,1,1,,'Programmnummer'                        ,,'',T")
        sb.appendLine("MM,AT,1,  20,1,1,,'Programmtyp'                           ,,'',T")
        sb.appendLine("MM,AT,1,  30,1,1,,'Bemerkung'                             ,,'',T")
        sb.appendLine("MM,AT,1,  40,1,1,,'Bearbeitungszeit'                      ,,'min',Z")
        sb.appendLine("MM,AT,1,  50,1,1,,'Dateityp'                              ,,'',T")
        sb.appendLine("MM,AT,1,  60,1,1,,'IncreasingRecordNumberFlag'            ,,'Bool',Z")
        sb.appendLine("MM,AT,1,  70,1,1,,'PartTypeIndex'                         ,,'',Z")
        sb.appendLine("C")

        val uniqueSubs = subprogramMap.values.toList()
        sb.appendLine("ZA,DA,${uniqueSubs.size + 1}")

        val techTable = config.getTrumpfTechTable()
        uniqueSubs.forEach { (subName, pId) ->
            val templatePlaced = orderedParts.first { makeTemplateKey(it) == subprogramMap.entries.first { e -> e.value.first == subName }.key }
            writeSubprogram(sb, subName, pId, templatePlaced.part, config, techTable, templatePlaced.isGridCut)
        }

        val stats = CuttingCalculator.calculate(config, orderedParts)
        sb.appendLine("DA,'$progName','HP','',${f2(stats.estimatedMinutes)},'LST',1,0")
        sb.appendLine("START_TEXT")
        var n = 10
        fun nextN(): String { val cur = "N$n"; n += 10; return cur }

        val nowDate = SimpleDateFormat("dd.MM.yyyy", Locale.US).format(Date())
        val nowTime = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        sb.appendLine("${nextN()} MSG(\"MAIN_PROGRAM,$progName\")")
        sb.appendLine("${nextN()} MSG(\"AUTHOR: VASILIY TRUMPF - TRULASER 3030\")")
        sb.appendLine("${nextN()} MSG(\"SHEET ${f2(config.getSheetHeaderThickness())} X ${f2(config.sheetWidth)} X ${f2(config.sheetHeight)} \")")
        sb.appendLine("${nextN()};(DATE: $nowDate TIME: $nowTime)")
        sb.appendLine("${nextN()}G71;METRIC_UNITS_MM")
        sb.appendLine("${nextN()}F141000;MAX_RAPID_FEED")
        if (config.useMicrojoints) {
            sb.appendLine("${nextN()}TC_MICROJOINT(\"MIJO-1\");ENABLE_MICROJOINTS")
        }
        if (config.prePierceAll) {
            sb.appendLine("${nextN()}TC_PCS_PIERCE;PRE_PIERCE_ALL_HOLES")
        }
        sb.appendLine("${nextN()}TC_POS_LEVEL(${String.format(Locale.US, "%.1f", config.posLevel)});HEAD_Z_HEIGHT_MM")
        sb.appendLine("${nextN()}TC_SHEET_TECH(\"SHT-1\");SHEET_SIZE_AND_THICKNESS")
        if (config.autoLoadSheet) {
            sb.appendLine("${nextN()}TC_SHEET_LOAD(\"SHL-1\");AUTO_LOAD_AND_MEASURE")
        }
        sb.appendLine("${nextN()};GOTOF ENTRY_LASER")

        var realInstanceCounter = 0
        orderedParts.forEachIndexed { idx, placed ->
            val key = makeTemplateKey(placed)
            val (subName, partId) = subprogramMap[key] ?: return@forEachIndexed
            val b = getPartBoundsMm(placed)
            val xRef = b[0]
            val yRef = (config.sheetHeight - b[3]).coerceAtLeast(0.0)

            sb.appendLine("${nextN()};ENTRY_LASER:")
            sb.appendLine("${nextN()};(PART_ID:$partId INSTANCE:${idx + 1})")
            sb.appendLine("${nextN()}X${f3(xRef)}Y${f3(yRef)}")
            if (abs(placed.rotationAngle) > 0.01) {
                sb.appendLine("${nextN()}ROT RPL=${f2(placed.rotationAngle)};ROTATE_PART_DEG")
            }
            sb.appendLine("${nextN()}$subName")
            if (abs(placed.rotationAngle) > 0.01) {
                sb.appendLine("${nextN()}ROT RPL=0")
            }
            sb.appendLine("${nextN()}TC_PART_END(${idx + 1})")
            if (!placed.isGridCut) {
                realInstanceCounter++
                if (realInstanceCounter == 1 && config.optionalStopFirstPart && orderedParts.count { !it.isGridCut } > 1) {
                    sb.appendLine("${nextN()}M01;OPTIONAL_STOP_FIRST_PART_CHECK")
                }
            }
        }

        sb.appendLine("${nextN()}TC_LASER_OFF(2)")
        sb.appendLine("${nextN()}TC_PART_END(-1)")
        sb.appendLine("${nextN()}M30")
        sb.appendLine("STOP_TEXT")
        sb.appendLine("C")
        sb.appendLine("ENDE_PROGRAMM")
        sb.appendLine("C")
        writeEmbeddedLttTable(sb, config, techTable)
        sb.appendLine("ED")
    }

    private fun writeEmbeddedLttTable(sb: StringBuilder, config: SheetConfig, techTable: String) {
        val matCode = if (config.metalType == MetalType.BLACK_STEEL) "St37-30" else "1.4301"
        val stdCode = if (config.metalType == MetalType.BLACK_STEEL) "1.0038" else "1.4301"
        val gasCode = if (config.metalType == MetalType.BLACK_STEEL) 1 else 2
        val kerfVal = String.format(Locale.US, "%.2f", config.getKerfWidthMm())
        val thickVal = String.format(Locale.US, "%.2f", config.thickness)
        val speedVal = when {
            config.thickness <= 1.5 -> "8.2"
            config.thickness <= 3.0 -> "5.0"
            config.thickness <= 6.0 -> "2.4"
            else -> "1.2"
        }
        val gasPress = if (config.metalType == MetalType.BLACK_STEEL) "0.6" else "14.0"

        sb.appendLine("BEGIN_LTT_STAMM")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,16")
        sb.appendLine("MM,AT,1,10,1,1,,'LT_ALL_TAB_NAME',,'',T")
        sb.appendLine("MM,AT,1,80,1,1,,'LT_ALL_MASCH_TYP',,'',T")
        sb.appendLine("MM,AT,1,90,1,1,,'LT_ALL_LASER_LSTG',,'W',Z")
        sb.appendLine("MM,AT,1,100,1,1,,'LT_ALL_MATERIAL',,'',T")
        sb.appendLine("MM,AT,1,110,1,1,,'LT_ALL_MAT_DICKE',,'mm',Z")
        sb.appendLine("MM,AT,1,220,1,1,,'LT_SCH_GASART',,'',Z")
        sb.appendLine("MM,AT,1,240,1,1,,'LT_SCH_GR_SPALT',,'mm',Z")
        sb.appendLine("MM,AT,1,250,1,1,,'LT_SCH_GR_NOR_LSTG',,'W',Z")
        sb.appendLine("MM,AT,1,270,1,1,,'LT_SCH_GR_NOR_GESCHW',,'m/min',Z")
        sb.appendLine("MM,AT,1,290,1,1,,'LT_SCH_GR_NOR_GASDRUCK',,'bar',Z")
        sb.appendLine("MM,AT,1,350,1,1,,'LT_SCH_MI_SPALT',,'mm',Z")
        sb.appendLine("MM,AT,1,360,1,1,,'LT_SCH_MI_NOR_LSTG',,'W',Z")
        sb.appendLine("MM,AT,1,380,1,1,,'LT_SCH_MI_NOR_GESCHW',,'m/min',Z")
        sb.appendLine("MM,AT,1,460,1,1,,'LT_SCH_KL_SPALT',,'mm',Z")
        sb.appendLine("MM,AT,1,470,1,1,,'LT_SCH_KL_NOR_LSTG',,'W',Z")
        sb.appendLine("MM,AT,1,2290,1,1,,'LT_MATERIAL_STANDARD',,'',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'$techTable','TC23',3200,'$matCode',$thickVal,$gasCode,$kerfVal,3000,$speedVal,$gasPress,$kerfVal,2600,$speedVal,$kerfVal,2000,'$stdCode'")
        sb.appendLine("C")
        sb.appendLine("ENDE_LTT_STAMM")
        sb.appendLine("C")
    }
    // === END БЛОК 2 ===

    // === БЛОК 3: ПОДПРОГРАММА ДЕТАЛИ (ВРЕЗКА ПО ДУГЕ В СЕРЕДИНУ ГРАНИ, ИМПУЛЬС ДЛЯ МАЛЫХ ОТВЕРСТИЙ И МИКРОПЕРЕМЫЧКИ) ===
    private fun writeSubprogram(
        sb: StringBuilder,
        subName: String,
        partId: Int,
        part: DxfPart,
        config: SheetConfig,
        techTable: String,
        isGrid: Boolean
    ) {
        fun f3(v: Double) = String.format(Locale.US, "%.3f", v)

        sb.appendLine("DA,'$subName','UP','',0.10,'LST',1,0")
        sb.appendLine("START_TEXT")
        var n = 10
        fun nextN(): String { val cur = "N$n"; n += 10; return cur }

        sb.appendLine("${nextN()} MSG(\"SUBPROGRAM,$subName\")")
        sb.appendLine("${nextN()}G91;INCREMENTAL_COORDS")
        sb.appendLine("${nextN()};(PART_ID:$partId)")
        if (!isGrid) {
            sb.appendLine("${nextN()}TC_POS_LEVEL(${String.format(Locale.US, "%.1f", config.posLevel)});HEAD_Z_HEIGHT_MM")
        }

        val orderedContours = part.contours.sortedWith(
            compareByDescending<DxfContour> { it.isEngraving }.thenByDescending { it.isHole }
        )

        var curX = 0.0
        var curY = 0.0
        val halfKerf = config.getKerfWidthMm() / 2.0

        orderedContours.forEachIndexed { cIdx, contour ->
            if (contour.entities.isEmpty()) return@forEachIndexed
            sb.appendLine("${nextN()};(CONTOUR:${cIdx + 1})")

            if (contour.isEngraving) {
                val firstEnt = contour.entities.first()
                val startPt = firstEnt.start
                val dxMove = startPt.x - curX
                val dyMove = startPt.y - curY
                if (abs(dxMove) > 0.001 || abs(dyMove) > 0.001) {
                    sb.appendLine("${nextN()}G00X${f3(dxMove)}Y${f3(dyMove)}")
                    curX = startPt.x; curY = startPt.y
                }
                if (config.markingMode == MarkingMode.CENTER_PUNCH) {
                    val punchPoints = mutableListOf(startPt)
                    contour.entities.forEach { ent ->
                        if (hypot(ent.end.x - punchPoints.last().x, ent.end.y - punchPoints.last().y) > 0.5) {
                            punchPoints.add(ent.end)
                        }
                    }
                    punchPoints.forEachIndexed { pIdx, pt ->
                        if (pIdx > 0) {
                            sb.appendLine("${nextN()}G00X${f3(pt.x - curX)}Y${f3(pt.y - curY)}")
                            curX = pt.x; curY = pt.y
                        }
                        sb.appendLine("${nextN()}TC_LASER_ON(11,\"$techTable\",0,${config.markingMode.speedCode});${config.markingMode.comment}")
                        sb.appendLine("${nextN()}G01X0.000Y0.000")
                        sb.appendLine("${nextN()}TC_LASER_OFF(3);${config.markingMode.comment}_ENDE")
                    }
                } else {
                    sb.appendLine("${nextN()}TC_LASER_ON(11,\"$techTable\",0,${config.markingMode.speedCode});${config.markingMode.comment}")
                    contour.entities.forEach { entity ->
                        val (nx, ny) = emitEntityMove(sb, entity, curX, curY, ::nextN, ::f3)
                        curX = nx; curY = ny
                    }
                    sb.appendLine("${nextN()}TC_LASER_OFF(3);${config.markingMode.comment}_ENDE")
                }
                return@forEachIndexed
            }

            val isHole = contour.isHole
            val rawCcw = isContourCcw(contour)
            val needReverse = when (config.contourDirection) {
                ContourCutDirection.AUTO -> if (isHole) !rawCcw else rawCcw
                ContourCutDirection.CLOCKWISE -> rawCcw
                ContourCutDirection.COUNTER_CLOCKWISE -> !rawCcw
            }
            val directedContour = if (needReverse) reverseContourEntities(contour) else contour
            val isCcw = isContourCcw(directedContour)
            val offsetList = if (!config.kerfCorrection && !isGrid && halfKerf > 0.001) {
                offsetContourEntities(directedContour, if (isHole) -halfKerf else halfKerf, isCcw)
            } else {
                directedContour.entities
            }
            val workEntities = if (isGrid) offsetList else reorderContourToMidLongestEdge(offsetList)

            val startPt = workEntities.first().start
            val contourSpan = computeContourMaxSpan(workEntities)
            val isMicroThickHole = !isGrid && isHole && config.thickness >= 6.0 && contourSpan < config.thickness

            val rawLeadLen = if (isGrid) 0.0 else if (isHole) config.holeLeadInLength else config.outerLeadInLength
            val leadPlan = if (isGrid) {
                LeadInPlan(startPt, startPt, false, 0.0, 0.0, false)
            } else {
                computeLeadInPlan(workEntities, startPt, rawLeadLen, isHole, isCcw, config.arcLeadIn && !isMicroThickHole, isMicroThickHole)
            }
            val piercePt = leadPlan.piercePt

            if (config.filmEvaporation && !isGrid) {
                val dxVap = piercePt.x - curX
                val dyVap = piercePt.y - curY
                if (abs(dxVap) > 0.001 || abs(dyVap) > 0.001) {
                    sb.appendLine("${nextN()}G00X${f3(dxVap)}Y${f3(dyVap)}")
                    curX = piercePt.x; curY = piercePt.y
                }
                sb.appendLine("${nextN()}TC_LASER_ON(11,\"$techTable\",0,400);ABDAMPFEN_SprintLine")
                val dxLeadV = startPt.x - curX
                val dyLeadV = startPt.y - curY
                if (abs(dxLeadV) > 0.001 || abs(dyLeadV) > 0.001) {
                    sb.appendLine("${nextN()}G01X${f3(dxLeadV)}Y${f3(dyLeadV)}")
                    curX = startPt.x; curY = startPt.y
                }
                workEntities.forEach { entity ->
                    val (nx, ny) = emitEntityMove(sb, entity, curX, curY, ::nextN, ::f3)
                    curX = nx; curY = ny
                }
                sb.appendLine("${nextN()}TC_LASER_OFF(3);ABDAMPFEN-ENDE_SprintLine")
            }

            val dxMove = piercePt.x - curX
            val dyMove = piercePt.y - curY
            if (abs(dxMove) > 0.001 || abs(dyMove) > 0.001) {
                sb.appendLine("${nextN()}G00X${f3(dxMove)}Y${f3(dyMove)}")
                curX = piercePt.x; curY = piercePt.y
            }

            val baseCutType = when {
                isGrid -> 100
                isMicroThickHole -> 300
                contourSpan < 25.0 -> 300
                contourSpan < 80.0 -> 200
                else -> 100
            }
            val effectivePierceCode = if (isMicroThickHole) 12 else config.pierceMode.code
            val speedFlag = if (config.sprintLineCut && !isMicroThickHole) baseCutType + 10 else baseCutType
            val comment = when {
                isMicroThickHole -> ";PULSE_MICRO_HOLE"
                config.sprintLineCut -> ";SprintLine"
                else -> ";LTT2"
            }
            sb.appendLine("${nextN()}TC_LASER_ON(9,\"$techTable\",$effectivePierceCode,$speedFlag)$comment")

            if (config.kerfCorrection && !isGrid) {
                val corrSide = when {
                    !isHole && !isCcw -> "T_LEFT"
                    !isHole && isCcw -> "T_RIGHT"
                    isHole && isCcw -> "T_LEFT"
                    else -> "T_RIGHT"
                }
                sb.appendLine("${nextN()}TC_LASERCORR_ON($corrSide)")
            }

            val dxLead = startPt.x - curX
            val dyLead = startPt.y - curY
            if (hypot(dxLead, dyLead) > 0.001) {
                if (leadPlan.useArc) {
                    val gArc = if (leadPlan.arcClockwise) "G02" else "G03"
                    val iPart = if (abs(leadPlan.iRel) > 0.0005) "I${f3(leadPlan.iRel)}" else ""
                    val jPart = if (abs(leadPlan.jRel) > 0.0005) "J${f3(leadPlan.jRel)}" else ""
                    sb.appendLine("${nextN()}$gArc" + "X${f3(dxLead)}Y${f3(dyLead)}$iPart$jPart")
                } else {
                    sb.appendLine("${nextN()}G01X${f3(dxLead)}Y${f3(dyLead)}")
                }
                curX = startPt.x; curY = startPt.y
            }
            val applyMj = config.useMicrojoints && !isGrid && !isHole && config.microjointWidthMm > 0.05
            val mjGap = config.microjointWidthMm.coerceIn(0.1, 5.0)
            val oppIdx = if (applyMj && config.microjointPlacement == MicrojointPlacement.END_AND_OPPOSITE && workEntities.size >= 2) {
                findOppositeEntityIndex(workEntities, startPt)
            } else -1

            workEntities.forEachIndexed { eIdx, entity ->
                if (config.cornerCooling && !isGrid && eIdx > 0 && entity is DxfEntity.Line) {
                    val prevEnt = workEntities[eIdx - 1]
                    if (prevEnt is DxfEntity.Line && isSharpCorner(prevEnt, entity)) {
                        sb.appendLine("${nextN()}TC_WAIT(0,0);CORNER_COOLING")
                    }
                }
                val isLastEnt = (eIdx == workEntities.lastIndex)
                if (applyMj && eIdx == oppIdx && entity is DxfEntity.Line) {
                    val segLen = hypot(entity.end.x - entity.start.x, entity.end.y - entity.start.y)
                    if (segLen > mjGap * 2.5) {
                        val ux = (entity.end.x - entity.start.x) / segLen
                        val uy = (entity.end.y - entity.start.y) / segLen
                        val halfCut = (segLen - mjGap) / 2.0
                        val pBefore = Point2D(entity.start.x + ux * halfCut, entity.start.y + uy * halfCut)
                        val pAfter = Point2D(entity.end.x - ux * halfCut, entity.end.y - uy * halfCut)
                        val (nx1, ny1) = emitEntityMove(sb, DxfEntity.Line(entity.start, pBefore), curX, curY, ::nextN, ::f3)
                        curX = nx1; curY = ny1
                        sb.appendLine("${nextN()}TC_LASER_OFF(3);MICROJOINT_OPPOSITE_${f3(mjGap)}MM")
                        sb.appendLine("${nextN()}G00X${f3(pAfter.x - curX)}Y${f3(pAfter.y - curY)}")
                        curX = pAfter.x; curY = pAfter.y
                        sb.appendLine("${nextN()}TC_LASER_ON(9,\"$techTable\",11,$speedFlag);RESUME_AFTER_MJ")
                        val (nx2, ny2) = emitEntityMove(sb, DxfEntity.Line(pAfter, entity.end), curX, curY, ::nextN, ::f3)
                        curX = nx2; curY = ny2
                        return@forEachIndexed
                    }
                }
                if (applyMj && isLastEnt && entity is DxfEntity.Line) {
                    val segLen = hypot(entity.end.x - entity.start.x, entity.end.y - entity.start.y)
                    if (segLen > mjGap * 1.8) {
                        val ux = (entity.end.x - entity.start.x) / segLen
                        val uy = (entity.end.y - entity.start.y) / segLen
                        val pStop = Point2D(entity.end.x - ux * mjGap, entity.end.y - uy * mjGap)
                        val (nx, ny) = emitEntityMove(sb, DxfEntity.Line(entity.start, pStop), curX, curY, ::nextN, ::f3)
                        curX = nx; curY = ny
                        sb.appendLine("${nextN()};MICROJOINT_END_${f3(mjGap)}MM")
                        return@forEachIndexed
                    }
                }
                val (nx, ny) = emitEntityMove(sb, entity, curX, curY, ::nextN, ::f3)
                curX = nx; curY = ny
            }

            if (isGrid) {
                sb.appendLine("${nextN()}G822")
            }
            sb.appendLine("${nextN()}TC_LASER_OFF(${config.transitionMode.code});${config.transitionMode.comment}")
        }

        if (abs(curX) > 0.001 || abs(curY) > 0.001) {
            sb.appendLine("${nextN()}G00X${f3(-curX)}Y${f3(-curY)};RETURN_TO_PART_ZERO")
        }
        sb.appendLine("${nextN()}G01;LINEAR_MODE")
        sb.appendLine("${nextN()}G90;ABSOLUTE_COORDS")
        sb.appendLine("${nextN()}M17;END_SUBPROGRAM")
        sb.appendLine("${nextN()}M02;PROGRAM_STOP")
        sb.appendLine("STOP_TEXT")
    }
    // === END БЛОК 3 ===


    // === БЛОК 4: ГЕОМЕТРИЧЕСКИЕ ФУНКЦИИ (ВРЕЗКА ПО ДУГЕ В СЕРЕДИНУ ГРАНИ, CW/CCW, УГЛЫ И КЕРФ) ===
    private data class LeadInPlan(
        val piercePt: Point2D,
        val entryPt: Point2D,
        val useArc: Boolean,
        val iRel: Double,
        val jRel: Double,
        val arcClockwise: Boolean
    )

    private fun reorderContourToMidLongestEdge(entities: List<DxfEntity>): List<DxfEntity> {
        if (entities.isEmpty()) return entities
        val first = entities.first()
        if (first is DxfEntity.Arc && first.isFullCircle) return entities

        var bestIdx = -1
        var bestLen = 1.5
        entities.forEachIndexed { idx, e ->
            if (e is DxfEntity.Line) {
                val len = hypot(e.end.x - e.start.x, e.end.y - e.start.y)
                if (len > bestLen) {
                    bestLen = len
                    bestIdx = idx
                }
            }
        }
        if (bestIdx == -1) return entities
        val target = entities[bestIdx] as DxfEntity.Line
        val midPt = Point2D((target.start.x + target.end.x) * 0.5, (target.start.y + target.end.y) * 0.5)
        val secondHalf = DxfEntity.Line(midPt, target.end)
        val firstHalf = DxfEntity.Line(target.start, midPt)

        val result = ArrayList<DxfEntity>(entities.size + 1)
        result.add(secondHalf)
        for (i in (bestIdx + 1) until entities.size) result.add(entities[i])
        for (i in 0 until bestIdx) result.add(entities[i])
        result.add(firstHalf)
        return result
    }

    private fun computeLeadInPlan(
        entities: List<DxfEntity>,
        startPt: Point2D,
        leadLen: Double,
        isHole: Boolean,
        isCcw: Boolean,
        wantArc: Boolean,
        isMicroThickHole: Boolean
    ): LeadInPlan {
        if (entities.isEmpty()) return LeadInPlan(startPt, startPt, false, 0.0, 0.0, false)
        val first = entities.first()
        if (first is DxfEntity.Arc && first.isFullCircle) {
            val effLead = if (isMicroThickHole) first.radius else leadLen.coerceAtMost(first.radius * 0.85)
            val pr = if (isHole) (first.radius - effLead).coerceAtLeast(0.0) else (first.radius + effLead)
            val pPt = Point2D(first.center.x + pr, first.center.y)
            return LeadInPlan(pPt, startPt, false, 0.0, 0.0, false)
        }
        if (leadLen <= 0.01) return LeadInPlan(startPt, startPt, false, 0.0, 0.0, false)

        val dx = first.end.x - first.start.x
        val dy = first.end.y - first.start.y
        val len = hypot(dx, dy).takeIf { it > 1e-5 } ?: return LeadInPlan(startPt, startPt, false, 0.0, 0.0, false)
        val tx = dx / len
        val ty = dy / len
        val outX = ty * (if (isCcw) 1.0 else -1.0)
        val outY = -tx * (if (isCcw) 1.0 else -1.0)
        val sideSign = if (isHole) -1.0 else 1.0
        val nx = outX * sideSign
        val ny = outY * sideSign

        val effLead = leadLen.coerceAtMost(len * 0.85).coerceAtLeast(0.4)
        if (wantArc && effLead >= 0.6) {
            val arcCenter = Point2D(startPt.x + nx * effLead, startPt.y + ny * effLead)
            val pPt = Point2D(arcCenter.x - tx * effLead, arcCenter.y - ty * effLead)
            val iRel = arcCenter.x - pPt.x
            val jRel = arcCenter.y - pPt.y
            val v1x = pPt.x - arcCenter.x; val v1y = pPt.y - arcCenter.y
            val v2x = startPt.x - arcCenter.x; val v2y = startPt.y - arcCenter.y
            val cross = v1x * v2y - v1y * v2x
            return LeadInPlan(pPt, startPt, useArc = true, iRel = iRel, jRel = jRel, arcClockwise = cross < 0.0)
        }
        val pPt = Point2D(startPt.x + nx * effLead, startPt.y + ny * effLead)
        return LeadInPlan(pPt, startPt, false, 0.0, 0.0, false)
    }

    private fun computeContourMaxSpan(entities: List<DxfEntity>): Double {
        if (entities.isEmpty()) return 100.0
        var minX = Double.POSITIVE_INFINITY; var minY = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY; var maxY = Double.NEGATIVE_INFINITY
        entities.forEach { e ->
            when (e) {
                is DxfEntity.Line -> {
                    minX = minOf(minX, e.start.x, e.end.x); minY = minOf(minY, e.start.y, e.end.y)
                    maxX = maxOf(maxX, e.start.x, e.end.x); maxY = maxOf(maxY, e.start.y, e.end.y)
                }
                is DxfEntity.Arc -> {
                    if (e.isFullCircle) {
                        minX = minOf(minX, e.center.x - e.radius); maxX = maxOf(maxX, e.center.x + e.radius)
                        minY = minOf(minY, e.center.y - e.radius); maxY = maxOf(maxY, e.center.y + e.radius)
                    } else {
                        minX = minOf(minX, e.start.x, e.end.x); minY = minOf(minY, e.start.y, e.end.y)
                        maxX = maxOf(maxX, e.start.x, e.end.x); maxY = maxOf(maxY, e.start.y, e.end.y)
                    }
                }
            }
        }
        return if (minX.isFinite()) maxOf(maxX - minX, maxY - minY) else 100.0
    }

    private fun isSharpCorner(l1: DxfEntity.Line, l2: DxfEntity.Line): Boolean {
        val v1x = l1.end.x - l1.start.x; val v1y = l1.end.y - l1.start.y
        val v2x = l2.end.x - l2.start.x; val v2y = l2.end.y - l2.start.y
        val len1 = hypot(v1x, v1y); val len2 = hypot(v2x, v2y)
        if (len1 < 0.2 || len2 < 0.2) return false
        val cosAng = ((v1x * v2x + v1y * v2y) / (len1 * len2)).coerceIn(-1.0, 1.0)
        val turnAngleDeg = Math.toDegrees(acos(cosAng))
        return turnAngleDeg > 105.0
    }

    private fun reverseContourEntities(contour: DxfContour): DxfContour {
        val rev = contour.entities.asReversed().map { e ->
            when (e) {
                is DxfEntity.Line -> DxfEntity.Line(e.end, e.start)
                is DxfEntity.Arc -> if (e.isFullCircle) e else e.copy(
                    start = e.end,
                    end = e.start,
                    startAngleDeg = e.endAngleDeg,
                    endAngleDeg = e.startAngleDeg,
                    isClockwise = !e.isClockwise
                )
            }
        }
        return contour.copy(entities = rev)
    }

    private fun isContourCcw(contour: DxfContour): Boolean {
        var area2 = 0.0
        contour.entities.forEach { e ->
            area2 += (e.start.x * e.end.y - e.end.x * e.start.y)
        }
        return area2 >= 0.0
    }

    private fun emitEntityMove(
        sb: StringBuilder,
        entity: DxfEntity,
        curX: Double,
        curY: Double,
        nextN: () -> String,
        f3: (Double) -> String
    ): Pair<Double, Double> {
        return when (entity) {
            is DxfEntity.Line -> {
                val dx = entity.end.x - curX
                val dy = entity.end.y - curY
                if (abs(dx) > 0.0005 || abs(dy) > 0.0005) {
                    sb.appendLine("${nextN()}G01X${f3(dx)}Y${f3(dy)}")
                }
                entity.end.x to entity.end.y
            }
            is DxfEntity.Arc -> {
                if (entity.isFullCircle) {
                    val iRel = entity.center.x - curX
                    val jRel = entity.center.y - curY
                    val iPart = if (abs(iRel) > 0.0005) "I${f3(iRel)}" else ""
                    val jPart = if (abs(jRel) > 0.0005) "J${f3(jRel)}" else ""
                    sb.appendLine("${nextN()}G03$iPart$jPart")
                    curX to curY
                } else {
                    val dx = entity.end.x - curX
                    val dy = entity.end.y - curY
                    val iRel = entity.center.x - curX
                    val jRel = entity.center.y - curY
                    val gCode = if (entity.isClockwise) "G02" else "G03"
                    val iPart = if (abs(iRel) > 0.0005) "I${f3(iRel)}" else ""
                    val jPart = if (abs(jRel) > 0.0005) "J${f3(jRel)}" else ""
                    sb.appendLine("${nextN()}$gCode" + "X${f3(dx)}Y${f3(dy)}$iPart$jPart")
                    entity.end.x to entity.end.y
                }
            }
        }
    }

    private fun offsetContourEntities(contour: DxfContour, offsetDist: Double, isCcw: Boolean): List<DxfEntity> {
        if (abs(offsetDist) < 1e-4) return contour.entities
        return contour.entities.map { e ->
            when (e) {
                is DxfEntity.Line -> {
                    val dx = e.end.x - e.start.x
                    val dy = e.end.y - e.start.y
                    val len = hypot(dx, dy).takeIf { it > 1e-6 } ?: return@map e
                    val nx = (dy / len) * (if (isCcw) 1.0 else -1.0) * offsetDist
                    val ny = (-dx / len) * (if (isCcw) 1.0 else -1.0) * offsetDist
                    DxfEntity.Line(Point2D(e.start.x + nx, e.start.y + ny), Point2D(e.end.x + nx, e.end.y + ny))
                }
                is DxfEntity.Arc -> {
                    val newR = (e.radius + offsetDist).coerceAtLeast(0.2)
                    if (e.isFullCircle) {
                        e.copy(radius = newR, start = Point2D(e.center.x + newR, e.center.y), end = Point2D(e.center.x + newR, e.center.y))
                    } else {
                        val sRad = Math.toRadians(e.startAngleDeg)
                        val eRad = Math.toRadians(e.endAngleDeg)
                        e.copy(
                            radius = newR,
                            start = Point2D(e.center.x + newR * cos(sRad), e.center.y + newR * sin(sRad)),
                            end = Point2D(e.center.x + newR * cos(eRad), e.center.y + newR * sin(eRad))
                        )
                    }
                }
            }
        }
    }

    private fun findOppositeEntityIndex(entities: List<DxfEntity>, startPt: Point2D): Int {
        var bestIdx = -1
        var maxDist = 0.0
        entities.dropLast(1).forEachIndexed { idx, ent ->
            if (ent is DxfEntity.Line) {
                val mx = (ent.start.x + ent.end.x) * 0.5
                val my = (ent.start.y + ent.end.y) * 0.5
                val d = hypot(mx - startPt.x, my - startPt.y)
                if (d > maxDist) {
                    maxDist = d
                    bestIdx = idx
                }
            }
        }
        return bestIdx
    }
    // === END БЛОК 4 ===


  
    // === БЛОК 5: ОБМЕН БЛОКАМИ КОДА С РЕДАКТОРОМ .LST И СОХРАНЕНИЕ ТОЧНОГО РЕГИСТРА ИМЕНИ ===
    fun applySavedFileName(lstText: String, rawFileName: String): String {
        val cleanName = rawFileName.substringBeforeLast(".")
            .replace(Regex("[^A-Za-z0-9_]"), "_")
            .trim('_')
            .take(24)
            .ifEmpty { "TRUMPF3030" }

        val oldHpName = Regex("""DA,'([^']+)','HP'""").find(lstText)?.groupValues?.get(1) ?: return lstText
        if (oldHpName == cleanName) return lstText

        return lstText
            .replace("'$oldHpName'", "'$cleanName'")
            .replace("\\$oldHpName.lst", "\\$cleanName.lst")
            .replace("MAIN_PROGRAM,$oldHpName", "MAIN_PROGRAM,$cleanName")
    }

    data class LstCodeBlocks(
        val mainHpCode: String,
        val partSubCodes: Map<String, String>
    )

    fun extractEditableBlocks(fullLst: String): LstCodeBlocks {
        val lines = fullLst.lines()
        var mainHp = ""
        val subTexts = mutableMapOf<String, String>()

        var inPartsSec = false
        val partNamesByIdx = mutableMapOf<Int, String>()
        for (raw in lines) {
            val l = raw.trim()
            if (l == "BEGIN_PARTS_IN_PROGRAM") { inPartsSec = true; continue }
            if (l == "ENDE_PARTS_IN_PROGRAM") { inPartsSec = false; continue }
            if (inPartsSec && l.startsWith("DA,")) {
                val cols = l.split(",")
                val pName = cols.getOrNull(7)?.trim('\'', ' ') ?: ""
                val pIdx = cols.getOrNull(20)?.trim()?.toIntOrNull()
                if (pIdx != null && pName.isNotEmpty() && !pName.startsWith("@")) {
                    partNamesByIdx[pIdx] = pName
                }
            }
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.startsWith("DA,") && (line.contains("'HP'") || line.contains("'UP'"))) {
                val isHp = line.contains("'HP'")
                val title = line.substringAfter("DA,'").substringBefore("'")
                while (i < lines.size && lines[i].trim() != "START_TEXT") i++
                i++
                val body = StringBuilder()
                var detectedIdx: Int? = null
                while (i < lines.size && lines[i].trim() != "STOP_TEXT") {
                    val cur = lines[i]
                    Regex("""(?:PART_ID|НОМЕР ДЕТАЛИ)\s*:\s*(\d+)""").find(cur)?.let { m ->
                        detectedIdx = m.groupValues[1].toIntOrNull()
                    }
                    body.appendLine(cur)
                    i++
                }
                if (isHp) {
                    mainHp = body.toString().trimEnd()
                } else {
                    val humanName = detectedIdx?.let { partNamesByIdx[it] } ?: title
                    if (!subTexts.containsKey(humanName)) {
                        subTexts[humanName] = body.toString().trimEnd()
                    }
                }
            }
            i++
        }
        return LstCodeBlocks(mainHp, subTexts)
    }

    fun mergeEditedBlocks(
        baseFullLst: String,
        editedHp: String,
        editedPartSubs: Map<String, String>
    ): String {
        val lines = baseFullLst.lines()
        val partNamesByIdx = mutableMapOf<Int, String>()
        var inPartsSec = false
        for (raw in lines) {
            val l = raw.trim()
            if (l == "BEGIN_PARTS_IN_PROGRAM") { inPartsSec = true; continue }
            if (l == "ENDE_PARTS_IN_PROGRAM") { inPartsSec = false; continue }
            if (inPartsSec && l.startsWith("DA,")) {
                val cols = l.split(",")
                val pName = cols.getOrNull(7)?.trim('\'', ' ') ?: ""
                val pIdx = cols.getOrNull(20)?.trim()?.toIntOrNull()
                if (pIdx != null && pName.isNotEmpty() && !pName.startsWith("@")) {
                    partNamesByIdx[pIdx] = pName
                }
            }
        }

        val out = StringBuilder()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.startsWith("DA,") && (line.contains("'HP'") || line.contains("'UP'"))) {
                val isHp = line.contains("'HP'")
                val title = line.substringAfter("DA,'").substringBefore("'")
                out.appendLine(lines[i])
                i++
                while (i < lines.size && lines[i].trim() != "START_TEXT") {
                    out.appendLine(lines[i])
                    i++
                }
                if (i < lines.size) out.appendLine(lines[i])
                i++
                val origBody = mutableListOf<String>()
                var detectedIdx: Int? = null
                while (i < lines.size && lines[i].trim() != "STOP_TEXT") {
                    val cur = lines[i]
                    Regex("""(?:PART_ID|НОМЕР ДЕТАЛИ)\s*:\s*(\d+)""").find(cur)?.let { m ->
                        detectedIdx = m.groupValues[1].toIntOrNull()
                    }
                    origBody.add(cur)
                    i++
                }
                if (isHp) {
                    out.appendLine(editedHp.trimEnd())
                } else {
                    val humanName = detectedIdx?.let { partNamesByIdx[it] } ?: title
                    val replacement = editedPartSubs[humanName]
                    if (replacement != null) out.appendLine(replacement.trimEnd())
                    else origBody.forEach { out.appendLine(it) }
                }
                if (i < lines.size) out.appendLine(lines[i])
            } else {
                out.appendLine(lines[i])
            }
            i++
        }
        return out.toString()
    }
    // === END БЛОК 5 ===
}
