package com.example.trumpfnester

enum class ManualCategory(val label: String) {
    ALL("Все команды"),
    TC_CYCLES("Циклы TRUMPF (TC_)"),
    G_CODES("G-коды движения"),
    M_AND_SPECIAL("M-коды, оси и подача")
}

data class ManualEntry(
    val command: String,
    val category: ManualCategory,
    val title: String,
    val syntax: String,
    val parameters: String,
    val description: String,
    val example: String
)

object TrumpfManualData {

    val entries: List<ManualEntry> = listOf(
        ManualEntry(
            command = "TC_LASER_ON",
            category = ManualCategory.TC_CYCLES,
            title = "Включение лазерного луча и прожиг",
            syntax = "TC_LASER_ON(ТипРеза, \"Таблица\", ТипПрожига, РежимСкорости)",
            parameters = "• 1-й параметр (ТипРеза): 1 — прожиг+рез, 5 — продолжение реза, 6 — только рез без прожига, 9 — стандартный контур, 11 — выпаривание/гравировка/LTT2, 12 — край листа.\n" +
                    "• 2-й параметр (\"Таблица\"): имя технологической таблицы (например, \"ST030MD0-O2S0-30-2\").\n" +
                    "• 3-й параметр (ТипПрожига): 0 — без прожига (с края), 10 — обычный прожиг, 20 — мягкий импульсный прожиг.\n" +
                    "• 4-й параметр (РежимСкорости): 100 — нормальная скорость (LTT), 110 — SprintLine, 200/210 — малые контуры, 400 — выпаривание (ABDAMPFEN), 500 — маркировка/гравировка (KENNZ).",
            description = "Главная технологическая команда TRUMPF. Устанавливает давление газа, диаметр сопла, фокусное расстояние, мощность лазера и выполняет прожиг металла перед началом движения по контуру.",
            example = "TC_LASER_ON(9,\"ST030MD0-O2S0-30-2\",10,110);SprintLine"
        ),
        ManualEntry(
            command = "TC_LASER_OFF",
            category = ManualCategory.TC_CYCLES,
            title = "Выключение лазера и переход к следующему контуру",
            syntax = "TC_LASER_OFF(РежимВыключения)",
            parameters = "• 1 — стандартное окончание реза с закрытием клапана газа.\n" +
                    "• 2 — полное выключение луча и сброс технологического состояния в конце программы.\n" +
                    "• 3 — выключение с подъёмом режущей головы на высоту TC_POS_LEVEL (SprintLine_ENDE).\n" +
                    "• 4 — выключение на лету без подъёма головы для быстрых переездов между близкими отверстиями (FlyLine_ENDE).",
            description = "Гасит лазерный луч по завершении контура и определяет, нужно ли поднимать режущую голову на безопасную высоту перед переездом.",
            example = "TC_LASER_OFF(3);SprintLine_ENDE"
        ),
        ManualEntry(
            command = "TC_LASERCORR_ON",
            category = ManualCategory.TC_CYCLES,
            title = "Включение компенсации ширины лазерного реза",
            syntax = "TC_LASERCORR_ON(Сторона)",
            parameters = "• T_LEFT — смещение центра луча влево от контура (для наружного контура при обходе против часовой стрелки и для отверстий по часовой — чтобы деталь получилась в точный номинальный размер).\n" +
                    "• T_RIGHT — смещение центра луча вправо от контура.",
            description = "Компенсирует половину ширины реза (kerf) из таблицы технологии. Без этой команды деталь 50×50 мм вырежется меньше на ширину луча (например, 49.7×49.7 мм).",
            example = "TC_LASERCORR_ON(T_LEFT)"
        ),
        ManualEntry(
            command = "TC_MICROJOINT",
            category = ManualCategory.TC_CYCLES,
            title = "Активация таблицы микроперемычек",
            syntax = "TC_MICROJOINT(\"MIJO-1\")",
            parameters = "• \"MIJO-1\" — ссылка на таблицу BEGIN_MICROJOINT в заголовке файла, где задана ширина перемычек (обычно 0.4–0.7 мм) для малых, средних и крупных контуров.",
            description = "Разрешает стойке оставлять неразрезанные перемычки на контурах деталей, чтобы вырезанные детали не опрокидывались и не задевали режущую голову.",
            example = "TC_MICROJOINT(\"MIJO-1\")"
        ),
        ManualEntry(
            command = "TC_PCS_PIERCE",
            category = ManualCategory.TC_CYCLES,
            title = "Предварительный прожиг (PierceLine)",
            syntax = "TC_PCS_PIERCE",
            parameters = "Вызывается без параметров в шапке главной программы перед циклом резки.",
            description = "Активирует интеллектуальный контроль прожига (PierceLine): станок сам определяет момент пробития листа насквозь и сразу переходит к резке, экономя время и защищая линзу от брызг.",
            example = "TC_PCS_PIERCE"
        ),
        ManualEntry(
            command = "TC_POS_LEVEL",
            category = ManualCategory.TC_CYCLES,
            title = "Безопасная высота подъёма режущей головы (ось Z)",
            syntax = "TC_POS_LEVEL(Высота_мм)",
            parameters = "• Высота_мм — расстояние по оси Z от поверхности листа до сопла при холостых переездах (обычно 40.0 мм; для маркировки может снижаться до 30.0 мм).",
            description = "Задаёт уровень подъёма режущей головы при перемещении между контурами и деталями, чтобы исключить столкновение с поднявшимися краями вырезанных деталей.",
            example = "TC_POS_LEVEL(40.0)"
        ),
        ManualEntry(
            command = "TC_SHEET_TECH",
            category = ManualCategory.TC_CYCLES,
            title = "Передача параметров листа в систему ЧПУ",
            syntax = "TC_SHEET_TECH(\"SHT-1\")",
            parameters = "• \"SHT-1\" — имя набора данных из секции BEGIN_SHEET_TECH (габариты X и Y, толщина Z, плотность материала, группа стали).",
            description = "Настраивает рабочую зону станка, ограничения по зажимам (прихватам) и базовую высоту отслеживания емкостного датчика высоты сопла.",
            example = "TC_SHEET_TECH(\"SHT-1\");BLECHLAGE"
        ),
        ManualEntry(
            command = "TC_SHEET_LOAD",
            category = ManualCategory.TC_CYCLES,
            title = "Цикл загрузки листа и обмера положения на паллете",
            syntax = "TC_SHEET_LOAD(\"SHL-1\")",
            parameters = "• \"SHL-1\" — ссылка на таблицу BEGIN_MACHINE_LOAD_DATA / BEGIN_SHEET_LOAD_DATA (тип загрузки, присоски, обмер края листа по упорам).",
            description = "Запускает автоматическую загрузку листа (если подключён LiftMaster) и/или оптический обмер угла и поворота листа на рабочем столе (BLECHLAGE) с автоматическим доворотом всей программы.",
            example = "TC_SHEET_LOAD(\"SHL-1\")"
        )
    )
        .plus(
            listOf(
                ManualEntry(
                    command = "TC_PART_END",
                    category = ManualCategory.TC_CYCLES,
                    title = "Отметка об окончании резки детали / программы",
                    syntax = "TC_PART_END(НомерДеталиНаЛисте)",
                    parameters = "• 1, 2, 3... — порядковый номер вырезанной детали (для счётчика выполненных деталей на стойке и сортировщика SortMaster).\n" +
                            "• -1 — завершение обработки всех деталей на листе.",
                    description = "Фиксирует завершение очередной детали в статистике сменного задания. Для резов разделения решётки (отходов) эта команда не ставится.",
                    example = "TC_PART_END(1)"
                ),
                ManualEntry(
                    command = "TC_LEAD_IN",
                    category = ManualCategory.TC_CYCLES,
                    title = "Загрузка параметров врезки в контур",
                    syntax = "TC_LEAD_IN(\"LI-1\", T_LEFT)",
                    parameters = "• \"LI-1\" — таблица врезок BEGIN_LEAD_IN (длина врезки, радиус дуги, угол подхода, предварительный подрез).\n" +
                            "• T_LEFT / T_RIGHT — сторона коррекции инструмента.",
                    description = "Применяется перед наружными контурами с микроперемычками или сложной геометрией подхода.",
                    example = "TC_LEAD_IN(\"LI-1\",T_LEFT)"
                ),
                ManualEntry(
                    command = "TC_FOCUS_OFFSET_ON",
                    category = ManualCategory.TC_CYCLES,
                    title = "Смещение фокуса луча при врезке в толстый металл",
                    syntax = "TC_FOCUS_OFFSET_ON ... TC_FOCUS_OFFSET_OFF",
                    parameters = "Используется парой: включается на участке предварительного реза (VORSCHNITT) и отключается перед выходом на основной контур.",
                    description = "Временно поднимает фокусное пятно выше поверхности листа во время врезки в толстую сталь (8–20 мм), чтобы расплавленный металл легче выдувался из канала реза.",
                    example = "TC_FOCUS_OFFSET_ON"
                ),
                ManualEntry(
                    command = "TC_SHEET_THICK",
                    category = ManualCategory.TC_CYCLES,
                    title = "Контроль толщины листа перед резом решётки",
                    syntax = "TC_SHEET_THICK()",
                    parameters = "Без параметров.",
                    description = "Проверяет фактическую толщину/высоту листа на краю скелета перед выполнением отрезного реза разделения решётки.",
                    example = "TC_SHEET_THICK()"
                ),
                ManualEntry(
                    command = "G00",
                    category = ManualCategory.G_CODES,
                    title = "Ускоренный холостой ход (без резки)",
                    syntax = "G00 X... Y...",
                    parameters = "• X, Y — целевая координата или приращение (в мм).",
                    description = "Перемещает режущую голову на максимальной скорости с выключенным лазером к точке врезки следующего контура.",
                    example = "G00 X125.500 Y40.000"
                ),
                ManualEntry(
                    command = "G01",
                    category = ManualCategory.G_CODES,
                    title = "Линейная интерполяция (резка по прямой)",
                    syntax = "G01 X... Y...",
                    parameters = "• X, Y — конечная точка отрезка (в G90) или смещение по осям (в G91).",
                    description = "Движение режущей головы строго по прямой линии с рабочей скоростью резки из технологической таблицы.",
                    example = "G01 X50.000 Y0.000"
                ),
                ManualEntry(
                    command = "G02",
                    category = ManualCategory.G_CODES,
                    title = "Круговая интерполяция по часовой стрелке",
                    syntax = "G02 X... Y... I... J...",
                    parameters = "• X, Y — конечная точка дуги.\n" +
                            "• I, J — смещение центра окружности относительно НАЧАЛЬНОЙ точки дуги по осям X и Y.",
                    description = "Вырезает дугу или полную окружность (если X и Y опущены, а заданы только I и J) по часовой стрелке.",
                    example = "G02 X10.000 Y-10.000 J-10.000"
                ),
                ManualEntry(
                    command = "G03",
                    category = ManualCategory.G_CODES,
                    title = "Круговая интерполяция против часовой стрелки",
                    syntax = "G03 X... Y... I... J...",
                    parameters = "• X, Y — конечная точка дуги.\n" +
                            "• I, J — смещение центра окружности относительно начальной точки дуги по X и Y.",
                    description = "Вырезает дугу или полную окружность против часовой стрелки (стандартное направление для внутренних круглых отверстий при T_LEFT).",
                    example = "G03 I-5.000"
                )
            )
        )
        .plus(
            listOf(
                ManualEntry(
                    command = "G71",
                    category = ManualCategory.G_CODES,
                    title = "Метрическая система координат (миллиметры)",
                    syntax = "G71",
                    parameters = "Без параметров (устанавливается в начале главной программы).",
                    description = "Переводит стойку Sinumerik 840D в режим работы в миллиметрах (в отличие от G70 — дюймов).",
                    example = "G71"
                ),
                ManualEntry(
                    command = "G90",
                    category = ManualCategory.G_CODES,
                    title = "Абсолютная система координат",
                    syntax = "G90",
                    parameters = "Без параметров.",
                    description = "Все координаты X и Y отсчитываются от текущего нуля программы (в главной программе HP — от угла листа). Обязательно включается в конце каждой подпрограммы перед M17.",
                    example = "G90"
                ),
                ManualEntry(
                    command = "G91",
                    category = ManualCategory.G_CODES,
                    title = "Система координат в приращениях (относительная)",
                    syntax = "G91",
                    parameters = "Без параметров.",
                    description = "Каждое следующее перемещение X и Y задаётся как смещение относительно текущей точки положения лазера. Используется во всех подпрограммах деталей (UP), чтобы деталь можно было вызывать в любом месте листа и поворачивать.",
                    example = "G91"
                ),
                ManualEntry(
                    command = "G821",
                    category = ManualCategory.G_CODES,
                    title = "Точный останов / сглаживание контура",
                    syntax = "G821 / G822",
                    parameters = "• G821 — точный останов на конце контура с микроперемычкой.\n" +
                            "• G822 — плавный переход скорости без полной остановки.",
                    description = "Управляет динамикой торможения приводов станка на стыках сегментов и при завершении контура.",
                    example = "G822"
                ),
                ManualEntry(
                    command = "ROT",
                    category = ManualCategory.M_AND_SPECIAL,
                    title = "Поворот системы координат (поворот детали)",
                    syntax = "ROT RPL=Угол ... ROT",
                    parameters = "• RPL=Угол — угол поворота в градусах против часовой стрелки (например, RPL=90.00, RPL=180.00, RPL=270.00).\n" +
                            "• Пустая команда ROT после вызова подпрограммы отменяет поворот.",
                    description = "Поворачивает локальную систему координат вокруг текущей точки привязки детали перед вызовом её подпрограммы.",
                    example = "ROT RPL=90.00\nSP1PART\nROT"
                ),
                ManualEntry(
                    command = "MIRROR",
                    category = ManualCategory.M_AND_SPECIAL,
                    title = "Зеркальное отражение детали",
                    syntax = "MIRROR X / MIRROR Y ... MIRROR",
                    parameters = "• MIRROR X — зеркальное отражение относительно оси X.\n" +
                            "• MIRROR Y — зеркальное отражение относительно оси Y.\n" +
                            "• Пустая команда MIRROR отменяет отражение.",
                    description = "Позволяет вырезать зеркальную деталь из одной и той же подпрограммы. Важно: при зеркалировании сторона коррекции T_LEFT автоматически инвертируется стойкой.",
                    example = "MIRROR Y\nSP1PART\nMIRROR"
                ),
                ManualEntry(
                    command = "F141000",
                    category = ManualCategory.M_AND_SPECIAL,
                    title = "Максимальная скорость подачи приводов / управление подачей",
                    syntax = "F141000 / AF=$P_F / F=AF*0.50FLIN",
                    parameters = "• F141000 — максимальная скорость позиционирования (141 м/мин).\n" +
                            "• AF=$P_F — сохранение текущей рабочей скорости резки в переменную AF.\n" +
                            "• F=AF*0.50FLIN — линейное снижение скорости до 50% перед острым углом.\n" +
                            "• F=AF*1.00FNORM — возврат к 100% рабочей скорости.",
                    description = "Управляет скоростью перемещения и плавным замедлением на сложных углах и радиусах.",
                    example = "F141000"
                ),
                ManualEntry(
                    command = "MSG",
                    category = ManualCategory.M_AND_SPECIAL,
                    title = "Вывод информационного сообщения на экран стойки",
                    syntax = "MSG(\"Текст сообщения\")",
                    parameters = "• Текст в кавычках (рекомендуется латиница) — отображается в строке состояния оператора Sinumerik 840D во время выполнения программы.",
                    description = "Показывает оператору имя текущей главной программы, габариты листа и номер выполняемой подпрограммы.",
                    example = "MSG(\"MAIN_PROGRAM,TRUMPF3030\")"
                ),
                ManualEntry(
                    command = "M17",
                    category = ManualCategory.M_AND_SPECIAL,
                    title = "Возврат из подпрограммы в главную программу",
                    syntax = "M17",
                    parameters = "Без параметров (ставится в конце каждой подпрограммы UP перед M02).",
                    description = "Завершает выполнение подпрограммы детали и возвращает управление в главную программу HP на следующую строку после вызова подпрограммы.",
                    example = "M17"
                ),
                ManualEntry(
                    command = "M30",
                    category = ManualCategory.M_AND_SPECIAL,
                    title = "Конец главной управляющей программы",
                    syntax = "M30",
                    parameters = "Без параметров (последняя команда главной программы HP).",
                    description = "Полностью завершает выполнение управляющей программы, сбрасывает режимы и возвращает указатель в начало файла.",
                    example = "M30"
                )
            )
        )

    // Находит все команды справочника, которые встречаются в переданном тексте кода
    fun findCommandsInCode(codeText: String): List<ManualEntry> {
        if (codeText.isBlank()) return emptyList()
        val upper = codeText.uppercase()
        return entries.filter { entry ->
            val key = entry.command.uppercase()
            if (key == "F141000") upper.contains("F141000") || upper.contains("FLIN")
            else Regex("""\b${Regex.escape(key)}\b""").containsMatchIn(upper)
        }
    }
}
