package com.example.cyclecalendar.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cyclecalendar.data.IntercourseDao
import com.example.cyclecalendar.data.IntercourseDay
import com.example.cyclecalendar.data.NoteDao
import com.example.cyclecalendar.data.NoteEntity
import com.example.cyclecalendar.data.PeriodDao
import com.example.cyclecalendar.data.PeriodEntity
import com.example.cyclecalendar.data.SettingEntity
import com.example.cyclecalendar.data.SettingsDao
import com.example.cyclecalendar.ui.theme.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import com.example.cyclecalendar.domain.mergePeriods

class PeriodViewModel(
    private val periodDao: PeriodDao,
    private val intercourseDao: IntercourseDao,
    private val noteDao: NoteDao,
    private val settingsDao: SettingsDao,
    initialTheme: ThemeMode = ThemeMode.SYSTEM
) : ViewModel() {

    val periodDuration: StateFlow<Int> = settingsDao.getSetting("period_duration")
        .map { str -> str?.toIntOrNull()?.coerceIn(1, 10) ?: 5 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 5)

    // --- Длина цикла: ручное значение или «авто» (по статистике) ---
    // null = авто: используется средняя по последним циклам (или оценка 28)
    val cycleLength: StateFlow<Int?> = settingsDao.getSetting("cycle_length")
        .map { it?.toIntOrNull()?.coerceIn(15, 60) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setCycleLength(days: Int?) {
        viewModelScope.launch {
            // пустая строка = «авто», чтение через toIntOrNull() даст null
            settingsDao.setSetting(
                SettingEntity("cycle_length", days?.coerceIn(15, 60)?.toString() ?: "")
            )
        }
    }


    // Периоды нормализованы: пересекающиеся и смежные записи слиты в одну.
    // Без этого две записи («31 дек» и «1 янв») ломали статистику:
    // она считала их двумя циклами — «1 день» и «новый цикл с 1 января».
    val periods: StateFlow<List<PeriodEntity>> = combine(periodDao.observeAll(), periodDuration) { list, duration ->
        mergePeriods(list, duration)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())


    val periodDays: StateFlow<Set<LocalDate>> = combine(periods, periodDuration) { periodList, duration ->
        val days = mutableSetOf<LocalDate>()
        for (p in periodList) {
            val end = p.endDate ?: p.startDate.plusDays((duration - 1).toLong())
            var current = p.startDate
            while (!current.isAfter(end)) {
                days.add(current)
                current = current.plusDays(1)
            }
        }
        days.toSet()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val periodStartDates: StateFlow<Set<LocalDate>> = periods
        .map { list -> list.map { it.startDate }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val sexDays: StateFlow<Set<LocalDate>> = intercourseDao.observeAll()
        .map { list -> list.map { it.date }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val notes: StateFlow<Map<LocalDate, String>> = noteDao.observeAll()
        .map { list -> list.associate { it.date to it.text } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val themeMode: StateFlow<ThemeMode> = settingsDao.getSetting("theme_mode")
        .map { modeString ->
            when (modeString) {
                "LIGHT" -> ThemeMode.LIGHT
                "DARK" -> ThemeMode.DARK
                else -> ThemeMode.SYSTEM
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), initialTheme)

    val notifyPeriod: StateFlow<Boolean> = settingsDao.getSetting("notify_period")
        .map { it == "true" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val notifyOvulation: StateFlow<Boolean> = settingsDao.getSetting("notify_ovulation")
        .map { it == "true" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun toggleIntercourse(date: LocalDate) {
        viewModelScope.launch {
            val existing = intercourseDao.get(date)
            if (existing != null) {
                intercourseDao.delete(existing)
            } else {
                intercourseDao.insert(IntercourseDay(date))
            }
        }
    }

    fun saveNote(date: LocalDate, text: String) {
        viewModelScope.launch {
            if (text.isBlank()) {
                noteDao.deleteByDate(date)
            } else {
                noteDao.insert(NoteEntity(date, text.trim()))
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            settingsDao.setSetting(SettingEntity("theme_mode", mode.name))
        }
    }

    fun setPeriodDuration(duration: Int) {
        viewModelScope.launch {
            settingsDao.setSetting(SettingEntity("period_duration", duration.coerceIn(1, 10).toString()))
        }
    }

    fun setNotifyPeriod(enabled: Boolean) {
        viewModelScope.launch {
            settingsDao.setSetting(SettingEntity("notify_period", enabled.toString()))
        }
    }

    fun setNotifyOvulation(enabled: Boolean) {
        viewModelScope.launch {
            settingsDao.setSetting(SettingEntity("notify_ovulation", enabled.toString()))
        }
    }

    // --- Режим редактирования месячных ---

    fun snapshotPeriods(): List<PeriodEntity> = periods.value

    fun restorePeriods(snapshot: List<PeriodEntity>) {
        viewModelScope.launch {
            periodDao.deleteAll()
            snapshot.forEach { periodDao.insert(it) }
        }
    }

    // Тап в режиме редактирования: по неотмеченному дню — новый период с автозаполнением,
    // по отмеченному — удаление одного дня (с разбиением диапазона при необходимости)
    fun editModeTap(date: LocalDate) {
        viewModelScope.launch {
            val duration = periodDuration.value
            val containing = periods.value.find { p ->
                val end = p.endDate ?: p.startDate.plusDays((duration - 1).toLong())
                !date.isBefore(p.startDate) && !date.isAfter(end)
            }
            if (containing != null) {
                removeSingleDay(date, containing)
            } else {
                periodDao.insert(
                    PeriodEntity(
                        startDate = date,
                        endDate = date.plusDays((duration - 1).toLong())
                    )
                )
            }
        }
    }

    private suspend fun removeSingleDay(date: LocalDate, period: PeriodEntity) {
        val duration = periodDuration.value
        val end = period.endDate ?: period.startDate.plusDays((duration - 1).toLong())
        when {
            period.startDate == end -> periodDao.delete(period)
            date == period.startDate -> periodDao.update(period.copy(startDate = date.plusDays(1)))
            date == end -> periodDao.update(period.copy(endDate = date.minusDays(1)))
            else -> {
                // День внутри диапазона: разрезаем период на два
                periodDao.update(period.copy(endDate = date.minusDays(1)))
                periodDao.insert(PeriodEntity(startDate = date.plusDays(1), endDate = end))
            }
        }
    }

    // --- Фон ---

    val backgroundIndex: StateFlow<Int> = settingsDao.getSetting("bg_index")
        .map { it?.toIntOrNull() ?: -1 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), -1)

    val bgOverlayAlpha: StateFlow<Int> = settingsDao.getSetting("bg_overlay_alpha")
        .map { it?.toIntOrNull()?.coerceIn(0, 95) ?: 70 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 70)

    val bgBlur: StateFlow<Int> = settingsDao.getSetting("bg_blur")
        .map { it?.toIntOrNull()?.coerceIn(0, 25) ?: 6 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 6)

    val bgBrightness: StateFlow<Int> = settingsDao.getSetting("bg_brightness")
        .map { it?.toIntOrNull()?.coerceIn(-50, 50) ?: 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val customBgPath: StateFlow<String?> = settingsDao.getSetting("bg_custom_path")
        .map { it?.takeIf(String::isNotBlank) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setBgIndex(index: Int) {
        viewModelScope.launch {
            settingsDao.setSetting(SettingEntity("bg_index", index.toString()))
        }
    }

    fun setBgOverlayAlpha(alpha: Int) {
        viewModelScope.launch {
            settingsDao.setSetting(SettingEntity("bg_overlay_alpha", alpha.toString()))
        }
    }

    fun setBgBlur(blur: Int) {
        viewModelScope.launch {
            settingsDao.setSetting(SettingEntity("bg_blur", blur.toString()))
        }
    }

    fun setBgBrightness(brightness: Int) {
        viewModelScope.launch {
            settingsDao.setSetting(SettingEntity("bg_brightness", brightness.toString()))
        }
    }

    fun setCustomBackground(path: String) {
        viewModelScope.launch {
            settingsDao.setSetting(SettingEntity("bg_custom_path", path))
            settingsDao.setSetting(SettingEntity("bg_index", "3"))
        }
    }

    // --- Экспорт / импорт (файл JSON) ---

    fun buildBackupJson(): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("exported_at", LocalDate.now().toString())

        val periodsArr = JSONArray()
        periods.value.forEach { p ->
            val o = JSONObject()
            o.put("start", p.startDate.toString())
            p.endDate?.let { o.put("end", it.toString()) }
            periodsArr.put(o)
        }
        root.put("periods", periodsArr)

        val intArr = JSONArray()
        sexDays.value.sorted().forEach { intArr.put(it.toString()) }
        root.put("intercourse", intArr)

        val notesArr = JSONArray()
        notes.value.toSortedMap().forEach { (date, text) ->
            val o = JSONObject()
            o.put("date", date.toString())
            o.put("text", text)
            notesArr.put(o)
        }
        root.put("notes", notesArr)

        val st = JSONObject()
        st.put("period_duration", periodDuration.value)
        st.put("notify_period", notifyPeriod.value)
        st.put("notify_ovulation", notifyOvulation.value)
        cycleLength.value?.let { st.put("cycle_length", it) } // <-- новая строка
        root.put("settings", st)

        return root.toString(2)
    }

    fun exportBackup(uri: Uri, context: Context, onDone: (String?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val json = buildBackupJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException("Не удалось открыть файл для записи")
                withContext(Dispatchers.Main) { onDone(null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone("Ошибка экспорта: ${e.message}") }
            }
        }
    }

    fun importBackup(uri: Uri, context: Context, onDone: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val json = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader()?.readText()
                    ?: throw IllegalStateException("Файл не прочитан")
                withContext(Dispatchers.Main) { onDone(applyBackup(json)) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone("Ошибка импорта: ${e.message}") }
            }
        }
    }

    // Общая логика применения бэкапа: используется и файловым импортом, и Wi-Fi синхронизацией
    private suspend fun applyBackup(json: String): String = withContext(Dispatchers.IO) {
        val root = JSONObject(json)
        if (root.optInt("version", -1) != 1) {
            throw IllegalArgumentException("Неподдерживаемая версия файла")
        }

        val periodList = mutableListOf<PeriodEntity>()
        val periodsArr = root.optJSONArray("periods") ?: JSONArray()
        for (i in 0 until periodsArr.length()) {
            val o = periodsArr.getJSONObject(i)
            val start = LocalDate.parse(o.getString("start"))
            val end = if (o.has("end")) LocalDate.parse(o.getString("end")) else null
            // Защита от битых данных: конец не раньше начала
            val safeEnd = end?.takeIf { !it.isBefore(start) }
            periodList.add(PeriodEntity(startDate = start, endDate = safeEnd))
        }

        val intDates = mutableListOf<LocalDate>()
        val intArr = root.optJSONArray("intercourse") ?: JSONArray()
        for (i in 0 until intArr.length()) {
            intDates.add(LocalDate.parse(intArr.getString(i)))
        }

        val noteList = mutableListOf<Pair<LocalDate, String>>()
        val notesArr = root.optJSONArray("notes") ?: JSONArray()
        for (i in 0 until notesArr.length()) {
            val o = notesArr.getJSONObject(i)
            noteList.add(LocalDate.parse(o.getString("date")) to o.getString("text"))
        }
        val settings = root.optJSONObject("settings")

        // Полная замена: сначала чистим текущие данные, потом вставляем из бэкапа
        periodDao.deleteAll()
        periodList.forEach { periodDao.insert(it) }

        intercourseDao.observeAll().first().forEach { intercourseDao.delete(it) }
        intDates.forEach { intercourseDao.insert(IntercourseDay(it)) }

        noteDao.observeAll().first().forEach { noteDao.deleteByDate(it.date) }
        noteList.forEach { (date, text) -> noteDao.insert(NoteEntity(date, text)) }

        settings?.let { st ->
            if (st.has("period_duration")) {
                settingsDao.setSetting(
                    SettingEntity(
                        "period_duration",
                        st.getInt("period_duration").coerceIn(1, 10).toString()
                    )
                )
            }
            if (st.has("notify_period")) {
                settingsDao.setSetting(
                    SettingEntity("notify_period", st.getBoolean("notify_period").toString())
                )
            }
            if (st.has("notify_ovulation")) {
                settingsDao.setSetting(
                    SettingEntity("notify_ovulation", st.getBoolean("notify_ovulation").toString())
                )
            }
            if (st.has("cycle_length")) {
                val v = st.optInt("cycle_length", -1)
                settingsDao.setSetting(
                    SettingEntity("cycle_length", if (v in 15..60) v.toString() else "")
                )
            }
        }

        "Импорт завершён: периодов ${periodList.size}, отметок ${intDates.size}, заметок ${noteList.size}"
    }

    // --- Синхронизация по Wi-Fi ---

    val syncPin: StateFlow<String> = settingsDao.getSetting("sync_pin")
        .map { it ?: "" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    fun setSyncPin(pin: String) {
        viewModelScope.launch {
            settingsDao.setSetting(
                SettingEntity("sync_pin", pin.filter { it.isDigit() }.take(6))
            )
        }
    }

    // Приём JSON по сети (использует ту же логику, что и файловый импорт)
    fun importBackupJson(json: String, onDone: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val message = applyBackup(json)
                withContext(Dispatchers.Main) { onDone(message) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone("Ошибка импорта: ${e.message}") }
            }
        }
    }
}
