package app.socialneat

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Keeps SocialNeat up to date from the GitHub releases of [BuildConfig.UPDATE_REPO].
 * When on and online, it checks every few hours; if a newer release has an .apk, it downloads it
 * and installs it through Android's package installer. On Android 12+ updates after the first one
 * install without a prompt; otherwise Android asks once per update.
 */
object Updater {
    private const val TAG = "SocialNeat"
    private const val CHECK_EVERY_MS = 6 * 60 * 60 * 1000L
    private val running = AtomicBoolean(false)
    private val io = Executors.newSingleThreadExecutor()

    private fun prefs(c: Context) = c.getSharedPreferences("socialneat", Context.MODE_PRIVATE)

    fun autoUpdate(c: Context) = prefs(c).getBoolean("auto_update", true)
    fun setAutoUpdate(c: Context, on: Boolean) = prefs(c).edit().putBoolean("auto_update", on).apply()

    /** Short human status, e.g. "Up to date · checked 14:02". */
    fun status(c: Context): String = prefs(c).getString("update_status", "Not checked yet") ?: ""

    private fun setStatus(c: Context, s: String) = prefs(c).edit().putString("update_status", s).apply()

    fun currentVersion(c: Context): String =
        c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0"

    /** Android must allow SocialNeat to install apps (Settings › Install unknown apps). */
    fun canInstall(c: Context) = Build.VERSION.SDK_INT < 26 || c.packageManager.canRequestPackageInstalls()

    private fun online(c: Context): Boolean {
        val cm = c.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** Called often (service start, app open, hourly); only does work when it's time and allowed. */
    fun maybeCheck(c: Context, busy: () -> Boolean = { false }) {
        if (!autoUpdate(c) || !online(c)) return
        val last = prefs(c).getLong("update_checked_at", 0)
        if (System.currentTimeMillis() - last < CHECK_EVERY_MS) return
        check(c, install = true, busy = busy)
    }

    /** Check now. [onDone] runs on a background thread with the new status. */
    fun check(c: Context, install: Boolean, busy: () -> Boolean = { false }, onDone: (String) -> Unit = {}) {
        val app = c.applicationContext
        if (!running.compareAndSet(false, true)) return
        io.execute {
            try {
                if (!online(app)) return@execute setStatus(app, "Offline · will check when connected")
                prefs(app).edit().putLong("update_checked_at", System.currentTimeMillis()).apply()
                val release = latestRelease() ?: return@execute setStatus(app, "No releases found")
                val (tag, apkUrl) = release
                val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                if (!isNewer(tag, currentVersion(app))) {
                    setStatus(app, "Up to date · checked $time")
                } else if (!install || apkUrl == null) {
                    setStatus(app, "Version ${tag.removePrefix("v")} is available")
                } else if (!canInstall(app)) {
                    setStatus(app, "Version ${tag.removePrefix("v")} is ready · allow installs to update")
                    prefs(app).edit().putLong("update_checked_at", 0).apply() // go ahead as soon as it's allowed
                } else if (busy()) {
                    setStatus(app, "Version ${tag.removePrefix("v")} will install after Instagram closes")
                    prefs(app).edit().putLong("update_checked_at", 0).apply() // try again soon
                } else {
                    setStatus(app, "Downloading ${tag.removePrefix("v")}…")
                    val apk = download(app, apkUrl)
                    setStatus(app, "Installing ${tag.removePrefix("v")}…")
                    install(app, apk)
                }
            } catch (e: Exception) {
                Log.w(TAG, "update check failed", e)
                setStatus(app, "Couldn't check for updates")
            } finally {
                running.set(false)
                onDone(status(app))
            }
        }
    }

    /** Latest release tag and the download URL of its .apk asset. */
    private fun latestRelease(): Pair<String, String?>? {
        val conn = URL("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest").openConnection() as HttpURLConnection
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.connectTimeout = 15_000; conn.readTimeout = 15_000
        if (conn.responseCode == 404) return null // nothing published
        if (conn.responseCode != 200) throw IOException("GitHub answered ${conn.responseCode}")
        val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        val assets = json.optJSONArray("assets")
        var apk: String? = null
        for (i in 0 until (assets?.length() ?: 0)) {
            val a = assets!!.getJSONObject(i)
            if (a.optString("name").endsWith(".apk")) { apk = a.optString("browser_download_url"); break }
        }
        return json.optString("tag_name") to apk
    }

    /** "v1.2.0" vs "1.1.3": compares numbers part by part. */
    fun isNewer(tag: String, current: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }
        val a = parts(tag); val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun download(c: Context, url: String): File {
        val out = File(c.cacheDir, "update.apk")
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 20_000; conn.readTimeout = 60_000
        if (conn.responseCode != 200) throw IOException("download answered ${conn.responseCode}")
        val expected = conn.contentLengthLong
        conn.inputStream.use { input -> out.outputStream().use { input.copyTo(it) } }
        if (expected > 0 && out.length() != expected) throw IOException("download was cut short")
        // The installer checks the signature; this catches a wrong file before you're asked about it.
        val info = c.packageManager.getPackageArchiveInfo(out.path, 0)
        if (info?.packageName != c.packageName) throw IOException("not a SocialNeat package")
        return out
    }

    private fun install(c: Context, apk: File) {
        val installer = c.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(c.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            writeAndCommit(c, installer, id, apk)
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        } finally {
            apk.delete()
        }
    }

    private fun writeAndCommit(c: Context, installer: PackageInstaller, id: Int, apk: File) {
        installer.openSession(id).use { session ->
            session.openWrite("socialneat.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(c, InstallResultReceiver::class.java)
            val pending = PendingIntent.getBroadcast(
                c, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0),
            )
            session.commit(pending.intentSender)
        }
    }

    internal fun onInstallResult(c: Context, status: Int, message: String?) {
        setStatus(
            c,
            when (status) {
                PackageInstaller.STATUS_SUCCESS -> "Updated to ${currentVersion(c)}"
                PackageInstaller.STATUS_PENDING_USER_ACTION -> "Waiting for you to confirm the update"
                else -> "Update failed: ${message ?: "unknown error"}"
            },
        )
    }
}

/** Receives the package installer's result; asks you to confirm when Android requires it. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        Updater.onInstallResult(context, status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            else intent.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(confirm) }
        }
    }
}
