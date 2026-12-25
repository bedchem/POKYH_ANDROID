package dev.plattnericus.pokyh.ui.timetable

import dev.plattnericus.pokyh.ui.theme.pressHighlight
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.interaction.MutableInteractionSource
import dev.plattnericus.pokyh.ui.components.SheetHandle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.data.model.TimetableSource
import dev.plattnericus.pokyh.ui.components.PokyhSecondaryButton
import dev.plattnericus.pokyh.ui.components.PokyhSegmentedControl
import dev.plattnericus.pokyh.ui.components.PokyhTextField
import dev.plattnericus.pokyh.ui.components.sheetBelowStatusBar
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType

/**
 * Whose timetable is shown, to choose another one (a class, a teacher, a room): in the measures of the
 * year's menu beside it. Another one than the own stands out, and its cross leads back.
 */
@Composable
internal fun SourceSwitch(source: TimetableSource?, onOpen: () -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) {
    val colors = PokyhTheme.colors
    val tone = PokyhDecorative.periwinkle(colors.isDark)
    val ink = if (source == null) colors.textPrimary else tone.ink
    val touch = remember { MutableInteractionSource() }
    Row(
        modifier
            .height(40.dp)
            .clip(PokyhShapes.pill)
            .background(if (source == null) colors.card else tone.fill)
            .pressHighlight(touch, PokyhShapes.pill)
            .clickable(interactionSource = touch, indication = null, role = Role.Button, onClick = onOpen)
            .padding(start = 14.dp, end = if (source == null) 14.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(source?.name ?: strings().timetable.myTimetable, style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (source == null) {
            Icon(PokyhIcons.expandMenu, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(14.dp))
        } else {
            Box(Modifier.size(36.dp).clip(PokyhShapes.pill).clickable(onClick = onClear), contentAlignment = Alignment.Center) {
                Icon(PokyhIcons.close, contentDescription = strings().timetable.myTimetable, tint = ink, modifier = Modifier.size(14.dp))
            }
        }
    }
}

/**
 * The classes, teachers and rooms whose timetable the school shows this account, as WebUntis
 * lists them (often only the own class), and the way back to the own one (web
 * OtherTimetableSheet). A kind the school shows nothing of is not offered.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OtherTimetableSheet(source: TimetableSource?, viewModel: TimetableViewModel, onPick: (TimetableSource?) -> Unit, onDismiss: () -> Unit) {
    val t = strings().timetable
    val colors = PokyhTheme.colors
    val labels = mapOf("CLASS" to t.kindClass, "TEACHER" to t.kindTeacher, "ROOM" to t.kindRoom)
    var picked by remember { mutableStateOf(source?.type ?: "CLASS") }
    var query by remember { mutableStateOf("") }
    val lists by viewModel.filters.collectAsStateWithLifecycle()
    val failed by viewModel.filtersFailed.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.loadFilters() }
    val loading = OTHER_KINDS.any { it !in lists && it !in failed }
    // Those with something in them, or that couldn't be read (offered with a retry).
    val kinds = OTHER_KINDS.filter { it in failed || !lists[it].isNullOrEmpty() }
    val kind = if (picked in kinds) picked else kinds.firstOrNull() ?: picked
    val list = lists[kind]
    val shown = list.orEmpty().filter { query.isBlank() || "${it.name} ${it.longName}".contains(query.trim(), ignoreCase = true) }

    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.sheetBelowStatusBar(), dragHandle = { SheetHandle() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = colors.surface, shape = PokyhShapes.sheet) {
        Column(Modifier.fillMaxWidth().padding(horizontal = PokyhSpacing.screenH).padding(bottom = PokyhSpacing.xxl), verticalArrangement = Arrangement.spacedBy(PokyhSpacing.md)) {
            Text(t.otherTimetables, style = PokyhType.title2, color = colors.textPrimary)
            val own = source == null
            Row(
                Modifier.fillMaxWidth().clip(PokyhShapes.lg).background(if (own) Brand.accent.copy(alpha = 0.10f) else colors.nested).clickable { onPick(null) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.iconText),
            ) {
                val tone = PokyhDecorative.periwinkle(colors.isDark)
                Box(Modifier.size(40.dp).background(tone.fill, PokyhShapes.pill), contentAlignment = Alignment.Center) {
                    Icon(PokyhIcons.person, contentDescription = null, tint = tone.ink, modifier = Modifier.size(20.dp))
                }
                Text(t.myTimetable, style = PokyhType.callout.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary, modifier = Modifier.weight(1f))
                Icon(PokyhIcons.chevronRight, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(16.dp))
            }
            if (!loading && kinds.size > 1) {
                PokyhSegmentedControl(
                    options = kinds,
                    selected = kind,
                    onSelect = { picked = it; query = "" },
                    label = { labels.getValue(it) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (!loading && (list?.size ?: 0) > 8) {
                PokyhTextField(value = query, onValueChange = { query = it }, placeholder = t.otherSearch, leadingIcon = PokyhIcons.search, modifier = Modifier.fillMaxWidth())
            }
            when {
                loading -> Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = colors.textTertiary)
                }
                kind in failed -> Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.sm)) {
                    Text(t.otherFailed, style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = Brand.danger)
                    PokyhSecondaryButton(text = strings().common.retry, icon = PokyhIcons.refresh, onClick = { viewModel.loadFilters(kind, force = true) })
                }
                shown.isEmpty() -> Text(t.otherNone, style = PokyhType.callout, color = colors.textSecondary, modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp))
                else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(shown, key = { it.id }) { r ->
                        val active = source?.type == kind && source.id == r.id
                        Row(
                            Modifier.fillMaxWidth().clip(PokyhShapes.lg).then(if (active) Modifier.background(Brand.accent.copy(alpha = 0.10f)) else Modifier)
                                .clickable { onPick(TimetableSource(kind, r.id, r.name)) }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(r.name, style = PokyhType.callout.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (r.longName.isNotEmpty() && r.longName != r.name) {
                                    Text(r.longName, style = PokyhType.footnote, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Icon(PokyhIcons.chevronRight, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}
