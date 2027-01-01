package app.socialneat

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/** Lets Compose run in a window that belongs to a service rather than an activity. */
private class OverlayOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val controller = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

    init {
        controller.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }
}

sealed interface GateMode {
    data object Ask : GateMode
    data class TimeUp(val session: Session) : GateMode
    data object Limit : GateMode
}

interface GateListener {
    fun onStart(purpose: Purpose, allowed: Set<Section>, minutes: Int)
    fun onNotNow()
    fun onLeave()
    fun onExtend()
}

/** Full-screen overlay holding the purpose screen or the time's-up screen. */
class GateOverlay(private val context: Context, private val listener: GateListener) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val owner = OverlayOwner()
    private var mode by mutableStateOf<GateMode>(GateMode.Ask)

    var isShowing = false
        private set

    private val root: FrameLayout by lazy {
        object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP) onBack()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            addView(ComposeView(context).apply {
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setContent {
                    SocialNeatTheme {
                        when (val m = mode) {
                            GateMode.Ask -> GateScreen(
                                wins = SessionStore.wins(context),
                                leftTodayMs = DailyLimit.leftMs(context),
                                onStart = listener::onStart,
                                onNotNow = listener::onNotNow,
                            )
                            is GateMode.TimeUp -> TimeUpScreen(
                                session = m.session,
                                canExtend = !m.session.extended && DailyLimit.leftMs(context) != 0L,
                                onLeave = listener::onLeave,
                                onExtend = listener::onExtend,
                            )
                            GateMode.Limit -> LimitScreen(
                                usedMs = DailyLimit.usedMs(context),
                                limitMin = DailyLimit.limitMin(context),
                                onLeave = listener::onLeave,
                            )
                        }
                    }
                }
            })
        }
    }

    private fun onBack() = when (mode) {
        GateMode.Ask -> listener.onNotNow()
        is GateMode.TimeUp, GateMode.Limit -> listener.onLeave()
    }

    /** Still drawn, but no longer in use: Instagram is being covered behind it. */
    private var lingering = false

    /** When the screen came up, to tell a real exit from Instagram still opening. */
    var shownAt = 0L
        private set

    fun show(newMode: GateMode) {
        mode = newMode
        if (isShowing) return
        if (lingering) hide()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        ).apply {
            // Cover the status bar area too, so nothing of Instagram peeks through.
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
        }
        isShowing = runCatching { wm.addView(root, params) }.isSuccess
        shownAt = System.currentTimeMillis()
    }

    /**
     * Stop taking input but stay visible, so the covers can go up before Instagram is seen.
     * Call [hide] when they are ready.
     */
    fun linger() {
        if (!isShowing) return
        isShowing = false
        lingering = true
        val params = root.layoutParams as WindowManager.LayoutParams
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        runCatching { wm.updateViewLayout(root, params) }
    }

    fun hide() {
        if (!isShowing && !lingering) return
        runCatching { wm.removeView(root) }
        isShowing = false
        lingering = false
    }
}
