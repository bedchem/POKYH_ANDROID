package dev.plattnericus.pokyh.debug

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.plattnericus.pokyh.core.consent.ConsentPurpose
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.LocalStrings
import dev.plattnericus.pokyh.core.i18n.stringsFor
import dev.plattnericus.pokyh.ui.privacy.ConsentSheet
import dev.plattnericus.pokyh.ui.theme.PokyhAppTheme
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhThemeMode

/**
 * Debug builds only: the question after the sign-in as others get it, whose answers go nowhere.
 * First an account that is asked when the privacy notice changed, then a new one. Started with
 * `adb shell am start -n dev.plattnericus.project.debug/dev.plattnericus.pokyh.debug.ConsentSampleActivity`
 */
@AndroidEntryPoint
class ConsentSampleActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val samples = listOf(
            listOf(ConsentPurpose.Background) to true,
            listOf(ConsentPurpose.Background, ConsentPurpose.Statistics) to false,
        )
        setContent {
            val lang by I18n.lang.collectAsStateWithLifecycle()
            var at by remember { mutableIntStateOf(0) }
            PokyhAppTheme(PokyhThemeMode.System) {
                CompositionLocalProvider(LocalStrings provides stringsFor(lang)) {
                    Box(Modifier.fillMaxSize().background(PokyhTheme.colors.bg))
                    samples.getOrNull(at)?.let { (purposes, changed) ->
                        key(at) {
                            ConsentSheet(
                                purposes, policyChanged = changed, failed = false, saving = false,
                                onAnswer = { if (at == samples.lastIndex) finish() else at++ }, onDismiss = ::finish,
                            )
                        }
                    }
                }
            }
        }
    }
}
