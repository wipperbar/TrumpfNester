package com.example.trumpfnester

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

// === БЛОК 1: ГЕНЕРАЦИЯ ЗАГОЛОВКА .LST, ПАРАМЕТРОВ ЛИСТА И ТАБЛИЦЫ ДЕТАЛЕЙ ===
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
        val cleanMainName = programName.replace(Regex("[^A-Za-z0-9_]"), "_").trim('_').take(20).ifEmpty { "TRUMPF3030" }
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
        val partIndexMap = uniqueParts.mapIndexed { idx, p -> p.name to (101 + idx) }.toMap()
        val subProgNameMap = uniqueParts.mapIndexed { idx, p ->
            val shortP = p.name.replace(Regex("[^A-Za-z0-9_]"), "").take(14).ifEmpty { "PART" }
            p.name to "SP${idx + 1}$shortP"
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
        // === БЛОК 2: ПОЗИЦИИ ДЕТАЛЕЙ, ТАБЛИЦА МИКРОПЕРЕМЫЧЕК И ГЛАВНАЯ ПРОГРАММА HP ===
        val hasGrid = gridPlaced.isNotEmpty()
        sb.appendLine("BEGIN_PARTS_IN_PROGRAM")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,23")
        sb.appendLine("MM,AT,1,  10,1,1,,'Hauptprogrammname'                     ,,'',T")
        sb.appendLine("MM,AT,1,  20,1,1,,'reserviert'                            ,,'',T")
        sb.appendLine("MM,AT,1,  30,1,1,,'Teil-Identnummer'                      ,,'',T")
        sb.appendLine("MM,AT,1,  40,1,1,,'reserviert'                            ,,'',Z")
        sb.appendLine("MM,AT,1,  50,1,1,,'Geometriefilename'                     ,,'',T")
        sb.appendLine("MM,AT,1,  60,1,1,,'Anzahl'                                ,,'',Z")
        sb.appendLine("MM,AT,1,  70,1,1,,'Geometriefilename (einf.Darstl)'       ,,'',T")
        sb.appendLine("MM,AT,1,  80,1,1,,'Bearbeitungszeit'                      ,,'min',Z")
        sb.appendLine("MM,AT,1,  90,1,1,,'Flaeche'                               ,,'mm2',Z")
        sb.appendLine("MM,AT,1, 100,1,1,,'ToPs-Zeichnungskunde'                  ,,'',T")
        sb.appendLine("MM,AT,1, 110,1,1,,'ToPs-Teile-Nummerierung'               ,,'',T")
        sb.appendLine("MM,AT,1, 120,1,1,,'ToPs-Zeichnungsname'                   ,,'',T")
        sb.appendLine("MM,AT,1, 130,1,1,,'Abmessung X'                           ,,'mm',Z")
        sb.appendLine("MM,AT,1, 140,1,1,,'Abmessung Y'                           ,,'mm',Z")
        sb.appendLine("MM,AT,1, 170,1,1,,'Verbuchungsteil'                       ,,'Bool',Z")
        sb.appendLine("MM,AT,1, 180,1,1,,'Offset X (Urspr. zu Schwerpkt.)'       ,,'mm',Z")
        sb.appendLine("MM,AT,1, 190,1,1,,'Offset Y (Urspr. zu Schwerpkt.)'       ,,'mm',Z")
        sb.appendLine("MM,AT,1, 200,1,1,,'Bearbeitungszeit PierceLine'           ,,'min',Z")
        sb.appendLine("MM,AT,1, 210,1,1,,'Schneidlaenge'                          ,,'mm',Z")
        sb.appendLine("MM,AT,1, 240,1,1,,'Part Type Index'                       ,,'',Z")
        sb.appendLine("MM,AT,1, 250,1,1,,'AmountMirroredParts'                   ,,'',Z")
        sb.appendLine("MM,AT,1, 260,1,1,,'Part Angle In File'                    ,,'deg',Z")
        sb.appendLine("MM,AT,1, 500,1,1,,'TRUMPF-Kennung'                        ,,'',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,${uniqueParts.size + (if (hasGrid) 1 else 0)}")
        if (hasGrid) {
            sb.appendLine("DA,'$cleanMainName','0','',0,'${cleanMainName}_1.TAF',1,'@GRID_1',0.00,${f2(config.sheetWidth * config.sheetHeight)},'','0','',${f3(config.sheetWidth)},${f3(config.sheetHeight)},0,${f3(config.sheetWidth / 2.0)},${f3(config.sheetHeight / 2.0)},0.00,0.00,0,0,0.00,1")
        }
        uniqueParts.forEach { uPart ->
            val pIdx = partIndexMap[uPart.name] ?: 101
            val safePartName = uPart.name.replace(Regex("[^A-Za-z0-9_.-]"), "_").ifEmpty { "PART_$pIdx" }
            val cnt = realPlaced.count { it.part.name == uPart.name }
            val area = uPart.width * uPart.height
            val perim = (uPart.width + uPart.height) * 2.0
            sb.appendLine("DA,'$cleanMainName','0','',0,'$safePartName.gmt',$cnt,'$safePartName',0.10,${f2(area)},'','$pIdx','',${f3(uPart.width)},${f3(uPart.height)},1,${f3(uPart.width / 2.0)},${f3(uPart.height / 2.0)},0.10,${f2(perim)},$pIdx,0,0.00,1")
        }
        sb.appendLine("C")
        sb.appendLine("ENDE_PARTS_IN_PROGRAM")
        sb.appendLine("C")

        sb.appendLine("BEGIN_PARTS_IN_PROGRAM_POS")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,19")
        sb.appendLine("MM,AT,1,  10,1,1,,'laufende Nummer gefertigtes Teil'      ,,'',Z")
        sb.appendLine("MM,AT,1,  20,1,1,,'Hauptprogrammname'                     ,,'',T")
        sb.appendLine("MM,AT,1,  30,1,1,,'Teil-Identnummer'                      ,,'',T")
        sb.appendLine("MM,AT,1,  60,1,1,,'Position X-Koordinate'                 ,,'mm',Z")
        sb.appendLine("MM,AT,1,  70,1,1,,'Position Y-Koordinate'                 ,,'mm',Z")
        sb.appendLine("MM,AT,1,  80,1,1,,'Abmessung in X'                        ,,'mm',Z")
        sb.appendLine("MM,AT,1,  90,1,1,,'Abmessung in Y'                        ,,'mm',Z")
        sb.appendLine("MM,AT,1, 100,1,1,,'Winkellage'                            ,,'deg',Z")
        sb.appendLine("MM,AT,1, 150,1,1,,'X-Koordinate Schwerpunkt'              ,,'mm',Z")
        sb.appendLine("MM,AT,1, 160,1,1,,'Y-Koordinate Schwerpunkt'              ,,'mm',Z")
        sb.appendLine("MM,AT,1, 190,1,1,,'Entnahmenummer'                        ,,'',Z")
        sb.appendLine("MM,AT,1, 200,1,1,,'Referenzteil'                          ,,'',Z")
        sb.appendLine("MM,AT,1, 210,1,1,,'Name der PartUnloadData-Tabelle'       ,,'',T")
        sb.appendLine("MM,AT,1, 220,1,1,,'Name der PartPalettData-Tabelle'       ,,'',T")
        sb.appendLine("MM,AT,1, 240,1,1,,'Klassifizierung'                       ,,'',Z")
        sb.appendLine("MM,AT,1, 250,1,1,,'reserviert'                            ,,'',T")
        sb.appendLine("MM,AT,1, 320,1,1,,'Part Type Index'                       ,,'',Z")
        sb.appendLine("MM,AT,1, 330,1,1,,'Mirrored At Y'                         ,,'Bool',Z")
        sb.appendLine("MM,AT,1, 500,1,1,,'TRUMPF-Kennung'                        ,,'',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,${realPlaced.size + (if (hasGrid) 1 else 0)}")
        realPlaced.forEachIndexed { idx, p ->
            val pIdx = partIndexMap[p.part.name] ?: 101
            val rot90 = ((p.rotationAngle.roundToInt() % 180) + 180) % 180 == 90
            val fw = if (rot90) p.part.height else p.part.width
            val fh = if (rot90) p.part.width else p.part.height
            val trumpfY = (config.sheetHeight - p.y - fh).coerceAtLeast(0.0)
            sb.appendLine("DA,${idx + 1},'$cleanMainName','',${f2(p.x)},${f2(trumpfY)},${f2(fw)},${f2(fh)},${f2(p.rotationAngle)},${f2(p.x + fw / 2.0)},${f2(trumpfY + fh / 2.0)},0,0,'','',1,'$pIdx',$pIdx,${if (p.mirrorY) 1 else 0},1")
        }
        if (hasGrid) {
            sb.appendLine("DA,${realPlaced.size + 1},'$cleanMainName','',0.00,0.00,${f2(config.sheetWidth)},${f2(config.sheetHeight)},0.00,${f2(config.sheetWidth / 2.0)},${f2(config.sheetHeight / 2.0)},1,1,'','PAPA-1',5,'0',0,0,1")
        }
        sb.appendLine("C")
        sb.appendLine("ENDE_PARTS_IN_PROGRAM_POS")
        sb.appendLine("C")

        val mjW = f2(config.microjointWidthMm.coerceIn(0.1, 5.0))
        sb.appendLine("BEGIN_MICROJOINT")
        sb.appendLine("C")
        sb.appendLine("ZA,MM,12")
        sb.appendLine("MM,AT,1,  10,1,1,,'Tabellenidentifikator'                 ,,'',T")
        sb.appendLine("MM,AT,1, 100,1,1,,'programmierte Microjoints aktiv'       ,,'Bool',Z")
        sb.appendLine("MM,AT,1, 110,1,1,,'automatische Microjoints aktiv'        ,,'Bool',Z")
        sb.appendLine("MM,AT,1, 120,1,1,,'Microjointbreite kleine Kontur'        ,,'mm',Z")
        sb.appendLine("MM,AT,1, 130,1,1,,'Microjointbreite mittlere Kontur'      ,,'mm',Z")
        sb.appendLine("MM,AT,1, 140,1,1,,'Microjointbreite grosse Kontur'        ,,'mm',Z")
        sb.appendLine("MM,AT,1, 150,1,1,,'Konturausdehn. min X auto. MJ'         ,,'mm',Z")
        sb.appendLine("MM,AT,1, 160,1,1,,'Konturausdehn. max X autom. MJ'        ,,'mm',Z")
        sb.appendLine("MM,AT,1, 170,1,1,,'Konturausdehn. min Y autom. MJ'        ,,'mm',Z")
        sb.appendLine("MM,AT,1, 180,1,1,,'Konturausdehn. max Y autom. MJ'        ,,'mm',Z")
        sb.appendLine("MM,AT,1, 190,1,1,,'Einstechart nach Microjoint'           ,,'',Z")
        sb.appendLine("MM,AT,1, 500,1,1,,'TRUMPF-Kennung'                        ,,'',Z")
        sb.appendLine("C")
        sb.appendLine("ZA,DA,1")
        sb.appendLine("DA,'MIJO-1',${if (config.useMicrojoints) 1 else 0},0,$mjW,$mjW,$mjW,-1.00,-1.00,-1.00,-1.00,11,1")
        sb.appendLine("C")
        sb.appendLine("ENDE_MICROJOINT")
        sb.appendLine("C")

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
        sb.appendLine("ZA,DA,${uniqueParts.size + gridPlaced.size + 1}")

        uniqueParts.forEach { uPart ->
            val subName = subProgNameMap[uPart.name] ?: "SP1PART"
            val pIdx = partIndexMap[uPart.name] ?: 101
            writeSubprogram(sb, subName, pIdx, uPart, config, techTable, isGrid = false)
        }

        gridPlaced.forEachIndexed { gIdx, gPart ->
            val subName = "SP${uniqueParts.size + gIdx + 1}$cleanMainName".take(20)
            writeSubprogram(sb, subName, 201 + gIdx * 2, gPart.part, config, techTable, isGrid = true)
        }

        sb.appendLine("DA,'$cleanMainName','HP','',${f2(estMin)},'LST',1,0")
        sb.appendLine("START_TEXT")
        var hn = 10
        fun nextHN(): String { val cur = "N$hn"; hn += 10; return cur }

        sb.appendLine("${nextHN()} MSG(\"MAIN_PROGRAM,$cleanMainName\")")
        sb.appendLine("${nextHN()} MSG(\"AUTHOR: VASILIY TRUMPF - TRULASER 3030\")")
        sb.appendLine("${nextHN()} MSG(\"SHEET ${f2(sheetHdrThick)} X ${f2(config.sheetWidth)} X ${f2(config.sheetHeight)} \")")
        sb.appendLine("${nextHN()};(DATE: $dateStr TIME: $timeStr)")
        sb.appendLine("${nextHN()}G71;METRIC_UNITS_MM")
        sb.appendLine("${nextHN()}F141000;MAX_RAPID_FEED")
        if (config.useMicrojoints) sb.appendLine("${nextHN()}TC_MICROJOINT(\"MIJO-1\");ENABLE_MICROJOINTS")
        if (config.prePierceAll) sb.appendLine("${nextHN()}TC_PCS_PIERCE;PRE_PIERCE_ALL_HOLES")
        sb.appendLine("${nextHN()}TC_POS_LEVEL(${String.format(Locale.US, "%.1f", config.posLevel)});HEAD_Z_HEIGHT_MM")
        sb.appendLine("${nextHN()}TC_SHEET_TECH(\"SHT-1\");SHEET_SIZE_AND_THICKNESS")
        if (config.autoLoadSheet) sb.appendLine("${nextHN()}TC_SHEET_LOAD(\"SHL-1\");AUTO_LOAD_AND_MEASURE")
        sb.appendLine("${nextHN()};GOTOF ENTRY_LASER")

        realPlaced.forEachIndexed { idx, placed ->
            val subName = subProgNameMap[placed.part.name] ?: "SP1PART"
            val pIdx = partIndexMap[placed.part.name] ?: 101
            val rot90 = ((placed.rotationAngle.roundToInt() % 180) + 180) % 180 == 90
            val fh = if (rot90) placed.part.width else placed.part.height
            val trumpfY = (config.sheetHeight - placed.y - fh).coerceAtLeast(0.0)

            sb.appendLine("${nextHN()};ENTRY_LASER:")
            sb.appendLine("${nextHN()};(PART_ID:$pIdx INSTANCE:${idx + 1})")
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
            sb.appendLine("${nextHN()};(PART_ID:${201 + gIdx * 2} INSTANCE:1)")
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
        sb.appendLine("ED")
        return sb.toString()
    }

    // === БЛОК 3: ПОДПРОГРАММА ДЕТАЛИ (ОБХОД ПО/ПРОТИВ ЧАСОВОЙ, СТУПЕНЧАТАЯ ВРЕЗКА И МИКРОПЕРЕМЫЧКИ) ===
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
                ContourCutDirection.AUTO -> false
                ContourCutDirection.CLOCKWISE -> rawCcw
                ContourCutDirection.COUNTER_CLOCKWISE -> !rawCcw
            }
            val directedContour = if (needReverse) reverseContourEntities(contour) else contour
            val isCcw = isContourCcw(directedContour)
            val workEntities = if (!config.kerfCorrection && !isGrid && halfKerf > 0.001) {
                offsetContourEntities(directedContour, if (isHole) -halfKerf else halfKerf, isCcw)
            } else {
                directedContour.entities
            }

            val startPt = workEntities.first().start
            val leadLen = if (isGrid) 0.0 else if (isHole) config.holeLeadInLength else config.outerLeadInLength
            val piercePt = if (isGrid) startPt else computePiercePointFromEntities(workEntities, startPt, leadLen, isHole, isCcw)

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

            val useThickStepLeadIn = !isGrid && (config.arcLeadIn || config.thickness >= 5.0) && leadLen >= 1.5
            val speedFlag = if (config.sprintLineCut || useThickStepLeadIn) 110 else 100
            val comment = if (config.sprintLineCut || useThickStepLeadIn) ";SprintLine" else ";LTT2"
            sb.appendLine("${nextN()}TC_LASER_ON(9,\"$techTable\",${config.pierceMode.code},$speedFlag)$comment")

            if (config.kerfCorrection && !isGrid) {
                val corrSide = when {
                    !isHole && isCcw -> "T_RIGHT"
                    !isHole && !isCcw -> "T_LEFT"
                    isHole && !isCcw -> "T_LEFT"
                    else -> "T_RIGHT"
                }
                sb.appendLine("${nextN()}TC_LASERCORR_ON($corrSide)")
                sb.appendLine("${nextN()}G01X0.000Y0.000")
            }

            val dxLead = startPt.x - curX
            val dyLead = startPt.y - curY
            val totalLead = hypot(dxLead, dyLead)
            if (totalLead > 0.001) {
                if (useThickStepLeadIn && totalLead >= 1.4) {
                    val arcR = minOf(0.9, totalLead * 0.35)
                    val ratio1 = ((totalLead - arcR - 0.35) / totalLead).coerceIn(0.4, 0.85)
                    val ratio2 = ((totalLead - arcR) / totalLead).coerceIn(ratio1, 0.92)
                    sb.appendLine("${nextN()}G01X${f3(dxLead * ratio1)}Y${f3(dyLead * ratio1)}")
                    sb.appendLine("${nextN()}TC_LASER_ON(11,\"$techTable\",0,100);LTT2")
                    sb.appendLine("${nextN()}G01X${f3(dxLead * (ratio2 - ratio1))}Y${f3(dyLead * (ratio2 - ratio1))}")
                    val remX = dxLead * (1.0 - ratio2)
                    val remY = dyLead * (1.0 - ratio2)
                    val perpX = -remY * 0.5
                    val perpY = remX * 0.5
                    sb.appendLine("${nextN()}G03X${f3(remX)}Y${f3(remY)}I${f3(remX * 0.5 + perpX)}J${f3(remY * 0.5 + perpY)}")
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

    // === БЛОК 4: ГЕОМЕТРИЧЕСКИЕ ФУНКЦИИ (ОБХОД CW/CCW, СМЕЩЕНИЕ КЕРФА, ВРЕЗКА И ПЕРЕМЫЧКИ) ===
    private fun reverseContourEntities(contour: DxfContour): DxfContour {
        val rev = contour.entities.asReversed().map { e ->
            when (e) {
                is DxfEntity.Line -> DxfEntity.Line(e.end, e.start)
                is DxfEntity.Arc -> if (e.isFullCircle) e else e.copy(
                    start = e.end,
                    end = e.start,
                    startAngleDeg = e.endAngleDeg,
                    endAngleDeg = e.startAngleDeg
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
                    sb.appendLine("${nextN()}G03I${f3(iRel)}J${f3(jRel)}")
                    curX to curY
                } else {
                    val dx = entity.end.x - curX
                    val dy = entity.end.y - curY
                    val iRel = entity.center.x - curX
                    val jRel = entity.center.y - curY
                    val sweep = (entity.endAngleDeg - entity.startAngleDeg + 360.0) % 360.0
                    val gCode = if (sweep  entity.startAngleDeg) "G03" else "G02"
                    sb.appendLine("${nextN()}$gCode X${f3(dx)}Y${f3(dy)}I${f3(iRel)}J${f3(jRel)}")
                    entity.end.x to entity.end.y
                }
            }
        }
    }
    private fun computePiercePointFromEntities(
        entities: List<DxfEntity>,
        startPt: Point2D,
        leadLen: Double,
        isHole: Boolean,
        isCcw: Boolean
    ): Point2D {
        if (leadLen <= 0.01 || entities.isEmpty()) return startPt
        val first = entities.first()
        if (first is DxfEntity.Arc && first.isFullCircle) {
            val pr = if (isHole) (first.radius - leadLen).coerceAtLeast(0.4) else (first.radius + leadLen)
            return Point2D(first.center.x + pr, first.center.y)
        }
        val dx = first.end.x - first.start.x
        val dy = first.end.y - first.start.y
        val len = hypot(dx, dy).takeIf { it > 1e-5 } ?: return startPt
        val outX = (dy / len) * (if (isCcw) 1.0 else -1.0)
        val outY = (-dx / len) * (if (isCcw) 1.0 else -1.0)
        val sign = if (isHole) -1.0 else 1.0
        return Point2D(startPt.x + outX * leadLen * sign, startPt.y + outY * leadLen * sign)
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

    fun applySavedFileName(rawLst: String, savedFileName: String): String {
        val cleanName = savedFileName.trim().ifEmpty { "TRUMPF3030.LST" }
        val baseUpper = cleanName.substringBeforeLast('.').uppercase(Locale.US).ifEmpty { "TRUMPF3030" }
        return rawLst.replace(Regex("""^(DA,')[^']+('.*)$""", RegexOption.MULTILINE)) { m ->
            val oldName = m.groupValues[1]
            if (oldName.startsWith("SP") || oldName.startsWith("G")) m.value
            else "${m.groupValues[1]}$baseUpper.LST${m.groupValues[2]}"
        }
    }
}
// === END БЛОК 4 ===
  

    // === БЛОК 5: ОБМЕН БЛОКАМИ КОДА С РЕДАКТОРОМ .LST ===
    fun applySavedFileName(lstText: String, rawFileName: String): String {
        val cleanName = rawFileName.substringBeforeLast(".")
            .replace(Regex("[^A-Za-z0-9_]"), "_")
            .trim('_')
            .take(20)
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
}



