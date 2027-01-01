package dev.anilbeesetti.nextplayer.feature.capture

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import dev.anilbeesetti.nextplayer.MainActivity
import dev.anilbeesetti.nextplayer.core.ui.R
import kotlin.math.abs

class CaptureBubbleService : Service() {

    private var windowManager: WindowManager? = null
    private var rootView: LinearLayout? = null
    private var actionStrip: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var isExpanded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        buildBubbleView()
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

    private fun buildBubbleView() {
        val wm = windowManager ?: return
        val density = resources.displayMetrics.density
        val sizePx = (50 * density).toInt()
        val padPx = (8 * density).toInt()

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = (resources.displayMetrics.heightPixels * 0.35f).toInt()
        }
        params = layoutParams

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
            setPadding(
                padPx / 2,
                padPx / 2,
                padPx / 2,
                padPx / 2,
            )
        }

        val mainButton = ImageButton(this).apply {
            setImageResource(R.drawable.ic_play)
            setColorFilter(Color.parseColor("#FF2DD4BF"))
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(
                sizePx,
                sizePx,
            )
            contentDescription = getString(R.string.capture_tab)
        }

        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
        }

        val recordBtn = makeBubbleAction(
            iconRes = R.drawable.ic_play,
            tintHex = "#FFFF5252",
            sizePx = (40 * density).toInt(),
            description = getString(R.string.capture_start),
        ) {
            val state = ScreenCaptureService.sessionState.value
            if (state.isRecording) {
                startService(
                    Intent(
                        this,
                        ScreenCaptureService::class.java,
                    ).apply {
                        action = ScreenCaptureService.ACTION_STOP
                    },
                )
            } else {
                openAppCaptureTab()
            }
        }

        val pauseBtn = makeBubbleAction(
            iconRes = R.drawable.ic_pause,
            tintHex = "#FFFFFFFF",
            sizePx = (40 * density).toInt(),
            description = getString(R.string.capture_pause),
        ) {
            startService(
                Intent(
                    this,
                    ScreenCaptureService::class.java,
                ).apply {
                    action = ScreenCaptureService.ACTION_PAUSE_RESUME
                },
            )
        }

        val shotBtn = makeBubbleAction(
            iconRes = R.drawable.ic_playlist,
            tintHex = "#FF67E8F9",
            sizePx = (40 * density).toInt(),
            description = getString(R.string.capture_screenshot),
        ) {
            openAppCaptureTab()
        }

        val closeBtn = makeBubbleAction(
            iconRes = R.drawable.ic_close,
            tintHex = "#FFFFFFFF",
            sizePx = (40 * density).toInt(),
            description = getString(R.string.close),
        ) {
            stopSelf()
        }

        strip.addView(recordBtn)
        strip.addView(pauseBtn)
        strip.addView(shotBtn)
        strip.addView(closeBtn)

        container.addView(mainButton)
        container.addView(strip)

        var downX = 0f
        var downY = 0f
        var initialX = 0
        var initialY = 0
        var moved = false

        mainButton.setOnTouchListener { _, event ->
            val lp = params ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    initialX = lp.x
                    initialY = lp.y
                    moved = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    lp.x = (initialX + dx).toInt()
                    lp.y = (initialY + dy).toInt()
                        .coerceIn(
                            0,
                            resources.displayMetrics.heightPixels - sizePx,
                        )
                    runCatching {
                        wm.updateViewLayout(
                            container,
                            lp,
                        )
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        isExpanded = !isExpanded
                        strip.visibility = if (isExpanded) View.VISIBLE else View.GONE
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
                    runCatching {
                        wm.updateViewLayout(
                            container,
                            lp,
                        )
                    }
                    true
                }

                else -> false
            }
        }

        rootView = container
        actionStrip = strip
        runCatching {
            wm.addView(
                container,
                layoutParams,
            )
        }
    }

    private fun makeBubbleAction(
        iconRes: Int,
        tintHex: String,
        sizePx: Int,
        description: String,
        onClick: () -> Unit,
    ): ImageButton = ImageButton(this).apply {
        setImageResource(iconRes)
        setColorFilter(Color.parseColor(tintHex))
        setBackgroundColor(Color.TRANSPARENT)
        layoutParams = LinearLayout.LayoutParams(
            sizePx,
            sizePx,
        )
        contentDescription = description
        setOnClickListener { onClick() }
    }

    private fun openAppCaptureTab() {
        val intent = Intent(
            this,
            MainActivity::class.java,
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching { startActivity(intent) }
    }

    override fun onDestroy() {
        rootView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        rootView = null
        actionStrip = null
        params = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_HIDE = "dev.anilbeesetti.nextplayer.capture.BUBBLE_HIDE"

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
