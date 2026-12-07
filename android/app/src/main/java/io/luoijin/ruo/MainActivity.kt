package io.luoijin.ruo

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.os.LocaleList
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.luoijin.ruo.core.ui.theme.RuoTheme
import io.luoijin.ruo.data.SessionPreferences
import io.luoijin.ruo.data.ThemeMode
import io.luoijin.ruo.ui.RuoAppViewModelFactory
import io.luoijin.ruo.ui.RuoNavigation
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var sessionPreferences: SessionPreferences

    @Inject
    lateinit var viewModelFactory: RuoAppViewModelFactory

    private var appliedUiLang: String = "en"

    override fun attachBaseContext(newBase: Context) {
        val uiLang = SessionPreferences.readStoredUiLang(newBase)
        appliedUiLang = uiLang
        val locale = Locale.forLanguageTag(uiLang)
        val config = Configuration(newBase.resources.configuration).apply {
            setLocales(LocaleList(locale))
        }
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialTheme = sessionPreferences.themeMode.value
        val initialDark = when (initialTheme) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.AUTOMATIC -> (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        applySystemBars(initialDark)

        setContent {
            val themeMode by sessionPreferences.themeMode.collectAsStateWithLifecycle()
            val uiLang by sessionPreferences.uiLang.collectAsStateWithLifecycle()
            val hasSession by sessionPreferences.hasSession.collectAsStateWithLifecycle()

            LaunchedEffect(uiLang) {
                if (uiLang.code != appliedUiLang) {
                    recreate()
                }
            }
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (themeMode) {
                ThemeMode.AUTOMATIC -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            LaunchedEffect(darkTheme) {
                applySystemBars(darkTheme)
            }

            RuoTheme(darkTheme = darkTheme) {
                RuoNavigation(
                    hasSession = hasSession,
                    viewModelFactory = viewModelFactory,
                )
            }
        }
    }

    private fun applySystemBars(darkTheme: Boolean) {
        val style = if (darkTheme) {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}
