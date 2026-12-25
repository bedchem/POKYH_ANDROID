package dev.plattnericus.pokyh.ui.lock

import androidx.compose.foundation.layout.offset
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.data.model.SavedAccount
import dev.plattnericus.pokyh.data.untis.AppKey
import dev.plattnericus.pokyh.data.model.School
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.ui.components.PokyhIconButton
import dev.plattnericus.pokyh.ui.components.PokyhTextButton
import dev.plattnericus.pokyh.ui.components.PokyhTextField
import dev.plattnericus.pokyh.ui.login.LoginViewModel
import dev.plattnericus.pokyh.ui.login.OfficeButton
import dev.plattnericus.pokyh.ui.login.OfficeSignInSheet
import dev.plattnericus.pokyh.ui.login.PasswordResetSheet
import dev.plattnericus.pokyh.ui.login.SaveRow
import dev.plattnericus.pokyh.ui.login.shaken
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType

/** What is typed to open a saved account by hand. Its button stands in the sheet's footer. */
@Stable
internal class PasswordEntry {
    var text by mutableStateOf("")
    var shown by mutableStateOf(false)
    var typing by mutableStateOf(false)
    var missing by mutableStateOf(false)
    var save by mutableStateOf(true)
    /** How often it was refused: each time the field shakes its head. */
    var refusals by mutableIntStateOf(0)
    var office by mutableStateOf(false)

    fun clear() {
        text = ""
        shown = false
        missing = false
        office = false
    }
}

/**
 * The password of one saved account, on the lock screen's own sheet: the account stays where it was,
 * the field takes the place of the others and the keyboard comes at once, so all of it is one move.
 */
@Composable
internal fun PasswordStep(
    account: SavedAccount,
    entry: PasswordEntry,
    login: LoginViewModel,
    reason: AppState.PromptReason?,
    error: String?,
    busy: Boolean,
    options: dev.plattnericus.pokyh.data.backend.BackendClient.LoginOptions?,
    card: @Composable () -> Unit,
    onSubmit: (password: String) -> Unit,
) {
    val t = strings().login
    val field = remember { FocusRequester() }
    var resetting by remember { mutableStateOf(false) }
    val school = account.school ?: School.Default
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = PokyhSpacing.xxl)) {
        Spacer(Modifier.height(36.dp))
        Text(t.promptTitle, style = PokyhType.title1, color = PokyhTheme.colors.textPrimary, modifier = Modifier.semantics { heading() })
        val why = when (reason) {
            AppState.PromptReason.WrongPassword -> t.promptWrong
            AppState.PromptReason.WrongKey -> t.promptWrongKey
            AppState.PromptReason.SignedOutElsewhere -> t.promptSignedOut
            AppState.PromptReason.Missing, null -> null
        }
        if (why != null) Text(why, style = PokyhType.callout, color = PokyhTheme.colors.textSecondary, modifier = Modifier.padding(top = PokyhSpacing.xs))
        Spacer(Modifier.height(PokyhSpacing.md))
        card()
        if (options?.password != false) {
            Spacer(Modifier.height(PokyhSpacing.lg))
            Column(Modifier.shaken(entry.refusals)) {
                PokyhTextField(
                    value = entry.text,
                    onValueChange = {
                        entry.text = it
                        entry.missing = false
                        if (error != null) login.clearError()
                    },
                    placeholder = t.password,
                    enabled = !busy,
                    isPassword = true,
                    passwordVisible = entry.shown,
                    modifier = Modifier.fillMaxWidth(),
                    focusRequester = field,
                    onFocusChange = { entry.typing = it },
                    contentType = ContentType.Password,
                    error = if (entry.missing) t.errPasswordMissing else error,
                    trailing = {
                        PokyhIconButton(
                            icon = if (entry.shown) PokyhIcons.hidePassword else PokyhIcons.showPassword,
                            contentDescription = if (entry.shown) t.hidePassword else t.showPassword,
                            onClick = { entry.shown = !entry.shown },
                            tint = PokyhTheme.colors.textTertiary,
                            size = 40.dp,
                            iconSize = 19.dp,
                        )
                    },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onSubmit(entry.text) }),
                )
                PokyhTextButton(t.forgotPassword, { resetting = true }, Modifier.align(Alignment.End).padding(top = PokyhSpacing.xs).offset(x = PokyhSpacing.md))
            }
        }
        if (login.biometricAvailable) SaveRow(t.saveBiometric, entry.save) { entry.save = it }
        AnimatedVisibility(options?.office365 == true && options.password) {
            OfficeButton(onClick = { entry.office = true }, modifier = Modifier.padding(top = PokyhSpacing.md))
        }
        Spacer(Modifier.height(PokyhSpacing.xs))
    }

    if (resetting) PasswordResetSheet(viewModel = login, initialUsername = account.username, onDismiss = { resetting = false }, school = school)
    if (entry.office) {
        OfficeSignInSheet(
            school = school,
            initialUser = account.username,
            busy = busy,
            error = error,
            onSubmit = { _, key -> onSubmit(AppKey.PREFIX + key) },
            onDismiss = { entry.office = false },
        )
    }
}
