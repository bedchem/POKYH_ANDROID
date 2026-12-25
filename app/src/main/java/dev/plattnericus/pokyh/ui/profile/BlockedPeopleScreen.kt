package dev.plattnericus.pokyh.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.state.AppState.BlockedPerson
import dev.plattnericus.pokyh.ui.components.EmptyStateView
import dev.plattnericus.pokyh.ui.components.PokyhTopBar
import dev.plattnericus.pokyh.ui.components.SettingsCard
import dev.plattnericus.pokyh.ui.components.SettingsItem
import dev.plattnericus.pokyh.ui.components.TopBarNav
import dev.plattnericus.pokyh.ui.components.WebButton
import dev.plattnericus.pokyh.ui.components.WebButtonVariant
import dev.plattnericus.pokyh.ui.theme.PokyhPage
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.fadeIn
import dev.plattnericus.pokyh.ui.theme.readableContent

/** "Blockierte Personen": whose comments and reminders the account doesn't see, each to let in again. */
@Composable
fun BlockedPeopleScreen(onNavigateBack: () -> Unit, viewModel: ProfileViewModel = hiltViewModel()) {
    val appState = viewModel.appState
    // Nothing until it is read, so "nobody" doesn't flash up first.
    val people by appState.blockedList.collectAsStateWithLifecycle(null)
    LaunchedEffect(Unit) { appState.findBlockedNames() }
    PokyhPage(
        topBar = { PokyhTopBar(title = strings().common.blockedPeople, nav = TopBarNav.Back(onNavigateBack)) },
    ) { inner ->
        people?.let { BlockedPeopleList(it, onUnblock = { p -> appState.unblock(p.id) }, onUnblockAll = appState::unblockEveryone, Modifier.padding(inner)) }
    }
}

@Composable
internal fun BlockedPeopleList(people: List<BlockedPerson>, onUnblock: (BlockedPerson) -> Unit, onUnblockAll: () -> Unit, modifier: Modifier = Modifier) {
    val c = strings().common
    if (people.isEmpty()) {
        EmptyStateView(title = c.blockedNobody, subtitle = c.blockedNobodyText, modifier = modifier)
        return
    }
    Column(
        modifier.fillMaxSize().readableContent().verticalScroll(rememberScrollState())
            .padding(start = PokyhSpacing.screenH, end = PokyhSpacing.screenH, top = PokyhSpacing.sm, bottom = PokyhSpacing.xxxl),
        verticalArrangement = Arrangement.spacedBy(PokyhSpacing.lg),
    ) {
        Text(c.blockedLead, style = PokyhType.callout, color = PokyhTheme.colors.textSecondary)
        SettingsCard(Modifier.fadeIn(20)) {
            people.forEach { person ->
                key(person.id) {
                    SettingsItem(title = person.name ?: c.unknownPerson, inline = true) {
                        WebButton(c.unblock, onClick = { onUnblock(person) }, variant = WebButtonVariant.Quiet)
                    }
                }
            }
        }
        if (people.size > 1) WebButton(c.unblockAll, onClick = onUnblockAll, variant = WebButtonVariant.Quiet)
    }
}
