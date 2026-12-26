package dev.plattnericus.pokyh.core.widgets

import dev.plattnericus.pokyh.core.calm.Work
import android.content.Context
import android.graphics.Bitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import dev.plattnericus.pokyh.core.images.DishImages
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

/**
 * The photos the Mensa's widgets show, kept as files of their own: a widget is drawn without the
 * app and often without a network. Only what a placed widget shows is fetched, once per photo.
 */
internal object DishPhotos {
    private const val KEPT = 12

    private fun file(context: Context, url: String): File {
        val name = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
        return File(File(context.filesDir, "widget-dishes"), "$name.png")
    }

    fun kept(context: Context, url: String): File? = file(context, url).takeIf { it.length() > 0 }

    fun keep(context: Context, url: String, image: Bitmap): File? {
        val to = file(context, url)
        to.parentFile?.mkdirs()
        // Written beside it and moved: a widget never reads half a photo. As PNG: the plates are cut out.
        val half = File.createTempFile("dish", null, to.parentFile)
        half.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!half.renameTo(to)) half.delete()
        to.parentFile?.listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEPT)?.forEach { it.delete() }
        return to.takeIf { it.length() > 0 }
    }

    /** In the size Home shows it, which is often on this phone already; without a network any other one will do. */
    suspend fun fetch(context: Context, url: String): File? = withContext(Work.waiting) {
        try {
            val image = listOf(DishImages.CARD, DishImages.TABLE, DishImages.PLATE).firstNotNullOfOrNull { px ->
                val request = ImageRequest.Builder(context).data(DishImages.url(url, px)).allowHardware(false).size(px).build()
                (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
            } ?: return@withContext null
            keep(context, url, image)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
