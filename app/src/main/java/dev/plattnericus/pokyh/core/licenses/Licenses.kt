package dev.plattnericus.pokyh.core.licenses

import android.content.Context

// What POKYH is built from and on what terms: shown under Einstellungen → Über & Rechtliches →
// Lizenzen. The texts are in assets/licenses. LicensesTest fails when a library of
// gradle/libs.versions.toml is missing here.

/** A licence, with its text in assets/licenses where it is the same for every work under it. */
enum class License(val title: String) {
    Apache("Apache License 2.0"),
    Ofl("SIL Open Font License 1.1"),
    Mit("MIT License"),
    Bsd("BSD 3-Clause License"),
}

/** One work of others in the app: [file] is its licence text in assets/licenses, [groups] its Maven groups. */
class LicensedWork(val name: String, val by: String, val license: License, val file: String, val groups: List<String> = emptyList())

private const val APACHE = "Apache-2.0.txt"

private fun library(name: String, by: String, vararg groups: String) = LicensedWork(name, by, License.Apache, APACHE, groups.toList())

object Licenses {
    /** Fonts and pictures. */
    val art = listOf(
        LicensedWork("Plus Jakarta Sans", "The Plus Jakarta Sans Project Authors", License.Ofl, "PlusJakartaSans-OFL.txt"),
        LicensedWork("Grandstander", "The Grandstander Project Authors", License.Ofl, "Grandstander-OFL.txt"),
        LicensedWork("Young Serif", "The Young Serif Project Authors", License.Ofl, "YoungSerif-OFL.txt"),
        LicensedWork("Phosphor Icons", "Phosphor Icons", License.Mit, "Phosphor-MIT.txt"),
        LicensedWork("Emojibase", "Miles Johnson", License.Mit, "Emojibase-MIT.txt"),
    )

    /** The libraries; a group covers the ones under it (androidx covers androidx.core). */
    val libraries = listOf(
        library("AndroidX, Jetpack Compose", "The Android Open Source Project", "androidx"),
        library("Accompanist", "Google", "com.google.accompanist"),
        library("Dagger, Hilt", "The Dagger Authors", "com.google.dagger"),
        library("Guava, Gson, Error Prone", "Google", "com.google.guava", "com.google.code.gson", "com.google.errorprone", "com.google.code.findbugs"),
        library("Tink", "Google", "com.google.crypto.tink"),
        LicensedWork("Protocol Buffers", "Google", License.Bsd, "Protobuf-BSD.txt"),
        library("Kotlin, kotlinx, Compose Multiplatform", "JetBrains", "org.jetbrains"),
        library("OkHttp, Okio", "Square", "com.squareup"),
        library("Coil", "Coil Contributors", "io.coil-kt"),
        library("ZXing", "The ZXing Authors", "com.google.zxing"),
        library("ZXing Android Embedded", "The ZXing Authors, Journey Mobile", "com.journeyapps"),
        library("UnifiedPush", "UnifiedPush", "org.unifiedpush"),
        library("JSpecify, Jakarta Inject, javax.inject", "The JSpecify Authors, Eclipse Foundation, The JSR-330 Expert Group", "org.jspecify", "jakarta.inject", "javax.inject"),
    )

    fun text(context: Context, work: LicensedWork): String =
        context.assets.open("licenses/" + work.file).bufferedReader().use { it.readText() }
}
