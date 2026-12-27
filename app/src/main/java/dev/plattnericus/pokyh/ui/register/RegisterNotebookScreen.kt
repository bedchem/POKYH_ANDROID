package dev.plattnericus.pokyh.ui.register

import dev.plattnericus.pokyh.core.util.dateFormat
import dev.plattnericus.pokyh.ui.components.PokyhPullRefresh
import dev.plattnericus.pokyh.ui.theme.PokyhPage
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.data.model.NotebookItem
import dev.plattnericus.pokyh.ui.components.EmptyStateView
import dev.plattnericus.pokyh.ui.components.ErrorStateView
import dev.plattnericus.pokyh.ui.components.ListSkeleton
import dev.plattnericus.pokyh.ui.components.PokyhCard
import dev.plattnericus.pokyh.ui.components.PokyhPrimaryButton
import dev.plattnericus.pokyh.ui.components.PokyhSegmentedControl
import dev.plattnericus.pokyh.ui.components.PokyhTextButton
import dev.plattnericus.pokyh.ui.components.PokyhTextField
import dev.plattnericus.pokyh.ui.components.PokyhTopBar
import dev.plattnericus.pokyh.ui.components.TopBarNav
import dev.plattnericus.pokyh.ui.components.openOrShareFile
import dev.plattnericus.pokyh.ui.messages.AttachmentViewer
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import java.time.LocalDate
import java.time.ZoneId

/**
 * The register's notebook ("Merkheft"), as the website's /notebook: coming and past days, each
 * entry with its kind and subject; what the register lets one tick is ticked here, one's own
 * reminders added (a day of the next two weeks) and deleted; a teacher's files open in the viewer.
 */
@Composable
fun RegisterNotebookScreen(onNavigateBack: () -> Unit, viewModel: RegisterPlacesViewModel = hiltViewModel()) {
    val st by viewModel.notebook.collectAsStateWithLifecycle()
    val viewing by viewModel.viewing.collectAsStateWithLifecycle()
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val t = strings().register
    val context = LocalContext.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(Unit) { viewModel.loadNotebook(true) }

    val today = remember { LocalDate.now(ZoneId.of("Europe/Rome")) }
    var day by remember { mutableStateOf(today.plusDays(1)) }
    var text by remember { mutableStateOf("") }
    val locale = java.util.Locale.forLanguageTag(strings().lang.name.lowercase())
    fun dayLabel(d: LocalDate): String = when (d) {
        today -> t.today
        today.plusDays(1) -> t.tomorrow
        else -> d.format(dateFormat("EEEE, d. MMMM", locale)).replaceFirstChar { it.uppercase() }
    }

    PokyhPage(
        topBar = { PokyhTopBar(title = t.notebook, eyebrow = t.docSubtitle, nav = TopBarNav.Back(onNavigateBack)) },
    ) { inner ->
        val refreshing by viewModel.pull.refreshing.collectAsStateWithLifecycle()
        PokyhPullRefresh(refreshing, viewModel.pull::down, Modifier.padding(inner)) { Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = PokyhSpacing.screenH).padding(bottom = PokyhSpacing.xxxl),
            verticalArrangement = Arrangement.spacedBy(PokyhSpacing.md),
        ) {
            PokyhSegmentedControl(
                options = listOf(true, false),
                selected = st.future,
                onSelect = { viewModel.loadNotebook(it) },
                label = { if (it) t.upcoming else t.past },
                modifier = Modifier.fillMaxWidth(),
            )

            documents.openFailed?.let { Text(it, style = PokyhType.footnote, color = PokyhTheme.colors.dangerText) }
            if (st.future) {
                PokyhCard {
                    Text(t.addTitle, style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = PokyhTheme.colors.textPrimary)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = PokyhSpacing.sm), horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.xs)) {
                        (1L..14L).map { today.plusDays(it) }.forEach { d ->
                            val on = d == day
                            Text(
                                if (d == today.plusDays(1)) t.tomorrow else d.format(dateFormat("EE d.M.", locale)),
                                style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold),
                                color = if (on) Brand.onAccent else PokyhTheme.colors.textPrimary,
                                modifier = Modifier
                                    .background(if (on) Brand.accent else PokyhTheme.colors.nested, PokyhShapes.pill)
                                    .clickable { day = d }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                    PokyhTextField(value = text, onValueChange = { text = it }, placeholder = t.addPlaceholder)
                    st.addError?.let { Text(it, style = PokyhType.footnote, color = PokyhTheme.colors.dangerText) }
                    PokyhPrimaryButton(
                        text = t.add,
                        loading = st.adding,
                        enabled = !st.adding,
                        // Done typing: the keyboard goes, so the new reminder can be seen.
                        onClick = { focus.clearFocus(); viewModel.add(day.toString(), text) { text = "" } },
                        modifier = Modifier.padding(top = PokyhSpacing.sm),
                    )
                }
            }

            when {
                st.loading -> ListSkeleton(rows = 5)
                st.error != null && st.days[st.future] == null -> ErrorStateView(message = st.error!!, onRetry = viewModel.pull::down)
                st.shown.isEmpty() -> EmptyStateView(
                    title = if (st.future) t.emptyUpcoming else t.emptyPast,
                    subtitle = if (st.future) t.emptyUpcomingText else t.emptyPastText,
                )
                else -> st.shown.forEach { d ->
                    val date = runCatching { LocalDate.parse(d.date) }.getOrNull()
                    Text(
                        date?.let { dayLabel(it) } ?: d.date,
                        style = PokyhType.callout.copy(fontWeight = FontWeight.Bold),
                        color = PokyhTheme.colors.textPrimary,
                        modifier = Modifier.padding(top = PokyhSpacing.sm),
                    )
                    PokyhCard {
                        d.items.forEachIndexed { i, item ->
                            NotebookRow(item, busy = st.busy == "${item.type}:${item.id}", failed = st.failed == "${item.type}:${item.id}", viewModel = viewModel)
                            if (i < d.items.lastIndex) Box(Modifier.fillMaxWidth().padding(vertical = PokyhSpacing.sm).size(1.dp).background(PokyhTheme.colors.separator))
                        }
                    }
                }
            }
        } }
    }

    viewing?.let { file ->
        AttachmentViewer(
            file = file,
            onOpenExternally = { openOrShareFile(context = context, fileName = file.name, mimeType = file.mimeType, bytes = file.bytes) },
            onDismiss = viewModel::closeViewer,
        )
    }
}

@Composable
private fun NotebookRow(item: NotebookItem, busy: Boolean, failed: Boolean, viewModel: RegisterPlacesViewModel) {
    val t = strings().register
    val dark = PokyhTheme.colors.isDark
    val (label, tone, icon) = when (item.kind) {
        "reminder" -> Triple(t.reminder, PokyhDecorative.sage(dark), PokyhIcons.reminders)
        "test" -> Triple(t.test, PokyhDecorative.butter(dark), PokyhIcons.exam)
        "grade" -> Triple(t.grade, PokyhDecorative.periwinkle(dark), PokyhIcons.grades)
        "observation" -> Triple(t.observation, PokyhDecorative.blush(dark), PokyhIcons.markNote)
        else -> Triple(t.homework, PokyhDecorative.periwinkle(dark), PokyhIcons.markHomework)
    }
    val main = if (item.kind == "reminder") item.subtitle.ifEmpty { item.title } else item.title.ifEmpty { item.subtitle }
    val second = if (item.kind == "reminder" || item.subtitle == main) "" else item.subtitle
    Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xs)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.md)) {
            Box(Modifier.size(40.dp).background(tone.fill, PokyhShapes.md), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = tone.ink, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    listOf(label, item.label).filter { it.isNotBlank() }.joinToString(" · "),
                    style = PokyhType.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = PokyhTheme.colors.textSecondary,
                )
                Text(
                    main,
                    style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold, textDecoration = if (item.checked) TextDecoration.LineThrough else null),
                    color = if (item.checked) PokyhTheme.colors.textTertiary else PokyhTheme.colors.textPrimary,
                )
                if (second.isNotBlank()) Text(second, style = PokyhType.footnote, color = PokyhTheme.colors.textSecondary)
            }
            item.grade?.let { g ->
                Text(
                    if (g % 1.0 == 0.0) g.toInt().toString() else "%.2f".format(g).trimEnd('0').trimEnd(',', '.'),
                    style = PokyhType.callout.copy(fontWeight = FontWeight.Bold),
                    color = tone.ink,
                    modifier = Modifier.background(tone.fill, PokyhShapes.pill).padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            if (item.checkable) {
                val desc = if (item.checked) t.markOpen else t.markDone
                Box(
                    Modifier.size(36.dp)
                        .background(if (item.checked) Brand.accent else PokyhTheme.colors.nested, PokyhShapes.md)
                        .clickable(enabled = !busy) { viewModel.toggle(item) }
                        .semantics { contentDescription = desc },
                    contentAlignment = Alignment.Center,
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = PokyhTheme.colors.textSecondary)
                    else if (item.checked) Icon(PokyhIcons.check, contentDescription = null, tint = Brand.onAccent, modifier = Modifier.size(18.dp))
                }
            }
            if (item.deleteable) {
                Box(
                    Modifier.size(36.dp).clickable(enabled = !busy) { viewModel.remove(item) }.semantics { contentDescription = t.remove },
                    contentAlignment = Alignment.Center,
                ) { Icon(PokyhIcons.delete, contentDescription = null, tint = PokyhTheme.colors.textSecondary, modifier = Modifier.size(18.dp)) }
            }
        }
        item.files.forEach { f ->
            PokyhTextButton(text = f.name, icon = PokyhIcons.attachment, onClick = { viewModel.openTeacherFile(f) }, modifier = Modifier.padding(start = 52.dp))
        }
        if (failed) Text(t.saveFailed, style = PokyhType.footnote, color = PokyhTheme.colors.dangerText)
    }
}
