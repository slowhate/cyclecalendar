package com.example.cyclecalendar

import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.cyclecalendar.notifications.CycleCheckWorker
import com.example.cyclecalendar.notifications.NotificationHelper
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cyclecalendar.data.PeriodDatabase
import com.example.cyclecalendar.data.PeriodEntity
import com.example.cyclecalendar.domain.computeCycleStats
import com.example.cyclecalendar.domain.computeHistoricalCycles
import com.example.cyclecalendar.ui.PeriodViewModel
import com.example.cyclecalendar.ui.StatisticsScreen
import com.example.cyclecalendar.ui.theme.CycleCalendarTheme
import com.example.cyclecalendar.ui.theme.ThemeMode
import com.example.cyclecalendar.ui.theme.OnPredictedDark
import com.example.cyclecalendar.ui.theme.OnPredictedLight
import com.example.cyclecalendar.ui.theme.PredictedDark
import com.example.cyclecalendar.ui.theme.PredictedLight
import kotlinx.coroutines.runBlocking
import android.graphics.BitmapFactory
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import java.time.temporal.ChronoUnit
import com.example.cyclecalendar.sync.WifiSync
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut

// Прогнозный цикл: старт месячных, овуляция и окно фертильности
data class PredictedCycle(
    val start: LocalDate,
    val ovulation: LocalDate,
    val fertileWindow: List<LocalDate>
)

data class DayHeaderData(
    val isPeriodDay: Boolean,
    val cycleDay: Int?,
    val daysTillPeriod: Int?,
    val daysTillOvulation: Int?,
    val probability: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        NotificationHelper.ensureChannel(this)
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "cycle_daily_check",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CycleCheckWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(millisUntilNextCheck(), TimeUnit.MILLISECONDS)
                .build()
        )

        setContent {
            val context = LocalContext.current.applicationContext
            val database = remember { PeriodDatabase.build(context) }

            // Синхронное чтение темы до первой отрисовки — чтобы не было «мигания»
            val initialTheme = remember {
                runBlocking {
                    when (database.settingsDao().getSettingSync("theme_mode")) {
                        "LIGHT" -> ThemeMode.LIGHT
                        "DARK" -> ThemeMode.DARK
                        else -> ThemeMode.SYSTEM
                    }
                }
            }

            val viewModel: PeriodViewModel = viewModel {
                PeriodViewModel(
                    database.periodDao(),
                    database.intercourseDao(),
                    database.noteDao(),
                    database.settingsDao(),
                    initialTheme = initialTheme
                )
            }

            val themeMode by viewModel.themeMode.collectAsState()
            val view = LocalView.current
            val useDarkTheme = themeMode == ThemeMode.DARK ||
                    (themeMode == ThemeMode.SYSTEM && androidx.compose.foundation.isSystemInDarkTheme())

            // Иконки статус-бара: тёмные на светлом фоне, светлые на тёмном
            if (!view.isInEditMode) {
                LaunchedEffect(useDarkTheme) {
                    WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars =
                        !useDarkTheme
                }
            }

            CycleCalendarTheme(themeMode = themeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainApp(viewModel = viewModel)
                }
            }
        }
    }
}

private fun millisUntilNextCheck(): Long {
    val now = LocalDateTime.now()
    val nine = LocalTime.of(9, 0)
    val next = if (now.toLocalTime().isBefore(nine)) {
        now.toLocalDate().atTime(nine)
    } else {
        now.toLocalDate().plusDays(1).atTime(nine)
    }
    return Duration.between(now, next).toMillis()
}

@Composable
fun MainApp(viewModel: PeriodViewModel) {
    val themeMode by viewModel.themeMode.collectAsState()
    val periodDays by viewModel.periodDays.collectAsState()
    val sexDays by viewModel.sexDays.collectAsState()
    val periodStartDates by viewModel.periodStartDates.collectAsState()
    val periodDuration by viewModel.periodDuration.collectAsState()
    val periods by viewModel.periods.collectAsState()
    val notes by viewModel.notes.collectAsState()
    val notifyPeriod by viewModel.notifyPeriod.collectAsState()
    val notifyOvulation by viewModel.notifyOvulation.collectAsState()
    val manualCycleLength by viewModel.cycleLength.collectAsState()
    val context = LocalContext.current
    var pendingNotifyKey by remember { mutableStateOf<String?>(null) }

    // Синхронизация по Wi-Fi: PIN, статус, сервер-источник, IP приёмника
    val syncPin by viewModel.syncPin.collectAsState()
    var syncStatus by remember { mutableStateOf<String?>(null) }
    var syncServerActive by remember { mutableStateOf(false) }
    var serveJob by remember { mutableStateOf<Job?>(null) }
    var clientIp by remember { mutableStateOf("") }
    val syncScope = rememberCoroutineScope()

    // Состояние фона
    val bgIndex by viewModel.backgroundIndex.collectAsState()
    val bgOverlayAlpha by viewModel.bgOverlayAlpha.collectAsState()
    val bgBlur by viewModel.bgBlur.collectAsState()
    val bgBrightness by viewModel.bgBrightness.collectAsState()
    val customBgPath by viewModel.customBgPath.collectAsState()

    val isDark = themeMode == ThemeMode.DARK ||
            (themeMode == ThemeMode.SYSTEM && androidx.compose.foundation.isSystemInDarkTheme())

    // Выбор своей картинки с телефона (фото-пикер, разрешений не требует)
    val pickImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            try {
                val dest = File(context.filesDir, "custom_bg.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
                viewModel.setCustomBackground(dest.absolutePath)
            } catch (_: Exception) {
            }
        }
    }

    // Статус последней операции импорта/экспорта
    var importStatus by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackup(uri, context) { err ->
                importStatus = err ?: "Экспорт завершён"
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importBackup(uri, context) { importStatus = it }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val key = pendingNotifyKey
        if (granted && key != null) {
            if (key == "notify_period") viewModel.setNotifyPeriod(true)
            if (key == "notify_ovulation") viewModel.setNotifyOvulation(true)
        }
        pendingNotifyKey = null
    }

    fun handleNotifyChange(key: String, enabled: Boolean) {
        if (enabled && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            pendingNotifyKey = key
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            if (key == "notify_period") viewModel.setNotifyPeriod(enabled)
            if (key == "notify_ovulation") viewModel.setNotifyOvulation(enabled)
        }
    }

    // --- Синхронизация: источник (сервер) и приёмник (клиент) ---

    fun startSyncServer() {
        val pin = syncPin
        if (pin.isBlank()) {
            syncStatus = "Сначала задайте PIN в поле ниже"
            return
        }
        val ip = WifiSync.localIp()
        if (ip == null) {
            syncStatus = "Нет Wi-Fi подключения — локальный адрес недоступен"
            return
        }
        syncServerActive = true
        serveJob = syncScope.launch {
            syncStatus = "Ждём подключение. Ваш IP: $ip — введите его на втором устройстве"
            try {
                WifiSync.serve(pin) { viewModel.buildBackupJson() }
            } catch (e: Exception) {
                syncStatus = "Сервер остановлен: ${e.message}"
            }
            syncServerActive = false
            serveJob = null
        }
    }

    fun stopSyncServer() {
        WifiSync.stopServer()
        serveJob?.cancel()
        serveJob = null
        syncServerActive = false
        syncStatus = null
    }

    fun receiveSync() {
        val raw = clientIp.trim()
        if (raw.isBlank()) {
            syncStatus = "Введите IP источника (он показан на его экране «Отдать данные»)"
            return
        }
        // Терпим вставку вида "192.168.1.42:8777" — отрезаем порт
        val ip = raw.substringBefore(":")
        syncStatus = "Подключаемся к $ip..."
        syncScope.launch {
            WifiSync.fetch(ip, syncPin).fold(
                onSuccess = { json ->
                    viewModel.importBackupJson(json) { syncStatus = it }
                },
                onFailure = { syncStatus = "Ошибка: ${it.message}" }
            )
        }
    }

    // Средняя длина цикла — по последним шести циклам: перенесённая история
    // (старые редкие отметки за 2023–2024) не должна ломать прогноз
    val recentStarts = remember(periodStartDates) {
        periodStartDates.sorted().takeLast(6).toSet()
    }
    val stats = remember(recentStarts) { computeCycleStats(recentStarts) }
    val effectiveAverage = manualCycleLength ?: stats.average

    val historicalCycles = remember(periodStartDates) {
        computeHistoricalCycles(periodStartDates)
    }

    // Прогнозные и восстановленные циклы.
    // 1) Пропущенные циклы в разрывах истории: если между двумя фактическими
    //    стартами больше средней длины цикла — вставляем прогнозные старты.
    // 2) Текущий цикл: овуляция и фертильность от последнего фактического старта
    //    (computeHistoricalCycles их не даёт — цикл ещё не завершён).
    // 3) Прогноз на 6 циклов вперёд от следующего старта.
    val predictedCycles = remember(periodStartDates, effectiveAverage, periodDuration) {
        val avg = effectiveAverage.toLong()
        val list = mutableListOf<PredictedCycle>()

        fun addCycle(periodStart: LocalDate) {
            val ovulation = periodStart.plusDays(avg).minusDays(14)
            val fertile = (-4L..2L).map { ovulation.plusDays(it) }
            list.add(PredictedCycle(periodStart, ovulation, fertile))
        }

        val starts = periodStartDates.sorted()

        for (i in 0 until starts.size - 1) {
            val gap = ChronoUnit.DAYS.between(starts[i], starts[i + 1])
            val missing = Math.round(gap / avg.toDouble()).toInt() - 1
            for (k in 1..missing.coerceAtMost(12)) {
                addCycle(starts[i].plusDays(k * avg))
            }
        }

        starts.lastOrNull()?.let { addCycle(it) }

        // Прогноз на 6 циклов вперёд — от последнего фактического старта
        starts.lastOrNull()?.let { last ->
            val next = last.plusDays(avg)
            for (k in 0..5) {
                addCycle(next.plusDays(k * avg))
            }
        }

        list
    }

    // Овуляции и фертильные дни: фактические (по прошлым циклам) + прогнозные
    val allOvulations = remember(historicalCycles, predictedCycles) {
        (historicalCycles.map { it.ovulationDate } + predictedCycles.map { it.ovulation })
            .toSet()
    }
    val allFertileDays = remember(historicalCycles, predictedCycles) {
        (historicalCycles.flatMap { it.fertileWindow } + predictedCycles.flatMap { it.fertileWindow })
            .toSet()
    }

    val predictedPeriodDays = remember(predictedCycles, periodDuration) {
        predictedCycles
            .flatMap { cycle -> (0 until periodDuration).map { cycle.start.plusDays(it.toLong()) } }
            .toSet()
    }

    var isEditMode by remember { mutableStateOf(false) }
    val editSnapshot = remember { mutableStateOf<List<PeriodEntity>>(emptyList()) }
    var showSettings by remember { mutableStateOf(false) }
    var settingsTab by remember { mutableStateOf<String?>(null) } // null — меню, "appearance", "sync"
    var showStats by remember { mutableStateOf(false) }
    var showDaySheet by remember { mutableStateOf(false) }

    // Выбранный день: по умолчанию сегодня, меняется тапом по календарю
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }

    // Счётчик запросов «вернуться к текущему месяцу»: кнопка «Сегодня» его увеличивает
    var scrollToTodayTick by remember { mutableStateOf(0) }

    // Все старты: фактические + прогнозные — для расчёта шапки по любому дню
    val allStarts = remember(periodStartDates, predictedCycles) {
        (periodStartDates + predictedCycles.map { it.start }).sorted().distinct()
    }

    // Данные шапки считаются относительно цикла выбранного дня, а не от «сегодня»
    val headerInfo = remember(selectedDate, allStarts, periodDays, effectiveAverage) {
        val prev = allStarts.lastOrNull { it <= selectedDate }
        val next = allStarts.firstOrNull { it > selectedDate }
        val isPeriodDay = periodDays.contains(selectedDate)
        val cycleDay = prev?.let { (ChronoUnit.DAYS.between(it, selectedDate) + 1).toInt() }
        val daysTillPeriod = next?.let { ChronoUnit.DAYS.between(selectedDate, it).toInt() }
        // Длина текущего цикла: до следующего старта; отсекаем абсурдные разрывы в годах
        val cycleLen = if (prev != null && next != null) {
            ChronoUnit.DAYS.between(prev, next).toInt().coerceIn(1, 200)
        } else effectiveAverage
        val ovulation = prev?.plusDays((cycleLen - 14).coerceAtLeast(1).toLong())
        val daysTillOvulation = ovulation?.let { ChronoUnit.DAYS.between(selectedDate, it).toInt() }
        val probability = when {
            isPeriodDay -> "Низкая"
            daysTillOvulation == null -> "Низкая"
            daysTillOvulation in -2..1 -> "Максимальная"
            daysTillOvulation in -4..3 -> "Высокая"
            daysTillOvulation in -6..5 -> "Средняя"
            else -> "Низкая"
        }
        DayHeaderData(isPeriodDay, cycleDay, daysTillPeriod, daysTillOvulation, probability)
    }

    // Жест «назад»: приоритет у последнего зарегистрированного активного обработчика.
    // Порядок: правка месячных → настройки → статистика (она поверх настроек).
    // На главном экране обработчиков нет — назад закрывает приложение.
    BackHandler(enabled = isEditMode) {
        viewModel.restorePeriods(editSnapshot.value)
        isEditMode = false
    }
    BackHandler(enabled = showSettings && settingsTab != null) {
        settingsTab = null
    }
    BackHandler(enabled = showSettings && settingsTab == null) {
        if (syncServerActive) stopSyncServer()
        showSettings = false
    }
    BackHandler(enabled = showStats) { showStats = false }

    Box(modifier = Modifier.fillMaxSize()) {
        // ----- Слой 1: картинка фона -----
        val builtInBackgrounds = listOf(R.drawable.bg_1, R.drawable.bg_2, R.drawable.bg_3)
        if (bgIndex in 0..2) {
            Image(
                painter = painterResource(builtInBackgrounds[bgIndex]),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(bgBlur.dp),
                contentScale = ContentScale.Crop
            )
        } else if (bgIndex == 3 && customBgPath != null) {
            val bmp = remember(customBgPath) {
                customBgPath?.let {
                    BitmapFactory.decodeFile(it, BitmapFactory.Options().apply { inSampleSize = 2 })
                }
            }
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(bgBlur.dp),
                    contentScale = ContentScale.Crop
                )
            }
        }

        // ----- Слой 2: оверлей под тему (светлый — белый, тёмный — чёрный) -----
        if (bgIndex >= 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (isDark) Color.Black.copy(alpha = bgOverlayAlpha / 100f)
                        else Color.White.copy(alpha = bgOverlayAlpha / 100f)
                    )
            )
            // ----- Слой 3: яркость (плюс — светлее, минус — темнее) -----
            val brightAlpha = abs(bgBrightness) / 100f
            if (brightAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            if (bgBrightness > 0) Color.White.copy(alpha = brightAlpha)
                            else Color.Black.copy(alpha = brightAlpha)
                        )
                )
            }
        }

        // ----- Контент (Column БЕЗ background — фон просвечивает) -----
        Column(modifier = Modifier.fillMaxSize()) {
            if (isEditMode) {
                EditModeHeader(
                    onCancel = {
                        viewModel.restorePeriods(editSnapshot.value)
                        isEditMode = false
                    }
                )
            } else {
                DayHeader(
                    date = selectedDate,
                    dayInfo = headerInfo,
                    onMenuClick = { showSettings = true },
                    onPlusClick = { showDaySheet = true }
                )
            }

            CalendarFeed(
                periodDays = periodDays,
                sexDays = sexDays,
                notes = notes,
                fertileDays = allFertileDays,
                ovulations = allOvulations,
                predictedDays = predictedPeriodDays,
                isEditMode = isEditMode,
                scrollToTodayTick = scrollToTodayTick,
                onDayClick = { date ->
                    if (isEditMode) {
                        viewModel.editModeTap(date)
                    } else {
                        selectedDate = date
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }

        // Кнопка снизу: "+ Месячные" или "Сохранить" в режиме правки
        if (isEditMode) {
            Button(
                onClick = { isEditMode = false },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .fillMaxWidth()
            ) {
                Text("Сохранить")
            }
        } else {
            val today = remember { LocalDate.now() }
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectedDate != today) {
                    Button(
                        onClick = {
                            selectedDate = LocalDate.now()
                            scrollToTodayTick++
                        },
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Text("Сегодня")
                    }
                    Spacer(Modifier.width(12.dp))
                }
                Button(
                    onClick = {
                        editSnapshot.value = viewModel.snapshotPeriods()
                        isEditMode = true
                    },
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Text("+ Месячные")
                }
            }
        }
    }

    // Нижняя шторка — только по "+" в шапке, для выбранного дня
    if (showDaySheet) {
        DayDetailsSheet(
            date = selectedDate,
            isSex = sexDays.contains(selectedDate),
            noteText = notes[selectedDate] ?: "",
            onToggleSex = { viewModel.toggleIntercourse(selectedDate) },
            onSaveNote = { viewModel.saveNote(selectedDate, it) },
            onDismiss = { showDaySheet = false }
        )
    }

    // Меню настроек: выезжает справа на весь экран, фон непрозрачный
    AnimatedVisibility(
        visible = showSettings,
        enter = slideInHorizontally { it },
        exit = slideOutHorizontally { it }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (settingsTab == "appearance") Modifier
                    else Modifier.background(MaterialTheme.colorScheme.surface)
                )
        ) {
            SettingsPanel(
                settingsTab = settingsTab,
                onTabChange = { settingsTab = it },
                periodDuration = periodDuration,
                onDurationChange = viewModel::setPeriodDuration,
                notifyPeriod = notifyPeriod,
                onNotifyPeriodChange = { handleNotifyChange("notify_period", it) },
                notifyOvulation = notifyOvulation,
                onNotifyOvulationChange = { handleNotifyChange("notify_ovulation", it) },
                manualCycleLength = manualCycleLength,
                onCycleLengthChange = viewModel::setCycleLength,
                statsAverage = stats.average,
                isEstimate = stats.isEstimate,
                onStatistics = { showStats = true },
                onClose = { showSettings = false },
                onDonate = { openDonatePage(context) },
                onPrivacyPolicy = { openPrivacyPolicy(context) },
                themeMode = themeMode,
                onThemeChange = viewModel::setThemeMode,
                bgIndex = bgIndex,
                onBgIndexChange = viewModel::setBgIndex,
                hasCustomBg = customBgPath != null,
                customBgPath = customBgPath,
                bgOverlayAlpha = bgOverlayAlpha,
                onBgOverlayAlphaChange = viewModel::setBgOverlayAlpha,
                bgBlur = bgBlur,
                onBgBlurChange = viewModel::setBgBlur,
                bgBrightness = bgBrightness,
                onBgBrightnessChange = viewModel::setBgBrightness,
                onPickCustomBg = {
                    pickImageLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onExport = {
                    exportLauncher.launch("cycle_backup_${LocalDate.now()}.json")
                },
                onImport = {
                    importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                },
                importStatus = importStatus,
                syncPin = syncPin,
                onSyncPinChange = viewModel::setSyncPin,
                syncStatus = syncStatus,
                syncServerActive = syncServerActive,
                onStartServer = { startSyncServer() },
                onStopServer = { stopSyncServer() },
                clientIp = clientIp,
                onClientIpChange = { clientIp = it },
                onReceiveSync = { receiveSync() }
            )
        }
    }

    // Статистика: полноэкранный слой поверх настроек, фон непрозрачный
    AnimatedVisibility(
        visible = showStats,
        enter = slideInHorizontally { it },
        exit = slideOutHorizontally { it }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            StatisticsScreen(
                periods = periods,
                periodDuration = periodDuration,
                onBack = { showStats = false },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

// ---------- Шапка выбранного дня ----------

@Composable
private fun DayHeader(
    date: LocalDate,
    dayInfo: DayHeaderData,
    onMenuClick: () -> Unit,
    onPlusClick: () -> Unit
) {
    val ruLocale = remember { Locale.forLanguageTag("ru") }
    val title = if (date == LocalDate.now()) {
        "Сегодня, ${date.format(DateTimeFormatter.ofPattern("d MMMM", ruLocale))}"
    } else {
        date.format(DateTimeFormatter.ofPattern("d MMMM", ruLocale))
            .replaceFirstChar { it.uppercase() }
    }

    val event = nearestEvent(dayInfo)
    val probabilityShort = shortProbability(dayInfo.probability)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onMenuClick) {
                Text("☰", fontSize = 24.sp)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Три колонки с разделителями
        Row(modifier = Modifier.fillMaxWidth()) {
            // 1: ближайшее событие (одно, а не все сразу)
            Column(
                modifier = Modifier.weight(1.2f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = event.first,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = event.second,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(56.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )

            // 2: вероятность забеременеть — короткий статус
            Column(
                modifier = Modifier.weight(1.2f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = probabilityShort,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "вероятность забеременеть",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(56.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )

            // 3: день цикла
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = dayInfo.cycleDay?.toString() ?: "—",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "день цикла",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Круглая кнопка "+" по центру — открывает шторку для выбранного дня
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Button(
                onClick = onPlusClick,
                shape = CircleShape,
                modifier = Modifier.size(56.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                Text("+", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// Короткий статус вероятности из полного текста домена
private fun shortProbability(probability: String): String = when {
    probability.startsWith("Максимальная") || probability.startsWith("Высокая") -> "Высок"
    probability.startsWith("Средняя") -> "Средн"
    else -> "Низк"
}

// Ближайшее событие для первого столбика: (число, подпись)
private fun nearestEvent(info: DayHeaderData): Pair<String, String> {
    val dPeriod = info.daysTillPeriod
    val dOv = info.daysTillOvulation
    return when {
        info.isPeriodDay ->
            (info.cycleDay?.toString() ?: "•") to "Месячные"
        dPeriod != null && dPeriod < 0 ->
            abs(dPeriod).toString() to "Задержка"
        dOv != null && dOv == 0 ->
            "★" to "Овуляция"
        dOv != null && dOv >= 0 && (dPeriod == null || dOv <= dPeriod) ->
            dOv.toString() to "До овуляции"
        dPeriod != null ->
            dPeriod.toString() to "До месячных"
        dOv != null ->
            abs(dOv).toString() to if (dOv < 0) "Овуляция была" else "До овуляции"
        else ->
            "—" to "Отметьте начало цикла"
    }
}

@Composable
private fun EditModeHeader(onCancel: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onCancel) {
                Text("Отмена")
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "Месячные",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.weight(1f))
            Spacer(modifier = Modifier.width(64.dp))
        }
    }
}

// ---------- Вертикальная лента месяцев ----------
@Composable
private fun CalendarFeed(
    periodDays: Set<LocalDate>,
    sexDays: Set<LocalDate>,
    notes: Map<LocalDate, String>,
    fertileDays: Set<LocalDate>,
    ovulations: Set<LocalDate>,
    predictedDays: Set<LocalDate>,
    isEditMode: Boolean,
    scrollToTodayTick: Int,
    onDayClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val baseMonth = remember { YearMonth.now() }
    // Нижняя граница: не раньше января 2023 и не раньше первого отмеченного цикла
    val months = remember(baseMonth, periodDays) {
        val fromData = periodDays.minOrNull()?.let { YearMonth.from(it).minusMonths(1) }
        val startMonth = listOfNotNull(fromData, YearMonth.of(2023, 1)).min()
        val endMonth = baseMonth.plusMonths(12)
        val count = ChronoUnit.MONTHS.between(startMonth, endMonth) + 1
        (0 until count.coerceAtLeast(1)).map { startMonth.plusMonths(it.toLong()) }
    }
    val currentMonthIndex = months.indexOf(baseMonth)
    val today = remember { LocalDate.now() }

    // Стартуем сразу с текущего месяца — без прыжка после первой отрисовки
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = currentMonthIndex.coerceAtLeast(0)
    )

    // Флаг «мы были в режиме правки»: по выходу из него возвращаемся к сегодня
    var wasInEditMode by remember { mutableStateOf(false) }
    LaunchedEffect(isEditMode) {
        if (isEditMode) {
            wasInEditMode = true
        } else if (wasInEditMode) {
            wasInEditMode = false
            val idx = months.indexOf(YearMonth.now())
            if (idx >= 0) listState.animateScrollToItem(idx)
        }
    }

    // Прыжок к текущему месяцу по кнопке «Сегодня»
    LaunchedEffect(scrollToTodayTick) {
        if (scrollToTodayTick > 0) {
            val idx = months.indexOf(YearMonth.now())
            if (idx >= 0) listState.animateScrollToItem(idx)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    ) {
        items(
            count = months.size,
            key = { index -> months[index].toString() },
            contentType = { "month" }
        ) { index ->
            MonthBlock(
                month = months[index],
                periodDays = periodDays,
                sexDays = sexDays,
                notes = notes,
                fertileDays = fertileDays,
                ovulations = ovulations,
                predictedDays = predictedDays,
                isEditMode = isEditMode,
                today = today,
                onDayClick = onDayClick
            )
            if (index != months.lastIndex) {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun MonthBlock(
    month: YearMonth,
    periodDays: Set<LocalDate>,
    sexDays: Set<LocalDate>,
    notes: Map<LocalDate, String>,
    fertileDays: Set<LocalDate>,
    ovulations: Set<LocalDate>,
    predictedDays: Set<LocalDate>,
    isEditMode: Boolean,
    today: LocalDate,
    onDayClick: (LocalDate) -> Unit
) {
    val ruLocale = remember { Locale.forLanguageTag("ru") }
    val title = remember(month, ruLocale) {
        month.format(DateTimeFormatter.ofPattern("LLLL yyyy", ruLocale))
            .replaceFirstChar { it.uppercase() }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(vertical = 8.dp)
        )

        val daysOfWeek = remember { listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс") }
        Row(modifier = Modifier.fillMaxWidth()) {
            daysOfWeek.forEach { day ->
                Text(
                    text = day,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Сетка кешируется на всё время жизни блока месяца
        val weeks = remember(month) {
            val leading = month.atDay(1).dayOfWeek.value - 1
            val cells: List<Int?> = List(leading) { null } + (1..month.lengthOfMonth()).toList()
            cells.chunked(7)
        }

        weeks.forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(8.dp)
                    ) {
                        if (day != null) {
                            val date = month.atDay(day)
                            DayCell(
                                dayNumber = day,
                                isPeriod = periodDays.contains(date),
                                isSex = sexDays.contains(date),
                                isFertile = fertileDays.contains(date),
                                isOvulation = ovulations.contains(date),
                                isPredicted = predictedDays.contains(date) && !periodDays.contains(date),
                                isNoted = !notes[date].isNullOrBlank(),
                                isToday = date == today,
                                onClick = { onDayClick(date) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                repeat(7 - week.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

// ---------- Нижняя шторка дня ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayDetailsSheet(
    date: LocalDate,
    isSex: Boolean,
    noteText: String,
    onToggleSex: () -> Unit,
    onSaveNote: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val ruLocale = remember { Locale.forLanguageTag("ru") }
    var note by remember(date) { mutableStateOf(noteText) }

    ModalBottomSheet(
        onDismissRequest = {
            onSaveNote(note)
            onDismiss()
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", ruLocale)),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            Button(
                onClick = onToggleSex,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isSex) "Секс отмечен (нажмите, чтобы отменить)" else "Отметить секс")
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Заметка") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )

            Button(
                onClick = {
                    onSaveNote(note)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Сохранить")
            }
        }
    }
}

// ---------- Меню настроек (полный экран, справа) ----------

@Composable
private fun SettingsPanel(
    settingsTab: String?,
    onTabChange: (String?) -> Unit,
    // главное меню
    periodDuration: Int,
    onDurationChange: (Int) -> Unit,
    notifyPeriod: Boolean,
    onNotifyPeriodChange: (Boolean) -> Unit,
    notifyOvulation: Boolean,
    onNotifyOvulationChange: (Boolean) -> Unit,
    manualCycleLength: Int?,
    onCycleLengthChange: (Int?) -> Unit,
    statsAverage: Int,
    isEstimate: Boolean,
    onStatistics: () -> Unit,
    onClose: () -> Unit,
    onDonate: () -> Unit,
    onPrivacyPolicy: () -> Unit,
    // оформление
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    bgIndex: Int,
    onBgIndexChange: (Int) -> Unit,
    hasCustomBg: Boolean,
    customBgPath: String?,
    bgOverlayAlpha: Int,
    onBgOverlayAlphaChange: (Int) -> Unit,
    bgBlur: Int,
    onBgBlurChange: (Int) -> Unit,
    bgBrightness: Int,
    onBgBrightnessChange: (Int) -> Unit,
    onPickCustomBg: () -> Unit,
    // синхронизация
    onExport: () -> Unit,
    onImport: () -> Unit,
    importStatus: String?,
    syncPin: String,
    onSyncPinChange: (String) -> Unit,
    syncStatus: String?,
    syncServerActive: Boolean,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    clientIp: String,
    onClientIpChange: (String) -> Unit,
    onReceiveSync: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Главное меню (фон/базовое меню) — показывается, когда нет активной вкладки
        AnimatedVisibility(
            visible = settingsTab == null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            MainMenuPanel(
                periodDuration = periodDuration,
                onDurationChange = onDurationChange,
                notifyPeriod = notifyPeriod,
                onNotifyPeriodChange = onNotifyPeriodChange,
                notifyOvulation = notifyOvulation,
                onNotifyOvulationChange = onNotifyOvulationChange,
                manualCycleLength = manualCycleLength,
                onCycleLengthChange = onCycleLengthChange,
                statsAverage = statsAverage,
                isEstimate = isEstimate,
                onStatistics = onStatistics,
                onClose = onClose,
                onDonate = onDonate,
                onPrivacyPolicy = onPrivacyPolicy,
                onOpenAppearance = { onTabChange("appearance") },
                onOpenSync = { onTabChange("sync") }
            )
        }

        // Вкладка «Оформление»
        AnimatedVisibility(
            visible = settingsTab == "appearance",
            enter = slideInHorizontally { it },
            exit = slideOutHorizontally { it }
        ) {
            AppearancePanel(
                themeMode = themeMode,
                onThemeChange = onThemeChange,
                bgIndex = bgIndex,
                onBgIndexChange = onBgIndexChange,
                hasCustomBg = hasCustomBg,
                customBgPath = customBgPath,
                bgOverlayAlpha = bgOverlayAlpha,
                onBgOverlayAlphaChange = onBgOverlayAlphaChange,
                bgBlur = bgBlur,
                onBgBlurChange = onBgBlurChange,
                bgBrightness = bgBrightness,
                onBgBrightnessChange = onBgBrightnessChange,
                onPickCustomBg = onPickCustomBg,
                onBack = { onTabChange(null) }
            )
        }

        // Вкладка «Синхронизация»
        AnimatedVisibility(
            visible = settingsTab == "sync",
            enter = slideInHorizontally { it },
            exit = slideOutHorizontally { it }
        ) {
            SyncPanel(
                onBack = { onTabChange(null) },
                onExport = onExport,
                onImport = onImport,
                importStatus = importStatus,
                syncPin = syncPin,
                onSyncPinChange = onSyncPinChange,
                syncStatus = syncStatus,
                syncServerActive = syncServerActive,
                onStartServer = onStartServer,
                onStopServer = onStopServer,
                clientIp = clientIp,
                onClientIpChange = onClientIpChange,
                onReceiveSync = onReceiveSync
            )
        }
    }
}

@Composable
private fun MainMenuPanel(
    periodDuration: Int,
    onDurationChange: (Int) -> Unit,
    notifyPeriod: Boolean,
    onNotifyPeriodChange: (Boolean) -> Unit,
    notifyOvulation: Boolean,
    onNotifyOvulationChange: (Boolean) -> Unit,
    manualCycleLength: Int?,
    onCycleLengthChange: (Int?) -> Unit,
    statsAverage: Int,
    isEstimate: Boolean,
    onStatistics: () -> Unit,
    onClose: () -> Unit,
    onDonate: () -> Unit,
    onPrivacyPolicy: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenSync: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null
                )
            }
            Text(
                text = "Настройки",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        TextButton(onClick = onStatistics, modifier = Modifier.fillMaxWidth()) {
            Text("Статистика", fontSize = 18.sp, modifier = Modifier.weight(1f))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null
            )
        }

        // ----- Длительность цикла: авто или вручную -----
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Длительность цикла",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (manualCycleLength != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { onCycleLengthChange(manualCycleLength - 1) },
                        enabled = manualCycleLength > 15
                    ) { Text("−", fontSize = 20.sp) }
                    Text(
                        text = "${manualCycleLength} дн. (вручную)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(
                        onClick = { onCycleLengthChange(manualCycleLength + 1) },
                        enabled = manualCycleLength < 60
                    ) { Text("+", fontSize = 20.sp) }
                }
                TextButton(onClick = { onCycleLengthChange(null) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Вернуть авто (${statsAverage} дн.)")
                }
            } else {
                Text(
                    text = if (isEstimate)
                        "Авто: 28 дн. — оценка, точный расчёт появится после 2-го цикла"
                    else
                        "Авто: $statsAverage дн. — по вашим последним циклам",
                    style = MaterialTheme.typography.bodyLarge
                )
                TextButton(
                    onClick = { onCycleLengthChange(statsAverage) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Задать вручную")
                }
            }
        }

        // ----- Длительность месячных (как было) -----
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Длительность месячных",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { onDurationChange(periodDuration - 1) }, enabled = periodDuration > 1) {
                Text("−", fontSize = 20.sp)
            }
            Text(
                text = "$periodDuration дн.",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            TextButton(onClick = { onDurationChange(periodDuration + 1) }, enabled = periodDuration < 10) {
                Text("+", fontSize = 20.sp)
            }
        }

        // ----- Уведомления (как было) -----
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Уведомления",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            SettingSwitchRow("Напоминать о начале месячных", notifyPeriod, onNotifyPeriodChange)
            SettingSwitchRow("Напоминать об овуляции", notifyOvulation, onNotifyOvulationChange)
        }

        // ----- Переходы в разделы -----
        TextButton(onClick = onOpenAppearance, modifier = Modifier.fillMaxWidth()) {
            Text("Оформление", fontSize = 18.sp, modifier = Modifier.weight(1f))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null
            )
        }

        TextButton(onClick = onOpenSync, modifier = Modifier.fillMaxWidth()) {
            Text("Синхронизация", fontSize = 18.sp, modifier = Modifier.weight(1f))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null
            )
        }

        // ----- Поддержать автора + политика (как было) -----
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Поддержать автора",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Если приложение помогает вам — можно сказать спасибо небольшим переводом. Откроется страница доната в браузере.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onDonate, modifier = Modifier.fillMaxWidth()) {
                Text("☕ Поддержать")
            }
        }
        TextButton(onClick = onPrivacyPolicy, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Политика конфиденциальности",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun AppearancePanel(
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    bgIndex: Int,
    onBgIndexChange: (Int) -> Unit,
    hasCustomBg: Boolean,
    customBgPath: String?,
    bgOverlayAlpha: Int,
    onBgOverlayAlphaChange: (Int) -> Unit,
    bgBlur: Int,
    onBgBlurChange: (Int) -> Unit,
    bgBrightness: Int,
    onBgBrightnessChange: (Int) -> Unit,
    onPickCustomBg: () -> Unit,
    onBack: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Гасим клики к календарю под панелью, но НЕ закрываем его — это предпросмотр
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { }
        )

        // Верхняя полупрозрачная шапка
        Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(16.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.CenterStart)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null
                    )
                }
                Text(
                    text = "Оформление",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        // Нижняя полупрозрачная шторка: тема, фон, ползунки. Изменения применяются
        // сразу к реальному экрану позади — предпросмотр «вживую»
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Тема",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                ThemeOptionRow("Светлая", themeMode == ThemeMode.LIGHT) { onThemeChange(ThemeMode.LIGHT) }
                ThemeOptionRow("Тёмная", themeMode == ThemeMode.DARK) { onThemeChange(ThemeMode.DARK) }
                ThemeOptionRow("Как в системе", themeMode == ThemeMode.SYSTEM) { onThemeChange(ThemeMode.SYSTEM) }

                Text(
                    text = "Фон",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                val builtIn = listOf(R.drawable.bg_1, R.drawable.bg_2, R.drawable.bg_3)
                val labels = listOf("Фон 1", "Фон 2", "Фон 3")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        BackgroundPreview(selected = bgIndex == -1, label = "Без фона", onClick = { onBgIndexChange(-1) }) {
                            Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
                        }
                    }
                    items(3) { i ->
                        BackgroundPreview(selected = bgIndex == i, label = labels[i], onClick = { onBgIndexChange(i) }) {
                            Image(
                                painter = painterResource(builtIn[i]),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                    item {
                        if (hasCustomBg) {
                            val bmp = remember(customBgPath) {
                                customBgPath?.let {
                                    BitmapFactory.decodeFile(it, BitmapFactory.Options().apply { inSampleSize = 4 })
                                }
                            }
                            if (bmp != null) {
                                BackgroundPreview(selected = bgIndex == 3, label = "Своя", onClick = { onBgIndexChange(3) }) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                            }
                        }
                        BackgroundPreview(selected = false, label = "Загрузить", onClick = onPickCustomBg) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("+", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (bgIndex >= 0) {
                    SettingSliderRow("Прозрачность оверлея", bgOverlayAlpha, 0..95, true, onBgOverlayAlphaChange)
                    SettingSliderRow("Размытие", bgBlur, 0..25, true, onBgBlurChange)
                    SettingSliderRow("Яркость", bgBrightness, -50..50, true, onBgBrightnessChange)
                } else {
                    Text(
                        text = "Выберите фон, чтобы настроить оверлей",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncPanel(
    onBack: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    importStatus: String?,
    syncPin: String,
    onSyncPinChange: (String) -> Unit,
    syncStatus: String?,
    syncServerActive: Boolean,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    clientIp: String,
    onClientIpChange: (String) -> Unit,
    onReceiveSync: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null
                )
            }
            Text(
                text = "Синхронизация",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // ----- Данные: экспорт и импорт -----
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Данные",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onExport, modifier = Modifier.weight(1f)) { Text("Экспорт") }
                Button(onClick = onImport, modifier = Modifier.weight(1f)) { Text("Импорт") }
            }
            if (importStatus != null) {
                Text(
                    text = importStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ----- Синхронизация по Wi-Fi (текст блока — без изменений из старых настроек) -----
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Синхронизация по Wi-Fi",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Оба устройства в одной Wi-Fi сети. Источник задаёт PIN и ждёт, приёмник вводит его IP и тот же PIN — данные источника полностью заменят данные приёмника.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Локальный черновик PIN: экран — источник истины, БД — хранилище.
            // Без этого асинхронный StateFlow возвращал значение с задержкой
            // и курсор прыгал.
            var pinDraft by remember { mutableStateOf(syncPin) }
            OutlinedTextField(
                value = pinDraft,
                onValueChange = { raw ->
                    val filtered = raw.filter { it.isDigit() }.take(6)
                    if (filtered != pinDraft) {
                        pinDraft = filtered
                        onSyncPinChange(filtered)
                    }
                },
                label = { Text("PIN (4–6 цифр)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (!syncServerActive) {
                Button(
                    onClick = onStartServer,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Отдать данные (ждать подключение)") }
            } else {
                OutlinedButton(
                    onClick = onStopServer,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Остановить ожидание") }
            }
            OutlinedTextField(
                value = clientIp,
                onValueChange = onClientIpChange,
                label = { Text("IP источника, например 192.168.1.42") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = onReceiveSync,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Принять данные") }
            if (syncStatus != null) {
                Text(
                    text = syncStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun BackgroundPreview(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(width = 84.dp, height = 120.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(14.dp)
                )
                .clickable(onClick = onClick)
        ) {
            content()
            if (selected) {
                Text(
                    text = "✓",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingSliderRow(
    label: String,
    value: Int,
    valueRange: IntRange,
    enabled: Boolean,
    onValueChange: (Int) -> Unit
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(text = value.toString(), style = MaterialTheme.typography.labelMedium)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt()) },
            valueRange = valueRange.first.toFloat()..valueRange.last.toFloat(),
            enabled = enabled
        )
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ThemeOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(text = label, modifier = Modifier.padding(start = 8.dp))
    }
}

// ---------- Ячейка дня ----------
@Composable
private fun DayCell(
    dayNumber: Int,
    isPeriod: Boolean,
    isSex: Boolean,
    isFertile: Boolean,
    isOvulation: Boolean,
    isPredicted: Boolean,
    isNoted: Boolean,
    isToday: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f

    val backgroundColor = when {
        isPeriod -> colors.secondaryContainer
        isPredicted -> if (isDark) PredictedDark.copy(alpha = 0.35f) else PredictedLight.copy(alpha = 0.35f)
        isFertile -> colors.tertiaryContainer
        isToday -> colors.primaryContainer
        else -> Color.Transparent // пустые дни прозрачны — фон просвечивает
    }

    val textColor = when {
        isPeriod -> colors.onSecondaryContainer
        isPredicted -> if (isDark) OnPredictedDark else OnPredictedLight
        isFertile -> colors.onTertiaryContainer
        isToday -> colors.onPrimaryContainer
        else -> colors.onSurface
    }

    val borderColor = when {
        isPeriod -> null
        isPredicted -> if (isDark) PredictedDark else PredictedLight
        isToday -> colors.primary
        else -> null
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Круг с датой — занимает всю ширину, форма за счёт aspectRatio
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(backgroundColor, CircleShape)
                .then(
                    if (borderColor != null) Modifier.border(1.dp, borderColor, CircleShape)
                    else Modifier
                )
                .clickable(onClick = onClick)
        ) {
            if (isOvulation) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = dayNumber.toString(),
                        color = textColor,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "★",
                        color = if (isDark) PredictedDark else PredictedLight,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(start = 1.dp)
                    )
                }
            } else {
                Text(
                    text = dayNumber.toString(),
                    color = textColor,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isPeriod || isToday || isPredicted) FontWeight.Bold else FontWeight.Normal
                )
            }
        }

        // Полоска меток строго под кружком.
        // Высоту крутим под размер меток; выравнивание по верху —
        // метка держится на прежнем расстоянии от кружка, а лишнее место уходит вниз.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isSex) {
                    Text(
                        text = "♥",
                        color = if (isDark) Color(0xFFFF7A85) else Color(0xFFD8404F),
                        fontSize = 8.sp
                    )
                }
                if (isNoted) {
                    Spacer(Modifier.width(if (isSex) 3.dp else 0.dp))
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .background(colors.onSurfaceVariant, CircleShape)
                    )
                }
            }
        }
    }
}

fun openDonatePage(context: android.content.Context) {
    context.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse("https://pay.cloudtips.ru/p/e5bb9230"))
    )
}

fun openPrivacyPolicy(context: android.content.Context) {
    context.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse("https://slowhate.github.io/cyclecalendar/"))
    )
}