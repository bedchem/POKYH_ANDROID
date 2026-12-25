import java.io.FileInputStream
import java.util.Properties

// AGP 9's built-in Kotlin compilation is used instead of the standalone
// org.jetbrains.kotlin.android plugin (KGP explicitly refuses to apply itself under AGP 9+ —
// "no longer required since AGP 9.0"). The Kotlin/KSP versions built-in Kotlin actually uses
// are raised via a buildscript classpath override in the ROOT build.gradle.kts (AGP 9's
// documented mechanism — see https://kotl.in/gradle/agp-built-in-kotlin), matching the
// Kotlin catalog version so kotlin-stdlib metadata (pulled in transitively by the Compose BOM)
// doesn't outrun what the bundled compiler can read.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Local secrets — see local.properties.example. Never committed.
val localProperties = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) FileInputStream(f).use { load(it) }
}
fun prop(key: String): String? = localProperties.getProperty(key) ?: System.getenv(key)

fun stringField(value: String): String = "\"" + value.replace("\"", "\\\"") + "\""

fun secret(key: String): String = stringField(prop(key) ?: "")

// An empty entry in local.properties counts as unset.
fun setting(key: String, default: String): String = prop(key)?.trim()?.takeIf { it.isNotEmpty() } ?: default

// Release version. The release workflow sets POKYH_VERSION_NAME from the GitHub release tag
// (v2.0.1 -> 2.0.1), so the APK always carries the version the in-app updater compares that tag
// against. The fallback is for local builds; keep it at the latest release. versionCode is
// derived so it can't be forgotten (2.0.1 -> 20001); it has to stay above the Flutter app's
// versionCode 1.
val appVersionName = setting("POKYH_VERSION_NAME", "2.2.5")
val appVersionCode = Regex("""(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)""").matchEntire(appVersionName)
    ?.groupValues?.drop(1)?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 }
    ?.let { (major, minor, patch) ->
        // Above 99 the next minor/major would get the same versionCode (2.1.100 == 2.2.0).
        if (minor > 99 || patch > 99) {
            throw GradleException("POKYH_VERSION_NAME \"$appVersionName\": minor and patch must be 0-99.")
        }
        major * 10_000 + minor * 100 + patch
    }
    ?: throw GradleException("POKYH_VERSION_NAME must look like 2.2.0 (X.Y.Z, no leading v), got \"$appVersionName\".")

// Overridable so a build can point at a staging backend or a fork's releases.
val backendUrl = setting("POKYH_BACKEND_URL", "https://api.pokyh.com").trimEnd('/')
if (!backendUrl.startsWith("https://") && !backendUrl.startsWith("http://")) {
    throw GradleException("POKYH_BACKEND_URL must start with https:// or http://, got \"$backendUrl\".")
}
// The website the app links to (legal pages, shared comments) and whose links it opens.
val siteUrl = setting("POKYH_SITE_URL", "https://www.pokyh.com").trimEnd('/')
if (!siteUrl.startsWith("https://")) {
    throw GradleException("POKYH_SITE_URL must start with https://, got \"$siteUrl\".")
}
val supportEmail = setting("POKYH_SUPPORT_EMAIL", "contact@pokyh.com")
// A typo here doesn't fail anywhere visible: the updater reads GitHub's 404 as "no release".
val updateRepo = setting("POKYH_UPDATE_REPO", "bedchem/POKYH_ANDROID")
if (!Regex("""[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+""").matches(updateRepo)) {
    throw GradleException("POKYH_UPDATE_REPO must be owner/name, got \"$updateRepo\".")
}

// Where the release goes: "github" (default; the in-app updater installs new releases) or "play"
// (Google Play updates it: no updater and no REQUEST_INSTALL_PACKAGES, which Play only allows
// for apps whose core purpose is installing apps). Build the Play bundle with
// POKYH_STORE=play gradlew :app:bundleRelease.
val distribution = setting("POKYH_STORE", "github")
if (distribution != "github" && distribution != "play") {
    throw GradleException("POKYH_STORE must be github or play, got \"$distribution\".")
}

android {
    namespace = "dev.plattnericus.pokyh"
    // 37.2: Compose 1.13 and Coil 3.7 need at least 37.1. targetSdk stays the major version.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // The Flutter app's ID rather than the namespace: this app installs as an update over
        // the old one instead of next to it. Changing it would split users into a second app.
        applicationId = "dev.plattnericus.project"
        minSdk = 26
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName

        buildConfigField("String", "BACKEND_API_KEY", secret("POKYH_API_KEY"))
        buildConfigField("String", "BACKEND_SERVER_KEY", secret("POKYH_SERVER_KEY"))
        buildConfigField("String", "BACKEND_BASE_URL", stringField(backendUrl))
        buildConfigField("String", "SITE_URL", stringField(siteUrl))
        buildConfigField("String", "SUPPORT_EMAIL", stringField(supportEmail))
        // The hosts whose links open the app (AndroidManifest.xml).
        manifestPlaceholders["siteHost"] = siteUrl.removePrefix("https://").substringBefore('/')
        manifestPlaceholders["backendHost"] = backendUrl.substringAfter("://").substringBefore('/').substringBefore(':')
        buildConfigField("String", "UNTIS_BASE_URL", "\"https://lbs-brixen.webuntis.com/WebUntis\"")
        buildConfigField("String", "UNTIS_SCHOOL", "\"lbs-brixen\"")
        // GitHub repo whose latest release the in-app updater checks (core/update/AppUpdater).
        buildConfigField("String", "UPDATE_REPO", stringField(updateRepo))
        // GitHub builds update themselves from UPDATE_REPO; a Play build leaves that to the store.
        buildConfigField("boolean", "IN_APP_UPDATES", (distribution == "github").toString())

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
    }

    signingConfigs {
        // Android only installs an update signed with the same key as the installed app. The
        // Flutter app's releases were signed with the maintainer's ~/.android/debug.keystore, so
        // that key stays the release key — lose it and nobody can ever update again. Every other
        // PC has its own debug.keystore, which is NOT this key: there, point POKYH_KEYSTORE_PATH
        // in local.properties at a copy of it. Its certificate's SHA-256 starts with 53:3D:92:58.
        create("release") {
            storeFile = file(prop("POKYH_KEYSTORE_PATH") ?: "${System.getProperty("user.home")}/.android/debug.keystore")
            storePassword = prop("POKYH_KEYSTORE_PASSWORD") ?: "android"
            keyAlias = prop("POKYH_KEY_ALIAS") ?: "androiddebugkey"
            keyPassword = prop("POKYH_KEY_PASSWORD") ?: "android"
        }
        // The bundle for Google Play: signed with a key of its own that only proves who uploads it
        // (Play signs what people install). Never the key above: Play refuses debug certificates.
        prop("POKYH_UPLOAD_KEYSTORE_PATH")?.trim()?.takeIf { it.isNotEmpty() }?.let { path ->
            create("upload") {
                storeFile = file(path)
                storePassword = prop("POKYH_UPLOAD_KEYSTORE_PASSWORD")
                keyAlias = prop("POKYH_UPLOAD_KEY_ALIAS") ?: "upload"
                keyPassword = prop("POKYH_UPLOAD_KEY_PASSWORD") ?: prop("POKYH_UPLOAD_KEYSTORE_PASSWORD")
            }
        }
    }

    // With the release key on this PC the test builds use it too, so all builds are signed alike.
    // Without it (a contributor, a pull request's check) they fall back to the PC's own debug key.
    val testKey = if (prop("POKYH_KEYSTORE_PATH") != null) "release" else "debug"

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (distribution == "play") signingConfigs.findByName("upload") else signingConfigs.getByName("release")
            if (distribution == "play" && signingConfig == null) {
                logger.warn("POKYH_STORE=play without POKYH_UPLOAD_KEYSTORE_PATH: the bundle stays unsigned, Google Play won't take it (README, Google Play).")
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
            signingConfig = signingConfigs.getByName(testKey)
        }
        // The test app at the release's speed: a debug build is interpreted and stutters whatever
        // the code does, so how smooth something is can only be judged here. Installs over the
        // debug build and keeps its data: gradlew :app:assemblePreview
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName(testKey)
            matchingFallbacks += "release"
            isProfileable = true
        }
    }

    // The preview has the debug build's sample screens too.
    sourceSets.getByName("preview") {
        java.directories.add("src/debug/java")
        kotlin.directories.add("src/debug/java")
        manifest.srcFile("src/debug/AndroidManifest.xml")
    }

    // The Play build's release manifest drops the install permission the updater needs.
    if (distribution == "play") {
        sourceSets.getByName("release").manifest.srcFile("src/play/AndroidManifest.xml")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.core.ktx)
    implementation(libs.core.splashscreen)
    implementation(libs.activity.compose)
    // A menu closing under a back gesture crashed with the 1.1.2 that Compose brings along ("This input is not added to any dispatcher").
    implementation(libs.navigationevent)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.window.size)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.animation)
    implementation(libs.compose.runtime)

    implementation(libs.navigation.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.process)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.hilt.work)
    ksp(libs.hilt.work.compiler)

    implementation(libs.okhttp)
    implementation(libs.okhttp.sse)
    implementation(libs.okhttp.logging)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.datetime)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(libs.biometric)
    // FragmentActivity — androidx.biometric's BiometricPrompt can only be hosted by one.
    implementation(libs.fragment.ktx)
    implementation(libs.datastore.preferences)
    implementation(libs.work.runtime.ktx)
    // "Am Computer anmelden": scanning the website's QR code.
    implementation(libs.zxing.android.embedded)
    implementation(libs.tink.android)
    // The server's push (core/push). Without the JVM's tink: tink-android above is the same.
    implementation(libs.unifiedpush.connector) { exclude(group = "com.google.crypto.tink", module = "tink") }
    implementation(libs.unifiedpush.fcm) { exclude(group = "com.google.crypto.tink", module = "tink") }

    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)

    testImplementation(libs.junit)
    // On the JVM android.jar's org.json is only stubs that throw.
    testImplementation(libs.org.json)
}
