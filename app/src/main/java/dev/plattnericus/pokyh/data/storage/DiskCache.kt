package dev.plattnericus.pokyh.data.storage

import dev.plattnericus.pokyh.core.calm.Work
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persistenter JSON-Cache auf der Platte — überlebt App-Neustarts und dient als Offline-Fallback,
 * wenn das Netz nicht erreichbar ist. Android-Pendant zu iOS' `DiskCache` (DiskCache.swift).
 *
 * Sicherheit: speichert ausschließlich fachliche Daten (Stundenplan/Noten), NIE Zugangsdaten —
 * Passwörter bleiben in [SecureCredentialStore]. `filesDir` ist app-sandboxed.
 *
 * Schlüssel-Konvention der Aufrufer (hier nicht hartkodiert, nur dokumentiert):
 * - `"tt-<studentId>-<yyyy-MM-dd>"` — Stundenplan eines Tages
 * - `"grades-<studentId>-<year>"` — Noten eines Schuljahrs
 * - `"session-<username>"` — zwischengespeicherte Session-Daten
 */
@Singleton
class DiskCache @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val dir = File(context.filesDir, "offline").apply { mkdirs() }

    private fun fileFor(key: String): File {
        val safe = key.map { if (it.isLetterOrDigit()) it else '_' }.joinToString(separator = "")
        return File(dir, "$safe.json")
    }

    private val forgetting = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    /** [then] runs whenever stored copies are deleted, so nobody goes on with one from memory. */
    fun onForget(then: () -> Unit) { forgetting.add(then) }

    /** Copies were deleted, here or by "Cache leeren". */
    fun forgotten() = forgetting.forEach { it() }

    /** The stored copy is still what the server says: only its date moves. False when there is none. */
    suspend fun touch(key: String): Boolean = withContext(Work.waiting) { fileFor(key).setLastModified(System.currentTimeMillis()) }

    suspend fun <T> write(key: String, value: T, serializer: KSerializer<T>) = withContext(Work.waiting) {
        try {
            val encoded = json.encodeToString(serializer, value)
            val target = fileFor(key)
            val tmp = File(dir, "${target.name}.tmp")
            tmp.writeText(encoded, Charsets.UTF_8)
            tmp.renameTo(target)
        } catch (_: Exception) {
            // Best-effort — ein fehlgeschlagenes Schreiben soll den Aufrufer nicht crashen.
        }
    }

    /**
     * Removes what was stored for an account that left the phone: every copy whose key names one of
     * its [owners] (user name, student id) as a part of its own.
     */
    suspend fun forget(owners: Collection<String>) = withContext(Work.waiting) {
        forgotten()
        val marks = owners.filter { it.isNotBlank() }.map { "_" + fileFor(it).name.removeSuffix(".json") + "_" }
        dir.listFiles()?.filter { file -> marks.any { ("_" + file.name.substringBefore(".json") + "_").contains(it, ignoreCase = true) } }?.forEach { it.delete() }
    }

    /**
     * Wann der Eintrag geschrieben wurde (Epoch-Millis), oder null, wenn es ihn nicht gibt.
     *
     * Kommt aus `File.lastModified()` statt aus einem Zeitstempel IM JSON — damit ändert sich
     * das Dateiformat nicht, und bestehende Einträge (Session, Widget-Snapshots) bleiben lesbar.
     * Der Wert wird nur für die "Stand …"-Anzeige gebraucht, und dafür ist die Dateizeit genau
     * richtig: sie ist der Moment, in dem diese Kopie entstanden ist.
     */
    suspend fun savedAt(key: String): Long? = withContext(Work.waiting) {
        val file = fileFor(key)
        if (!file.exists()) return@withContext null
        file.lastModified().takeIf { it > 0L }
    }

    suspend fun <T> read(key: String, serializer: KSerializer<T>): T? = withContext(Work.waiting) {
        val file = fileFor(key)
        if (!file.exists()) return@withContext null
        try {
            json.decodeFromString(serializer, file.readText(Charsets.UTF_8))
        } catch (_: SerializationException) {
            null
        } catch (_: IOException) {
            null
        }
    }
}
