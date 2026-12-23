package dev.plattnericus.pokyh.ui.mensa

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.plattnericus.pokyh.core.images.DishImages
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhTheme

/** 12 % of the photo's longer side, at most 40dp: the same round corner on wide and tall photos. */
private object PhotoCorner : CornerSize {
    override fun toPx(shapeSize: Size, density: Density): Float =
        minOf(maxOf(shapeSize.width, shapeSize.height) * 0.12f, with(density) { 40.dp.toPx() })
}

private val PhotoShape = RoundedCornerShape(PhotoCorner)

/**
 * A dish's photo, whole and centred in a square, everywhere in the app (the web's
 * `components/mensa/DishPhoto.tsx`). Its corners are rounded: that shows on a photo with a
 * background of its own, while POKYH's plates on a transparent ground stay clear of the corners
 * and keep their shape. Wide and tall photos keep their shape, small ones are scaled up. Without
 * a photo, or when it can't be loaded, a quiet tile. The width comes from [modifier]; [px] is
 * the size it is loaded at ([DishImages]).
 */
@Composable
fun DishPhoto(url: String?, modifier: Modifier = Modifier, px: Int = DishImages.PLATE, contentDescription: String? = null) {
    var failed by remember(url) { mutableStateOf(false) }
    // Width by height, known once the photo is there.
    var shape by remember(url) { mutableFloatStateOf(1f) }
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        if (url.isNullOrBlank() || failed) {
            Box(
                Modifier.fillMaxSize().clip(PhotoShape).background(PokyhTheme.colors.cardAlt),
                contentAlignment = Alignment.Center,
            ) {
                Icon(PokyhIcons.mensa, contentDescription = null, tint = PokyhTheme.colors.textTertiary, modifier = Modifier.fillMaxSize(0.36f))
            }
        } else {
            AsyncImage(
                model = DishImages.url(url, px),
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                onSuccess = {
                    val size = it.painter.intrinsicSize
                    if (size.isSpecified && size.width > 0f && size.height > 0f) shape = size.width / size.height
                },
                onError = { failed = true },
                // The image takes its own shape inside the square, so the rounding sits on its real corners.
                modifier = Modifier.aspectRatio(shape).clip(PhotoShape),
            )
        }
    }
}
