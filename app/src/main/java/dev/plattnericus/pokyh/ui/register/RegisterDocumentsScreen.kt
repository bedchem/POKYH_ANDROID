package dev.plattnericus.pokyh.ui.register

import dev.plattnericus.pokyh.ui.components.PokyhPullRefresh
import dev.plattnericus.pokyh.ui.theme.PokyhPage
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.text.HtmlCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.data.model.RegisterDocumentEntry
import dev.plattnericus.pokyh.ui.components.ErrorStateView
import dev.plattnericus.pokyh.ui.components.ListSkeleton
import dev.plattnericus.pokyh.ui.components.PokyhCard
import dev.plattnericus.pokyh.ui.components.PokyhPrimaryButton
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

/** The register's text (cleaned HTML) as plain lines: tags out, line breaks kept. */
private fun plain(html: String): String =
    HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().replace(Regex("\n{3,}"), "\n\n").trim()

/**
 * What the school hands out in the register, as the website's /documents: the grades PDF (every
 * school), the report card once the school publishes it, and the school documents where the
 * school has any. A part the school does not have is not shown.
 */
@Composable
fun RegisterDocumentsScreen(onNavigateBack: () -> Unit, viewModel: RegisterPlacesViewModel = hiltViewModel()) {
    val st by viewModel.documents.collectAsStateWithLifecycle()
    val viewing by viewModel.viewing.collectAsStateWithLifecycle()
    val link by viewModel.link.collectAsStateWithLifecycle()
    val t = strings().register
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    LaunchedEffect(Unit) { viewModel.loadDocuments() }
    LaunchedEffect(link) {
        link?.let { runCatching { uri.openUri(it) } }
        viewModel.linkOpened()
    }

    PokyhPage(
        topBar = { PokyhTopBar(title = t.documents, eyebrow = t.docSubtitle, nav = TopBarNav.Back(onNavigateBack)) },
    ) { inner ->
        val refreshing by viewModel.pull.refreshing.collectAsStateWithLifecycle()
        PokyhPullRefresh(refreshing, viewModel.pull::down, Modifier.padding(inner)) { Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = PokyhSpacing.screenH).padding(bottom = PokyhSpacing.xxxl),
            verticalArrangement = Arrangement.spacedBy(PokyhSpacing.md),
        ) {
            val tone = PokyhDecorative.periwinkle(PokyhTheme.colors.isDark)
            Column(
                Modifier.fillMaxWidth().background(tone.fill, PokyhShapes.lg).padding(PokyhSpacing.card),
                verticalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
            ) {
                Text(t.reportTitle, style = PokyhType.callout.copy(fontWeight = FontWeight.Bold), color = tone.ink)
                Text(t.reportText, style = PokyhType.footnote, color = tone.ink)
                PokyhPrimaryButton(text = t.reportOpen, icon = PokyhIcons.filePdf, loading = st.opening == "report", enabled = st.opening == null, onClick = viewModel::openReport)
            }
            st.openFailed?.let { Text(it, style = PokyhType.footnote, color = Brand.danger) }

            when {
                st.loading -> ListSkeleton(rows = 3)
                st.error != null -> ErrorStateView(message = st.error!!, onRetry = viewModel.pull::down)
                else -> {
                    st.certificate?.let { html ->
                        Text(t.certificate, style = PokyhType.callout.copy(fontWeight = FontWeight.Bold), color = PokyhTheme.colors.textPrimary, modifier = Modifier.padding(top = PokyhSpacing.sm))
                        PokyhCard { SelectionContainer { Text(plain(html), style = PokyhType.callout, color = PokyhTheme.colors.textPrimary) } }
                    }
                    st.documents?.topics.orEmpty().forEach { topic ->
                        Text(topic.title.ifBlank { t.schoolDocuments }, style = PokyhType.callout.copy(fontWeight = FontWeight.Bold), color = PokyhTheme.colors.textPrimary, modifier = Modifier.padding(top = PokyhSpacing.sm))
                        PokyhCard {
                            topic.entries.forEachIndexed { i, e ->
                                DocumentRow(e, opening = st.opening == "doc:${e.id}", onOpen = { viewModel.openDocument(e) })
                                if (i < topic.entries.lastIndex) Box(Modifier.fillMaxWidth().padding(vertical = PokyhSpacing.sm).size(1.dp).background(PokyhTheme.colors.separator))
                            }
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
private fun DocumentRow(entry: RegisterDocumentEntry, opening: Boolean, onOpen: () -> Unit) {
    val t = strings().register
    var open by remember { mutableStateOf(false) }
    val tone = PokyhDecorative.butter(PokyhTheme.colors.isDark)
    val icon = when (entry.type) { "file" -> PokyhIcons.file; "link" -> PokyhIcons.openOut; else -> PokyhIcons.document }
    Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xs)) {
        Row(
            Modifier.fillMaxWidth().clickable { if (entry.type == "text") open = !open else onOpen() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.md),
        ) {
            Box(Modifier.size(40.dp).background(tone.fill, PokyhShapes.md), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = tone.ink, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(entry.title, style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = PokyhTheme.colors.textPrimary)
                val meta = listOf(entry.typeName, entry.changed.takeIf { it.isNotBlank() }?.let { t.changed(it) }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
                if (meta.isNotBlank()) Text(meta, style = PokyhType.caption, color = PokyhTheme.colors.textSecondary)
            }
            when {
                opening -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = PokyhTheme.colors.textSecondary)
                entry.type == "text" -> Text(if (open) t.docHide else t.docShow, style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold), color = PokyhTheme.colors.accentText)
                else -> Icon(PokyhIcons.chevronRight, contentDescription = null, tint = PokyhTheme.colors.textTertiary, modifier = Modifier.size(18.dp))
            }
        }
        if (open && entry.text != null) {
            SelectionContainer { Text(plain(entry.text), style = PokyhType.callout, color = PokyhTheme.colors.textPrimary, modifier = Modifier.padding(start = 52.dp)) }
        }
    }
}
