package com.anuj.notifguard.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.window.TrustedPresentationThresholds
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.anuj.notifguard.core.BannerStyle
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.PrivateReveal
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.ui.theme.GuardTheme
import com.anuj.notifguard.ui.theme.cord
import java.util.concurrent.ExecutorService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import java.util.concurrent.Executors
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Banners as overlay windows over whatever is on screen.
 *
 * Touches must reach the app underneath everywhere but the banner, so a person or group banner is
 * one window only as tall as the cord, the plate and the few dp its corners swing down into. A private animation needs far more
 * room, so it gets its own window, removed as soon as it ends; only a small window stays behind, round what the animation
 * leaves, to be tapped. The animation's window is the same plain kind as every other banner's. It used to be see-through and
 * let touches past, and on a phone it was at times not seen at all, while the small one was: for the second or two it
 * plays, the app underneath does without touches there.
 */
class OverlayBannerPresenter(context: Context) : BannerPresenter {
    private val context = context.applicationContext
    private val windows = this.context.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val queue = BannerQueue()
    private var entry by mutableStateOf<BannerQueue.Entry?>(null)
    private var settled by mutableStateOf(false)
    /** Somebody else's banner is in line, so this one stays less long. */
    private var othersWait by mutableStateOf(false)
    private var unfolded = false
    private var capsule: Window? = null
    private var light: Window? = null
    private var listening = false
    private var rehearsal: Window? = null
    /** The animations in use, those drawn since the app started, and when something was last drawn. */
    private var kinds = emptySet<Enum<*>>()
    private var rehearsed = emptySet<Enum<*>>()
    private var drawnAt = 0L
    private var firstFrame: CompletableDeferred<Long>? = null
    private var playing: Playing? = null
    private var animation: Playing? = null
    private val repeats = Repeats()

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val shown = queue.current?.banner as? Banner.Private
            val unseen = queue.unseen(opened = unfolded || shown?.reveal == PrivateReveal.SHOW_MESSAGE)
            dismissAll()
            unseen.forEach { back?.invoke(it) }
        }
    }
    private var back: ((Banner.Private) -> Unit)? = null

    override fun handBack(back: (Banner.Private) -> Unit) {
        this.back = back
    }

    override val canDraw: Boolean get() = Settings.canDrawOverlays(context)

    override fun takeFirstFrame(): Deferred<Long>? = firstFrame.also { firstFrame = null }

    override fun takeAnimation(): Deferred<String>? = animation.also { animation = null }?.outcome

    override fun show(banner: Banner) = onMain {
        val asked = SystemClock.uptimeMillis()
        firstFrame = null
        animation = null
        if (!canDraw || !context.getSystemService(PowerManager::class.java).isInteractive) return@onMain
        val shown = queue.current
        if (banner.sample && shown?.banner?.sample == true) {
            close()
            queue.replace(banner)
            return@onMain open()
        }
        val idle = shown == null
        queue.offer(banner)
        // Further messages keep it going, so the chat's next banner stays short too.
        if (shown != null && shown.id == queue.current?.id && shown != queue.current) repeats.saw(banner.contact.id, SystemClock.elapsedRealtime())
        // Once it is at rest by the camera, one more message would change next to nothing there, so it plays again.
        val atRest = banner is Banner.Private && queue.current?.id == shown?.id && queue.current != shown &&
            banner.reveal != PrivateReveal.SHOW_MESSAGE && settled && !unfolded
        if (atRest) queue.again()
        if (idle || atRest || queue.yieldToPrivate()) {
            if (!idle) close()
            open()
            timeFirstFrame(asked)
        } else {
            entry = queue.current
            othersWait = queue.waitingCount > 0
        }
    }

    private fun timeFirstFrame(asked: Long) {
        val timer = CompletableDeferred<Long>()
        firstFrame = timer
        drawnAt = SystemClock.elapsedRealtime()
        val seen = { timer.complete(SystemClock.uptimeMillis() - asked); Unit }
        // An animation's first picture is still empty, so the first that moves is what counts.
        val playing = playing
        if (playing != null) playing.onStart = { light?.onFirstFrame(seen) } else capsule?.onFirstFrame(seen)
    }

    override fun reword(contactId: Long, instead: String, text: String) = onMain {
        queue.reword(contactId, instead, text)
        entry = queue.current
    }

    override fun dismissAll() = onMain {
        queue.clear()
        close()
    }

    /**
     * The first banner after the app starts is slow: nothing is loaded yet. So one is drawn where nobody can see or
     * touch it, and what the private animations work out once is worked out now.
     */
    override fun warm(contacts: List<Contact>) {
        val stage = stage()
        warming.execute {
            contacts.filter { it.tier == Tier.PRIVATE }.forEach { runCatching { staged(stage, it).prepare(it.privateStyle) } }
        }
        kinds = contacts.filter { it.enabled }.map { if (it.tier == Tier.PRIVATE) it.privateStyle else it.bannerStyle }.toSet<Enum<*>>()
            .ifEmpty { setOf(BannerStyle.MARBLE) }
        main.removeCallbacks(rehearse)
        main.postDelayed(rehearse, WARM_DELAY_MILLIS)
    }

    private val rehearse = Runnable {
        val awake = context.getSystemService(PowerManager::class.java).isInteractive
        val now = SystemClock.elapsedRealtime()
        // What has lain unused for long is dropped from memory and would be slow again.
        val fresh = now - drawnAt < STALE_MILLIS
        if (queue.current != null || !awake || !canDraw || (fresh && rehearsed.containsAll(kinds))) return@Runnable
        endRehearsal()
        val due = if (fresh) kinds - rehearsed else kinds
        drawnAt = now
        rehearsed = if (fresh) rehearsed + due else due
        val stage = stage()
        val params = params(secure = false).apply {
            width = WindowManager.LayoutParams.MATCH_PARENT
            height = stage.height.roundToInt()
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            alpha = 0f
        }
        val window = Window(params, silent = true) { due.forEach { Rehearsal(it, stage) } }
        if (window.add()) {
            rehearsal = window
            main.postDelayed(::endRehearsal, REHEARSAL_MILLIS)
        }
    }

    /** Everything a banner of this [kind] draws, with nobody's name on it. */
    @Composable
    private fun Rehearsal(kind: Enum<*>, stage: Stage) {
        when (kind) {
            is BannerStyle -> {
                val banner = Banner.Person(Contact(name = "A", bannerStyle = kind), "A", "A", {})
                val act = remember { Act(banner, full = true, reduced = false) }
                CapsuleBanner(BannerQueue.Entry(0, banner, 1), stage, {}, act = act)
            }
            is PrivateStyle -> {
                val banner = Banner.Private(Contact(name = "A", tier = Tier.PRIVATE, privateStyle = kind), "A", 1, PrivateReveal.SHOW_MESSAGE) {}
                PrivateLight(kind, stage, banner.contact.aura.cord, {}, {})
                PrivateHandle(BannerQueue.Entry(0, banner, 1), stage, settled = true, onUnfold = {}, onGone = {})
            }
        }
    }

    private fun endRehearsal() {
        rehearsal?.remove()
        rehearsal = null
    }

    private fun onMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action() else main.post(action)
    }

    private fun open() {
        endRehearsal()
        val next = queue.current ?: return
        entry = next
        othersWait = queue.waitingCount > 0
        unfolded = false
        val stage = stage()
        val banner = next.banner
        val ok = if (banner is Banner.Private) openPrivate(next.id, banner, stage) else openCapsule(next.id, banner, stage)
        if (!ok) {
            // Usually the overlay permission was just revoked; nothing queued could be shown either.
            queue.clear()
            close()
        } else if (!listening) {
            // A protected system broadcast, so no exported flag is needed.
            context.registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
            listening = true
        }
    }

    private fun openCapsule(id: Long, banner: Banner, stage: Stage): Boolean {
        val full = repeats.isFirst(banner.contact.id, SystemClock.elapsedRealtime()) || banner.sample
        val act = Act(banner, full, reduced = false)
        return openPlate(secure = false) {
            entry?.takeIf { it.id == id }?.let { key(id) { CapsuleBanner(it, stage, onGone = { gone(id) }, act = act, onLeaving = { leaving(id) }, hurried = othersWait) } }
        }
    }

    private fun openPlate(secure: Boolean, content: @Composable () -> Unit): Boolean {
        val params = params(secure).apply { width = WindowManager.LayoutParams.MATCH_PARENT }
        return Window(params, content = content).also { capsule = it }.add()
    }

    /** [retry] is a showing that came to nothing, to be done over. */
    private fun openPrivate(id: Long, banner: Banner.Private, plain: Stage, retry: Playing? = null): Boolean {
        val style = banner.contact.privateStyle
        val stage = staged(plain, banner.contact)
        settled = false
        if (banner.reveal == PrivateReveal.SHOW_MESSAGE) {
            // The words are not kept waiting for an animation: the plate comes at once, and so does whoever brings its face.
            settled = true
            // The whole of it every time, as without the words.
            val act = if (style.onAPlate == null) null else Act(banner, full = true, reduced = false)
            return openPlate(secure = true) {
                entry?.takeIf { it.id == id && it.banner is Banner.Private }?.let {
                    key(id) { PrivateHandle(it, stage, true, onUnfold = {}, onGone = { gone(id) }, onLeaving = { leaving(id) }, act = act, hurried = othersWait) }
                }
            }
        }
        // It plays even with the phone's animations off, as power saving may turn them off: here it is the whole message.
        val lit = params(secure = true).apply {
            width = WindowManager.LayoutParams.MATCH_PARENT
            height = stage.height.roundToInt()
        }
        val playing = retry?.over() ?: Playing().also { animation = it }
        val scene = Window(lit) {
            PrivateLight(style, stage, banner.contact.aura.cord, onSettled = { if (entry?.id == id) settled = true }, onDone = { playing.ended(); removeLight(id) }, onFrame = playing::frame, onDrawn = playing::drawn)
        }
        if (scene.add()) {
            light = scene
            this.playing = playing
            playing.watch(scene)
            if (retry == null) insist(id, banner, stage, playing)
        } else {
            // Without its window the animation's last picture still shows, by the camera.
            settled = true
            playing.outcome.complete("Animation: the phone refused its window, ${scene.refusal}")
        }
        val density = context.resources.displayMetrics.density
        val params = params(secure = true).apply {
            width = (96 * density).roundToInt()
            height = stage.restHeight.roundToInt()
            x = (stage.holeX - stage.width / 2).roundToInt()
        }
        return Window(params) {
            entry?.takeIf { it.id == id && it.banner is Banner.Private }?.let {
                key(id) { PrivateHandle(it, stage, settled, onUnfold = ::unfold, onGone = { gone(id) }, onLeaving = { leaving(id) }, hurried = othersWait) }
            }
        }.also { capsule = it }.add()
    }

    /**
     * At times the phone takes the window and then never draws it, and nothing says so: a private message with no banner
     * at all. What hasn't been drawn by now is put up once more.
     */
    private fun insist(id: Long, banner: Banner.Private, stage: Stage, first: Playing) {
        fun lost() = entry?.id == id && playing === first && !first.visible && canDraw &&
            context.getSystemService(PowerManager::class.java).isInteractive
        main.postDelayed({
            // After a stall this runs before the picture that was held up with it, so that gets its turn.
            if (lost()) main.postDelayed({
                if (lost()) {
                    light?.remove()
                    capsule?.remove()
                    if (!openPrivate(id, queue.current?.banner as? Banner.Private ?: banner, stage, first)) gone(id)
                }
            }, TURN_MILLIS)
        }, DRAWN_BY_MILLIS)
    }

    override fun motion(): String {
        val speed = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        return if (speed == 1f) "" else ". The phone's animation speed is $speed"
    }

    private fun staged(plain: Stage, contact: Contact) =
        if (contact.privateStyle == PrivateStyle.STARDUST) plain.withSymbol(contact.symbol) else plain

    private fun unfold() {
        unfolded = true
        playing?.cut("it was opened")
        removeLight()
        settled = true
        capsule?.resize(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
    }

    /** Whatever becomes of its exit, a banner that began to leave is off the screen shortly after. */
    private fun leaving(id: Long) {
        queue.leaving(id)
        main.postDelayed({ gone(id) }, EXIT_LIMIT_MILLIS)
    }

    // Posted: these are called from inside the composition of a window they tear down.
    private fun gone(id: Long) {
        main.post {
            if (queue.current?.id != id) return@post
            close()
            queue.advance()
            open()
        }
    }

    /** Only the one that belongs to the banner that asked; the next may be up by then. */
    private fun removeLight(id: Long? = entry?.id) {
        main.post {
            if (entry?.id != id) return@post
            light?.remove()
            light = null
            playing = null
        }
    }

    private fun close() {
        entry = null
        playing?.cut("the banner was taken down")
        playing = null
        light?.remove()
        light = null
        capsule?.remove()
        capsule = null
        if (listening) {
            context.unregisterReceiver(screenOff)
            listening = false
        }
    }

    private fun params(secure: Boolean) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            (if (secure) WindowManager.LayoutParams.FLAG_SECURE else 0),
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        windowAnimations = 0
        layoutInDisplayCutoutMode =
            if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        // Without this, R+ pushes overlays below the status bar and away from the camera.
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }

    /** Read on every banner, so rotation and folding are picked up. */
    private fun stage(): Stage {
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val metrics = DisplayMetrics().also { @Suppress("DEPRECATION") display.getRealMetrics(it) }
        val dp = context.resources.displayMetrics.density
        val width = metrics.widthPixels.toFloat()
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        val bar = if (id != 0) context.resources.getDimensionPixelSize(id).toFloat() else 28 * dp
        val cutout = display.cutout?.boundingRectTop?.takeIf { !it.isEmpty && abs(it.exactCenterX() - width / 2) < width * 0.12f }
        val statusBar = maxOf(bar, cutout?.bottom?.toFloat() ?: 0f)
        if (cutout == null) return Stage(width, dp, width / 2, statusBar / 2, 5 * dp, statusBar, camera = false)
        val radius = (minOf(cutout.width(), cutout.height()) / 2f).coerceIn(4 * dp, 13 * dp)
        // Punch-hole rects usually start at the screen edge, so the lens sits at the bottom of them.
        val holeY = maxOf(cutout.bottom - cutout.width() / 2f, cutout.exactCenterY())
        return Stage(width, dp, cutout.exactCenterX(), holeY, radius, statusBar)
    }

    /** What became of one private animation: a banner that shows only what rests must say why. */
    private inner class Playing(val outcome: CompletableDeferred<String> = CompletableDeferred(), private val before: String = "") {
        var onStart: () -> Unit = {}
        private var pictures = 0
        private var from = 0L
        /** Whether the phone itself says that the window was visible; null where it cannot tell. */
        private var seen: Boolean? = null
        private var stopWatching: () -> Unit = {}
        private var drawn = false

        val visible get() = drawn || seen == true

        /** The very first picture is empty, and proves nothing. */
        fun drawn() {
            if (pictures > 0) drawn = true
        }

        /** Another go, reported as one with this. */
        fun over(): Playing {
            stopWatching()
            return Playing(outcome, "not drawn at first and put up again, ").also { it.onStart = onStart }
        }

        fun frame() {
            if (pictures++ > 0) return
            from = SystemClock.uptimeMillis()
            onStart()
        }

        fun watch(window: Window) {
            main.postDelayed({ finish("still going after $pictures pictures") }, LATEST_MILLIS)
            if (Build.VERSION.SDK_INT < 35) return
            stopWatching = window.watch { shown -> seen = seen == true || shown } ?: return
            seen = false
        }

        fun ended() = finish("$pictures pictures in ${SystemClock.uptimeMillis() - from} ms")

        fun cut(why: String) = finish("cut short after $pictures pictures, $why")

        private fun finish(how: String) {
            val said = when (seen) {
                true -> ", seen on the screen"
                false -> ", never seen on the screen"
                null -> ""
            }
            val unseen = if (drawn) "" else ", never drawn"
            if (outcome.complete("Animation: $before$how$unseen$said")) stopWatching()
        }
    }

    private inner class Window(
        private val params: WindowManager.LayoutParams,
        silent: Boolean = false,
        content: @Composable () -> Unit,
    ) : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
        override val viewModelStore = ViewModelStore()
        private var removing = false

        /** Why [add] failed. */
        var refusal = ""
            private set

        private val view = ComposeView(context).apply {
            setViewTreeLifecycleOwner(this@Window)
            setViewTreeSavedStateRegistryOwner(this@Window)
            setViewTreeViewModelStoreOwner(this@Window)
            @OptIn(ExperimentalComposeUiApi::class)
            setParentCompositionContext(createLifecycleAwareWindowRecomposer(OwnPace, registry))
            setContent { GuardTheme { AlwaysMoving(content) } }
            if (silent) importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) {
                    if (!removing) dismissAll()
                }
            })
        }

        fun add(): Boolean {
            saved.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
            return runCatching { windows.addView(view, params) }.onFailure {
                refusal = it.javaClass.simpleName
                destroy()
            }.isSuccess
        }

        /** Tells [seen] whenever at least half of it comes on or goes off the screen. Returns what ends that, or null if the phone won't say. */
        @RequiresApi(35)
        fun watch(seen: (Boolean) -> Unit): (() -> Unit)? = runCatching {
            val listener = Consumer<Boolean> { seen(it) }
            val half = TrustedPresentationThresholds(0.5f, 0.5f, SEEN_MILLIS)
            windows.registerTrustedPresentationListener(checkNotNull(view.windowToken), half, context.mainExecutor, listener)
            val stop = { runCatching { windows.unregisterTrustedPresentationListener(listener) }; Unit }
            stop
        }.getOrNull()

        /** [action] may run on another thread. */
        fun onFirstFrame(action: () -> Unit) {
            runCatching { view.viewTreeObserver.registerFrameCommitCallback(action) }
        }

        fun resize(width: Int, height: Int) {
            if (params.width == width && params.height == height) return
            params.width = width
            params.height = height
            params.x = 0
            runCatching { windows.updateViewLayout(view, params) }
        }

        fun remove() {
            removing = true
            runCatching { windows.removeViewImmediate(view) }
            destroy()
        }

        private fun destroy() {
            if (registry.currentState == Lifecycle.State.DESTROYED) return
            view.disposeComposition()
            registry.currentState = Lifecycle.State.DESTROYED
            viewModelStore.clear()
        }
    }

    private companion object {
        /** Every exit is well under this. */
        const val SEEN_MILLIS = 100
        /** The first picture normally comes within 150 ms. */
        const val DRAWN_BY_MILLIS = 600L
        const val TURN_MILLIS = 100L
        /** Under what the debug log waits. */
        const val LATEST_MILLIS = 5_500L
        const val EXIT_LIMIT_MILLIS = 1_500L
        const val WARM_DELAY_MILLIS = 1_500L
        const val REHEARSAL_MILLIS = 700L
        const val STALE_MILLIS = 20 * 60_000L

        val warming: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "banner-warm").apply { isDaemon = true } }
    }
}
