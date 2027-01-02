package dev.anilbeesetti.nextplayer

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dev.anilbeesetti.nextplayer.core.common.Logger
import dev.anilbeesetti.nextplayer.core.common.di.DiQualifiers
import dev.anilbeesetti.nextplayer.core.data.repository.NetworkConnectionRepository
import dev.anilbeesetti.nextplayer.core.media.network.keys.SshKeyStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.android.ext.koin.androidContext
import org.koin.core.annotation.KoinApplication
import org.koin.core.qualifier.named
import org.koin.plugin.module.dsl.startKoin

@KoinApplication(modules = [AppModule::class])
class NextPlayerApplication :
    Application(),
    SingletonImageLoader.Factory {

    private val imageLoader: ImageLoader by inject()

    private val networkConnectionRepository: NetworkConnectionRepository by inject()

    private val sshKeyStore: SshKeyStore by inject()

    private val applicationScope: CoroutineScope by inject(
        qualifier = named(DiQualifiers.APPLICATION_SCOPE),
    )

    override fun onCreate() {
        super.onCreate()
        runCatching { ensureDefaultArabicLocale() }
        startKoin<NextPlayerApplication> {
            allowOverride(override = false)
            androidContext(androidContext = this@NextPlayerApplication)
        }
        applicationScope.launch {
            runCatching {
                initializeSshKeyStore(
                    repository = networkConnectionRepository,
                    sshKeyStore = sshKeyStore,
                )
            }.onFailure { error ->
                Logger.logError(
                    tag = TAG,
                    message = "Couldn't reconcile SSH keys: ${error.message}",
                )
            }
        }
        applicationScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                dev.anilbeesetti.nextplayer.feature.social.YtDlpHelper
                    .ensureInitialized(this@NextPlayerApplication)
            }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = imageLoader

    private fun ensureDefaultArabicLocale() {
        val prefs = getSharedPreferences(
            LOCALE_PREFS_NAME,
            MODE_PRIVATE,
        )
        if (!prefs.getBoolean(
                KEY_LOCALE_INITIALIZED,
                false,
            )
        ) {
            if (AppCompatDelegate.getApplicationLocales().isEmpty) {
                AppCompatDelegate.setApplicationLocales(
                    LocaleListCompat.forLanguageTags("ar"),
                )
            }
            prefs.edit()
                .putBoolean(
                    KEY_LOCALE_INITIALIZED,
                    true,
                )
                .apply()
        }
    }

    private companion object {
        const val TAG = "NextPlayerApplication"
        const val LOCALE_PREFS_NAME = "moshaghel_prefs"
        const val KEY_LOCALE_INITIALIZED = "locale_initialized"
    }
}
