package id.gydust.app

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import id.gydust.app.data.AppData
import id.gydust.app.data.AutoBackup
import id.gydust.app.data.embedCovers
import id.gydust.app.data.sanitizeForExport
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.concurrent.thread

/** Jaring pengaman cadangan di latar belakang. Hanya membaca data aplikasi, tidak mengubahnya. */
class BackupJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread {
            runCatching {
                val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
                val data = json.decodeFromString(AppData.serializer(), File(filesDir, "libratamentum.json").readText())
                val settings = data.settings
                if (settings.autoBackup && settings.backupFolder.isNotBlank() && data.books.isNotEmpty()) {
                    val clean = sanitizeForExport(data)
                    val full = clean.copy(books = embedCovers(this@BackupJob, clean.books))
                    val text = json.encodeToString(AppData.serializer(), full)
                    AutoBackup.write(this@BackupJob, settings.backupFolder, settings.backupDocUri, text)
                    AutoBackup.writeDaily(this@BackupJob, settings.backupFolder, text)
                }
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        private const val ID = 71

        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (scheduler.getPendingJob(ID) != null) return
            scheduler.schedule(
                JobInfo.Builder(ID, ComponentName(context, BackupJob::class.java))
                    .setPeriodic(12 * 60 * 60 * 1000L)
                    .build(),
            )
        }
    }
}
