package com.example.cyclecalendar.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import com.example.cyclecalendar.data.PeriodEntity

data class CycleStats(
    val lengths: List<Int>,
    val average: Int,
    val nextStart: LocalDate?,
    val isEstimate: Boolean,
    val ovulationDate: LocalDate?,
    val fertileWindow: List<LocalDate>
)

fun computeCycleStats(starts: Set<LocalDate>): CycleStats {
    val sorted = starts.sorted()
    val gaps = sorted.zipWithNext { a, b ->
        ChronoUnit.DAYS.between(a, b).toInt()
    }
    val validGaps = gaps.filter { it in 21..35 }

    val (average, isEstimate) = if (validGaps.isEmpty()) {
        28 to true
    } else {
        val recentGaps = validGaps.takeLast(4)
        recentGaps.average().roundToInt() to false
    }

    val latestDate = sorted.lastOrNull()
    val nextStart = latestDate?.plusDays(average.toLong())

    val ovulationDate = nextStart?.minusDays(14)
    val fertileWindow = if (ovulationDate != null) {
        (-4L..2L).map { ovulationDate.plusDays(it) }
    } else {
        emptyList()
    }

    return CycleStats(
        lengths = validGaps,
        average = average,
        nextStart = nextStart,
        isEstimate = isEstimate,
        ovulationDate = ovulationDate,
        fertileWindow = fertileWindow
    )
}

// Псевдоним для обратной совместимости
fun calculateCycleStats(starts: Set<LocalDate>): CycleStats = computeCycleStats(starts)

data class CycleInfo(
    val startDate: LocalDate,
    val lengthInDays: Int
)

data class CycleStatistics(
    val totalCyclesCount: Int,
    val averageLast4: Int?,
    val averageAll: Int?,
    val minLength: Int?,
    val maxLength: Int?,
    val cycles: List<CycleInfo>,
    val hasEnoughData: Boolean
)

data class HistoricalCycle(
    val startDate: LocalDate,
    val ovulationDate: LocalDate,
    val fertileWindow: List<LocalDate>
)

fun computeHistoricalCycles(starts: Set<LocalDate>): List<HistoricalCycle> {
    val sorted = starts.sorted()
    val gaps = sorted.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }
    val validGaps = gaps.filter { it in 21..35 }
    val average = if (validGaps.isEmpty()) 28 else validGaps.takeLast(4).average().roundToInt()

    return sorted.mapIndexed { index, start ->
        // Для прошлых циклов берём фактическую дату следующего начала,
        // если промежуток физиологичен; для последнего цикла — прогноз по средней
        val nextStart = sorted.getOrNull(index + 1)?.let { next ->
            if (gaps[index] in 21..35) next else start.plusDays(average.toLong())
        } ?: start.plusDays(average.toLong())

        val ovulation = nextStart.minusDays(14)
        HistoricalCycle(
            startDate = start,
            ovulationDate = ovulation,
            fertileWindow = (-4..2).map { ovulation.plusDays(it.toLong()) }
        )
    }
}

fun computeStatistics(starts: Set<LocalDate>): CycleStatistics {
    val sorted = starts.sorted()
    val allGaps = sorted.zipWithNext { a, b ->
        CycleInfo(a, ChronoUnit.DAYS.between(a, b).toInt())
    }
    val validCycles = allGaps.filter { it.lengthInDays in 21..35 }

    if (validCycles.isEmpty()) {
        return CycleStatistics(
            totalCyclesCount = sorted.size,
            averageLast4 = null,
            averageAll = null,
            minLength = null,
            maxLength = null,
            cycles = emptyList(),
            hasEnoughData = false
        )
    }

    val lengths = validCycles.map { it.lengthInDays }
    val avgLast4 = validCycles.takeLast(4).map { it.lengthInDays }.average().roundToInt()
    val avgAll = lengths.average().roundToInt()
    val minLen = lengths.minOrNull()
    val maxLen = lengths.maxOrNull()

    return CycleStatistics(
        totalCyclesCount = validCycles.size,
        averageLast4 = avgLast4,
        averageAll = avgAll,
        minLength = minLen,
        maxLength = maxLen,
        cycles = validCycles,
        hasEnoughData = true
    )
}

data class DayInfo(
    val cycleDay: Int?,
    val isPeriodDay: Boolean,
    val nextPeriodDate: LocalDate?,
    val daysTillPeriod: Int?,
    val nextOvulation: LocalDate?,
    val daysTillOvulation: Int?,
    val probability: String
)

fun pregnancyProbability(daysTillOvulation: Int?, isPeriodDay: Boolean): String {
    if (isPeriodDay) return "Очень низкая (<5%)"
    val d = daysTillOvulation ?: return "—"
    return when {
        d == 0 -> "Максимальная (~30%)"
        d == 1 -> "Высокая (~25%)"
        d == -1 -> "Высокая (~20%)"
        d in 2..5 -> "Средняя (~10%)"
        d in -3..-2 -> "Средняя (~10%)"
        else -> "Низкая (<5%)"
    }
}

fun computeDayInfo(
    date: LocalDate,
    periodDays: Set<LocalDate>,
    starts: Set<LocalDate>,
    average: Int,
    isEstimate: Boolean,
    nextStart: LocalDate?
): DayInfo {
    val sortedStarts = starts.sorted()
    val isPeriod = periodDays.contains(date)

    // Начало цикла, в который попадает дата
    val cycleStart = sortedStarts.lastOrNull { !it.isAfter(date) }
    val cycleDay = cycleStart?.let { ChronoUnit.DAYS.between(it, date).toInt() + 1 }

    // Следующее начало месячных: фактическое или прогнозное
    val nextActual = sortedStarts.firstOrNull { it.isAfter(date) }
    val nextStartForCycle = nextActual ?: nextStart
    val daysTillPeriod = when {
        isPeriod -> 0
        nextStartForCycle != null -> ChronoUnit.DAYS.between(date, nextStartForCycle).toInt()
        else -> null
    }

    // Овуляция этого цикла: за 14 дней до его окончания
    val nextOvulation = nextStartForCycle?.minusDays(14)
    val daysTillOvulation = nextOvulation?.let { ChronoUnit.DAYS.between(date, it).toInt() }

    return DayInfo(
        cycleDay = cycleDay,
        isPeriodDay = isPeriod,
        nextPeriodDate = nextStartForCycle,
        daysTillPeriod = daysTillPeriod,
        nextOvulation = nextOvulation,
        daysTillOvulation = daysTillOvulation,
        probability = pregnancyProbability(daysTillOvulation, isPeriod)
    )
}


// Слияние пересекающихся и смежных периодов: записи «31 дек - 4 янв» и
// «1 янв - 4 янв» склеиваются в один период «31 дек - 4 янв».
// Смежные (зазор ровно 1 день) тоже склеиваются — это один непрерывный цикл.
fun mergePeriods(periods: List<PeriodEntity>, defaultDuration: Int): List<PeriodEntity> {
    val sorted = periods.sortedBy { it.startDate }
    val merged = mutableListOf<PeriodEntity>()
    for (p in sorted) {
        val pEnd = p.endDate ?: p.startDate.plusDays((defaultDuration - 1).toLong())
        val last = merged.lastOrNull()
        if (last != null) {
            val lastEnd = last.endDate ?: last.startDate.plusDays((defaultDuration - 1).toLong())
            if (!p.startDate.isAfter(lastEnd.plusDays(1))) {
                // Перекрытие или зазор <= 1 дня — удлиняем предыдущий период
                merged[merged.lastIndex] = last.copy(endDate = maxOf(lastEnd, pEnd))
                continue
            }
        }
        // Заодно нормализуем: endDate всегда заполнен
        merged.add(p.copy(endDate = pEnd))
    }
    return merged
}

