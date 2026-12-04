package com.example.cyclecalendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cyclecalendar.data.PeriodEntity
import com.example.cyclecalendar.domain.computeCycleStats
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon

private data class CycleHistoryItem(
    val start: LocalDate,
    val nextStart: LocalDate?,
    val cycleLen: Int,
    val periodLen: Int,
    val ovulation: LocalDate
)

@Composable
fun StatisticsScreen(
    periods: List<PeriodEntity>,
    periodDuration: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ruLocale = remember { Locale.forLanguageTag("ru") }
    val fmt = remember(ruLocale) { DateTimeFormatter.ofPattern("d MMM", ruLocale) }

    val starts = remember(periods) { periods.map { it.startDate }.sorted() }
    val stats = remember(starts) { computeCycleStats(starts.toSet()) }

    val avgPeriod = remember(periods, periodDuration) {
        val lens = periods.mapNotNull { p ->
            p.endDate?.let { ChronoUnit.DAYS.between(p.startDate, it).toInt() + 1 }
        }
        if (lens.isEmpty()) periodDuration else lens.average().roundToInt()
    }

    val items = remember(starts, periodDuration, stats) {
        starts.mapIndexed { i, start ->
            val next = starts.getOrNull(i + 1)
            val cycleLen = next?.let { ChronoUnit.DAYS.between(start, it).toInt() }
                ?: stats.average
            val periodLen = periods.find { it.startDate == start }?.endDate
                ?.let { ChronoUnit.DAYS.between(start, it).toInt() + 1 }
                ?: periodDuration
            val ovulation = (next ?: start.plusDays(stats.average.toLong())).minusDays(14)
            CycleHistoryItem(start, next, cycleLen, periodLen, ovulation)
        }.reversed()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp)
            .navigationBarsPadding()
            .padding(bottom = 16.dp)
    ) {
        // Шапка со стрелкой «назад»
        Box(modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null
                )
            }
            Text(
                text = "Статистика",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        Spacer(Modifier.height(16.dp))

        StatCard(
            label = "Средняя длительность\nцикла",
            value = "${stats.average} дней",
            valueColor = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(12.dp))
        StatCard(
            label = "Средняя длительность\nмесячных",
            value = "$avgPeriod дней",
            valueColor = MaterialTheme.colorScheme.primary
        )

        Spacer(Modifier.height(24.dp))

        Text(
            text = "История",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = "${items.size} циклов записано",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(16.dp))

        items.forEachIndexed { index, item ->
            val title = if (index == 0) {
                "${item.start.format(fmt)} (Текущий цикл)"
            } else {
                "${item.start.format(fmt)} - ${item.nextStart?.minusDays(1)?.format(fmt) ?: "—"}"
            }
            HistoryCard(title = title, item = item)
            Spacer(Modifier.height(12.dp))
        }

        Spacer(Modifier.height(8.dp))
        LegendRow()
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StatCard(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
    }
}

@Composable
private fun HistoryCard(title: String, item: CycleHistoryItem) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(20.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(12.dp))
        CycleBar(item)
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "${item.periodLen} дней",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "${item.cycleLen} дней",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

// Полоска цикла: красный сегмент месячных, светлое фертильное окно, точка овуляции
@Composable
private fun CycleBar(item: CycleHistoryItem) {
    val cycleLen = item.cycleLen.coerceAtLeast(1)
    val periodFrac = (item.periodLen.toFloat() / cycleLen).coerceIn(0f, 1f)
    val fertileStartDay = ChronoUnit.DAYS
        .between(item.start, item.ovulation.minusDays(4))
        .toInt()
        .coerceAtLeast(0)
    val gap1Frac = ((fertileStartDay - item.periodLen).coerceAtLeast(0).toFloat() / cycleLen)
        .coerceIn(0f, 1f)
    val fertileFrac = (7f / cycleLen)
        .coerceIn(0f, (1f - periodFrac - gap1Frac).coerceAtLeast(0f))
    val restFrac = (1f - periodFrac - gap1Frac - fertileFrac).coerceAtLeast(0f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (periodFrac > 0.001f) {
            Box(
                modifier = Modifier
                    .weight(periodFrac)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
            )
        }
        if (gap1Frac > 0.001f) {
            Spacer(Modifier.weight(gap1Frac))
        }
        if (fertileFrac > 0.001f) {
            Box(
                modifier = Modifier
                    .weight(fertileFrac)
                    .height(14.dp),
                contentAlignment = Alignment.Center
            ) {
                // слой 1: сама полоска фертильности
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f))
                )
                // слой 2: точка овуляции — 4 фертильных дня до, 2 после
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(Modifier.weight(4f))
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                    Spacer(Modifier.weight(2f))
                }
            }
        }
        if (restFrac > 0.001f) {
            Spacer(Modifier.weight(restFrac))
        }
    }
}

@Composable
private fun LegendRow() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        LegendDot(color = MaterialTheme.colorScheme.secondaryContainer, label = "Месячные")
        Spacer(Modifier.width(16.dp))
        LegendDot(color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f), label = "Фертильный день")
        Spacer(Modifier.width(16.dp))
        LegendDot(color = MaterialTheme.colorScheme.tertiary, label = "Овуляция")
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}
