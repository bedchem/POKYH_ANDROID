# POKYH for Android

POKYH is a school app for students and parents at schools with WebUntis or the Digitales
Register. It puts everything from there in one place (timetable, grades, absences, messages) and
adds what is missing there: the Mensa menu, to-dos, class reminders and an overview of your own
activity. POKYH exists as a website ([pokyh.com](https://pokyh.com)), an iOS app and this
Android app. All three use the same account and look and work the same way.

This repository is the native Android app, written in Kotlin with Jetpack Compose.

## What the app does

- **Timetable:** substitutions, cancellations and room changes at a glance.
- **Grades:** averages, trends and what you still need, per subject.
- **Absences:** a calculator for how many hours you can still miss.
- **Messages:** read WebUntis messages and write to teachers.
- **Mensa:** the menu of the day, with ratings and comments. Without a menu at the school: a form
  to suggest one, and an end-to-end encrypted chat with the team (`core/mensa`, `core/chat`).
- **To-dos and class reminders:** to-dos for yourself, reminders shared with your class.
- **Notifications:** for messages, grades, cancelled lessons, class register entries, to-dos,
  reminders, comments and announcements, each with its own switch. Tapping one opens it in the app.
  For accounts whose owner agreed (`core/consent/Consents.kt`), the server pushes messages, grades,
  class register entries, to-dos and reminders, also while the app is closed (`core/push`: the
  website's web push through Google Play services, no Firebase project). The rest, and everything
  on phones without them, the app looks for itself (`core/checks/AccountChecks.kt`).
- **Offline:** the app keeps working with the last loaded data and shows how old it is.
- **Accounts and sign-in:** several accounts, fingerprint unlock, and signing in on a computer
  by scanning a QR code.
- **Outside the app:** widgets for the next lesson, today, grades, messages, to-dos (ticked off
  right there), the Mensa and an overview; quick settings tiles, shortcuts on the app icon, and
  the running lesson as a silent notification (off until switched on).
- **Languages:** German, Italian and English.

## Screenshots

| Home | Timetable | Grades | Profile |
| --- | --- | --- | --- |
| ![Home](docs/screenshots/home.png) | ![Timetable](docs/screenshots/timetable.png) | ![Grades](docs/screenshots/grades.png) | ![Profile](docs/screenshots/profile.png) |

## Download

Get the latest APK from the [releases page](https://github.com/bedchem/POKYH_ANDROID/releases).
POKYH needs Android 8.0 or newer. Once installed, the app finds new versions on its own.

## Building

1. Copy `local.properties.example` to `local.properties` and fill in the POKYH API keys.
2. Run `./gradlew installDebug`, or open the project in Android Studio.

Addresses are settings, not code: `POKYH_BACKEND_URL`, `POKYH_SITE_URL` (legal pages, shared links,
and which links open the app), `POKYH_SUPPORT_EMAIL` and `POKYH_UPDATE_REPO`, in `local.properties`
or as environment variables; the defaults are in `app/build.gradle.kts`.

Gradle runs on JDK 21 (`gradle/gradle-daemon-jvm.properties`). Any installed JDK 21 is found on
its own, and if there is none, Gradle downloads one, so there is no JDK path to set.

For Google Play, build the bundle with `POKYH_STORE=play ./gradlew :app:bundleRelease`. That build
has no in-app updater, no install permission, no donation link and no link to this repository, which Play
doesn't allow. It is signed with an upload key of its own (`POKYH_UPLOAD_*` in `local.properties`),
never with the key of the GitHub releases, whose debug certificate Play refuses. Without an upload
key the bundle stays unsigned and Gradle says so. Create one once, outside of the repository, and
keep a copy of it and its password:

```sh
keytool -genkeypair -v -keystore pokyh-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
```

Play signs what people install with a key of its own, so a phone with the app from GitHub has to
remove it before installing the one from Play. For shared links to open the Play app too, add that
key's SHA-256 (Play Console > App signing) to `ANDROID_CERT_SHA256` of the backend and to
`public/.well-known/assetlinks.json` of the website.

The privacy notice's section on deleting the account is the address Play Console asks for:
`https://pokyh.com/de/legal/datenschutz/#konto-loeschen`.

## CI and releases

Everything runs in `.github/workflows/android.yml`.

**CI.** Every push to `main` and every pull request runs the unit tests and builds a debug APK.
It needs no secrets. The debug APK is kept as a workflow artifact for 7 days.

**Release.** Publish a GitHub release with a tag `vX.Y.Z` (minor and patch 0-99):

```sh
gh release create v2.3.0 -R bedchem/POKYH_ANDROID --title v2.3.0 --notes "..."
```

The workflow takes the version from the tag, runs the unit tests, builds and signs the APK,
checks package, version and signature, and attaches `POKYH-X.Y.Z.apk` plus a `.sha256` file to
the release. Installed apps pick it up from there. The release must not have any other `.apk`
attached; the workflow refuses to add a second one.

A manual run (Actions > Android > Run workflow, or
`gh workflow run android.yml -R bedchem/POKYH_ANDROID -f version=2.3.0`) builds the same signed
APK but only keeps it as a workflow artifact for 30 days.

### Secrets and variables

Only the release build uses them. The APK has to be signed with the key every earlier release
was signed with (the maintainer's `~/.android/debug.keystore`), otherwise Android refuses the
update. A release fails if any secret is missing; a manual run only warns about the two API keys.

| Name | Kind | What goes in |
| --- | --- | --- |
| `POKYH_KEYSTORE_BASE64` | secret | The release keystore file, base64-encoded |
| `POKYH_KEYSTORE_PASSWORD` | secret | Its store password |
| `POKYH_KEY_ALIAS` | secret | Alias of the signing key in it |
| `POKYH_KEY_PASSWORD` | secret | Password of that key |
| `POKYH_API_KEY` | secret | The backend's `API_KEY` |
| `POKYH_SERVER_KEY` | secret | The backend's `SERVER_KEY` |
| `POKYH_SIGNING_CERT_SHA256` | variable, optional | SHA-256 of the signing certificate; when set, a release signed with any other certificate fails |

```sh
base64 -i <path/to/keystore> | gh secret set POKYH_KEYSTORE_BASE64 -R bedchem/POKYH_ANDROID
gh secret set POKYH_KEY_ALIAS -R bedchem/POKYH_ANDROID --body '<key alias>'
# These prompt for the value, so it stays out of the shell history:
gh secret set POKYH_KEYSTORE_PASSWORD -R bedchem/POKYH_ANDROID
gh secret set POKYH_KEY_PASSWORD -R bedchem/POKYH_ANDROID
gh secret set POKYH_API_KEY -R bedchem/POKYH_ANDROID
gh secret set POKYH_SERVER_KEY -R bedchem/POKYH_ANDROID
gh variable set POKYH_SIGNING_CERT_SHA256 -R bedchem/POKYH_ANDROID --body '<sha256>'
```
The certificate SHA-256 of a published APK is printed by
`apksigner verify --print-certs POKYH-X.Y.Z.apk` (and by every release run).

## Related

- Website: [pokyh.com](https://pokyh.com)
- Web app (`pokyh-frontend`), server (`pokyh-backend`) and iOS app (`POKYH_IOS`): repositories of
  their own, not public at the moment

POKYH is a student project and is not officially connected to LBS Brixen or Untis.
