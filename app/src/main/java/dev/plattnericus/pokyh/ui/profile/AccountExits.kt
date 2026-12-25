package dev.plattnericus.pokyh.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.data.network.Config
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.state.AppState.AccountDeletion
import dev.plattnericus.pokyh.ui.components.PokyhDestructiveButton
import dev.plattnericus.pokyh.ui.components.PokyhSectionHeader
import dev.plattnericus.pokyh.ui.components.PokyhTextField
import dev.plattnericus.pokyh.ui.components.SettingsType
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The two ways out of an account, at the very end of the profile.

/**
 * "Abmelden": the first tap asks "Wirklich abmelden?" on the button itself, the second signs out.
 * The question goes away on its own after a while.
 */
@Composable
internal fun SignOutButton(onSignOut: () -> Unit, modifier: Modifier = Modifier) {
    var asking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(asking) {
        if (asking) {
            delay(4000)
            asking = false
        }
    }
    PokyhDestructiveButton(
        text = if (asking) strings().account.logoutConfirm else strings().settings.logout,
        onClick = {
            if (asking) {
                busy = true
                onSignOut()
            } else {
                asking = true
            }
        },
        modifier = modifier.fillMaxWidth(),
        loading = busy,
        icon = PokyhIcons.signOut,
    )
}

/** What has to be typed before the account can be deleted, the same in every language and on the website. */
private const val DELETE_WORD = "DELETE"

/** Says what goes and what stays; the button works once [DELETE_WORD] is typed. */
@Composable
internal fun DeleteAccountDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val t = strings().account
    var typed by remember { mutableStateOf("") }
    PokyhDialog(
        title = t.deleteAccountTitle,
        body = t.deleteAccountBody,
        onDismiss = onDismiss,
        confirmLabel = t.deleteAccountConfirm,
        danger = true,
        confirmIcon = PokyhIcons.delete,
        confirmEnabled = typed.trim().equals(DELETE_WORD, ignoreCase = true),
        content = {
            PokyhTextField(
                value = typed,
                onValueChange = { typed = it },
                label = t.deleteAccountType(DELETE_WORD),
                placeholder = DELETE_WORD,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        onConfirm = onConfirm,
    )
}

/**
 * The danger zone: deleting the POKYH account for good. What goes and what stays is said in the
 * question it asks, and nobody gets past it by tapping: [DELETE_WORD] has to be typed, as on GitHub.
 * A server from before deleting existed sends the person to the website instead.
 */
@Composable
internal fun DangerZone(appState: AppState, onDeleted: () -> Unit, modifier: Modifier = Modifier) {
    val t = strings().account
    val tone = PokyhDecorative.blush(PokyhTheme.colors.isDark)
    val links = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var confirming by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var notAvailable by remember { mutableStateOf(false) }

    Column(modifier.fillMaxWidth()) {
        PokyhSectionHeader(t.dangerZone)
        Spacer(Modifier.height(PokyhSpacing.headerContent))
        Column(
            Modifier.fillMaxWidth().background(tone.fill, PokyhShapes.xl).padding(PokyhSpacing.card),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(t.deleteAccount, style = SettingsType.rowTitle, color = tone.ink)
            Text(t.deleteAccountHint, style = SettingsType.rowHint, color = tone.ink)
            Spacer(Modifier.height(PokyhSpacing.md))
            PokyhDestructiveButton(
                text = t.deleteAccount,
                onClick = { confirming = true },
                modifier = Modifier.fillMaxWidth(),
                loading = working,
                icon = PokyhIcons.delete,
                solid = true,
            )
        }
    }

    if (confirming) {
        DeleteAccountDialog(
            onDismiss = { confirming = false },
            onConfirm = {
                confirming = false
                working = true
                scope.launch {
                    val outcome = appState.deleteAccount()
                    working = false
                    when (outcome) {
                        is AccountDeletion.Deleted -> onDeleted()
                        is AccountDeletion.NotAvailable -> notAvailable = true
                        is AccountDeletion.Failed -> problem = outcome.message
                    }
                }
            },
        )
    }
    problem?.let { message ->
        PokyhDialog(
            title = t.deleteAccount,
            body = message,
            onDismiss = { problem = null },
            confirmLabel = strings().common.ok,
            onConfirm = { problem = null },
            dismissLabel = null,
        )
    }
    if (notAvailable) {
        PokyhDialog(
            title = t.deleteAccount,
            body = t.deleteAccountNotAvailable,
            onDismiss = { notAvailable = false },
            confirmLabel = t.deleteAccountOpenWebsite,
            onConfirm = { notAvailable = false; links.openUri(Config.Site.deleteAccount) },
            dismissLabel = strings().common.ok,
        )
    }
}
