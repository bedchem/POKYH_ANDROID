@file:OptIn(ExperimentalMaterial3Api::class)

package dev.plattnericus.pokyh.ui.profile

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.vector.ImageVector
import dev.plattnericus.pokyh.ui.season.Santa
import dev.plattnericus.pokyh.core.art.Season
import dev.plattnericus.pokyh.core.art.LocalSeason
import dev.plattnericus.pokyh.ui.theme.PokyhMotion
import dev.plattnericus.pokyh.data.model.byUse
import dev.plattnericus.pokyh.data.model.ACCOUNTS_SHOWN
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import dev.plattnericus.pokyh.ui.theme.readableContent
import dev.plattnericus.pokyh.ui.theme.PokyhPage
import dev.plattnericus.pokyh.ui.components.HeaderIcon
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.data.model.BackendStatus
import dev.plattnericus.pokyh.data.model.SavedAccount
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.ui.components.PokyhIconButton
import dev.plattnericus.pokyh.ui.components.PokyhTextButton
import dev.plattnericus.pokyh.ui.components.PokyhTextField
import dev.plattnericus.pokyh.ui.components.PokyhTopBar
import dev.plattnericus.pokyh.ui.components.SettingsFoldItem
import dev.plattnericus.pokyh.ui.components.AnswerRow
import dev.plattnericus.pokyh.ui.components.SettingsGroup
import dev.plattnericus.pokyh.ui.components.SettingsItem
import dev.plattnericus.pokyh.ui.components.SettingsLinkItem
import dev.plattnericus.pokyh.ui.components.SettingsType
import dev.plattnericus.pokyh.ui.components.StatusPill
import dev.plattnericus.pokyh.ui.components.TopBarNav
import dev.plattnericus.pokyh.ui.components.UntisAvatar
import dev.plattnericus.pokyh.ui.components.UntisImageAuth
import dev.plattnericus.pokyh.ui.components.avatarCacheKey
import dev.plattnericus.pokyh.ui.settings.WebSignInDialogs
import dev.plattnericus.pokyh.ui.settings.rememberWebSignIn
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhThemeMode
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.fadeIn
import dev.plattnericus.pokyh.ui.theme.popIn
import dev.plattnericus.pokyh.ui.theme.pressHighlight
import dev.plattnericus.pokyh.ui.theme.rememberHaptics


/**
 * Profil: who you are, when you used POKYH (the statistics are behind it), the accounts saved on
 * this phone, to switch between them, and the account. On top the camera for the website's sign-in
 * code, light and dark, and the settings; signing out is at the end of those.
 */
@Composable
fun ProfileScreen(
    onNavigateUp: () -> Unit,
    onConnectionStatus: () -> Unit,
    onBlockedPeople: () -> Unit,
    onOpenStats: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenPrivacy: () -> Unit = {},
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val t = strings().profile
    val session by viewModel.session.collectAsStateWithLifecycle()
    val backendStatus by viewModel.backendStatus.collectAsStateWithLifecycle()
    val blocked by viewModel.appState.blockedList.collectAsStateWithLifecycle(emptyList())
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val accountsWithPassword by viewModel.accountsWithPassword.collectAsStateWithLifecycle()
    val defaultUsername by viewModel.defaultUsername.collectAsStateWithLifecycle()
    val switchingUsername by viewModel.switchingUsername.collectAsStateWithLifecycle()
    val refreshingUsername by viewModel.refreshingUsername.collectAsStateWithLifecycle()
    val switchError by viewModel.switchError.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val webSignIn = rememberWebSignIn(viewModel.appState)

    val listState = rememberLazyListState()
    var accountToRemove by remember { mutableStateOf<SavedAccount?>(null) }
    var allAccounts by rememberSaveable { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<SavedAccount?>(null) }
    var renameText by remember { mutableStateOf("") }

    PokyhPage(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            PokyhTopBar(
                title = t.title,
                nav = TopBarNav.Back(onNavigateUp),
                actions = {
                    if (LocalSeason.current == Season.Christmas) HeaderIcon(PokyhIcons.santa, strings().settings.santa, onClick = Santa::fly)
                    if (session != null) HeaderIcon(PokyhIcons.webSignIn, strings().widget.scan) { if (!webSignIn.working) webSignIn.scan() }
                    ThemeButton { dark ->
                        haptics.toggled(dark)
                        viewModel.setThemeMode(if (dark) PokyhThemeMode.Dark else PokyhThemeMode.Light)
                    }
                    HeaderIcon(PokyhIcons.settings, t.settings, onClick = onOpenSettings)
                },
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().readableContent().padding(padding),
            contentPadding = PaddingValues(start = PokyhSpacing.screenH, end = PokyhSpacing.screenH, top = PokyhSpacing.sm, bottom = PokyhSpacing.xxxl),
            verticalArrangement = Arrangement.spacedBy(PokyhSpacing.section),
        ) {
            session?.let { s -> item(key = "header") { HeaderSection(s, Modifier.fadeIn()) } }

            if (session != null) {
                item(key = "activity") {
                    Column(Modifier.fadeIn(delayMillis = 30)) {
                        ActivitySection(viewModel = viewModel, onOpenStats = onOpenStats, onOpenSettings = onOpenPrivacy)
                        dev.plattnericus.pokyh.ui.recap.RecapRow(Modifier.padding(top = PokyhSpacing.md))
                    }
                }
            }

            item(key = "accounts") {
                Column(Modifier.fadeIn(delayMillis = 60)) {
                    SettingsGroup(title = t.accounts) {
                        val recent by viewModel.appState.recentUsernames.collectAsStateWithLifecycle()
                        val listed = remember(accounts, session?.username, recent) { accounts.byUse(session?.username, recent) }
                        (if (allAccounts) listed else listed.take(ACCOUNTS_SHOWN)).forEach { acc ->
                            androidx.compose.runtime.key(acc.username) {
                                AccountRow(
                                    account = acc,
                                    isActive = acc.username == session?.username,
                                    isDefault = acc.username == defaultUsername,
                                    hasPassword = acc.username in accountsWithPassword,
                                    isSwitching = acc.username == switchingUsername,
                                    isRefreshing = acc.username == refreshingUsername,
                                    isAnyBusy = switchingUsername != null,
                                    activeAuth = UntisImageAuth.of(session),
                                    onClick = { viewModel.switchAccount(acc.username) { onNavigateUp() } },
                                    onToggleDefault = { viewModel.setDefaultAccount(if (acc.username == defaultUsername) null else acc.username) },
                                    onRefresh = { viewModel.refreshAccount(acc.username) },
                                    onRename = { renameText = acc.nickname.orEmpty(); renameTarget = acc },
                                    onSignOut = { viewModel.signOutAccount(acc.username) },
                                    onRemove = { accountToRemove = acc },
                                )
                            }
                        }
                        if (listed.size > ACCOUNTS_SHOWN) AllAccountsRow(listed.size, allAccounts, onClick = { allAccounts = !allAccounts })
                        AddAccountRow(onClick = viewModel::addAccount)
                    }
                    // Only worth saying once there is something to switch to.
                    if (accounts.size > 1) {
                        Text(
                            strings().account.accountsHint,
                            style = PokyhType.caption.copy(lineHeight = 17.sp),
                            color = PokyhTheme.colors.textTertiary,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp),
                        )
                    }
                }
            }

            session?.let { s ->
                item(key = "account") {
                    AccountGroup(
                        session = s,
                        backendStatus = backendStatus,
                        onOpenConnectionStatus = onConnectionStatus,
                        blocked = blocked,
                        onOpenBlocked = onBlockedPeople,
                        modifier = Modifier.fadeIn(delayMillis = 90),
                    )
                }
                item(key = "signOut") { SignOutButton(onSignOut = { viewModel.logoutCurrentAccount(onDone = onNavigateUp) }) }
                // A teacher has no POKYH account, so there is nothing to delete on the server.
                if (s.apiToken != null && backendStatus !is BackendStatus.NotStudent) {
                    item(key = "danger") { DangerZone(viewModel.appState, onDeleted = onNavigateUp) }
                }
            }
        }
    }

    WebSignInDialogs(webSignIn)

    accountToRemove?.let { acc ->
        PokyhDialog(
            title = t.removeAccountTitle,
            body = t.removeAccountBody(acc.username),
            onDismiss = { accountToRemove = null },
            confirmLabel = t.removeAccountConfirm,
            danger = true,
            confirmIcon = PokyhIcons.delete,
            onConfirm = { viewModel.removeAccount(acc.username); accountToRemove = null },
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            shape = PokyhShapes.xxl,
            containerColor = PokyhTheme.colors.surface,
            title = { Text(t.renameTitle, style = PokyhType.title3, color = PokyhTheme.colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.md)) {
                    Text(text = t.renameBody(target.username), style = PokyhType.footnote, color = PokyhTheme.colors.textSecondary)
                    PokyhTextField(value = renameText, onValueChange = { renameText = it }, placeholder = t.nickname, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                PokyhTextButton(
                    text = strings().common.save,
                    onClick = { viewModel.renameAccount(target.username, renameText); renameTarget = null },
                )
            },
            dismissButton = {
                Row {
                    if (!target.nickname.isNullOrEmpty()) {
                        PokyhTextButton(
                            text = t.remove,
                            color = Brand.danger,
                            onClick = { viewModel.renameAccount(target.username, null); renameTarget = null },
                        )
                    }
                    PokyhTextButton(text = strings().common.cancel, color = PokyhTheme.colors.textSecondary, onClick = { renameTarget = null })
                }
            },
        )
    }

    switchError?.let { message ->
        PokyhDialog(
            title = t.switchErrorTitle,
            body = message,
            onDismiss = viewModel::dismissSwitchError,
            confirmLabel = strings().common.ok,
            onConfirm = viewModel::dismissSwitchError,
        )
    }
}

// ── Sections ────────────────────────────────────────────────────────────────

/**
 * Who you are: the picture (tap it to see it at full size), the name beside it, and under it the
 * class, the role and the school.
 */
@Composable
private fun HeaderSection(session: UserSession, modifier: Modifier = Modifier) {
    val t = strings().profile
    val colors = PokyhTheme.colors
    var avatarOpen by remember { mutableStateOf(false) }
    val name = session.personName ?: session.username
    val role = listOf(session.klasseName, if (session.isParent) t.parent else t.student).filter { it.isNotBlank() }.joinToString(" · ")
    val school = session.schoolRef.name.ifEmpty { session.schoolRef.loginName }

    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.lg),
    ) {
        UntisAvatar(
            rawImageUrl = session.imageUrl,
            name = name,
            auth = UntisImageAuth.of(session),
            cacheKey = avatarCacheKey(session.username),
            size = 76.dp,
            color = PokyhDecorative.periwinkle(colors.isDark).fill,
            ink = PokyhDecorative.periwinkle(colors.isDark).ink,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClickLabel = t.openPicture, onClick = { avatarOpen = true }),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xxs)) {
            Text(name, style = PokyhType.title1.copy(fontWeight = FontWeight.ExtraBold), color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(role, style = PokyhType.callout, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(school, style = PokyhType.callout, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    if (avatarOpen) {
        AvatarViewerDialog(session = session, onDismiss = { avatarOpen = false })
    }
}

/**
 * "Konto": the username and the POKYH account's connection. The class, the school and the role
 * are in the header already; the IDs, which only support ever asks for, unfold on a tap.
 */
@Composable
private fun AccountGroup(
    session: UserSession,
    backendStatus: BackendStatus,
    onOpenConnectionStatus: () -> Unit,
    blocked: List<dev.plattnericus.pokyh.state.AppState.BlockedPerson>,
    onOpenBlocked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = strings().profile
    val dark = PokyhTheme.colors.isDark
    var open by rememberSaveable { mutableStateOf(false) }
    val ids = listOf(
        t.studentId to session.studentId.takeIf { session.hasUntis && it > 0 }?.toString().orEmpty(),
        t.userId to session.stableUid.orEmpty(),
        t.classIdLabel to session.classId.orEmpty(),
    ).filter { it.second.isNotBlank() }

    SettingsGroup(title = t.account, modifier = modifier) {
        DetailItem(t.username, session.username)
        SettingsLinkItem(
            title = t.pokyhAccount,
            onClick = onOpenConnectionStatus,
            // What went wrong is a sentence: under the name, where it has the room.
            hint = if (backendStatus is BackendStatus.Failed) backendStatus.uiLabel() else null,
            trailing = if (backendStatus is BackendStatus.Failed) null else {
                { StatusPill(backendStatus.uiLabel(), if (backendStatus is BackendStatus.Ok) PokyhDecorative.sage(dark) else PokyhDecorative.butter(dark)) }
            },
        )
        // Always there, also while nobody is: comments and reminders come with a POKYH account.
        if (backendStatus !is BackendStatus.NotStudent) {
            SettingsLinkItem(
                title = strings().common.blockedPeople,
                onClick = onOpenBlocked,
                trailing = if (blocked.isEmpty()) null else {
                    { StatusPill(blocked.size.toString(), PokyhDecorative.periwinkle(dark)) }
                },
            )
        }
        if (ids.isNotEmpty()) {
            SettingsFoldItem(title = t.technicalDetails, open = open, onToggle = { open = !open }) {
                ids.forEach { (label, value) -> DetailItem(label, value, mono = true) }
            }
        }
    }
}

/** A value beside its name, to copy. */
@Composable
private fun DetailItem(label: String, value: String, mono: Boolean = false) {
    SettingsItem(title = label, inline = true, value = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                value,
                style = if (mono) PokyhType.body.copy(fontSize = 14.sp, fontFamily = FontFamily.Monospace) else PokyhType.body.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold),
                color = PokyhTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            CopyButton(value, label)
        }
    }
}

/** Copies a value; the icon turns into a green tick for a moment, nothing else moves. */
@Composable
private fun CopyButton(value: String, label: String) {
    val clipboard = LocalClipboardManager.current
    var done by remember { mutableStateOf(false) }
    LaunchedEffect(done) {
        if (done) {
            kotlinx.coroutines.delay(1500)
            done = false
        }
    }
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .pressHighlight(source, CircleShape)
            .clickable(interactionSource = source, indication = null, onClickLabel = "$label ${strings().profile.copy}") {
                clipboard.setText(AnnotatedString(value))
                done = true
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (done) PokyhIcons.check else PokyhIcons.copy,
            contentDescription = if (done) strings().profile.copied else null,
            tint = if (done) Brand.success else PokyhTheme.colors.textTertiary,
            modifier = Modifier.size(16.dp),
        )
    }
}

// ── Accounts ────────────────────────────────────────────────────────────────

/**
 * An account saved on this phone: its picture
 * (ringed while it is the one signed in), its name with its badges, who it is, and its menu.
 */
@Composable
private fun AccountRow(
    account: SavedAccount,
    isActive: Boolean,
    isDefault: Boolean,
    hasPassword: Boolean,
    isSwitching: Boolean,
    isRefreshing: Boolean,
    isAnyBusy: Boolean,
    activeAuth: UntisImageAuth?,
    onClick: () -> Unit,
    onToggleDefault: () -> Unit,
    onRefresh: () -> Unit,
    onRename: () -> Unit,
    onSignOut: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = strings().profile
    val colors = PokyhTheme.colors
    val dark = colors.isDark
    val line = account.subtitle(parent = t.parent)
    val secondary = if (!account.nickname.isNullOrEmpty()) "${account.username} · $line" else line
    val source = remember { MutableInteractionSource() }
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = PokyhSpacing.sm)
                .clip(PokyhShapes.lg)
                .pressHighlight(source, PokyhShapes.lg)
                .clickable(interactionSource = source, indication = null, enabled = !isAnyBusy && !isActive, onClick = onClick)
                .padding(start = PokyhSpacing.md, end = PokyhSpacing.xs, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(44.dp).then(if (isActive) Modifier.background(Brand.accent, CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                // Only the *active* account's picture can load live — the session headers belong to
                // the signed-in user. Other rows show the copy stored the last time they were active.
                UntisAvatar(
                    rawImageUrl = if (isActive) account.imageUrl else null,
                    name = account.title,
                    auth = activeAuth,
                    cacheKey = avatarCacheKey(account.username),
                    size = if (isActive) 38.dp else 44.dp,
                    color = PokyhDecorative.periwinkle(dark).fill,
                    ink = PokyhDecorative.periwinkle(dark).ink,
                )
            }
            Column(Modifier.weight(1f)) {
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(account.title, style = SettingsType.rowTitle, color = colors.textPrimary)
                    if (isDefault) StatusPill(t.standard, PokyhDecorative.periwinkle(dark), icon = PokyhIcons.starFilled)
                    if (!hasPassword) StatusPill(t.needsPassword, PokyhDecorative.butter(dark))
                }
                Spacer(Modifier.height(2.dp))
                Text(secondary, style = SettingsType.rowHint, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            when {
                isSwitching || isRefreshing -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Brand.accent)
                isActive -> Icon(imageVector = PokyhIcons.check, contentDescription = t.activeAccount, tint = Brand.accent, modifier = Modifier.size(20.dp))
            }
            AccountOverflowMenu(
                isDefault = isDefault,
                hasPassword = hasPassword,
                enabled = !isAnyBusy,
                onToggleDefault = onToggleDefault,
                onRefresh = onRefresh,
                onRename = onRename,
                onSignOut = onSignOut,
                onRemove = onRemove,
            )
        }
    }
}

/** "Konto hinzufügen": the last row of the accounts, in the accent. */
@Composable
private fun AddAccountRow(onClick: () -> Unit) {
    ListRow(strings().profile.addAccount, PokyhTheme.colors.accentText, onClick) {
        Box(Modifier.size(44.dp).background(PokyhTheme.colors.accentTint, CircleShape), contentAlignment = Alignment.Center) {
            Icon(PokyhIcons.addAccount, contentDescription = null, tint = PokyhTheme.colors.accentText, modifier = Modifier.size(20.dp))
        }
    }
}

/** More accounts than one wants to scroll past: all of them, or the first few again. */
@Composable
private fun AllAccountsRow(count: Int, open: Boolean, onClick: () -> Unit) {
    val turn by animateFloatAsState(if (open) 180f else 0f, tween(PokyhMotion.durationFast), label = "allAccounts")
    ListRow(if (open) strings().account.less else strings().login.lockAll(count), PokyhTheme.colors.textPrimary, onClick) {
        Box(Modifier.size(44.dp).background(PokyhTheme.colors.cardAlt, CircleShape), contentAlignment = Alignment.Center) {
            Icon(PokyhIcons.expandMenu, contentDescription = null, tint = PokyhTheme.colors.textSecondary, modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = turn })
        }
    }
}

/** A row under the accounts, in their measures. */
@Composable
private fun ListRow(title: String, color: Color, onClick: () -> Unit, mark: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = PokyhSpacing.sm)
            .clip(PokyhShapes.lg)
            .pressHighlight(source, PokyhShapes.lg)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = PokyhSpacing.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        mark()
        Text(title, style = SettingsType.rowTitle, color = color, modifier = Modifier.weight(1f))
    }
}

/** The profile picture at full size on a dimmed backdrop; anywhere outside the portrait dismisses it. */
@Composable
internal fun AvatarViewerDialog(session: UserSession, onDismiss: () -> Unit) {
    val dismissSource = remember { MutableInteractionSource() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.82f))
                .clickable(interactionSource = dismissSource, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xl),
                modifier = Modifier.padding(PokyhSpacing.xxxl).popIn(),
            ) {
                UntisAvatar(
                    rawImageUrl = session.imageUrl,
                    name = session.personName ?: session.username,
                    auth = UntisImageAuth.of(session),
                    cacheKey = avatarCacheKey(session.username),
                    size = 280.dp,
                    color = PokyhDecorative.periwinkle(PokyhTheme.colors.isDark).fill,
                    ink = PokyhDecorative.periwinkle(PokyhTheme.colors.isDark).ink,
                )
                Text(text = session.personName ?: session.username, style = PokyhType.title2, color = Color.White)
            }
        }
    }
}


@Composable
private fun AccountOverflowMenu(
    isDefault: Boolean,
    hasPassword: Boolean,
    enabled: Boolean,
    onToggleDefault: () -> Unit,
    onRefresh: () -> Unit,
    onRename: () -> Unit,
    onSignOut: () -> Unit,
    onRemove: () -> Unit,
) {
    val t = strings().profile
    var expanded by remember { mutableStateOf(false) }
    Box {
        PokyhIconButton(
            icon = PokyhIcons.more,
            contentDescription = strings().common.more,
            onClick = { expanded = true },
            enabled = enabled,
            tint = PokyhTheme.colors.textSecondary,
            size = 32.dp,
            iconSize = 18.dp,
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(text = if (isDefault) t.unsetDefault else t.setDefault, style = PokyhType.body) },
                leadingIcon = { Icon(imageVector = if (isDefault) PokyhIcons.starEmpty else PokyhIcons.starFilled, contentDescription = null) },
                onClick = { expanded = false; onToggleDefault() },
            )
            DropdownMenuItem(
                text = { Text(t.refreshAccount, style = PokyhType.body) },
                leadingIcon = { Icon(PokyhIcons.refresh, contentDescription = null) },
                onClick = { expanded = false; onRefresh() },
            )
            DropdownMenuItem(
                text = { Text(t.rename, style = PokyhType.body) },
                leadingIcon = { Icon(PokyhIcons.edit, contentDescription = null) },
                onClick = { expanded = false; onRename() },
            )
            if (hasPassword) {
                DropdownMenuItem(
                    text = { Text(t.signOut, style = PokyhType.body) },
                    leadingIcon = { Icon(PokyhIcons.signOut, contentDescription = null) },
                    onClick = { expanded = false; onSignOut() },
                )
            }
            DropdownMenuItem(
                text = { Text(t.removeAccount, style = PokyhType.body, color = Brand.danger) },
                leadingIcon = { Icon(PokyhIcons.delete, contentDescription = null, tint = Brand.danger) },
                onClick = { expanded = false; onRemove() },
            )
        }
    }
}

// ── Dialogs ─────────────────────────────────────────────────────────────────

/**
 * The app's one confirmation dialog shape. Stock [AlertDialog] shows generic Material chrome —
 * its own radius, its own container color, its own button typography — so it's re-skinned here
 * once with the app's shape, surface and text buttons, and every confirmation goes through it.
 * One that takes something away ([danger]) has two real buttons instead, see [DangerDialog].
 */
@Composable
fun PokyhDialog(
    title: String,
    body: String?,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    danger: Boolean = false,
    confirmIcon: ImageVector? = null,
    dismissLabel: String? = I18n.s.common.cancel,
    extraAction: @Composable (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    /** Under the text, always in view: a field the question needs. */
    content: @Composable (() -> Unit)? = null,
) {
    if (danger) {
        DangerDialog(title, body, onDismiss, confirmLabel, onConfirm, confirmIcon, dismissLabel ?: strings().common.cancel, confirmEnabled, content)
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = PokyhShapes.xxl,
        containerColor = PokyhTheme.colors.surface,
        title = { Text(title, style = PokyhType.title3, color = PokyhTheme.colors.textPrimary) },
        text = if (body == null && content == null) null else {
            {
                Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.lg)) {
                    if (body != null) {
                        Text(body, style = PokyhType.callout, color = PokyhTheme.colors.textSecondary, modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()))
                    }
                    content?.invoke()
                }
            }
        },
        confirmButton = { PokyhTextButton(text = confirmLabel, enabled = confirmEnabled, onClick = onConfirm) },
        dismissButton = {
            Row {
                if (extraAction != null) extraAction()
                if (dismissLabel != null) {
                    PokyhTextButton(text = dismissLabel, color = PokyhTheme.colors.textSecondary, onClick = onDismiss)
                }
            }
        },
    )
}

/**
 * A question that takes something away, as the web's sheet asks it: wider than the system's dialog,
 * so that leaving it and doing it fit beside each other ([AnswerRow]). It stays above the keyboard
 * and scrolls as a whole where it is higher than what is left of the screen.
 */
@Composable
private fun DangerDialog(
    title: String,
    body: String?,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    confirmIcon: ImageVector?,
    dismissLabel: String,
    confirmEnabled: Boolean,
    content: @Composable (() -> Unit)?,
) {
    val colors = PokyhTheme.colors
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(
            Modifier
                .safeDrawingPadding()
                .padding(horizontal = PokyhSpacing.lg, vertical = PokyhSpacing.sm)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .clip(PokyhShapes.xxl)
                .background(colors.surface)
                .verticalScroll(rememberScrollState())
                .padding(PokyhSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(PokyhSpacing.lg),
        ) {
            Text(title, style = PokyhType.title3, color = colors.textPrimary)
            if (body != null) Text(body, style = PokyhType.callout, color = colors.textSecondary)
            content?.invoke()
            AnswerRow(cancel = dismissLabel, onCancel = onDismiss, confirm = confirmLabel, onConfirm = onConfirm, icon = confirmIcon, enabled = confirmEnabled, modifier = Modifier.padding(top = PokyhSpacing.xs))
        }
    }
}
