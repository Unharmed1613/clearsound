package eu.clearsound.app.settings

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import eu.clearsound.app.ClearSoundActivity
import eu.clearsound.app.R

/**
 * The app icons to choose from. Each is an activity-alias in the manifest with an entry in the launcher, and exactly one is enabled.
 * Android remembers which, so there is no setting to store: a backup does not carry it to another phone.
 */
enum class AppIcon(private val alias: String, @param:StringRes val label: Int, @param:DrawableRes val foreground: Int) {
    HEADPHONES("MainActivity", R.string.icon_headphones, R.drawable.ic_launcher_foreground),
    SPEAKER("IconSpeaker", R.string.icon_speaker, R.drawable.ic_launcher_speaker_foreground),
    TURNTABLE("IconTurntable", R.string.icon_turntable, R.drawable.ic_launcher_turntable_foreground),
    CASSETTE("IconCassette", R.string.icon_cassette, R.drawable.ic_launcher_cassette_foreground),
    MP3_PLAYER("IconMp3Player", R.string.icon_mp3_player, R.drawable.ic_launcher_mp3_player_foreground),
    JUKEBOX("IconJukebox", R.string.icon_jukebox, R.drawable.ic_launcher_jukebox_foreground),
    RECORD_CRATE("IconRecordCrate", R.string.icon_record_crate, R.drawable.ic_launcher_record_crate_foreground),
    NOTE("IconNote", R.string.icon_note, R.drawable.ic_launcher_note_foreground),
    EQUALIZER("IconEqualizer", R.string.equalizer, R.drawable.ic_launcher_equalizer_foreground),
    CD("IconCd", R.string.icon_cd, R.drawable.ic_launcher_cd_foreground);

    /** The package of the debug build has a suffix, the class has not. */
    internal fun component(context: Context) = ComponentName(context.packageName, "eu.clearsound.app.$alias")
}

/** The manifest enables the headphones until another is chosen. */
fun currentAppIcon(context: Context): AppIcon = AppIcon.entries.firstOrNull {
    context.packageManager.getComponentEnabledSetting(it.component(context)) == COMPONENT_ENABLED_STATE_ENABLED
} ?: AppIcon.HEADPHONES

/** To be chosen as soon as the app is open again, see [chooseAfterRestart]. */
internal var iconAfterRestart: AppIcon? = null

/**
 * Android removes every task that was started through an entry that gets disabled, and the end of its task closes the app. It also keeps
 * that start when the activities in the task are replaced. So an app opened from the launcher has to move to a task of its own first.
 * False if that is not needed.
 */
internal fun chooseAfterRestart(activity: Activity?, chosen: AppIcon): Boolean {
    if (activity !is ClearSoundActivity) return false
    val startedAs = activity.tasks().firstOrNull { it.taskInfo?.number() == activity.taskId }?.taskInfo?.baseIntent?.component
    if ((startedAs ?: activity.componentName).className == ClearSoundActivity::class.java.name) return false
    iconAfterRestart = chosen
    // singleTop: as long as this one is open, it would get the start itself instead of a new task.
    activity.finish()
    val open = Intent(activity, ClearSoundActivity::class.java)
    activity.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    return true
}

/** After [chooseAfterRestart], once the icon is chosen: Android leaves some of the old tasks, and the app would be in the recent apps twice. */
internal fun removeOldTasks(activity: Activity) {
    val entries = AppIcon.entries.map { it.component(activity) }
    for (task in activity.tasks()) {
        val info = task.taskInfo ?: continue
        if (info.number() != activity.taskId && info.baseIntent.component in entries) task.finishAndRemoveTask()
    }
}

private fun Activity.tasks() = getSystemService(ActivityManager::class.java).appTasks

@Suppress("DEPRECATION")
private fun ActivityManager.RecentTaskInfo.number() = if (Build.VERSION.SDK_INT >= 29) taskId else id

/** False if the system refuses. For the open app see [chooseAfterRestart]. */
fun chooseAppIcon(context: Context, chosen: AppIcon): Boolean = runCatching {
    val packages = context.packageManager
    // The new one first, so that the app is never without an entry. What equals the manifest goes back to it.
    val states = (listOf(chosen) + (AppIcon.entries - chosen)).map {
        it.component(context) to when {
            (it == chosen) == (it == AppIcon.HEADPHONES) -> COMPONENT_ENABLED_STATE_DEFAULT
            it == chosen -> COMPONENT_ENABLED_STATE_ENABLED
            else -> COMPONENT_ENABLED_STATE_DISABLED
        }
    }
    if (Build.VERSION.SDK_INT >= 33) {
        packages.setComponentEnabledSettings(states.map { (name, state) -> PackageManager.ComponentEnabledSetting(name, state, PackageManager.DONT_KILL_APP) })
    } else {
        for ((name, state) in states) packages.setComponentEnabledSetting(name, state, PackageManager.DONT_KILL_APP)
    }
}.isSuccess
