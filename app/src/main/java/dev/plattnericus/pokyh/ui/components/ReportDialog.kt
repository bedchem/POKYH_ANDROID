package dev.plattnericus.pokyh.ui.components

import androidx.compose.ui.window.DialogProperties
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.data.network.Config
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import java.net.URL
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** What someone wrote and a report can be about. */
internal enum class Reportable { Comment, Reminder }

/** What a report can say is wrong: the backend's reasons, in this order. */
private val REPORT_REASONS = listOf("insult", "hate", "sexual", "personal", "spam", "other")

/**
 * Asks what is wrong and reports it to the school's moderators, as on the web: either what was
 * written ([thing]) or, chosen at the top, the person who wrote it.
 */
@Composable
internal fun ReportDialog(thing: Reportable, onDismiss: () -> Unit, onSend: suspend (category: String, reason: String, person: Boolean) -> Boolean) {
    val c = strings().common
    val colors = PokyhTheme.colors
    val scope = rememberCoroutineScope()
    var person by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf<String?>(null) }
    var reason by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var sendFailed by remember { mutableStateOf(false) }
    val chosenTone = PokyhDecorative.periwinkle(colors.isDark)
    val comment = thing == Reportable.Comment
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        // A tap beside it doesn't take away what was written; back and "Abbrechen" do.
        properties = DialogProperties(dismissOnClickOutside = reason.isBlank()),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(PokyhShapes.xl)
                .background(colors.card)
                .verticalScroll(rememberScrollState())
                .padding(PokyhSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
        ) {
            Text(if (comment) c.reportComment else c.reportReminder, style = PokyhType.headline, color = colors.textPrimary)
            Text(if (comment) c.reportText else c.reportReminderText, style = PokyhType.footnote, color = colors.textSecondary)
            PokyhSegmentedControl(
                options = listOf(false, true),
                selected = person,
                onSelect = { if (!busy) person = it },
                label = { if (it) c.reportThePerson else if (comment) c.reportTheComment else c.reportTheReminder },
                modifier = Modifier.fillMaxWidth().padding(top = PokyhSpacing.xs),
            )
            Text(c.reportWhat, style = PokyhType.footnote, color = colors.textSecondary, modifier = Modifier.padding(top = PokyhSpacing.xs))
            REPORT_REASONS.forEachIndexed { i, r ->
                val selected = category == r
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(PokyhShapes.lg)
                        .background(if (selected) chosenTone.fill else colors.nested)
                        .selectable(selected = selected, enabled = !busy, role = Role.RadioButton, onClick = { category = r })
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = null,
                        enabled = !busy,
                        colors = RadioButtonDefaults.colors(selectedColor = chosenTone.ink, unselectedColor = colors.textTertiary),
                    )
                    Text(
                        c.reportReasons[i],
                        style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold),
                        color = if (selected) chosenTone.ink else colors.textPrimary,
                    )
                }
            }
            PokyhTextField(
                value = reason,
                onValueChange = { reason = it.take(500) },
                placeholder = c.reportReason,
                singleLine = false,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
            if (sendFailed) Text(c.commentFailed, style = PokyhType.caption, color = PokyhTheme.colors.dangerText)
            AnswerRow(
                cancel = c.cancel,
                onCancel = onDismiss,
                confirm = c.reportSend,
                icon = PokyhIcons.report,
                loading = busy,
                enabled = category != null,
                modifier = Modifier.padding(top = PokyhSpacing.xs),
                onConfirm = {
                    category?.let { chosen ->
                        busy = true
                        sendFailed = false
                        scope.launch {
                            if (onSend(chosen, reason.trim(), person)) {
                                onDismiss()
                            } else {
                                sendFailed = true
                                busy = false
                            }
                        }
                    }
                },
            )
        }
    }
}

/**
 * A report where the backend takes none (an older one, no connection): the mail program opens with
 * the notice prepared, to POKYH's contact point; without the address, the imprint instead.
 */
internal suspend fun reportByMail(context: Context, id: String, author: String, text: String, writtenAt: Instant?, where: String) {
    val t = I18n.s.common
    val address = withContext(Dispatchers.IO) {
        runCatching {
            JSONObject(URL(Config.Site.legalContact).readText()).optString("email").takeIf { Regex("^[^\\s@]+@[^\\s@]+$").matches(it) }
        }.getOrNull()
    }
    val date = writtenAt?.let {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(I18n.lang.value.locale).format(it.atZone(ZoneId.systemDefault()))
    } ?: "–"
    val body = t.reportBody(where, author, date, id, if (text.length > 400) text.take(400) + "…" else text)
    val intent = if (address != null) {
        Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(address))
            putExtra(Intent.EXTRA_SUBJECT, t.reportSubject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
    } else {
        Intent(Intent.ACTION_VIEW, Uri.parse(Config.Site.imprint))
    }
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
