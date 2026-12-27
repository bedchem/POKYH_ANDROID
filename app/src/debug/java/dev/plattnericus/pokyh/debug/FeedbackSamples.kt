package dev.plattnericus.pokyh.debug

import dev.plattnericus.pokyh.ui.theme.widthClass
import dev.plattnericus.pokyh.ui.theme.WidthClass
import dev.plattnericus.pokyh.ui.navigation.PokyhSideNav
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.state.Feedback
import dev.plattnericus.pokyh.ui.absences.SheetMessage
import dev.plattnericus.pokyh.ui.components.AboveHost
import dev.plattnericus.pokyh.ui.components.PendingSyncRow
import dev.plattnericus.pokyh.ui.components.PokyhSecondaryButton
import dev.plattnericus.pokyh.ui.mensa.RequestStatusChip
import dev.plattnericus.pokyh.ui.navigation.AppTab
import dev.plattnericus.pokyh.ui.navigation.PokyhBottomNav
import dev.plattnericus.pokyh.ui.navigation.PokyhNavItem
import dev.plattnericus.pokyh.ui.reminders.AddReminderSheet
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType

/**
 * Debug builds only: the notes that say how something went ([Feedback]) over a page with its tab bar, a
 * sheet that keeps what was typed, and the status colours as words. `--es form notes`.
 */
@Composable
internal fun FeedbackSamples() {
    var sheet by remember { mutableStateOf(false) }
    fun say(offline: Boolean = false, what: () -> Unit) {
        // Nobody is signed in here, and then nothing is said.
        Feedback.follow(locked = false, offline = offline)
        what()
    }
    val tabs = listOf(PokyhNavItem(AppTab.Home, PokyhIcons.tabHome, "Start"), PokyhNavItem(AppTab.School, PokyhIcons.tabSchool, "Schule"), PokyhNavItem(AppTab.Mensa, PokyhIcons.tabMensa, "Mensa"))
    val side = widthClass() != WidthClass.Compact
    val scope = rememberCoroutineScope()
    AboveHost {
        Row(Modifier.fillMaxSize().background(PokyhTheme.colors.bg)) {
            if (side) PokyhSideNav(tabs, AppTab.Home, onSelect = {})
            Column {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PokyhSecondaryButton(text = "done", onClick = { say { Feedback.done { it.reminderAdded } } })
                PokyhSecondaryButton(text = "failed", onClick = { say { Feedback.failed(AppError.noConnection()) { it.notDeleted } } })
                PokyhSecondaryButton(text = "info", onClick = { say { Feedback.info { it.queued } } })
                PokyhSecondaryButton(text = "offline", onClick = { say(offline = true) { Feedback.refreshed(0) } })
                PokyhSecondaryButton(text = "sheet", onClick = { sheet = true })
                // Something that fails while a sheet is open.
                PokyhSecondaryButton(text = "later", onClick = { sheet = true; scope.launch { delay(5000); say { Feedback.failed(AppError.noConnection()) { it.notSaved } } } })
                PendingSyncRow(title = "Mathe-Heft kaufen", text = "Kariert, A4", dateLabel = "Morgen, 18:00", onDelete = {})
                SheetMessage("Das hat nicht geklappt. Versuch es noch einmal.", Brand.danger)
                RequestStatusChip("done")
                Text("Entfernen", style = PokyhType.body, color = PokyhTheme.colors.dangerText)
            }
            if (!side) PokyhBottomNav(tabs, AppTab.Home, onSelect = {})
            }
        }
        if (sheet) AddReminderSheet(
            submitting = false, error = null, onDismiss = { sheet = false },
            onAdd = { _, _, _ -> sheet = false; say { Feedback.done { it.reminderAdded } } },
        )
    }
}
