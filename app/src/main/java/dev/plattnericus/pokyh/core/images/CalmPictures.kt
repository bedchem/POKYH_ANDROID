package dev.plattnericus.pokyh.core.images

import coil3.ImageLoader
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import dev.plattnericus.pokyh.core.calm.Calm

/**
 * A picture is unpacked once nothing on the screen moves ([Calm]): it goes to the graphics chip the
 * same way as the frames do, and those would wait for it. One that is in memory never comes by here.
 */
internal object CalmPictures : Decoder.Factory {
    override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? {
        // This one is the first in the list; whoever is after it does the work.
        val next = imageLoader.components.newDecoder(result, options, imageLoader, 1)?.first ?: return null
        return Decoder {
            Calm.await()
            next.decode()
        }
    }
}
