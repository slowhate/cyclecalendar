package com.example.cyclecalendar.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.cyclecalendar.data.PeriodDatabase
import com.example.cyclecalendar.domain.computeCycleStats
import java.time.LocalDate

class CycleCheckWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val db = PeriodDatabase.build(applicationContext)

        val notifyPeriod = db.settingsDao().getSettingSync("notify_period") == "true"
        val notifyOvulation = db.settingsDao().getSettingSync("notify_ovulation") == "true"
        if (!notifyPeriod && !notifyOvulation) return Result.success()

        val starts = db.periodDao().getAllSync().map { it.startDate }.toSet()
        val stats = computeCycleStats(starts)
        val nextStart = stats.nextStart ?: return Result.success()

        val today = LocalDate.now()

        // Напоминание о месячных — за 2 дня до прогнозного начала
        if (notifyPeriod && nextStart.minusDays(2) == today) {
            NotificationHelper.show(
                applicationContext,
                id = 1,
                title = "Скоро месячные",
                text = "По прогнозу они начнутся через 2 дня"
            )
        }

        // Овуляция = nextStart - 14, напоминание — за 2 дня до неё (nextStart - 16)
        if (notifyOvulation && nextStart.minusDays(16) == today) {
            NotificationHelper.show(
                applicationContext,
                id = 2,
                title = "Скоро овуляция",
                text = "Прогнозируемая овуляция — через 2 дня"
            )
        }

        return Result.success()
    }
}

