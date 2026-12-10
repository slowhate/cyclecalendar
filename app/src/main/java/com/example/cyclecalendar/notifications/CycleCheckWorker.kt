package com.example.cyclecalendar.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.cyclecalendar.data.PeriodDatabase
import com.example.cyclecalendar.data.SettingEntity
import com.example.cyclecalendar.domain.computeCycleStats
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class CycleCheckWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val db = PeriodDatabase.build(applicationContext)

        val notifyPeriod = db.settingsDao().getSettingSync("notify_period") == "true"
        val notifyOvulation = db.settingsDao().getSettingSync("notify_ovulation") == "true"
        if (!notifyPeriod && !notifyOvulation) return Result.success()

        val allStarts = db.periodDao().getAllSync().map { it.startDate }.sorted()
        val recent = allStarts.takeLast(6)          // как на экране: только последние 6 циклов
        val stats = computeCycleStats(recent.toSet())

        // Ручная длина цикла имеет приоритет — как effectiveAverage в MainApp
        val manual = db.settingsDao().getSettingSync("cycle_length")?.toLongOrNull()
        val nextStart = if (manual != null && recent.isNotEmpty()) {
            recent.last().plusDays(manual)
        } else {
            stats.nextStart ?: return Result.success()
        }


        val today = LocalDate.now()

        // Напоминание о месячных: окно от nextStart - 2 до (не включая) nextStart
        if (notifyPeriod &&
            !today.isBefore(nextStart.minusDays(2)) &&
            today.isBefore(nextStart)
        ) {
            val shownKey = "shown_period_$nextStart"
            if (db.settingsDao().getSettingSync(shownKey) != "true") {
                val days = ChronoUnit.DAYS.between(today, nextStart)
                NotificationHelper.show(
                    applicationContext,
                    id = 1,
                    title = "Скоро месячные",
                    text = if (days == 0L) "По прогнозу они начнутся сегодня"
                    else "По прогнозу они начнутся через $days дн."
                )
                db.settingsDao().setSetting(SettingEntity(shownKey, "true"))
            }
        }

        // Овуляция = nextStart - 14; напоминание — окно от nextStart - 16 до nextStart - 13
        val ovulation = nextStart.minusDays(14)
        if (notifyOvulation &&
            !today.isBefore(ovulation.minusDays(2)) &&
            !today.isAfter(ovulation)
        ) {
            val shownKey = "shown_ovulation_$nextStart"
            if (db.settingsDao().getSettingSync(shownKey) != "true") {
                val days = ChronoUnit.DAYS.between(today, ovulation)
                NotificationHelper.show(
                    applicationContext,
                    id = 2,
                    title = "Скоро овуляция",
                    text = if (days == 0L) "Прогнозируемая овуляция — сегодня"
                    else "Прогнозируемая овуляция — через $days дн."
                )
                db.settingsDao().setSetting(SettingEntity(shownKey, "true"))
            }
        }

        return Result.success()
    }
}
