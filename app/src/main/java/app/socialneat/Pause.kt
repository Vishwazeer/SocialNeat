package app.socialneat

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Some banking apps refuse to run while an accessibility app from outside the Play Store is on.
 * A pause really switches the blocker's accessibility off. Switching it back on without a trip to Settings needs
 * a permission that can only be granted from a computer:
 * `adb shell pm grant app.socialneat android.permission.WRITE_SECURE_SETTINGS`
 */
object Pause {
    const val MINUTES = 15

    private fun prefs(c: Context) = c.getSharedPreferences("socialneat", Context.MODE_PRIVATE)
    private fun me(c: Context) = ComponentName(c, FocusService::class.java)

    /** When the pause ends, or 0 when there is none. */
    fun until(c: Context): Long = prefs(c).getLong("paused_until", 0)

    fun canResumeItself(c: Context) =
        c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun start(c: Context) {
        val until = System.currentTimeMillis() + MINUTES * 60_000L
        prefs(c).edit().putLong("paused_until", until).apply()
        FocusService.running?.disableSelf()
        if (canResumeItself(c)) schedule(c, until)
    }

    /** Switch the blocker back on. Returns false when that has to be done by hand in Settings. */
    fun end(c: Context): Boolean {
        if (!isServiceEnabled(c)) {
            if (!canResumeItself(c)) return false
            val others = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            Settings.Secure.putString(
                c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, withService(others, me(c).flattenToString()),
            )
            Settings.Secure.putInt(c.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        }
        prefs(c).edit().remove("paused_until").apply()
        c.getSystemService(AlarmManager::class.java).cancel(alarm(c))
        return true
    }

    /** After a restart or a missed alarm: end an overdue pause, or set the alarm again for one still running. */
    fun catchUp(c: Context) {
        val until = until(c)
        if (until == 0L) return
        if (isServiceEnabled(c) || until <= System.currentTimeMillis()) end(c) else if (canResumeItself(c)) schedule(c, until)
    }

    private fun schedule(c: Context, at: Long) =
        c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(c))

    private fun alarm(c: Context) = PendingIntent.getBroadcast(
        c, 1, Intent(c, PauseReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

/** Adds [service] to Android's colon-separated list, keeping every other accessibility app that is on. */
fun withService(enabled: String?, service: String): String =
    (enabled.orEmpty().split(':').filter { it.isNotBlank() && it != service } + service).joinToString(":")

/** The pause is over, or the phone restarted during one. */
class PauseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Pause.catchUp(context)
}

/** Quick Settings tile: pause before opening a banking app, tap again to switch the blocker back on. */
class PauseTile : TileService() {
    override fun onStartListening() {
        Pause.catchUp(this)
        show(isServiceEnabled(this))
    }

    override fun onClick() {
        val on = isServiceEnabled(this)
        if (on) Pause.start(this) else if (!Pause.end(this)) return openApp()
        show(!on)
    }

    private fun show(on: Boolean) {
        qsTile?.apply {
            state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }

    /** Can't switch itself on here: open SocialNeat, which leads to the right setting. */
    @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 2, open, PendingIntent.FLAG_IMMUTABLE))
        } else {
            startActivityAndCollapse(open)
        }
    }
}
