package dev.plattnericus.pokyh.ui.absences

import dev.plattnericus.pokyh.core.util.dateFormat
import dev.plattnericus.pokyh.ui.components.fieldSurface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.data.model.AbsenceEntry
import dev.plattnericus.pokyh.data.model.AbsenceReason
import dev.plattnericus.pokyh.ui.components.PokyhLabel
import dev.plattnericus.pokyh.ui.components.PokyhPrimaryButton
import dev.plattnericus.pokyh.ui.components.PokyhRow
import dev.plattnericus.pokyh.ui.components.PokyhTextButton
import dev.plattnericus.pokyh.ui.components.PokyhTextField
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.insetSurface
import java.time.LocalDate
import java.time.LocalTime

// The Digitales Register's own absence forms, laid out like WebUntis' (AbsenceSheets.kt), as the
// website's components/absences/register: the reason is a text the register requires, a
// self-declaration where the school uses them (its list a second step of the sheet, its detail
// when the school asks for one), signed with the account's name. What the school asks for comes
// from the register (absences/meta), nothing is built in.

/** The self-declaration, a field like the reason field: "Keine" until one is picked. */
@Composable
private fun DeclarationField(chosen: AbsenceReason?, required: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = PokyhTheme.colors
    val r = strings().register
    Box(Modifier.fillMaxWidth().fieldSurface()) {
        PokyhRow(
            title = r.exDeclaration,
            enabled = enabled,
            trailing = {
                Text(
                    text = chosen?.name ?: if (required) strings().absences.choose else r.exDeclarationNone,
                    style = PokyhType.subheadline,
                    color = if (chosen == null) colors.textTertiary else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            onClick = onClick,
        )
    }
}

@Composable
private fun SignedAs(name: String?) {
    if (name.isNullOrBlank()) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm)) {
        Icon(PokyhIcons.edit, contentDescription = null, tint = PokyhTheme.colors.textSecondary, modifier = Modifier.size(16.dp))
        Text(strings().register.signedAs(name), style = PokyhType.footnote, color = PokyhTheme.colors.textSecondary)
    }
}

/** Justifying absences that are over: a reason, a self-declaration where the school asks. */
@Composable
fun RegisterExcuseSheet(
    viewModel: AbsencesViewModel,
    absences: List<AbsenceEntry>,
    summary: String,
    onDismiss: () -> Unit,
) {
    val r = strings().register
    val colors = PokyhTheme.colors
    val form by viewModel.form.collectAsStateWithLifecycle()
    var declaration by remember { mutableStateOf<AbsenceReason?>(null) }
    var reason by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    var errReason by remember { mutableStateOf(false) }
    var errDeclaration by remember { mutableStateOf(false) }
    var errDetail by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.openForm(forExcuse = true) }
    val meta = form.meta
    val required = meta?.reasonRequired == true
    val offered = !meta?.reasons.isNullOrEmpty()
    // "Keine" first, unless the school wants one of them.
    val choices = meta?.reasons?.let { if (required) it else listOf(AbsenceReason(0, r.exDeclarationNone)) + it }

    AbsenceSheetFrame(
        title = if (picking) r.exDeclaration else r.exTitle,
        done = form.done,
        doneText = r.exSaved,
        doneDetail = reason.trim().takeIf { it.isNotEmpty() },
        doneWarning = form.registerFailed.takeIf { it.isNotEmpty() }?.let { r.exPartial(it.joinToString(", ")) },
        autoClose = form.registerFailed.isEmpty(),
        onBack = if (picking) ({ picking = false }) else null,
        onDismiss = onDismiss,
        typed = form.saving || reason.isNotBlank() || detail.isNotBlank(),
    ) {
        if (picking) {
            ReasonList(
                reasons = choices,
                failed = form.metaFailed,
                selected = declaration ?: choices?.firstOrNull { it.id == 0 },
                onSelect = { declaration = it.takeIf { d -> d.id > 0 }; errDeclaration = false; picking = false },
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.sm)) {
                PokyhLabel(strings().absences.exAbsence, color = colors.textSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth().insetSurface(PokyhShapes.lg).padding(PokyhSpacing.md),
                    horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.iconText),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(PokyhIcons.absences, contentDescription = null, tint = Brand.danger, modifier = Modifier.size(20.dp))
                    Text(summary, style = PokyhType.body, color = colors.textPrimary)
                }
            }
            PokyhTextField(
                value = reason,
                onValueChange = { reason = it.take(1000); errReason = false },
                label = r.exReason,
                placeholder = r.exReasonPlaceholder,
                singleLine = false,
                minLines = 3,
                enabled = !form.saving,
                modifier = Modifier.fillMaxWidth(),
            )
            if (errReason) Text(r.errReason, style = PokyhType.footnote, color = PokyhTheme.colors.dangerText)
            if (offered) {
                DeclarationField(chosen = declaration, required = required, enabled = !form.saving, onClick = { picking = true })
                declaration?.text?.let { Text(it, style = PokyhType.footnote, color = colors.textSecondary) }
                if (errDeclaration) Text(r.errDeclaration, style = PokyhType.footnote, color = PokyhTheme.colors.dangerText)
            }
            if (declaration?.inputRequired == true) {
                PokyhTextField(
                    value = detail,
                    onValueChange = { detail = it.take(500); errDetail = false },
                    label = r.exDeclarationInput,
                    enabled = !form.saving,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (errDetail) Text(r.errDeclarationInput, style = PokyhType.footnote, color = PokyhTheme.colors.dangerText)
            }
            SignedAs(viewModel.personName)
            Text(r.exLead, style = PokyhType.footnote, color = colors.textSecondary)
            form.error?.let { SheetMessage(it, Brand.danger) }
            PokyhPrimaryButton(
                text = if (form.saving) r.exSaving else r.exSave,
                icon = PokyhIcons.sendMessage,
                loading = form.saving,
                onClick = {
                    errReason = reason.isBlank()
                    errDeclaration = required && declaration == null
                    errDetail = declaration?.inputRequired == true && detail.isBlank()
                    if (!errReason && !errDeclaration && !errDetail) {
                        viewModel.excuseRegister(absences, declaration, reason, if (declaration != null) detail else "")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Announcing an absence ahead: the range, its reason, signed with the account's name. */
@Composable
fun RegisterReportSheet(viewModel: AbsencesViewModel, onDismiss: () -> Unit) {
    val r = strings().register
    val t = strings().absences
    val form by viewModel.form.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now() }
    var startDate by remember { mutableStateOf(today) }
    var endDate by remember { mutableStateOf(today) }
    var startTime by remember { mutableStateOf<LocalTime?>(null) }
    var endTime by remember { mutableStateOf<LocalTime?>(null) }
    var reason by remember { mutableStateOf("") }
    var pickingLessons by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.openForm() }
    LaunchedEffect(form.meta, form.todayRange) {
        val meta = form.meta
        val presetDate = meta?.defaultDate?.let(::localDateOf)
        if (meta != null && presetDate != null && meta.defaultStartTime != null && meta.defaultEndTime != null) {
            if (startTime == null) { startDate = presetDate; startTime = localTimeOf(meta.defaultStartTime) }
            if (endTime == null) { endDate = presetDate; endTime = localTimeOf(meta.defaultEndTime) }
        } else form.todayRange?.let { (from, to) ->
            if (startTime == null) startTime = localTimeOf(from)
            if (endTime == null) endTime = localTimeOf(to)
        }
    }

    val fmt = remember { dateFormat("EEE d.M.", dev.plattnericus.pokyh.core.i18n.I18n.lang.value.locale) }
    val reportedRange = run {
        val f = startTime ?: return@run null
        val e = endTime ?: return@run null
        val hm = dateFormat("HH:mm")
        if (startDate == endDate) "${startDate.format(fmt)} ${f.format(hm)} – ${e.format(hm)}" else "${startDate.format(fmt)} ${f.format(hm)} – ${endDate.format(fmt)} ${e.format(hm)}"
    }
    AbsenceSheetFrame(
        title = if (pickingLessons) t.chooseLessons else r.announceTitle,
        done = form.done,
        doneText = r.reported,
        doneDetail = reportedRange,
        onBack = if (pickingLessons) ({ pickingLessons = false }) else null,
        onDismiss = onDismiss,
        typed = form.saving || reason.isNotBlank(),
    ) {
        if (pickingLessons) {
            LessonPicker(
                viewModel = viewModel,
                initial = startDate,
                onTake = { day, from, to ->
                    startDate = day
                    endDate = day
                    startTime = from
                    endTime = to
                    pickingLessons = false
                },
            )
        } else {
            DateTimeField(
                label = t.from,
                date = startDate,
                time = startTime,
                enabled = !form.saving,
                onDate = { startDate = it; endDate = it; val s = startTime; val e = endTime; if (s != null && e != null && e < s) endTime = s },
                onTime = { startTime = it; val e = endTime; if (it != null && e != null && startDate == endDate && e < it) endTime = it },
            )
            DateTimeField(
                label = t.until,
                date = endDate,
                time = endTime,
                enabled = !form.saving,
                onDate = { endDate = it },
                onTime = { endTime = it },
            )
            PokyhTextButton(text = t.fromTimetable, icon = PokyhIcons.timetable, onClick = { pickingLessons = true }, enabled = !form.saving)
            PokyhTextField(
                value = reason,
                onValueChange = { reason = it.take(1000) },
                label = r.exReason,
                placeholder = r.exReasonPlaceholder,
                singleLine = false,
                minLines = 3,
                enabled = !form.saving,
                modifier = Modifier.fillMaxWidth(),
            )
            SignedAs(viewModel.personName)
            Text(r.reportLead, style = PokyhType.footnote, color = PokyhTheme.colors.textSecondary)
            form.error?.let { SheetMessage(it, Brand.danger) }
            PokyhPrimaryButton(
                text = r.announceTitle,
                icon = PokyhIcons.sendMessage,
                loading = form.saving,
                onClick = {
                    val from = startTime
                    val to = endTime
                    when {
                        from == null || to == null -> viewModel.formError(t.errChooseRange)
                        endDate.atTime(to).isBefore(startDate.atTime(from)) -> viewModel.formError(t.errEndAfterStart)
                        reason.isBlank() -> viewModel.formError(r.errReason)
                        else -> viewModel.report(
                            startDate = yyyyMMdd(startDate),
                            startTime = from.hour * 100 + from.minute,
                            endDate = yyyyMMdd(endDate),
                            endTime = to.hour * 100 + to.minute,
                            reasonId = 0,
                            text = reason,
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
