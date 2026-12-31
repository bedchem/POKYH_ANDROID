package dev.plattnericus.pokyh.ui.mensa

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalConfiguration
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.components.SkeletonBlock
import coil3.request.ImageRequest
import coil3.compose.LocalPlatformContext
import coil3.SingletonImageLoader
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
import dev.plattnericus.pokyh.core.calm.HoldOpening
import dev.plattnericus.pokyh.core.images.DishImages
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhTheme

/** 12 % of the photo's longer side, at most 40dp: the same round corner on wide and tall photos. */
private object PhotoCorner : CornerSize {
    override fun toPx(shapeSize: Size, density: Density): Float =
        minOf(maxOf(shapeSize.width, shapeSize.height) * 0.12f, with(density) { 40.dp.toPx() })
}

private val PhotoShape = RoundedCornerShape(PhotoCorner)

/** Whether a large photo stands beside its words, as on the website, instead of above them. */
@Composable
internal fun photoBeside(): Boolean = LocalConfiguration.current.screenWidthDp >= 720

/**
 * As large as a large photo gets. Phones are narrower than that; above its words on a small tablet it
 * would fill the screen, and beside them on a phone on its side it would be taller than the bar leaves.
 */
@Composable
internal fun photoMost(): Dp {
    val window = LocalConfiguration.current
    return when {
        photoBeside() -> (window.screenHeightDp - 120).coerceAtLeast(200).dp
        window.screenWidthDp >= 600 -> minOf(440f, window.screenHeightDp * 0.42f).dp
        else -> 440.dp
    }
}

/** The name beside or below a large photo: larger where there is room, as on the website. */
@Composable
internal fun photoTitle(): Float = (LocalConfiguration.current.screenWidthDp * 0.043f).coerceIn(32f, 56f)

/**
 * A dish's photo, whole and centred in a square, everywhere in the app (the web's
 * `components/mensa/DishPhoto.tsx`). Its corners are rounded: that shows on a photo with a
 * background of its own, while POKYH's plates on a transparent ground stay clear of the corners
 * and keep their shape. Wide and tall photos keep their shape, small ones are scaled up. Without
 * a photo, or when it can't be loaded, a quiet tile. The width comes from [modifier]; [px] is
 * the size it is loaded at ([DishImages]). Until it is in, a smaller copy that was drawn before (the
 * one on the card tapped) stands in its place, as large; without one a large photo shows its plate.
 * That smaller copy also stays when the large one can't be loaded.
 */
@Composable
fun DishPhoto(url: String?, modifier: Modifier = Modifier, px: Int = DishImages.PLATE, contentDescription: String? = null) {
    var failed by remember(url) { mutableStateOf(false) }
    // Width by height, known once the photo is there.
    var shape by remember(url) { mutableFloatStateOf(1f) }
    fun measure(size: Size?) {
        if (size != null && size.isSpecified && size.width > 0f && size.height > 0f) shape = size.width / size.height
    }
    val context = LocalPlatformContext.current
    val address = DishImages.url(url, px)
    val drawn = remember(address) {
        val memory = SingletonImageLoader.get(context).memoryCache
        val keys = memory?.keys.orEmpty()
        // A key may outlive its picture: only one that still has it counts.
        listOfNotNull(address).plus(url?.let { DishImages.smaller(it, px) }.orEmpty())
            .firstNotNullOfOrNull { a -> keys.firstOrNull { it.key == a && memory?.get(it) != null } }
    }
    val request = remember(address) {
        ImageRequest.Builder(context).data(address).placeholderMemoryCacheKey(drawn)
            .error { drawn?.let { key -> SingletonImageLoader.get(context).memoryCache?.get(key)?.image } }
            .build()
    }
    var plate by remember(address) { mutableStateOf(px >= DishImages.TABLE && drawn == null) }
    var there by remember(address) { mutableStateOf(url.isNullOrBlank()) }
    HoldOpening { there }
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        if (url.isNullOrBlank() || failed) {
            Box(
                Modifier.fillMaxSize().clip(PhotoShape).background(PokyhTheme.colors.cardAlt),
                contentAlignment = Alignment.Center,
            ) {
                Icon(PokyhIcons.mensa, contentDescription = null, tint = PokyhTheme.colors.textTertiary, modifier = Modifier.fillMaxSize(0.36f))
            }
        } else {
            if (plate) Box(Modifier.fillMaxSize().clip(PokyhShapes.pill)) { SkeletonBlock(height = 900.dp, shape = PokyhShapes.pill) }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                onLoading = { measure(it.painter?.intrinsicSize) },
                onSuccess = { measure(it.painter.intrinsicSize); plate = false; there = true },
                onError = { if (it.painter == null) failed = true; there = true },
                // The image takes its own shape inside the square, so the rounding sits on its real corners.
                modifier = Modifier.aspectRatio(shape).clip(PhotoShape),
            )
        }
    }
}
