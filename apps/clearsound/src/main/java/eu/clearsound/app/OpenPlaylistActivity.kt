package eu.clearsound.app

import android.content.ClipData
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.content.IntentCompat

/** The file of a VIEW or SEND intent, null if there is none that this app may take: only content:, never its own. */
fun playlistFileOf(intent: Intent, ownPackage: String): Uri? = try {
    when (intent.action) {
        Intent.ACTION_VIEW -> intent.data
        Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        else -> null
    }?.takeIf { it.isForeignContent(ownPackage) }
} catch (_: RuntimeException) {
    // The other app has packed something that this one does not know.
    null
}

/** Another app could name files of this one, which it cannot read itself. */
private fun Uri.isForeignContent(ownPackage: String) =
    scheme == ContentResolver.SCHEME_CONTENT && authority?.substringAfterLast('@')?.startsWith(ownPackage) == false

/** Invisible. Hands the file on to the one MainActivity there is, with the right to read it. */
class OpenPlaylistActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        playlistFileOf(intent, packageName)?.let(::handOn)
        finish()
    }

    private fun handOn(file: Uri) {
        // Like the start from the home screen, which otherwise would open a second activity above this one.
        val open = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClass(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        open.clipData = ClipData.newRawUri(null, file)
        try {
            startActivity(Intent(open).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (_: SecurityException) {
            // The other app forgot to give the right to read the file. The import will say that it cannot be read.
            startActivity(open)
        }
    }

    companion object {
        /** The file that this activity has handed on with [intent]. */
        fun handedOn(intent: Intent, ownPackage: String): Uri? =
            intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri?.takeIf { it.isForeignContent(ownPackage) }
    }
}
