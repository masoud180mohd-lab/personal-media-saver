package com.mediasaver

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.mediasaver.core.domain.usecase.EnqueueDownloadUseCase
import com.mediasaver.core.domain.usecase.GetActiveDownloadsUseCase
import com.mediasaver.core.domain.usecase.GetDownloadHistoryUseCase
import com.mediasaver.core.domain.usecase.GetSettingsUseCase
import com.mediasaver.core.model.ThemeMode
import com.mediasaver.core.ui.R as UiR
import com.mediasaver.core.ui.theme.MediaSaverTheme
import com.mediasaver.feature.history.player.InAppPlaybackController
import com.mediasaver.security.PlatformAppLockAuthenticator
import com.mediasaver.ui.AppLockOverlay
import com.mediasaver.ui.MediaSaverApp
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Single activity entry point hosting Compose navigation, PiP mode, and incoming Share Sheet intents.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var getSettingsUseCase: GetSettingsUseCase

    @Inject
    lateinit var getActiveDownloadsUseCase: GetActiveDownloadsUseCase

    @Inject
    lateinit var getDownloadHistoryUseCase: GetDownloadHistoryUseCase

    @Inject
    lateinit var enqueueDownloadUseCase: EnqueueDownloadUseCase

    @Inject
    lateinit var playbackController: InAppPlaybackController

    private val sharedUrlState = mutableStateOf<String?>(null)
    private val isInPipModeState = mutableStateOf(false)
    private val isVaultVisibleState = mutableStateOf(false)
    private val isAppUnlockedState = mutableStateOf(false)
    private val hasCheckedInitialLockState = mutableStateOf(false)
    private val hasAutoPromptedLockState = mutableStateOf(false)
    private val lockErrorMessageState = mutableStateOf<String?>(null)
    private var isAuthPromptActive = false
    private var pendingLegacyAuthCallback: ((Boolean, String?) -> Unit)? = null
    private val legacyCredentialLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            isAuthPromptActive = false
            val callback = pendingLegacyAuthCallback
            pendingLegacyAuthCallback = null
            callback?.invoke(result.resultCode == RESULT_OK, null)
        }
    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        sharedUrlState.value = extractSharedUrl(intent)

        setContent {
            val settings by getSettingsUseCase().collectAsState(initial = null)
            val appLockEnabled = settings?.appLockEnabled == true

            val systemDark = isSystemInDarkTheme()
            val (isDark, isAmoled) = when (settings?.themeMode) {
                ThemeMode.LIGHT -> false to false
                ThemeMode.DARK -> true to false
                ThemeMode.AMOLED -> true to true
                ThemeMode.SYSTEM -> systemDark to false
                null -> true to false // Dark-first default before DataStore emits
            }
            val languageCode = settings?.languageCode.orEmpty()
            val baseContext = LocalContext.current
            val localizedContext = remember(baseContext, languageCode) {
                if (languageCode == "en" || languageCode == "sw") {
                    val locale = Locale.forLanguageTag(languageCode)
                    val config = Configuration(baseContext.resources.configuration).apply {
                        setLocale(locale)
                    }
                    val localeContext = baseContext.createConfigurationContext(config)
                    LocalizedActivityContext(baseContext, localeContext.resources)
                } else {
                    baseContext
                }
            }
            val localizedConfig = remember(localizedContext, languageCode) {
                localizedContext.resources.configuration
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedConfig
            ) {
                LaunchedEffect(settings, isAppUnlockedState.value, isInPipModeState.value) {
                    val currentSettings = settings ?: return@LaunchedEffect
                    if (!hasCheckedInitialLockState.value) {
                        hasCheckedInitialLockState.value = true
                        isAppUnlockedState.value = !currentSettings.appLockEnabled
                    }
                    if (!currentSettings.appLockEnabled) {
                        isAppUnlockedState.value = true
                        lockErrorMessageState.value = null
                        hasAutoPromptedLockState.value = false
                    } else if (!isAppUnlockedState.value &&
                        !isInPipModeState.value &&
                        !hasAutoPromptedLockState.value
                    ) {
                        hasAutoPromptedLockState.value = true
                        promptForAppUnlock(localizedContext)
                    }
                }

                DisposableEffect(appLockEnabled, isVaultVisibleState.value) {
                    if (appLockEnabled || isVaultVisibleState.value) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                    onDispose {}
                }

                MediaSaverTheme(
                    darkTheme = isDark,
                    amoledBlack = isAmoled,
                    dynamicColor = false
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        when {
                            settings == null -> {
                                // Keep screen blank until DataStore emits so locked content never flashes.
                            }
                            appLockEnabled && !isAppUnlockedState.value && !isInPipModeState.value -> {
                                AppLockOverlay(
                                    errorMessage = lockErrorMessageState.value,
                                    onUnlock = { promptForAppUnlock(localizedContext) }
                                )
                            }
                            else -> {
                                MediaSaverApp(
                                    sharedUrl = sharedUrlState.value,
                                    onSharedUrlConsumed = { sharedUrlState.value = null },
                                    getActiveDownloadsUseCase = getActiveDownloadsUseCase,
                                    getDownloadHistoryUseCase = getDownloadHistoryUseCase,
                                    enqueueDownloadUseCase = enqueueDownloadUseCase,
                                    playbackController = playbackController,
                                    isInPipMode = isInPipModeState.value,
                                    onEnterPip = ::enterVideoPip,
                                    onRequestBiometricAuth = { title, subtitle, callback ->
                                        requestAuthentication(localizedContext, title, subtitle, callback)
                                    },
                                    onVaultVisibleChanged = { visible ->
                                        isVaultVisibleState.value = visible
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState.value = isInPictureInPictureMode
    }

    private fun enterVideoPip(aspectRatio: Float) {
        val safeRatio = aspectRatio.coerceIn(0.42f, 2.39f)
        val width = (safeRatio * 1000f).roundToInt().coerceAtLeast(1)
        val height = 1000
        runCatching {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(width, height))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    private class LocalizedActivityContext(
        base: Context,
        private val localizedResources: Resources
    ) : ContextWrapper(base) {
        override fun getResources(): Resources = localizedResources
    }

    override fun onStop() {
        super.onStop()
        if (!isInPictureInPictureMode &&
            hasCheckedInitialLockState.value &&
            pendingLegacyAuthCallback == null
        ) {
            isAppUnlockedState.value = false
            hasAutoPromptedLockState.value = false
        }
        if (::playbackController.isInitialized &&
            playbackController.state.value.isVideo &&
            !isInPictureInPictureMode
        ) {
            playbackController.pause()
        }
    }

    private fun promptForAppUnlock(localizedContext: Context) {
        if (isAuthPromptActive) return
        if (!PlatformAppLockAuthenticator.canAuthenticate(this)) {
            lockErrorMessageState.value = localizedContext.getString(UiR.string.app_lock_no_credential)
            return
        }
        lockErrorMessageState.value = null
        requestAuthentication(
            localizedContext = localizedContext,
            title = localizedContext.getString(UiR.string.app_lock_prompt_title),
            subtitle = localizedContext.getString(UiR.string.app_lock_overlay_subtitle)
        ) { verified, errMsg ->
            if (verified) {
                isAppUnlockedState.value = true
                lockErrorMessageState.value = null
            } else {
                lockErrorMessageState.value = errMsg
            }
        }
    }

    private fun requestAuthentication(
        localizedContext: Context,
        title: String,
        subtitle: String,
        callback: (Boolean, String?) -> Unit
    ) {
        if (isAuthPromptActive) {
            callback(false, null)
            return
        }
        if (!PlatformAppLockAuthenticator.canAuthenticate(this)) {
            callback(false, localizedContext.getString(UiR.string.app_lock_no_credential))
            return
        }
        isAuthPromptActive = true
        PlatformAppLockAuthenticator.authenticate(
            activity = this,
            title = title,
            subtitle = subtitle,
            negativeButtonText = localizedContext.getString(UiR.string.common_cancel),
            onLaunchLegacyCredential = { intent ->
                pendingLegacyAuthCallback = callback
                legacyCredentialLauncher.launch(intent)
            },
            onSuccess = {
                isAuthPromptActive = false
                callback(true, null)
            },
            onError = { message ->
                isAuthPromptActive = false
                callback(false, message)
            }
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newSharedUrl = extractSharedUrl(intent)
        if (!newSharedUrl.isNullOrBlank()) {
            sharedUrlState.value = newSharedUrl
        }
    }

    private fun extractSharedUrl(intent: Intent?): String? {
        return intent?.getStringExtra("SHARED_URL")
    }
}
