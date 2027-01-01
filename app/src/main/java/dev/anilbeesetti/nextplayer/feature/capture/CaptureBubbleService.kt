package dev.anilbeesetti.nextplayer.feature.capture

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import dev.anilbeesetti.nextplayer.core.ui.R
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class CaptureBubbleService : Service() {

    private var windowManager: WindowManager? = null
    private var rootView: LinearLayout? = null
    private var actionStrip: LinearLayout? = null
    private var mainButton: ImageButton? = null
    private var recordButton: ImageButton? = null
    private var pauseButton: ImageButton? = null
    private var dismissView: FrameLayout? = null
    private var dismissCircle: ImageView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var dismissParams: WindowManager.LayoutParams? = null
    private var isExpanded = false
    private var isOverDismiss = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val autoCollapseRunnable = Runnable { setExpanded(false) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        isRunningInternal.value = true
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        buildDismissTarget()
        buildBubbleView()
        observeSessionState()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_HIDE) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun overlayLayoutType(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
    }

    private fun buildDismissTarget() {
        val wm = windowManager ?: return
        val density = resources.displayMetrics.density
        val targetSizePx = (64 * density).toInt()
        val iconPx = (28 * density).toInt()

        val dp = WindowManager.LayoutParams(
            targetSizePx,
            targetSizePx,
            overlayLayoutType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (72 * density).toInt()
        }

        val circle = ImageView(this).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(Color.WHITE)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = (targetSizePx - iconPx) / 2
            setPadding(pad, pad, pad, pad)
            background = makeDismissBg(highlighted = false, density = density)
        }

        val wrapper = FrameLayout(this).apply {
            visibility = View.GONE
            addView(
                circle,
                FrameLayout.LayoutParams(
                    targetSizePx,
                    targetSizePx,
                ),
            )
        }

        dismissParams = dp
        dismissCircle = circle
        dismissView = wrapper
        runCatching { wm.addView(wrapper, dp) }
    }

    private fun makeDismissBg(
        highlighted: Boolean,
        density: Float,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(
            if (highlighted) {
                Color.parseColor("#CCFF5252")
            } else {
                Color.parseColor("#CC000000")
            },
        )
        setStroke(
            (if (highlighted) 2.5f else 1.5f).let { (it * density).toInt().coerceAtLeast(1) },
            if (highlighted) Color.parseColor("#FFFF5252") else Color.parseColor("#AAFFFFFF"),
        )
    }

    private fun buildBubbleView() {
        val wm = windowManager ?: return
        val density = resources.displayMetrics.density
        val sizePx = (50 * density).toInt()
        val actionSizePx = (40 * density).toInt()
        val padPx = (6 * density).toInt()
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop.coerceAtLeast(10)

        val wmParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayLayoutType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = (resources.displayMetrics.heightPixels * 0.35f).toInt()
        }
        bubbleParams = wmParams

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 28 * density
                setColor(Color.BLACK)
                setStroke(
                    (1 * density).toInt().coerceAtLeast(1),
                    Color.parseColor("#FF2DD4BF"),
                )
            }
            setPadding(padPx, padPx / 2, padPx, padPx / 2)
        }

        val bubbleBtn = ImageButton(this).apply {
            setImageDrawable(makeRecordDotDrawable(density = density, sizeDp = 16))
            setBackgroundColor(Color.TRANSPARENT)
            this.layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            contentDescription = getString(R.string.capture_tab)
        }

        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }

        val recBtn = makeBubbleAction(
            sizePx = actionSizePx,
            description = getString(R.string.capture_start),
        ) {
            resetAutoCollapseTimer()
            val state = ScreenCaptureService.sessionState.value
            if (state.isRecording) {
                runCatching {
                    ContextCompat.startForegroundService(
                        this,
                        Intent(this, ScreenCaptureService::class.java).apply {
                            action = ScreenCaptureService.ACTION_STOP
                        },
                    )
                }
                setExpanded(false)
            } else {
                setExpanded(false)
                CapturePermissionActivity.start(
                    context = this,
                    mode = CapturePermissionActivity.MODE_RECORD,
                )
            }
        }

        val pauseBtn = makeBubbleAction(
            sizePx = actionSizePx,
            description = getString(R.string.capture_pause),
        ) {
            val state = ScreenCaptureService.sessionState.value
            if (state.isRecording) {
                resetAutoCollapseTimer()
                runCatching {
                    startService(
                        Intent(this, ScreenCaptureService::class.java).apply {
                            action = ScreenCaptureService.ACTION_PAUSE_RESUME
                        },
                    )
                }
            }
        }

        val shotBtn = makeBubbleAction(
            sizePx = actionSizePx,
            description = getString(R.string.capture_screenshot),
        ) {
            setExpanded(false)
            if (ScreenCaptureService.sessionState.value.isRecording) {
                runCatching {
                    startService(
                        Intent(this, ScreenCaptureService::class.java).apply {
                            action = ScreenCaptureService.ACTION_SCREENSHOT
                        },
                    )
                }
            } else {
                CapturePermissionActivity.start(
                    context = this,
                    mode = CapturePermissionActivity.MODE_SCREENSHOT,
                )
            }
        }

        val collapseBtn = makeBubbleAction(
            sizePx = actionSizePx,
            description = getString(R.string.capture_collapse_bubble),
        ) {
            setExpanded(false)
        }.apply {
            setImageResource(R.drawable.ic_arrow_left)
            setColorFilter(Color.parseColor("#FF2DD4BF"))
        }

        val closeBtn = makeBubbleAction(
            sizePx = actionSizePx,
            description = getString(R.string.close),
        ) {
            stopSelf()
        }.apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(Color.WHITE)
        }

        shotBtn.setImageResource(R.drawable.ic_fit_screen)
        shotBtn.setColorFilter(Color.parseColor("#FF67E8F9"))

        strip.addView(recBtn)
        strip.addView(pauseBtn)
        strip.addView(shotBtn)
        strip.addView(collapseBtn)
        strip.addView(closeBtn)

        container.addView(bubbleBtn)
        container.addView(strip)

        var downX = 0f
        var downY = 0f
        var initialX = 0
        var initialY = 0
        var moved = false

        bubbleBtn.setOnTouchListener { view, event ->
            val lp = bubbleParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    initialX = lp.x
                    initialY = lp.y
                    moved = false
                    isOverDismiss = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!moved && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        moved = true
                        setExpanded(false)
                        showDismissTarget(true)
                    }
                    if (moved) {
                        val screenH = resources.displayMetrics.heightPixels
                        lp.x = (initialX + dx).toInt()
                        lp.y = (initialY + dy).toInt().coerceIn(0, screenH - sizePx)
                        runCatching { wm.updateViewLayout(container, lp) }
                        updateDismissHighlight(
                            rawX = event.rawX,
                            rawY = event.rawY,
                            density = density,
                        )
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (moved && isOverDismiss) {
                        showDismissTarget(false)
                        stopSelf()
                        return@setOnTouchListener true
                    }
                    showDismissTarget(false)
                    if (!moved && event.actionMasked == MotionEvent.ACTION_UP) {
                        view.performClick()
                        setExpanded(!isExpanded)
                    }
                    val safeLeft = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        container.rootWindowInsets?.displayCutout?.safeInsetLeft ?: 0
                    } else {
                        0
                    }
                    val safeRight = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        container.rootWindowInsets?.displayCutout?.safeInsetRight ?: 0
                    } else {
                        0
                    }
                    lp.x = computeDockX(
                        currentX = lp.x,
                        screenWidth = resources.displayMetrics.widthPixels,
                        bubbleWidth = container.width.takeIf { it > 0 } ?: sizePx,
                        safeInsetLeft = safeLeft,
                        safeInsetRight = safeRight,
                    )
                    runCatching { wm.updateViewLayout(container, lp) }
                    true
                }

                else -> false
            }
        }

        rootView = container
        actionStrip = strip
        mainButton = bubbleBtn
        recordButton = recBtn
        pauseButton = pauseBtn
        applySessionState(ScreenCaptureService.sessionState.value)

        runCatching { wm.addView(container, wmParams) }
    }

    private fun observeSessionState() {
        serviceScope.launch {
            ScreenCaptureService.sessionState.collect { state ->
                applySessionState(state)
            }
        }
    }

    private fun applySessionState(state: CaptureSessionState) {
        val density = resources.displayMetrics.density
        val recordDrawable = if (state.isRecording) {
            makeStopSquareDrawable(density = density, sizeDp = 16)
        } else {
            makeRecordDotDrawable(density = density, sizeDp = 16)
        }
        recordButton?.apply {
            setImageDrawable(recordDrawable)
            contentDescription = getString(
                if (state.isRecording) R.string.capture_stop else R.string.capture_start,
            )
        }
        mainButton?.apply {
            setImageDrawable(
                if (state.isRecording) {
                    makeStopSquareDrawable(density = density, sizeDp = 16)
                } else {
                    makeRecordDotDrawable(density = density, sizeDp = 16)
                },
            )
        }
        pauseButton?.apply {
            isEnabled = state.isRecording
            alpha = if (state.isRecording) 1f else 0.35f
            setImageResource(
                if (state.isPaused) R.drawable.ic_play else R.drawable.ic_pause,
            )
            setColorFilter(Color.WHITE)
            contentDescription = getString(
                if (state.isPaused) R.string.capture_resume else R.string.capture_pause,
            )
        }
    }

    private fun setExpanded(expanded: Boolean) {
        isExpanded = expanded
        actionStrip?.visibility = if (expanded) View.VISIBLE else View.GONE
        // Only one record control is ever visible: the collapsed trigger hides while the bar is open.
        mainButton?.visibility = if (expanded) View.GONE else View.VISIBLE
        mainHandler.removeCallbacks(autoCollapseRunnable)
        if (expanded) {
            mainHandler.postDelayed(autoCollapseRunnable, AUTO_COLLAPSE_MS)
        }
        val wm = windowManager ?: return
        val view = rootView ?: return
        val lp = bubbleParams ?: return
        runCatching { wm.updateViewLayout(view, lp) }
    }

    private fun resetAutoCollapseTimer() {
        if (!isExpanded) return
        mainHandler.removeCallbacks(autoCollapseRunnable)
        mainHandler.postDelayed(autoCollapseRunnable, AUTO_COLLAPSE_MS)
    }

    private fun showDismissTarget(visible: Boolean) {
        dismissView?.visibility = if (visible) View.VISIBLE else View.GONE
        if (!visible) {
            isOverDismiss = false
            dismissCircle?.scaleX = 1f
            dismissCircle?.scaleY = 1f
            dismissCircle?.background = makeDismissBg(
                highlighted = false,
                density = resources.displayMetrics.density,
            )
        }
    }

    private fun updateDismissHighlight(
        rawX: Float,
        rawY: Float,
        density: Float,
    ) {
        val screenW = resources.displayMetrics.widthPixels.toFloat()
        val screenH = resources.displayMetrics.heightPixels.toFloat()
        val targetCenterX = screenW / 2f
        val targetCenterY = screenH - (104f * density)
        val distance = hypot(rawX - targetCenterX, rawY - targetCenterY)
        val inside = distance <= (72f * density)
        if (inside != isOverDismiss) {
            isOverDismiss = inside
            dismissCircle?.scaleX = if (inside) 1.18f else 1f
            dismissCircle?.scaleY = if (inside) 1.18f else 1f
            dismissCircle?.background = makeDismissBg(
                highlighted = inside,
                density = density,
            )
        }
    }

    private fun makeRecordDotDrawable(
        density: Float,
        sizeDp: Int,
    ): Drawable {
        val sizePx = (sizeDp * density).toInt()
        val dot = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#FFFF5252"))
            setSize(sizePx, sizePx)
        }
        val ring = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.parseColor("#FFFF5252"))
            setSize((sizePx + 10 * density).toInt(), (sizePx + 10 * density).toInt())
        }
        return LayerDrawable(arrayOf(ring, dot)).apply {
            val inset = (5 * density).toInt()
            setLayerInset(1, inset, inset, inset, inset)
        }
    }

    private fun makeStopSquareDrawable(
        density: Float,
        sizeDp: Int,
    ): Drawable {
        val sizePx = (sizeDp * density).toInt()
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 3 * density
            setColor(Color.parseColor("#FFFF5252"))
            setSize(sizePx, sizePx)
        }
    }

    private fun makeBubbleAction(
        sizePx: Int,
        description: String,
        onClick: () -> Unit,
    ): ImageButton = ImageButton(this).apply {
        setBackgroundColor(Color.TRANSPARENT)
        layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
        contentDescription = description
        setOnClickListener { onClick() }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(autoCollapseRunnable)
        serviceScope.cancel()
        rootView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        dismissView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        rootView = null
        actionStrip = null
        mainButton = null
        recordButton = null
        pauseButton = null
        dismissView = null
        dismissCircle = null
        bubbleParams = null
        dismissParams = null
        isRunningInternal.value = false
        super.onDestroy()
    }

    companion object {
        const val ACTION_HIDE = "dev.anilbeesetti.nextplayer.capture.BUBBLE_HIDE"
        private const val AUTO_COLLAPSE_MS = 5_000L

        private val isRunningInternal = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = isRunningInternal.asStateFlow()

        internal fun computeDockX(
            currentX: Int,
            screenWidth: Int,
            bubbleWidth: Int,
            safeInsetLeft: Int = 0,
            safeInsetRight: Int = 0,
        ): Int {
            val mid = (screenWidth - bubbleWidth) / 2
            return if (currentX <= mid) {
                safeInsetLeft.coerceAtLeast(0)
            } else {
                (screenWidth - bubbleWidth - safeInsetRight).coerceAtLeast(safeInsetLeft)
            }
        }
    }
}
