package dev.anilbeesetti.nextplayer.core.common

import android.content.Context
import org.json.JSONObject

data class SkipIntroOutroConfig(
    val introSeconds: Int = 0,
    val outroSeconds: Int = 0,
    val autoSkip: Boolean = false,
) {
    fun clamped(): SkipIntroOutroConfig = copy(
        introSeconds = introSeconds.coerceIn(0, 300),
        outroSeconds = outroSeconds.coerceIn(0, 300),
    )

    val isEnabled: Boolean
        get() = introSeconds > 0 || outroSeconds > 0
}

/**
 * Per-folder/series Skip Intro & Skip Outro configuration store.
 */
object SkipIntroOutroStore {
    private const val PREFS_NAME = "moshaghel_skip_intro_outro"

    fun shouldShowSkipIntro(
        positionMs: Long,
        config: SkipIntroOutroConfig,
    ): Boolean {
        if (config.introSeconds <= 0) return false
        return positionMs in 0L until (config.introSeconds * 1000L)
    }

    fun shouldShowSkipOutro(
        positionMs: Long,
        durationMs: Long,
        config: SkipIntroOutroConfig,
    ): Boolean {
        if (config.outroSeconds <= 0 || durationMs <= 0L) return false
        val threshold = (durationMs - config.outroSeconds * 1000L).coerceAtLeast(0L)
        return positionMs in threshold until durationMs
    }

    fun loadForFolder(
        context: Context,
        folderPath: String?,
    ): SkipIntroOutroConfig {
        val key = folderPath?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return SkipIntroOutroConfig()
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(key, null) ?: return SkipIntroOutroConfig()
        return runCatching {
            val obj = JSONObject(raw)
            SkipIntroOutroConfig(
                introSeconds = obj.optInt("intro", 0),
                outroSeconds = obj.optInt("outro", 0),
                autoSkip = obj.optBoolean("auto", false),
            ).clamped()
        }.getOrDefault(SkipIntroOutroConfig())
    }

    fun saveForFolder(
        context: Context,
        folderPath: String?,
        config: SkipIntroOutroConfig,
    ) {
        val key = folderPath?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return
        val c = config.clamped()
        val json = JSONObject().apply {
            put("intro", c.introSeconds)
            put("outro", c.outroSeconds)
            put("auto", c.autoSkip)
        }.toString()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key, json)
            .apply()
    }
}
