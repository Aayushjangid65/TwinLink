package com.twinlink.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twinlink.app.data.model.AppThemeMode
import com.twinlink.app.ui.TwinLinkNavHost
import com.twinlink.app.ui.theme.TwinLinkTheme

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as TwinLinkApp).container
        setContent {
            val themeMode by container.userPreferencesRepository.appThemeModeFlow
                .collectAsStateWithLifecycle(initialValue = AppThemeMode.SYSTEM)
            val isDark = when (themeMode) {
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            TwinLinkTheme(darkTheme = isDark) {
                TwinLinkNavHost(container = container)
            }
        }
    }
}
