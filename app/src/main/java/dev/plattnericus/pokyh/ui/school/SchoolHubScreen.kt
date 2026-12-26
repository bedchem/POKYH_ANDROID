@file:OptIn(ExperimentalMaterial3Api::class)

package dev.plattnericus.pokyh.ui.school

import dev.plattnericus.pokyh.ui.theme.isShortWindow
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import dev.plattnericus.pokyh.ui.theme.PokyhPage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.ui.components.PokyhFeatureTile
import dev.plattnericus.pokyh.ui.components.PokyhTabHeader
import dev.plattnericus.pokyh.ui.components.headerScroll
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.profile.rememberUnreadMessageCount
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.fadeIn
import dev.plattnericus.pokyh.ui.theme.wideContent

/** One place of the school, and how much is waiting there: unread, open, to come. */
private class HubItem(val title: String, val glyph: ImageVector, val route: String, val count: Int = 0)

/**
 * The school hub, as on iOS: what has no tab of its own as coloured tiles, in the web's order. The
 * tones follow each other by position, so they stay learnable by colour.
 *
 * Together the tiles take three quarters of the page, but none is ever taller than wide.
 */
@Composable
fun SchoolHubScreen(
    onNavigate: (String) -> Unit,
    viewModel: SchoolHubViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val waiting by viewModel.waiting.collectAsStateWithLifecycle()
    val parentDays by viewModel.parentDays.collectAsStateWithLifecycle()
    val unread = rememberUnreadMessageCount()
    LaunchedEffect(Unit) { viewModel.onShown() }
    SchoolHub(state, waiting, unread, parentDays.days.size, onNavigate)
}

@Composable
internal fun SchoolHub(
    state: SchoolHubViewModel.UiState,
    waiting: dev.plattnericus.pokyh.core.bell.BellStore.Waiting,
    unread: Int,
    parentDays: Int,
    onNavigate: (String) -> Unit,
) {

    val dark = PokyhTheme.colors.isDark
    val s = strings()
    val t = s.school
    val items = buildList {
        // The WebUntis pages only for an account with WebUntis.
        if (state.hasUntis) {
            add(HubItem(s.nav.messages, PokyhIcons.tileMessages, PokyhDestinations.MESSAGES, unread))
            add(HubItem(t.absences, PokyhIcons.tileAbsences, PokyhDestinations.ABSENCES))
        }
        add(HubItem(t.todos, PokyhIcons.tileTodos, PokyhDestinations.TODOS, waiting.todos))
        // Parent accounts see the class but not its reminders.
        if (!state.isParent) add(HubItem(t.reminders, PokyhIcons.tileReminders, PokyhDestinations.REMINDERS, waiting.reminders))
        if (state.hasUntis) {
            // The register keeps no class register entries; it has its notebook and documents instead.
            if (state.isRegister) {
                add(HubItem(s.register.notebook, PokyhIcons.tileNotebook, PokyhDestinations.REGISTER_NOTEBOOK))
                add(HubItem(s.register.documents, PokyhIcons.tileDocuments, PokyhDestinations.REGISTER_DOCUMENTS))
            } else {
                add(HubItem(t.classreg, PokyhIcons.tileClassRegister, PokyhDestinations.CLASSREG_EVENTS))
            }
            add(HubItem(t.klasse, PokyhIcons.tileClass, PokyhDestinations.CLASSROOM))
            // Only while the school has one coming up.
            if (parentDays > 0) add(HubItem(s.parentDays.title, PokyhIcons.tileParentDays, PokyhDestinations.PARENT_DAYS, parentDays))
        }
    }

    val scroll = rememberScrollState()
    PokyhPage(
        modifier = Modifier.wideContent(),
        topBar = { PokyhTabHeader(title = s.nav.school, onNavigate = onNavigate, scrolled = headerScroll(scroll)) },
    ) { innerPadding ->
        // Two beside each other on whatever stands upright, three on whatever lies on its side: six fill
        // both. Four go in two pairs, or in one row where there is no height for a second.
        val window = LocalConfiguration.current
        val columns = when {
            window.screenWidthDp < 600 || window.screenWidthDp <= window.screenHeightDp -> 2
            items.size == 4 -> if (isShortWindow()) 4 else 2
            else -> 3
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(innerPadding)) {
            val rows = (items.size + columns - 1) / columns
            val width = (maxWidth - PokyhSpacing.screenH * 2 - PokyhSpacing.md * (columns - 1)) / columns
            val height = ((maxHeight * 0.75f - PokyhSpacing.md * (rows - 1)) / rows).coerceAtMost(width).coerceAtLeast(TILE)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(start = PokyhSpacing.screenH, end = PokyhSpacing.screenH, top = PokyhSpacing.sm, bottom = PokyhSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(PokyhSpacing.md),
            ) {
                items.chunked(columns).forEachIndexed { row, tiles ->
                    Row(Modifier.fillMaxWidth().fadeIn(20 + 40 * row), horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.md)) {
                        tiles.forEachIndexed { column, item ->
                            PokyhFeatureTile(
                                title = item.title,
                                tone = PokyhDecorative.cycle(row * columns + column, dark),
                                glyph = item.glyph,
                                onClick = { onNavigate(item.route) },
                                height = height,
                                large = true,
                                count = item.count,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        // The parent-teacher days take the row when they have no neighbour, as on the website.
                        val takesRow = columns == 2 && tiles.last().route == PokyhDestinations.PARENT_DAYS
                        if (!takesRow) repeat(columns - tiles.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** The height of iOS' tiles: none is lower. */
private val TILE = 132.dp
