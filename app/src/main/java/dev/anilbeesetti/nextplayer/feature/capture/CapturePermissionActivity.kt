package dev.anilbeesetti.nextplayer.feature.capture

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class CapturePermissionActivity : ComponentActivity() {

    private var mode: String = MODE_RECORD

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(
                this,
                ScreenCaptureService::class.java,
            ).apply {
                action = if (mode == MODE_SCREENSHOT) {
                    ScreenCaptureService.ACTION_SCREENSHOT
                } else {
                    ScreenCaptureService.ACTION_START_RECORD
                }
                putExtra(
                    ScreenCaptureService.EXTRA_RESULT_CODE,
                    result.resultCode,
                )
                putExtra(
                    ScreenCaptureService.EXTRA_RESULT_DATA,
                    result.data,
                )
            }
            runCatching {
                ContextCompat.startForegroundService(
                    this,
                    serviceIntent,
                )
            }
        }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private val audioPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        launchMediaProjectionPrompt()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = intent?.getStringExtra(EXTRA_MODE) ?: MODE_RECORD
        if (mode == MODE_RECORD) {
            val settings = CaptureSettingsStore.load(this)
            val needsMic = settings.audioSource == CaptureAudioSource.MIC ||
                settings.audioSource == CaptureAudioSource.BOTH
            if (needsMic &&
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                return
            }
        }
        launchMediaProjectionPrompt()
    }

    private fun launchMediaProjectionPrompt() {
        val pm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(pm.createScreenCaptureIntent())
    }

    companion object {
        const val EXTRA_MODE = "capture_mode"
        const val MODE_RECORD = "record"
        const val MODE_SCREENSHOT = "screenshot"

        fun start(
            context: Context,
            mode: String,
        ) {
            val intent = Intent(
                context,
                CapturePermissionActivity::class.java,
            ).apply {
                putExtra(
                    EXTRA_MODE,
                    mode,
                )
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                )
            }
            runCatching { context.startActivity(intent) }
        }
    }
}
