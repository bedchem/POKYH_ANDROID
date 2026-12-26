package dev.plattnericus.pokyh.ui.components

import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import dev.plattnericus.pokyh.ui.theme.PokyhRadius
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhMotion
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType

private val FieldRadius = PokyhRadius.lg
internal val FieldShape = RoundedCornerShape(FieldRadius)

/** As tall as a finger and a line of text need, everywhere. */
private val FieldHeight = 54.dp

/** The keyboard moves no more once it has kept its height for this long. */
private const val KEYBOARD_STANDS_MS = 60L

/**
 * What every field stands on, whether it is written in or opens a choice: one tone and one corner on
 * every page, card and sheet. Written in, it gets a [ring] round it (red when something is wrong with
 * it) and keeps its tone.
 */
@Composable
fun Modifier.fieldSurface(ring: Color? = null): Modifier {
    val line by animateColorAsState(ring ?: Color.Transparent, tween(PokyhMotion.durationFast), label = "fieldRing")
    return this
        .drawBehind {
            if (line.alpha <= 0f) return@drawBehind
            val r = 1.dp.toPx()
            drawRoundRect(line, Offset(-r, -r), Size(size.width + 2 * r, size.height + 2 * r), CornerRadius(FieldRadius.toPx() + r), style = Stroke(2 * r))
        }
        .background(PokyhTheme.colors.field, FieldShape)
}

/**
 * The app's one text input: the label over it, the field on its [fieldSurface], and under it what is
 * wrong with it.
 *
 * Built on [BasicTextField] rather than Material's `OutlinedTextField`, because every screen
 * that used the stock field ended up overriding its border colors to transparent and then
 * drawing its own background anyway — four screens, four slightly different results.
 */
@Composable
fun PokyhTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    label: String? = null,
    leadingIcon: ImageVector? = null,
    trailing: @Composable (() -> Unit)? = null,
    isPassword: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    focusRequester: FocusRequester? = null,
    /** With [isPassword]: show the password in plain text (the eye button beside it). */
    passwordVisible: Boolean = false,
    /** Told when the field gains or loses the focus. */
    onFocusChange: ((Boolean) -> Unit)? = null,
    /** Shown under the field in the danger ink, the ring red (the web's `error`). */
    error: String? = null,
    /** What the phone may fill in here (a password manager). */
    contentType: androidx.compose.ui.autofill.ContentType? = null,
    /** Told where the input itself is, without its label. */
    onPlaced: ((androidx.compose.ui.layout.LayoutCoordinates) -> Unit)? = null,
) {
    val colors = PokyhTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    if (onFocusChange != null) {
        androidx.compose.runtime.LaunchedEffect(focused) { onFocusChange(focused) }
    }
    // By itself only the line with the cursor stays above the keyboard, and a tall field is cut in two.
    val whole = remember { BringIntoViewRequester() }
    if (!singleLine) {
        val keyboard = WindowInsets.ime
        val density = LocalDensity.current
        LaunchedEffect(focused) {
            if (focused) snapshotFlow { keyboard.getBottom(density) }.collectLatest { delay(KEYBOARD_STANDS_MS); whole.bringIntoView() }
        }
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (label != null) {
            Text(label, style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold), color = colors.textSecondary, modifier = Modifier.padding(start = 4.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onPlaced != null) Modifier.onGloballyPositioned(onPlaced) else Modifier)
                .bringIntoViewRequester(whole)
                .fieldSurface(ring = if (error != null) Brand.danger else if (focused) Brand.accent else null)
                .defaultMinSize(minHeight = FieldHeight)
                .padding(horizontal = 16.dp, vertical = if (singleLine) 0.dp else 15.dp),
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.md),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (focused) colors.accentText else colors.textTertiary,
                    modifier = Modifier.size(20.dp),
                )
            }
            // In a tall field the hint stands where the writing begins, not in the middle.
            Box(Modifier.weight(1f), contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart) {
                if (value.isEmpty() && placeholder != null) {
                    Text(placeholder, style = PokyhType.body.copy(fontSize = 16.sp), color = colors.textTertiary, maxLines = if (singleLine) 1 else Int.MAX_VALUE, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = singleLine,
                    minLines = minLines,
                    textStyle = PokyhType.body.copy(fontSize = 16.sp, color = colors.textPrimary),
                    cursorBrush = SolidColor(Brand.accent),
                    visualTransformation = if (isPassword && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    interactionSource = interactionSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        // A field that says its name only inside is told apart by it also when it is filled in.
                        .semantics {
                            if (contentType != null) this.contentType = contentType
                            if (label == null && placeholder != null) contentDescription = placeholder
                        }
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
                )
            }
            if (trailing != null) trailing()
        }
        if (error != null) {
            Text(error, style = PokyhType.footnote.copy(fontWeight = FontWeight.Medium), color = colors.dangerText, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

