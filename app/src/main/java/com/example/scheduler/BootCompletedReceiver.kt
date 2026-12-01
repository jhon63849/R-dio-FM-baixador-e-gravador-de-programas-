package com.example.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.RadioDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = RadioDatabase.getInstance(context.applicationContext).radioDao()
                val futureSchedules = dao.getPendingSchedulesAfter(System.currentTimeMillis())
                val scheduler = RecordingScheduler(context.applicationContext)
                futureSchedules.forEach { schedule ->
                    scheduler.schedule(schedule)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
