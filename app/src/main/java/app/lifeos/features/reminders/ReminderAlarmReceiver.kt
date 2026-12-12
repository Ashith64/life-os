package app.lifeos.features.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.lifeos.features.journal.JournalReminderWorker
import app.lifeos.features.tasks.TaskReminderWorker

class ReminderAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val type = intent?.getStringExtra(EXTRA_REMINDER_TYPE) ?: return
        val workManager = WorkManager.getInstance(context.applicationContext)

        when {
            type.startsWith(TYPE_TASK_PREFIX) -> {
                val templateId = type.removePrefix(TYPE_TASK_PREFIX).toLongOrNull() ?: return
                val request = OneTimeWorkRequestBuilder<TaskReminderWorker>()
                    .setInputData(workDataOf(TaskReminderWorker.KEY_TEMPLATE_ID to templateId))
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()
                workManager.enqueueUniqueWork(
                    "lifeos_task_reminder_$templateId",
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            }

            type == TYPE_TASK -> {
                val request = OneTimeWorkRequestBuilder<TaskReminderWorker>()
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()
                workManager.enqueueUniqueWork(
                    "lifeos_task_reminder_fire",
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            }

            type == TYPE_JOURNAL -> {
                val request = OneTimeWorkRequestBuilder<JournalReminderWorker>()
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()
                workManager.enqueueUniqueWork(
                    "lifeos_journal_reminder_fire",
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            }
        }
    }

    companion object {
        const val ACTION_TRIGGER_PREFIX = "app.lifeos.REMINDER_"
        const val EXTRA_REMINDER_TYPE = "extra_reminder_type"
        const val TYPE_TASK = "task"
        const val TYPE_TASK_PREFIX = "task_"
        const val TYPE_JOURNAL = "journal"
    }
}
