package dev.plattnericus.pokyh.core.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dagger.hilt.android.EntryPointAccessors
import dev.plattnericus.pokyh.core.notifications.NotificationRoute
import dev.plattnericus.pokyh.ui.theme.Brand
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal fun Context.widgetGraph(): WidgetEntryPoint = EntryPointAccessors.fromApplication(applicationContext, WidgetEntryPoint::class.java)

/** A tap opens the app on [route] in the account the widget shows, after the lock screen. */
@Composable
internal fun GlanceModifier.opens(route: String, owner: String): GlanceModifier =
    clickable(actionStartActivity(NotificationRoute.intent(LocalContext.current, route, owner.ifEmpty { null })))

/** The widgets' own card: a title in the accent, something small beside it, the content below. */
@Composable
internal fun WidgetFrame(title: String, route: String, owner: String, trailing: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        GlanceModifier.fillMaxSize().background(GlanceTheme.colors.background).cornerRadius(20.dp).padding(14.dp).opens(route, owner),
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, maxLines = 1, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ColorProvider(Brand.accent)))
            Spacer(GlanceModifier.defaultWeight())
            if (trailing != null) Text(trailing, maxLines = 1, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onSurfaceVariant))
        }
        Spacer(GlanceModifier.height(8.dp))
        content()
    }
}

@Composable
internal fun WidgetNote(text: String) = Text(text, style = TextStyle(fontSize = 14.sp, color = GlanceTheme.colors.onSurfaceVariant))

/** A line with something small under it. */
@Composable
internal fun WidgetLine(title: String, detail: String?, modifier: GlanceModifier = GlanceModifier, strong: Boolean = false) {
    Column(modifier) {
        Text(title, maxLines = 1, style = TextStyle(fontSize = 14.sp, fontWeight = if (strong) FontWeight.Bold else FontWeight.Medium, color = GlanceTheme.colors.onBackground))
        if (!detail.isNullOrEmpty()) Text(detail, maxLines = 1, style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.onSurfaceVariant))
    }
}

private val clock: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

internal fun clockOf(epochMs: Long): String = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(clock)
