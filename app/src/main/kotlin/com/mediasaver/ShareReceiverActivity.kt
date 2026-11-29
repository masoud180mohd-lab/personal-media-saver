package com.mediasaver

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.mediasaver.core.common.UrlValidator
import com.mediasaver.core.domain.usecase.GetSettingsUseCase
import com.mediasaver.core.model.ThemeMode
import com.mediasaver.core.ui.R as UiR
import com.mediasaver.core.ui.theme.MediaSaverTheme
import com.mediasaver.feature.home.ShareQuickSheet
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import javax.inject.Inject

/**
 * Translucent share-sheet activity that extracts shared URLs and presents [ShareQuickSheet]
 * directly over the calling app without forcing a full-screen navigation jump.
 */
@AndroidEntryPoint
class ShareReceiverActivity : ComponentActivity() {

    @Inject
    lateinit var getSettingsUseCase: GetSettingsUseCase

    private val sharedUrlState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialUrl = extractUrlFromIntent(intent)
        if (initialUrl.isNullOrBlank()) {
            finish()
            return
        }
        sharedUrlState.value = initialUrl

        setContent {
            val settings by getSettingsUseCase().collectAsState(initial = null)
            val isDark = when (settings?.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                else -> true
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
                    LocalizedQuickContext(baseContext, localeContext.resources)
                } else {
                    baseContext
                }
            }
            val localizedConfig = remember(localizedContext, languageCode) {
                localizedContext.resources.configuration
            }
            val activeUrl = sharedUrlState.value ?: return@setContent

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedConfig
            ) {
                MediaSaverTheme(
                    darkTheme = isDark,
                    dynamicColor = false
                ) {
                    ShareQuickSheet(
                        sharedUrl = activeUrl,
                        onDismiss = { finish() },
                        onOpenInApp = { targetUrl ->
                            val mainIntent = Intent(this, MainActivity::class.java).apply {
                                putExtra("SHARED_URL", targetUrl)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            }
                            startActivity(mainIntent)
                            finish()
                        },
                        onDownloadQueued = {
                            Toast.makeText(
                                localizedContext,
                                localizedContext.getString(UiR.string.quick_share_queued_toast),
                                Toast.LENGTH_SHORT
                            ).show()
                            finish()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val url = extractUrlFromIntent(intent)
        if (!url.isNullOrBlank()) {
            sharedUrlState.value = url
        }
    }

    private fun extractUrlFromIntent(intent: Intent?): String? {
        intent ?: return null
        val rawTexts = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.getStringExtra(Intent.EXTRA_TEXT))
            Intent.ACTION_SEND_MULTIPLE -> intent.getStringArrayListExtra(Intent.EXTRA_TEXT).orEmpty()
            else -> emptyList()
        }
        for (text in rawTexts) {
            UrlValidator.extractSupportedUrl(text)?.normalizedUrl?.let { return it }
            val rawHttp = RAW_HTTP_REGEX.find(text)?.value
                ?.trimEnd('.', ',', ';', ':', '!', '?', ')', '»', '”', '’', '"', '\'')
            if (rawHttp != null) {
                UrlValidator.validate(rawHttp).getOrNull()?.normalizedUrl?.let { return it }
            }
        }
        return null
    }

    private class LocalizedQuickContext(
        base: Context,
        private val localizedResources: Resources
    ) : ContextWrapper(base) {
        override fun getResources(): Resources = localizedResources
    }

    companion object {
        private val RAW_HTTP_REGEX = Regex("(?i)https?://[^\\s<>\"'\\]\\[{}]+")
    }
}
