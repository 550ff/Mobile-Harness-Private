package com.jarves.mh

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarves.mh.ui.AppStrings
import com.jarves.mh.ui.ForgeAppShell
import com.jarves.mh.ui.ForgeStartupScreen
import com.jarves.mh.ui.LocaleHelper
import com.jarves.mh.ui.MainViewModel
import com.jarves.mh.ui.theme.PocketTheme
import com.jarves.mh.update.AppUpdateScheduler
import com.jarves.mh.update.EXTRA_FORCE_APP_UPDATE_CHECK

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppStrings.context(newBase))
    }

    private val mainViewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppUpdateScheduler.cancel(this)
        enableEdgeToEdge()
        if (intent.getBooleanExtra(EXTRA_FORCE_APP_UPDATE_CHECK, false)) {
            mainViewModel.checkForAppUpdate(force = true)
        }
        setContent {
            val vm = mainViewModel
            val state by vm.state.collectAsStateWithLifecycle()
            var forgeReady by rememberSaveable { mutableStateOf(false) }

            val context = LocalContext.current
            val localizedContext = remember(state.languageCode, context) {
                LocaleHelper.applyLanguage(context, state.languageCode)
            }
            val layoutDirection = if (localizedContext.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration,
                LocalLayoutDirection provides layoutDirection,
                LocalActivityResultRegistryOwner provides this,
            ) {
                PocketTheme(themeMode = state.themeMode) {
                    AnimatedContent(
                        targetState = forgeReady,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "forge-root",
                    ) { ready ->
                        if (ready) {
                            ForgeAppShell(vm)
                        } else {
                            ForgeStartupScreen(
                                viewModel = vm,
                                onReady = { forgeReady = true },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_FORCE_APP_UPDATE_CHECK, false)) {
            mainViewModel.checkForAppUpdate(force = true)
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            mainViewModel.releaseMemoryCaches()
        }
    }
}
