package dev.plattnericus.pokyh.core.util

import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private val formats = ConcurrentHashMap<Pair<String, Locale>, DateTimeFormatter>()

/**
 * The formatter of a [pattern], built once: reading a pattern takes longer than writing a date with
 * it, and a list asks for one on every row it draws.
 */
fun dateFormat(pattern: String, locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): DateTimeFormatter {
    val key = pattern to locale
    return formats[key] ?: DateTimeFormatter.ofPattern(pattern, locale).also { formats[key] = it }
}
