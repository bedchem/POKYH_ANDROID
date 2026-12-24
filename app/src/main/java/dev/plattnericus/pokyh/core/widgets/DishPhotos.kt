package dev.plattnericus.pokyh.core.widgets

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The photos the Mensa's widgets show, kept as files of their own: a widget is drawn without the
 * app and often without a network. Only what a placed widget shows is fetched, once per photo.
 */
internal object DishPhotos {
    private const val KEPT = 8

    private fun file(context: Context, url: String): File {
        val name = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
        return File(File(context.filesDir, "widget-dishes"), "$name.jpg")
    }

    fun kept(context: Context, url: String): File? = file(context, url).takeIf { it.length() > 0 }

    suspend fun fetch(context: Context, url: String): File? = withContext(Dispatchers.IO) {
        try {
            val request = ImageRequest.Builder(context).data(DishImages.url(url, DishImages.TABLE)).allowHardware(false).size(DishImages.TABLE).build()
            val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap() ?: return@withContext null
            val to = file(context, url)
            to.parentFile?.mkdirs()
            // Written beside it and moved: a widget never reads half a photo.
            val half = File.createTempFile("dish", null, to.parentFile)
            half.outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 86, it) }
            if (!half.renameTo(to)) half.delete()
            to.parentFile?.listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEPT)?.forEach { it.delete() }
            to.takeIf { it.length() > 0 }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
