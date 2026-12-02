package com.example.cyclecalendar

import com.example.cyclecalendar.domain.computeCycleStats
import com.example.cyclecalendar.domain.computeStatistics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CycleStatsTest {

    // --- Тесты для computeCycleStats ---

    @Test
    fun `empty set returns 28 days estimate, null nextStart, null ovulation and empty fertileWindow`() {
        val stats = computeCycleStats(emptySet())
        assertTrue(stats.isEstimate)
        assertEquals(28, stats.average)
        assertTrue(stats.lengths.isEmpty())
        assertNull(stats.nextStart)
        assertNull(stats.ovulationDate)
        assertTrue(stats.fertileWindow.isEmpty())
    }

    @Test
    fun `single date returns 28 days estimate with ovulation and fertile window`() {
        val dates = setOf(LocalDate.of(2025, 1, 1))
        val stats = computeCycleStats(dates)
        assertTrue(stats.isEstimate)
        assertEquals(28, stats.average)
        // nextStart = 2025-01-01 + 28 = 2025-01-29
        assertEquals(LocalDate.of(2025, 1, 29), stats.nextStart)
        // ovulation = 2025-01-29 - 14 = 2025-01-15
        assertEquals(LocalDate.of(2025, 1, 15), stats.ovulationDate)
        // fertileWindow = 2025-01-10 .. 2025-01-16 (7 дней: O-5 .. O+1)
        assertEquals(7, stats.fertileWindow.size)
        assertEquals(LocalDate.of(2025, 1, 10), stats.fertileWindow.first())
        assertEquals(LocalDate.of(2025, 1, 16), stats.fertileWindow.last())
    }

    @Test
    fun `two dates with valid gap calculate actual average and ovulation`() {
        val dates = setOf(
            LocalDate.of(2025, 1, 1),
            LocalDate.of(2025, 1, 30) // интервал = 29 дней
        )
        val stats = computeCycleStats(dates)
        assertFalse(stats.isEstimate)
        assertEquals(29, stats.average)
        assertEquals(listOf(29), stats.lengths)
        // nextStart = 2025-01-30 + 29 = 2025-02-28
        assertEquals(LocalDate.of(2025, 2, 28), stats.nextStart)
        // ovulation = 2025-02-28 - 14 = 2025-02-14
        assertEquals(LocalDate.of(2025, 2, 14), stats.ovulationDate)
    }

    @Test
    fun `gaps outside 21 to 35 days are filtered out`() {
        val dates = setOf(
            LocalDate.of(2025, 1, 1),
            LocalDate.of(2025, 1, 5),  // интервал = 4 дня (игнорируется)
            LocalDate.of(2025, 2, 2)   // интервал от 1-5 до 2-2 равен 28 дням
        )
        val stats = computeCycleStats(dates)
        assertFalse(stats.isEstimate)
        assertEquals(listOf(28), stats.lengths)
        assertEquals(28, stats.average)
        assertEquals(LocalDate.of(2025, 3, 2), stats.nextStart)
    }

    // --- Тесты для computeStatistics ---

    @Test
    fun `computeStatistics with empty set returns hasEnoughData false`() {
        val stats = computeStatistics(emptySet())
        assertFalse(stats.hasEnoughData)
        assertNull(stats.averageLast4)
        assertNull(stats.averageAll)
        assertNull(stats.minLength)
        assertNull(stats.maxLength)
        assertTrue(stats.cycles.isEmpty())
    }

    @Test
    fun `computeStatistics with single date returns hasEnoughData false`() {
        val dates = setOf(LocalDate.of(2025, 1, 1))
        val stats = computeStatistics(dates)
        assertFalse(stats.hasEnoughData)
        assertTrue(stats.cycles.isEmpty())
    }

    @Test
    fun `computeStatistics with invalid gaps returns hasEnoughData false`() {
        val dates = setOf(
            LocalDate.of(2025, 1, 1),
            LocalDate.of(2025, 1, 5) // интервал 4 дня (вне 21..35)
        )
        val stats = computeStatistics(dates)
        assertFalse(stats.hasEnoughData)
        assertTrue(stats.cycles.isEmpty())
    }

    @Test
    fun `computeStatistics with valid cycles calculates correct min max average`() {
        val dates = setOf(
            LocalDate.of(2025, 1, 1),
            LocalDate.of(2025, 1, 28), // 27 дней
            LocalDate.of(2025, 2, 28)  // 31 день
        )
        val stats = computeStatistics(dates)
        assertTrue(stats.hasEnoughData)
        assertEquals(2, stats.totalCyclesCount)
        assertEquals(29, stats.averageAll)
        assertEquals(29, stats.averageLast4)
        assertEquals(27, stats.minLength)
        assertEquals(31, stats.maxLength)
        assertEquals(2, stats.cycles.size)
        assertEquals(27, stats.cycles[0].lengthInDays)
        assertEquals(31, stats.cycles[1].lengthInDays)
    }
}
