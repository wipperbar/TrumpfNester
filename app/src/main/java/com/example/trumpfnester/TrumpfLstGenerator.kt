package com.example.trumpfnester

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

object TrumpfLstGenerator {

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
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val cleanMainName = programName.replace(Regex("[^A-Za-z0-9_]"), "").take(20).ifEmpty { "TRUMPF3030" }
        val techTable = config.getTrumpfTechTable()
        val stats = CuttingCalculator.calculate(config, placedParts)
        val estMin = stats.estimatedMinutes.coerceAtLeast(0.01)
        val cutLenMm = stats.totalCutLengthM * 1000.0
        val thickTenths = (config.thickness * 10.0).roundToInt()
        val matGrade = "${config.metalType.materialCode}-$thickTenths"
        val sheetHdrThick = config.getSheetHeaderThickness()

        val realPlaced = placedParts.filter { !it.isGridCut }
        val gridPlaced = placedParts.filter { it.isGridCut }

        val uniqueParts = realPlaced.map { it.part }.distinctBy { it.name }
        val partIndexMap = uniqueParts.mapIndexed { idx, p -> p.name to (idx + 1) }.toMap()
        val subProgNameMap = uniqueParts.mapIndexed { idx, p ->
            val shortP = p.name.replace(Regex("[^A-Za-z0-9_]"), "").take(14).ifEmpty { "PART" }
            p.name to "SP${idx + 1}$shortP"
        }.toMap()

        sb.appendLine("BD")
        sb.appendLine("SET_METRIC")
        sb.appendLine("C")
        sb.appendLine("BEGIN_EINRICHTEPLAN_INFO")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,24")
        sb.appendLine("MM,AT,1,10,1,1,,'DeviceName',,'',T")
        sb.appendLine("MM,AT,1,50,1,1,,'Company',,'',T")
        sb.appendLine("MM,AT,1,60,1,1,,'ProgName',,'',T")
        sb.appendLine("MM,AT,1,70,1,1,,'UserName',,'',T")
        sb.appendLine("MM,AT,1,80,1,1,,'Date',,'',T")
        sb.appendLine("MM,AT,1,90,1,1,,'OrderName',,'',T")
        sb.appendLine("MM,AT,1,100,1,1,,'ProgramRuns',,'',Z")
        sb.appendLine("MM,AT,1,120,1,1,,'MemoryRequirement',,'',Z")
        sb.appendLine("MM,AT,1,130,1,1,,'MaterialId',,'',T")
        sb.appendLine("MM,AT,1,140,1,1,,'SheetWeight',,'kg',Z")
        sb.appendLine("MM,AT,1,150,1,1,,'MachineTime',,'s',Z")
        sb.appendLine("MM,AT,1,180,1,1,,'FlagTopsProgram',,'Bool',Z")
        sb.appendLine("MM,AT,1,190,1,1,,'SetupPlan',,'',T")
        sb.appendLine("MM,AT,1,200,1,1,,'StockDesignation',,'',T")
        sb.appendLine("MM,AT,1,220,1,1,,'PalletizationMode',,'',Z")
        sb.appendLine("MM,AT,1,230,1,1,,'CleanPallet',,'Bool',Z")
        sb.appendLine("MM,AT,1,240,1,1,,'CleanSuctionCup',,'Bool',Z")
        sb.appendLine("MM,AT,1,250,1,1,,'SystemPalletType',,'',T")
        sb.appendLine("MM,AT,1,260,1,1,,'PCSMachineTime',,'min',Z")
        sb.appendLine("MM,AT,1,270,1,1,,'CuttingLength',,'mm',Z")
        sb.appendLine("MM,AT,1,280,1,1,,'MachineViewerName',,'',T")
        sb.appendLine("MM,AT,1,300,1,1,,'CheckLevel',,'',Z")
        sb.appendLine("MM,AT,1,310,1,1,,'SetupSuppression',,'',Z")
        sb.appendLine("MM,AT,1,320,1,1,,'SortMasterBoxSetupConfiguration',,'',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'L20','Trumpf','$cleanMainName','Vasiliy Trumpf','$dateStr','$cleanMainName',1,25000,'$matGrade',${f2(stats.sheetWeightKg)},${f2(estMin * 60.0)},1,'','$matGrade-${config.sheetWidth.toInt()}x${config.sheetHeight.toInt()}',1,1,1,'',${f2(estMin)},${f2(cutLenMm)},'TruLaser 3030 (L20)',-1,0,-1")
        sb.appendLine("C")
        sb.appendLine("ENDE_EINRICHTEPLAN_INFO")
        sb.appendLine("C")
        sb.appendLine("BEGIN_GLOBAL_DATASET")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,2")
        sb.appendLine("MM,AT,1,10,1,1,,'DataSetType',,'',T")
        sb.appendLine("MM,AT,1,20,1,1,,'DataSetName',,'',T")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'LTT_STAMM','$techTable'")
        sb.appendLine("C")
        sb.appendLine("ENDE_GLOBAL_DATASET")
        sb.appendLine("C")
        val vapFlag = if (config.filmEvaporation) 2 else 0
        val appMethod = if (config.arcLeadIn) 9 else 1
        val arcR = if (config.arcLeadIn) 0.30 else 0.00
        sb.appendLine("BEGIN_LEAD_IN")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,28")
        sb.appendLine("MM,AT,1,10,1,1,,'DataSetName',,'',T")
        sb.appendLine("MM,AT,1,20,1,1,,'ApproachStrategySmall',,'',Z")
        sb.appendLine("MM,AT,1,30,1,1,,'ApproachStrategyMedium',,'',Z")
        sb.appendLine("MM,AT,1,40,1,1,,'ApproachStrategyLarge',,'',Z")
        sb.appendLine("MM,AT,1,50,1,1,,'PiercingTypeSmall',,'',Z")
        sb.appendLine("MM,AT,1,60,1,1,,'PiercingTypeMedium',,'',Z")
        sb.appendLine("MM,AT,1,70,1,1,,'PiercingTypeLarge',,'',Z")
        sb.appendLine("MM,AT,1,80,1,1,,'ApproachMethodSmall',,'',Z")
        sb.appendLine("MM,AT,1,90,1,1,,'ApproachMethodMedium',,'',Z")
        sb.appendLine("MM,AT,1,100,1,1,,'ApproachMethodLarge',,'',Z")
        sb.appendLine("MM,AT,1,110,1,1,,'ApproachCuttingTypeSmall',,'',Z")
        sb.appendLine("MM,AT,1,120,1,1,,'ApproachCuttingTypeMedium',,'',Z")
        sb.appendLine("MM,AT,1,130,1,1,,'ApproachCuttingTypeLarge',,'',Z")
        sb.appendLine("MM,AT,1,140,1,1,,'VaporizingTypeSmall',,'',Z")
        sb.appendLine("MM,AT,1,150,1,1,,'VaporizingTypeMedium',,'',Z")
        sb.appendLine("MM,AT,1,160,1,1,,'VaporizingTypeLarge',,'',Z")
        sb.appendLine("MM,AT,1,170,1,1,,'LengthSmall',,'mm',Z")
        sb.appendLine("MM,AT,1,180,1,1,,'LengthMedium',,'mm',Z")
        sb.appendLine("MM,AT,1,190,1,1,,'LengthLarge',,'mm',Z")
        sb.appendLine("MM,AT,1,200,1,1,,'ArcRadiusSmall',,'mm',Z")
        sb.appendLine("MM,AT,1,210,1,1,,'ArcRadiusMedium',,'mm',Z")
        sb.appendLine("MM,AT,1,220,1,1,,'ArcRadiusLarge',,'mm',Z")
        sb.appendLine("MM,AT,1,230,1,1,,'ApproachAngleSmall',,'deg',Z")
        sb.appendLine("MM,AT,1,240,1,1,,'ApproachAngleMedium',,'deg',Z")
        sb.appendLine("MM,AT,1,250,1,1,,'ApproachAngleLarge',,'deg',Z")
        sb.appendLine("MM,AT,1,260,1,1,,'PreCuttingLengthSmall',,'mm',Z")
        sb.appendLine("MM,AT,1,270,1,1,,'PreCuttingLengthMedium',,'mm',Z")
        sb.appendLine("MM,AT,1,280,1,1,,'PreCuttingLengthLarge',,'mm',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'LI-1',2,2,2,${config.pierceMode.code},${config.pierceMode.code},${config.pierceMode.code},1,$appMethod,$appMethod,310,210,110,$vapFlag,$vapFlag,$vapFlag,${f2(config.holeLeadInLength)},${f2(config.outerLeadInLength)},${f2(config.outerLeadInLength)},${f2(arcR)},${f2(arcR)},${f2(arcR)},90,90,90,0,0,0")
        sb.appendLine("C")
        sb.appendLine("ENDE_LEAD_IN")
        sb.appendLine("C")
        sb.appendLine("BEGIN_LTT_CALLS")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,1")
        sb.appendLine("MM,AT,1,10,1,1,,'DataSetName',,'',T")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'$techTable'")
        sb.appendLine("C")
        sb.appendLine("ENDE_LTT_CALLS")
        sb.appendLine("C")

        val measRangeX = if (config.loadType == SheetLoadType.VACUUM_WIDE) 150 else 50
        sb.appendLine("BEGIN_MACHINE_LOAD_DATA")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,9")
        sb.appendLine("MM,AT,1,10,1,1,,'LoadName',,'',T")
        sb.appendLine("MM,AT,1,50,1,1,,'LoadingType',,'',Z")
        sb.appendLine("MM,AT,1,60,1,1,,'CalibrationActive',,'Bool',Z")
        sb.appendLine("MM,AT,1,100,1,1,,'PalletChangerType',,'',Z")
        sb.appendLine("MM,AT,1,110,1,1,,'SheetStop',,'',Z")
        sb.appendLine("MM,AT,1,120,1,1,,'MeasureSheetPosition',,'',Z")
        sb.appendLine("MM,AT,1,130,1,1,,'MeasuringRangeX',,'mm',Z")
        sb.appendLine("MM,AT,1,140,1,1,,'MeasuringRangeY',,'mm',Z")
        sb.appendLine("MM,AT,1,150,1,1,,'MeasuringCorner',,'',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'SHL-1',${config.loadType.code},1,1,1,${if (config.sheetMeasure) 1 else 0},$measRangeX,50,1")
        sb.appendLine("C")
        sb.appendLine("ENDE_MACHINE_LOAD_DATA")
        sb.appendLine("C")

        sb.appendLine("BEGIN_MICROJOINT")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,11")
        sb.appendLine("MM,AT,1,10,1,1,,'DataSetName',,'',T")
        sb.appendLine("MM,AT,1,100,1,1,,'MicroJointProgramActive',,'Bool',Z")
        sb.appendLine("MM,AT,1,110,1,1,,'AutomaticMicrojointActive',,'Bool',Z")
        sb.appendLine("MM,AT,1,120,1,1,,'MicroJointSizeSmallContour',,'mm',Z")
        sb.appendLine("MM,AT,1,130,1,1,,'MicroJointSizeMediumContour',,'mm',Z")
        sb.appendLine("MM,AT,1,140,1,1,,'MicroJointSizeLargeContour',,'mm',Z")
        sb.appendLine("MM,AT,1,150,1,1,,'AutomaticMicrojointMinimumContourExtensionInX',,'mm',Z")
        sb.appendLine("MM,AT,1,160,1,1,,'AutomaticMicrojointMaximumContourExtensionInX',,'mm',Z")
        sb.appendLine("MM,AT,1,170,1,1,,'AutomaticMicrojointMinimumContourExtensionInY',,'mm',Z")
        sb.appendLine("MM,AT,1,180,1,1,,'AutomaticMicrojointMaximumContourExtensionInY',,'mm',Z")
        sb.appendLine("MM,AT,1,190,1,1,,'PiercingTypeAfterMicrojoint',,'',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'MIJO-1',${if (config.useMicrojoints) 1 else 0},0,0.5,0.5,0.5,-1,-1,-1,-1,11")
        sb.appendLine("C")
        sb.appendLine("ENDE_MICROJOINT")
        sb.appendLine("C")
        val hasGrid = gridPlaced.isNotEmpty()
        sb.appendLine("BEGIN_PARTS_IN_PROGRAM")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,18")
        sb.appendLine("MM,AT,1,30,1,1,,'PartName',,'',T")
        sb.appendLine("MM,AT,1,50,1,1,,'PreviewFileNameLong',,'',T")
        sb.appendLine("MM,AT,1,60,1,1,,'PartCount',,'',Z")
        sb.appendLine("MM,AT,1,70,1,1,,'PreviewFileNameShort',,'',T")
        sb.appendLine("MM,AT,1,80,1,1,,'RunTime',,'s',Z")
        sb.appendLine("MM,AT,1,90,1,1,,'Area',,'mm2',Z")
        sb.appendLine("MM,AT,1,100,1,1,,'DrawingCustomer',,'',T")
        sb.appendLine("MM,AT,1,120,1,1,,'DrawingName',,'',T")
        sb.appendLine("MM,AT,1,130,1,1,,'XLengthFrameOriginal',,'mm',Z")
        sb.appendLine("MM,AT,1,140,1,1,,'YLengthFrameOriginal',,'mm',Z")
        sb.appendLine("MM,AT,1,170,1,1,,'PartForPartCounting',,'Bool',Z")
        sb.appendLine("MM,AT,1,180,1,1,,'XOffsetCenterOfGravity',,'mm',Z")
        sb.appendLine("MM,AT,1,190,1,1,,'YOffsetCenterOfGravity',,'mm',Z")
        sb.appendLine("MM,AT,1,200,1,1,,'RunTimePCS',,'min',Z")
        sb.appendLine("MM,AT,1,220,1,1,,'GrossArea',,'mm2',Z")
        sb.appendLine("MM,AT,1,230,1,1,,'ThicknessInStack',,'mm',Z")
        sb.appendLine("MM,AT,1,240,1,1,,'PartTypeIndex',,'',Z")
        sb.appendLine("MM,AT,1,260,1,1,,'PartAngleInFile',,'deg',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,${uniqueParts.size + (if (hasGrid) 1 else 0)}")
        if (hasGrid) {
            sb.appendLine("DA,'@GRID_1','${cleanMainName}_1.TAF',1,'${cleanMainName}_1',0,${f2(config.sheetWidth * config.sheetHeight)},'','',${f2(config.sheetWidth)},${f2(config.sheetHeight)},0,${f2(config.sheetWidth / 2.0)},${f2(config.sheetHeight / 2.0)},0,0,${f2(sheetHdrThick)},0,0")
        }
        uniqueParts.forEach { uPart ->
            val pIdx = partIndexMap[uPart.name] ?: 1
            val cnt = realPlaced.count { it.part.name == uPart.name }
            val area = uPart.width * uPart.height
            sb.appendLine("DA,'${uPart.name}','${uPart.name}.GEO',$cnt,'${uPart.name}',10,${f2(area)},'','',${f3(uPart.width)},${f3(uPart.height)},1,${f3(uPart.width / 2.0)},${f3(uPart.height / 2.0)},0.17,0,${f2(sheetHdrThick)},$pIdx,0")
        }
        sb.appendLine("C")
        sb.appendLine("ENDE_PARTS_IN_PROGRAM")
        sb.appendLine("C")

        sb.appendLine("BEGIN_PARTS_IN_PROGRAM_POS")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,17")
        sb.appendLine("MM,AT,1,10,1,1,,'Sequence',,'',Z")
        sb.appendLine("MM,AT,1,30,1,1,,'PartName',,'',T")
        sb.appendLine("MM,AT,1,60,1,1,,'XOffsetFrame',,'mm',Z")
        sb.appendLine("MM,AT,1,70,1,1,,'YOffsetFrame',,'mm',Z")
        sb.appendLine("MM,AT,1,80,1,1,,'XLengthFrame',,'mm',Z")
        sb.appendLine("MM,AT,1,90,1,1,,'YLengthFrame',,'mm',Z")
        sb.appendLine("MM,AT,1,100,1,1,,'ZAngleFrame',,'deg',Z")
        sb.appendLine("MM,AT,1,150,1,1,,'XCenterOfGravity',,'mm',Z")
        sb.appendLine("MM,AT,1,160,1,1,,'YCenterOfGravity',,'mm',Z")
        sb.appendLine("MM,AT,1,190,1,1,,'UnloadSequence',,'',Z")
        sb.appendLine("MM,AT,1,200,1,1,,'Reference',,'',Z")
        sb.appendLine("MM,AT,1,210,1,1,,'UnloadName',,'',T")
        sb.appendLine("MM,AT,1,220,1,1,,'PalletName',,'',T")
        sb.appendLine("MM,AT,1,240,1,1,,'PartClass',,'',Z")
        sb.appendLine("MM,AT,1,300,1,1,,'PalletSequence',,'',Z")
        sb.appendLine("MM,AT,1,320,1,1,,'PartTypeIndex',,'',Z")
        sb.appendLine("MM,AT,1,330,1,1,,'Mirrored',,'',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,${realPlaced.size + (if (hasGrid) 1 else 0)}")
        realPlaced.forEachIndexed { idx, p ->
            val pIdx = partIndexMap[p.part.name] ?: 1
            val rot90 = ((p.rotationAngle.roundToInt() % 180) + 180) % 180 == 90
            val fw = if (rot90) p.part.height else p.part.width
            val fh = if (rot90) p.part.width else p.part.height
            val trumpfY = (config.sheetHeight - p.y - fh).coerceAtLeast(0.0)
            sb.appendLine("DA,${idx + 1},'${p.part.name}',${f2(p.x)},${f2(trumpfY)},${f2(fw)},${f2(fh)},${f2(p.rotationAngle)},${f2(p.x + fw / 2.0)},${f2(trumpfY + fh / 2.0)},0,0,'','',1,1,$pIdx,${if (p.mirrorY) 1 else 0}")
        }
        if (hasGrid) {
            sb.appendLine("DA,${realPlaced.size + 1},'@GRID_1',0,0,${f2(config.sheetWidth)},${f2(config.sheetHeight)},0,${f2(config.sheetWidth / 2.0)},${f2(config.sheetHeight / 2.0)},1,1,'PAUD-1','PAPA-1',5,1,0,0")
        }
        sb.appendLine("C")
        sb.appendLine("ENDE_PARTS_IN_PROGRAM_POS")
        sb.appendLine("C")

        sb.appendLine("BEGIN_PROGRAMM")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,7")
        sb.appendLine("MM,AT,1,10,1,1,,'ProgTitle',,'',T")
        sb.appendLine("MM,AT,1,20,1,1,,'ProgType',,'',T")
        sb.appendLine("MM,AT,1,30,1,1,,'Comment',,'',T")
        sb.appendLine("MM,AT,1,40,1,1,,'WorkingTime',,'min',Z")
        sb.appendLine("MM,AT,1,60,1,1,,'IncreasingRecordNumberFlag',,'Bool',Z")
        sb.appendLine("MM,AT,1,70,1,1,,'PartTypeIndex',,'',Z")
        sb.appendLine("MM,AT,1,80,1,1,,'IsSubProgMacro',,'Bool',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,${uniqueParts.size + gridPlaced.size + 1}")

        uniqueParts.forEach { uPart ->
            val subName = subProgNameMap[uPart.name] ?: "SP1PART"
            val pIdx = partIndexMap[uPart.name] ?: 1
            writeSubprogram(sb, subName, pIdx, uPart, config, techTable, isGrid = false)
        }

        gridPlaced.forEachIndexed { gIdx, gPart ->
            val subName = "SP${uniqueParts.size + gIdx + 1}$cleanMainName".take(20)
            writeSubprogram(sb, subName, 101 + gIdx * 2, gPart.part, config, techTable, isGrid = true)
        }
        sb.appendLine("DA,'$cleanMainName','HP','',${f2(estMin)},1,0,0")
        sb.appendLine("START_TEXT")
        var hn = 10
        fun nextHN(): String { val cur = "N$hn"; hn += 10; return cur }

        sb.appendLine("${nextHN()} DEF REAL AF ;AF=ACTUAL_FEED")
        sb.appendLine("${nextHN()} MSG(\"НОМЕР ГЛАВНОЙ ПРОГРАММЫ,$cleanMainName\")")
        sb.appendLine("${nextHN()} MSG(\"TRUTOPS LASER V17.04.00 B97 - TruLaser 3030 (L20) - SIEMENS\")")
        sb.appendLine("${nextHN()} MSG(\"ГАБАРИТЫ ЛИСТОВОЙ ЗАГОТОВКИ ${f2(sheetHdrThick)} X ${f2(config.sheetWidth)} X ${f2(config.sheetHeight)} \")")
        sb.appendLine("${nextHN()};(ДАТА: $dateStr ВРЕМЯ: $timeStr)")
        sb.appendLine("${nextHN()}G71")
        sb.appendLine("${nextHN()}F141000")
        if (config.useMicrojoints) sb.appendLine("${nextHN()}TC_MICROJOINT(\"MIJO-1\")")
        if (config.prePierceAll) sb.appendLine("${nextHN()}TC_PCS_PIERCE")
        sb.appendLine("${nextHN()}TC_POS_LEVEL(${String.format(Locale.US, "%.1f", config.posLevel)})")
        sb.appendLine("${nextHN()}TC_SHEET_TECH(\"SHT-1\");BLECHLAGE")
        if (config.autoLoadSheet) sb.appendLine("${nextHN()}TC_SHEET_LOAD(\"SHL-1\")")
        sb.appendLine("${nextHN()};GOTOF ENTRY_LASER")

        realPlaced.forEachIndexed { idx, placed ->
            val subName = subProgNameMap[placed.part.name] ?: "SP1PART"
            val pIdx = partIndexMap[placed.part.name] ?: 1
            val rot90 = ((placed.rotationAngle.roundToInt() % 180) + 180) % 180 == 90
            val fh = if (rot90) placed.part.width else placed.part.height
            val trumpfY = (config.sheetHeight - placed.y - fh).coerceAtLeast(0.0)

            sb.appendLine("${nextHN()};ENTRY_LASER:")
            sb.appendLine("${nextHN()};(НОМЕР ДЕТАЛИ:$pIdx ТЕКУЩИЙ НОМЕР: ${idx + 1} )")
            sb.appendLine("${nextHN()}X${f3(placed.x)}Y${f3(trumpfY)}")
            if (placed.mirrorX) sb.appendLine("${nextHN()}MIRROR X")
            if (placed.mirrorY) sb.appendLine("${nextHN()}MIRROR Y")
            if (placed.rotationAngle != 0.0) sb.appendLine("${nextHN()}ROT RPL=${f2(placed.rotationAngle)}")
            sb.appendLine("${nextHN()}$subName")
            if (placed.rotationAngle != 0.0) sb.appendLine("${nextHN()}ROT")
            if (placed.mirrorX || placed.mirrorY) sb.appendLine("${nextHN()}MIRROR")
            sb.appendLine("${nextHN()}TC_PART_END(${idx + 1})")
        }

        gridPlaced.forEachIndexed { gIdx, gPart ->
            val subName = "SP${uniqueParts.size + gIdx + 1}$cleanMainName".take(20)
            val trumpfY = (config.sheetHeight - gPart.y - gPart.part.height).coerceAtLeast(0.0)
            sb.appendLine("${nextHN()};ENTRY_LASER:")
            sb.appendLine("${nextHN()};(НОМЕР ДЕТАЛИ:${101 + gIdx * 2} ТЕКУЩИЙ НОМЕР: 1 )")
            sb.appendLine("${nextHN()}X${f3(gPart.x)}Y${f3(trumpfY)}")
            sb.appendLine("${nextHN()}$subName")
        }

        sb.appendLine("${nextHN()}TC_LASER_OFF(2)")
        sb.appendLine("${nextHN()}TC_PART_END(-1)")
        sb.appendLine("${nextHN()}M30")
        sb.appendLine("STOP_TEXT")
        sb.appendLine("C")
        sb.appendLine("ENDE_PROGRAMM")
        sb.appendLine("C")

        val peelingFlag = if (config.thickness <= 2.0) 1 else 0
        val magnetFlag = if (config.loadType == SheetLoadType.AUTO_FULL) 1 else 0
        sb.appendLine("BEGIN_SHEET_LOAD_DATA")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,23")
        sb.appendLine("MM,AT,1,10,1,1,,'LoadName',,'',T")
        sb.appendLine("MM,AT,1,30,1,1,,'DoubleSheetDetection',,'Bool',Z")
        sb.appendLine("MM,AT,1,60,1,1,,'SheetAlignment',,'Bool',Z")
        sb.appendLine("MM,AT,1,80,1,1,,'Peeling',,'Bool',Z")
        sb.appendLine("MM,AT,1,110,1,1,,'SuctionCupConfiguration',,'',T")
        sb.appendLine("MM,AT,1,120,1,1,,'SuctionCupConfiguration',,'',T")
        sb.appendLine("MM,AT,1,130,1,1,,'SuctionCupConfiguration',,'',T")
        sb.appendLine("MM,AT,1,140,1,1,,'SuctionCupConfiguration',,'',T")
        sb.appendLine("MM,AT,1,210,1,1,,'RemoveProtectionLayerActive',,'Bool',Z")
        sb.appendLine("MM,AT,1,220,1,1,,'SheetLubeBottomSideActive',,'Bool',Z")
        sb.appendLine("MM,AT,1,230,1,1,,'LoadingType',,'',Z")
        sb.appendLine("MM,AT,1,240,1,1,,'TransportMode',,'',Z")
        sb.appendLine("MM,AT,1,260,1,1,,'SuctionCupGroup1',,'',Z")
        sb.appendLine("MM,AT,1,270,1,1,,'SuctionCupGroup2',,'',Z")
        sb.appendLine("MM,AT,1,280,1,1,,'SuctionCupGroup3',,'',Z")
        sb.appendLine("MM,AT,1,290,1,1,,'SuctionCupGroup4',,'',Z")
        sb.appendLine("MM,AT,1,300,1,1,,'SuctionCupSelectionType',,'',Z")
        sb.appendLine("MM,AT,1,310,1,1,,'SuctionCupConfiguration',,'',T")
        sb.appendLine("MM,AT,1,320,1,1,,'SuctionCupConfiguration',,'',T")
        sb.appendLine("MM,AT,1,330,1,1,,'SuctionCupConfiguration',,'',T")
        sb.appendLine("MM,AT,1,340,1,1,,'SuctionCupConfiguration',,'',T")
        sb.appendLine("MM,AT,1,350,1,1,,'ExpandingMagnetActive',,'Bool',Z")
        sb.appendLine("MM,AT,1,360,1,1,,'RotatingCylinderActive',,'Bool',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'SHL-1',1,0,$peelingFlag,'00000000','00000000','00000000','00000000',0,0,${config.loadType.code},0,1,1,1,1,0,'00000000','00000000','00000000','00000000',$magnetFlag,$magnetFlag")
        sb.appendLine("C")
        sb.appendLine("ENDE_SHEET_LOAD_DATA")
        sb.appendLine("C")

        sb.appendLine("BEGIN_SHEET_TECH")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,12")
        sb.appendLine("MM,AT,1,10,1,1,,'DatasetName',,'',T")
        sb.appendLine("MM,AT,1,20,1,1,,'SheetDimensionX',,'mm',Z")
        sb.appendLine("MM,AT,1,30,1,1,,'SheetDimensionY',,'mm',Z")
        sb.appendLine("MM,AT,1,40,1,1,,'Thickness',,'mm',Z")
        sb.appendLine("MM,AT,1,220,1,1,,'XLength',,'mm',Z")
        sb.appendLine("MM,AT,1,230,1,1,,'YLength',,'mm',Z")
        sb.appendLine("MM,AT,1,240,1,1,,'Grade',,'',T")
        sb.appendLine("MM,AT,1,260,1,1,,'Density',,'kg/dm3',Z")
        sb.appendLine("MM,AT,1,290,1,1,,'MaterialGroup',,'',T")
        sb.appendLine("MM,AT,1,370,1,1,,'AdvancedEvaporateSwitch',,'',Z")
        sb.appendLine("MM,AT,1,380,1,1,,'AdvancedEvaporateCircleRadius',,'mm',Z")
        sb.appendLine("MM,AT,1,390,1,1,,'SurfaceOpticalReflectionProperty',,'',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'SHT-1',${f2(config.sheetWidth)},${f2(config.sheetHeight)},${f2(sheetHdrThick)},${f2(config.sheetWidth)},${f2(config.sheetHeight)},'$matGrade',${f3(config.metalType.density)},'${config.metalType.isoGroup}',${if (config.filmEvaporation) 1 else 0},2.00,${if (config.metalType == MetalType.STAINLESS) 3 else 2}")
        sb.appendLine("C")
        sb.appendLine("ENDE_SHEET_TECH")
        sb.appendLine("C")
        sb.appendLine("ED")
        return sb.toString()
    }
    private fun writeSubprogram(
        sb: StringBuilder,
        subName: String,
        partId: Int,
        part: DxfPart,
        config: SheetConfig,
        techTable: String,
        isGrid: Boolean
    ) {
        fun f2(v: Double) = String.format(Locale.US, "%.2f", v)
        fun f3(v: Double) = String.format(Locale.US, "%.3f", v)

        sb.appendLine("DA,'$subName','UP','',0.10,1,0")
        sb.appendLine("START_TEXT")
        var n = 10
        fun nextN(): String { val cur = "N$n"; n += 10; return cur }

        sb.appendLine("${nextN()} DEF REAL AF ;AF=ACTUAL_FEED")
        sb.appendLine("${nextN()} MSG(\"НОМЕР ПОДПРОГРАММЫ,$subName\")")
        sb.appendLine("${nextN()}G91")
        sb.appendLine("${nextN()};(НОМЕР ДЕТАЛИ:$partId)")
        if (!isGrid) {
            sb.appendLine("${nextN()}TC_POS_LEVEL(${String.format(Locale.US, "%.1f", config.posLevel)})")
        }

        val orderedContours = part.contours.sortedWith(
            compareByDescending<DxfContour> { it.isEngraving }.thenByDescending { it.isHole }
        )

        var curX = 0.0
        var curY = 0.0

        orderedContours.forEachIndexed { cIdx, contour ->
            if (contour.entities.isEmpty()) return@forEachIndexed
            sb.appendLine("${nextN()};(НОМЕР КОНТУРА:${cIdx + 1})")

            val firstEnt = contour.entities.first()
            val startPt = firstEnt.start

            if (contour.isEngraving) {
                val dxMove = startPt.x - curX
                val dyMove = startPt.y - curY
                if (abs(dxMove) > 0.001 || abs(dyMove) > 0.001) {
                    sb.appendLine("${nextN()}G01X${f3(dxMove)}Y${f3(dyMove)}")
                    curX = startPt.x; curY = startPt.y
                }
                sb.appendLine("${nextN()}TC_LASER_ON(11,\"$techTable\",0,500);KENNZ_SprintLine")
                contour.entities.forEach { entity ->
                    val (nx, ny) = emitEntityMove(sb, entity, curX, curY, ::nextN, ::f3)
                    curX = nx; curY = ny
                }
                sb.appendLine("${nextN()}TC_LASER_OFF(3);KENNZ_SprintLine_ENDE")
                return@forEachIndexed
            }

            val isHole = contour.isHole
            val leadLen = if (isGrid) 0.0 else if (isHole) config.holeLeadInLength else config.outerLeadInLength
            val piercePt = if (isGrid) startPt else computePiercePoint(contour, startPt, leadLen, isHole)

            if (config.filmEvaporation && !isGrid) {
                val dxVap = piercePt.x - curX
                val dyVap = piercePt.y - curY
                if (abs(dxVap) > 0.001 || abs(dyVap) > 0.001) {
                    sb.appendLine("${nextN()}G01X${f3(dxVap)}Y${f3(dyVap)}")
                    curX = piercePt.x; curY = piercePt.y
                }
                sb.appendLine("${nextN()}TC_LASER_ON(11,\"$techTable\",0,400);ABDAMPFEN_SprintLine")
                val dxLeadV = startPt.x - curX
                val dyLeadV = startPt.y - curY
                if (abs(dxLeadV) > 0.001 || abs(dyLeadV) > 0.001) {
                    sb.appendLine("${nextN()}G01X${f3(dxLeadV)}Y${f3(dyLeadV)}")
                    curX = startPt.x; curY = startPt.y
                }
                contour.entities.forEach { entity ->
                    val (nx, ny) = emitEntityMove(sb, entity, curX, curY, ::nextN, ::f3)
                    curX = nx; curY = ny
                }
                sb.appendLine("${nextN()}TC_LASER_OFF(3);ABDAMPFEN-ENDE_SprintLine")
            }

            val dxMove = piercePt.x - curX
            val dyMove = piercePt.y - curY
            if (abs(dxMove) > 0.001 || abs(dyMove) > 0.001) {
                sb.appendLine("${nextN()}G01X${f3(dxMove)}Y${f3(dyMove)}")
                curX = piercePt.x; curY = piercePt.y
            }

            val speedFlag = if (config.sprintLineCut) 110 else 100
            val comment = if (config.sprintLineCut) ";SprintLine" else ";LTT2"
            sb.appendLine("${nextN()}TC_LASER_ON(9,\"$techTable\",${config.pierceMode.code},$speedFlag)$comment")

            if (config.kerfCorrection && !isGrid) {
                sb.appendLine("${nextN()}TC_LASERCORR_ON(T_LEFT)")
            }

            val dxLead = startPt.x - curX
            val dyLead = startPt.y - curY
            if (abs(dxLead) > 0.001 || abs(dyLead) > 0.001) {
                sb.appendLine("${nextN()}G01X${f3(dxLead)}Y${f3(dyLead)}")
                curX = startPt.x; curY = startPt.y
            }

            contour.entities.forEach { entity ->
                val (nx, ny) = emitEntityMove(sb, entity, curX, curY, ::nextN, ::f3)
                curX = nx; curY = ny
            }

            if (isGrid) {
                sb.appendLine("${nextN()}G822")
            }
            sb.appendLine("${nextN()}TC_LASER_OFF(${config.transitionMode.code});${config.transitionMode.comment}")
        }

        sb.appendLine("${nextN()}G01")
        sb.appendLine("${nextN()}G90")
        sb.appendLine("${nextN()}M17")
        sb.appendLine("${nextN()}M02")
        sb.appendLine("STOP_TEXT")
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
                if (abs(dx) > 0.001 || abs(dy) > 0.001) {
                    sb.appendLine("${nextN()}G01X${f3(dx)}Y${f3(dy)}")
                }
                entity.end.x to entity.end.y
            }
            is DxfEntity.Arc -> {
                val dx = entity.end.x - curX
                val dy = entity.end.y - curY
                val iOff = entity.center.x - curX
                val jOff = entity.center.y - curY
                sb.appendLine("${nextN()}G03X${f3(dx)}Y${f3(dy)}I${f3(iOff)}J${f3(jOff)}")
                entity.end.x to entity.end.y
            }
        }
    }

    private fun computePiercePoint(contour: DxfContour, startPt: Point2D, leadLen: Double, isHole: Boolean): Point2D {
        if (leadLen <= 0.0) return startPt
        val first = contour.entities.first()
        if (first is DxfEntity.Arc && first.isFullCircle) {
            val r = (first.radius - leadLen).coerceAtLeast(0.5)
            return Point2D(first.center.x + r, first.center.y)
        }
        val dx = first.end.x - first.start.x
        val dy = first.end.y - first.start.y
        val len = hypot(dx, dy).takeIf { it > 0.0001 } ?: 1.0
        val nx = -dy / len
        val ny = dx / len
        val sign = if (isHole) 1.0 else -1.0
        return Point2D(startPt.x + nx * leadLen * sign, startPt.y + ny * leadLen * sign)
    }
}
