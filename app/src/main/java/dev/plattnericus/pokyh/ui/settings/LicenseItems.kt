package dev.plattnericus.pokyh.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.licenses.LicensedWork
import dev.plattnericus.pokyh.core.licenses.Licenses
import dev.plattnericus.pokyh.ui.components.SettingsLinkItem
import dev.plattnericus.pokyh.ui.profile.PokyhDialog
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType

/** "Lizenzen": the works of others in the app, each with whose it is; a tap shows its licence. */
@Composable
internal fun LicenseItems() {
    val t = strings().account
    var shown by remember { mutableStateOf<LicensedWork?>(null) }
    LicenseGroup(t.licensesFonts, Licenses.art) { shown = it }
    LicenseGroup(t.licensesLibraries, Licenses.libraries) { shown = it }
    shown?.let { work ->
        val context = LocalContext.current
        val text = remember(work) { runCatching { Licenses.text(context, work) }.getOrDefault("") }
        PokyhDialog(
            title = work.name,
            body = work.by + "\n" + work.license.title + "\n\n" + text,
            onDismiss = { shown = null },
            confirmLabel = strings().common.ok,
            onConfirm = { shown = null },
            dismissLabel = null,
        )
    }
}

@Composable
private fun LicenseGroup(title: String, works: List<LicensedWork>, onOpen: (LicensedWork) -> Unit) {
    Text(
        title,
        style = PokyhType.footnote,
        color = PokyhTheme.colors.textSecondary,
        modifier = Modifier.padding(start = PokyhSpacing.card, end = PokyhSpacing.card, top = 18.dp, bottom = 4.dp).semantics { heading() },
    )
    works.forEach { work -> SettingsLinkItem(title = work.name, hint = work.by + " · " + work.license.title, onClick = { onOpen(work) }) }
}
