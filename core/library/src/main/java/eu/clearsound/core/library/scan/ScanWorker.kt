package eu.clearsound.core.library.scan

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import eu.clearsound.core.library.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Runs the scan. If Android stops it, WorkManager starts it again and it goes on where it was. */
class ScanWorker(
    context: Context, params: WorkerParameters, private val scanner: Scanner, private val afterScan: () -> Unit = {},
) : CoroutineWorker(context, params) {

    /** Used by WorkManager. */
    @Suppress("unused")
    constructor(context: Context, params: WorkerParameters) : this(context, params, Library.scanner(context), Library.repository(context)::updateMirror)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        var last = workDataOf()
        scanner.scanAll { progress ->
            last = workDataOf(DONE to progress.done, TOTAL to progress.total)
            setProgress(last)
        }
        afterScan()
        Result.success(last)
    }

    companion object {
        const val NAME = "library-scan"
        const val DONE = "done"
        const val TOTAL = "total"
    }
}
