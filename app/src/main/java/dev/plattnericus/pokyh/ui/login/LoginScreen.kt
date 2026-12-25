package dev.plattnericus.pokyh.ui.login

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import android.content.Context
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.data.backend.BackendClient.SchoolSearch
import dev.plattnericus.pokyh.data.model.School
import dev.plattnericus.pokyh.data.network.Config
import dev.plattnericus.pokyh.data.storage.SchoolChoice
import dev.plattnericus.pokyh.ui.clean.Moods
import dev.plattnericus.pokyh.ui.components.BrandSpinner
import dev.plattnericus.pokyh.ui.components.PokyhIconButton
import dev.plattnericus.pokyh.ui.components.PokyhPrimaryButton
import dev.plattnericus.pokyh.ui.components.PokyhTextField
import dev.plattnericus.pokyh.ui.stage.Say
import dev.plattnericus.pokyh.ui.stage.Seat
import dev.plattnericus.pokyh.ui.stage.Stage
import dev.plattnericus.pokyh.ui.stage.StageScaffold
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import kotlinx.coroutines.delay

/**
 * Signing in ([SignInFlow]). [isAdditional]: another account, or a password that is due again, from
 * the profile or the lock screen; [onCancel] leaves it, by hand or once that sign-in has worked.
 */
@Composable
internal fun LoginScreen(stage: Stage, isAdditional: Boolean = false, onCancel: () -> Unit = {}, viewModel: LoginViewModel = hiltViewModel()) {
    SignInFlow(stage, isAdditional, onCancel, viewModel)
}

// ── The school ───────────────────────────────────────────────────────────────

/** A school as a row: its name and its address. */
@Composable
private fun SchoolRow(school: School, caption: String? = null, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(PokyhShapes.lg).clickable(onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(school.name.ifEmpty { school.loginName }, style = PokyhType.headline, color = PokyhTheme.colors.textPrimary, maxLines = 2)
            val more = listOfNotNull(caption, school.address.takeIf { it.isNotBlank() }).joinToString(" · ")
            if (more.isNotEmpty()) Text(more, style = PokyhType.footnote, color = PokyhTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The school, found through WebUntis' public school search and the Digitales Register's. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SchoolStep(
    query: String,
    onQuery: (String) -> Unit,
    search: LoginViewModel.Search,
    last: School?,
    onPick: (School) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onPlaced: (LayoutCoordinates) -> Unit,
) {
    val t = strings().login
    Column(Modifier.fillMaxWidth()) {
        // Room for the mascot to look out over the field.
        Spacer(Modifier.height(10.dp))
        PokyhTextField(
            value = query,
            onValueChange = onQuery,
            placeholder = t.schoolPlaceholder,
            leadingIcon = PokyhIcons.search,
            modifier = Modifier.fillMaxWidth(),
            onFocusChange = onFocusChange,
            onPlaced = onPlaced,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            trailing = if (query.isEmpty()) null else {
                {
                    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        if (search is LoginViewModel.Search.Searching) BrandSpinner(Brand.accent, Modifier.size(18.dp), strokeWidth = 2.dp)
                        else PokyhIconButton(PokyhIcons.close, t.schoolClear, onClick = { onQuery("") }, tint = PokyhTheme.colors.textTertiary, size = 36.dp, iconSize = 16.dp)
                    }
                }
            },
        )
        Spacer(Modifier.height(12.dp))
        // While the next answer is on its way the last one stays, so nothing flickers with each key.
        val answer = (search as? LoginViewModel.Search.Result)?.answer
        val shown = androidx.compose.runtime.remember { arrayOfNulls<SchoolSearch>(1) }
        if (query.isBlank()) shown[0] = null else if (answer != null) shown[0] = answer
        Crossfade(targetState = shown[0], animationSpec = tween(160), label = "schools") { a ->
            Column(Modifier.fillMaxWidth()) {
                when (a) {
                    null -> {
                        if (last != null) SchoolRow(last, caption = t.schoolLast, onClick = { onPick(last) })
                        if (last != null) Spacer(Modifier.height(12.dp))
                        Text(t.schoolTowns, style = PokyhType.footnote, color = PokyhTheme.colors.textSecondary, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
                        // Two in a row and large enough for a thumb: for most this is the whole search.
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            t.towns.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { pair.forEach { Town(it, Modifier.weight(1f)) { onQuery(it) } } }
                            }
                        }
                    }
                    is SchoolSearch.Done -> if (a.schools.isEmpty()) Hint(t.schoolNone) else a.schools.forEach { s -> SchoolRow(s, onClick = { onPick(s) }) }
                    SchoolSearch.Short -> Hint(t.schoolShort)
                    SchoolSearch.TooMany -> Hint(t.schoolTooMany)
                    SchoolSearch.Rate -> Hint(t.schoolRate)
                    SchoolSearch.Failed -> Hint(t.schoolError)
                }
            }
        }
    }
}

@Composable
private fun Town(name: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(PokyhShapes.lg).background(PokyhTheme.colors.cardAlt).clickable(onClick = onClick).heightIn(min = 54.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(PokyhIcons.place, contentDescription = null, tint = PokyhTheme.colors.accentText, modifier = Modifier.size(18.dp))
        Text(name, style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = PokyhTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = PokyhType.callout, color = PokyhTheme.colors.textSecondary, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
}

/** The chosen school over the account, with the way to another one. */
@Composable
internal fun SchoolLine(school: School) {
    val t = strings().login
    Column(Modifier.fillMaxWidth()) {
        Text(school.name.ifEmpty { school.loginName }, style = PokyhType.headline, color = PokyhTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // Where the password goes, as a browser shows it.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.clearAndSetSemantics { contentDescription = t.serverShort(school.server) }) {
            Icon(PokyhIcons.locked, contentDescription = null, tint = PokyhTheme.colors.textTertiary, modifier = Modifier.size(13.dp))
            Text(school.server, style = PokyhType.footnote, color = PokyhTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * What signing in means (an account on the POKYH server, the terms), age and the legal links,
 * small, where the data is entered (Art. 13 DSGVO; Google Play wants the terms accepted before
 * anyone writes something others see).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FinePrint(modifier: Modifier = Modifier) {
    val t = strings().login
    val uri = LocalUriHandler.current
    val quiet = PokyhTheme.colors.textTertiary
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val (accept, terms) = t.acceptTerms
        Text(
            buildAnnotatedString {
                append(accept)
                withLink(LinkAnnotation.Url(Config.Site.terms, TextLinkStyles(SpanStyle(fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline)))) { append(terms) }
                append(".")
            },
            style = PokyhType.caption,
            color = quiet,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
            Text(t.ageShort, style = PokyhType.caption, color = quiet, modifier = Modifier.padding(vertical = 4.dp))
            listOf(t.privacyShort to Config.Site.privacy, t.imprint to Config.Site.imprint).forEach { (label, url) ->
                Text(
                    label,
                    style = PokyhType.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = quiet,
                    modifier = Modifier.clip(PokyhShapes.xs).clickable { uri.openUri(url) }.padding(vertical = 4.dp),
                )
            }
        }
    }
}

// ── After the update, for whoever is already signed in ───────────────────────

/** Whether this device has had its welcome: the first sign-in, or the update greeting confirmed. */
object IntroPrefs {
    private const val FILE = "pokyh_intro"
    private const val KEY = "welcomed_v2"

    fun seen(context: Context): Boolean = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun markSeen(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY, true).apply()
    }
}

/**
 * The one-time greeting for an account that was already signed in before this version. **The sign-in
 * is not touched**: nothing is signed out, asked for again or deleted.
 */
@Composable
internal fun UpdateWelcome(stage: Stage, school: School, onDone: () -> Unit) {
    val t = strings().login
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        stage.sit(Seat.Edge)
        delay(450)
        stage.feel(Moods.wave, again = true)
        stage.say = Say(t.mascotHello)
        delay(2800)
        stage.feel(Moods.calm)
    }
    StageScaffold(
        stage,
        full = false,
        away = false,
        picture = true,
        footer = {
            PokyhPrimaryButton(
                t.introStart,
                onClick = {
                    SchoolChoice.save(context, school)
                    IntroPrefs.markSeen(context)
                    onDone()
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = PokyhSpacing.xxl).padding(top = 12.dp, bottom = 20.dp),
            )
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = PokyhSpacing.xxl).padding(top = 36.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(t.introWelcomeTitle, style = PokyhType.largeTitle, color = PokyhTheme.colors.textPrimary, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(10.dp))
            Text(t.updateWelcomeSub, style = PokyhType.body, color = PokyhTheme.colors.textSecondary, textAlign = TextAlign.Center)
        }
    }
}
