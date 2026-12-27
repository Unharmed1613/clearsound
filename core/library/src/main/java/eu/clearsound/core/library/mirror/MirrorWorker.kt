package eu.clearsound.core.library.mirror

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import eu.clearsound.core.library.Library

/** Writes the files in the background, also when the app is closed right away. */
class MirrorWorker(context: Context, params: WorkerParameters, private val mirror: Mirror) : CoroutineWorker(context, params) {
    /** Used by WorkManager. */
    @Suppress("unused")
    constructor(context: Context, params: WorkerParameters) : this(context, params, Library.mirror(context))

    override suspend fun doWork(): Result {
        mirror.update()
        return Result.success()
    }

    companion object {
        const val NAME = "mirror"
    }
}
