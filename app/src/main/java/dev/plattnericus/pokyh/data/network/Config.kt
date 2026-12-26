package dev.plattnericus.pokyh.data.network

import dev.plattnericus.pokyh.BuildConfig

/**
 * Central configuration — mirrors `Config.swift`. All URLs and API routes are bundled here
 * in one place. Secrets (API/server key) live in [BuildConfig], populated from
 * `local.properties` at build time.
 */
object Config {
    val backendURL: String = BuildConfig.BACKEND_BASE_URL

    /** The website: its pages in the app's language, and what the app reads from it. */
    object Site {
        val url: String = BuildConfig.SITE_URL
        private val lang get() = dev.plattnericus.pokyh.core.i18n.I18n.lang.value.code
        private fun legal(page: String) = "$url/$lang/legal/$page/"

        val privacy get() = legal("datenschutz")
        /** What a moderator's warning, mute or ban points to. */
        val terms get() = legal("nutzungsbedingungen")
        val imprint get() = legal("impressum")
        /** How to delete the POKYH account without the app: a section of the privacy notice (Google Play asks for it). */
        val deleteAccount get() = legal("datenschutz") + "#konto-loeschen"
        val faq get() = "$url/$lang/faq/"

        /** The privacy notice's current version, from where its text is (AppState.checkPrivacyNotice). */
        val privacyNotice = "$url/api/privacy-notice"
        /** Where to report illegal content (Art. 16 DSA). */
        val legalContact = "$url/api/legal/contact"

        fun dish(id: String) = "$url/$lang/canteen/dish/${android.net.Uri.encode(id)}/"
        fun reminder(id: String) = "$url/$lang/reminders/?reminder=${android.net.Uri.encode(id)}"

        /** The site's host, with or without its www. */
        val host: String = url.substringAfter("://").substringBefore('/').removePrefix("www.").lowercase()
    }

    const val supportEmail: String = BuildConfig.SUPPORT_EMAIL

    val untisBase: String = BuildConfig.UNTIS_BASE_URL
    val school: String = BuildConfig.UNTIS_SCHOOL
    const val untisClient: String = "pockyh"

    object Routes {
        // WebUntis
        const val jsonRpc = "/jsonrpc.do"
        const val token = "/api/token/new"
        const val timetable = "/api/rest/view/v1/timetable/entries"
        const val gradeList = "/api/classreg/grade/grading/list"
        const val gradeLesson = "/api/classreg/grade/grading/lesson"
        const val absences = "/api/classreg/absences/students"
        const val messages = "/api/rest/view/v1/messages"
        const val messagesSent = "/api/rest/view/v1/messages/sent"
        const val messagesDrafts = "/api/rest/view/v1/messages/drafts"
        const val classregEvents = "/api/classreg/classregevents"
        /** The parent-teacher days; before a registration starts only the classic Today page has them. */
        const val parentDays = "/api/rest/view/v1/parent-teacher-day/dashboard"
        const val todayPage = "/main.do"
        const val classServices = "/api/classreg/classservices"
        const val homeworks = "/api/homeworks/lessons"
        const val lessonDetail = "/api/rest/view/v2/calendar-entry/detail"

        // Absences as the official client writes them (classreg/absences/widget/absence.ts):
        // classic endpoints with the session's CSRF token.
        const val absenceMeta = "/api/classreg/absences/meta"
        const val absenceReport = "/api/classreg/absences/students/self"
        const val absenceSingle = "/api/classreg/absences/student"
        const val absenceEdit = "/api/classreg/absences/students/edit"
        const val reports = "/reports.do"

        // Password: the profile's change (classic, CSRF) and the login page's reset request.
        const val profilePassword = "/api/profile/access/password"
        const val passwordReset = "/passwordReset/resetPassword.do"

        // MessageCenter writes go to the v2 collection (data/untis/MessageCenter.kt).
        const val messagesV2 = "/api/rest/view/v2/messages"
        const val messagesV2Users = "$messagesV2/users"
        const val messagesV2Drafts = "/api/rest/view/v2/messages/drafts"
        const val messageRecipients = "/api/rest/view/v1/messages/recipients/static/persons"
        const val messagePermissions = "/api/rest/view/v1/messages/permissions"

        val appDataCandidates: List<String> = listOf(
            "/api/rest/view/v1/app/data",
            "/api/app/data",
            "/api/rest/view/v1/users/me/data",
            "/api/rest/view/v2/app/data",
        )

        fun messageDetail(id: Int): String = "$messages/$id"
        fun messageAttachments(id: Int): String = "$messages/$id/attachments"
        fun messageReplyForm(id: Int): String = "$messages/$id/reply-form?contentAsHtml=false"
        fun messageReply(id: Int): String = "$messagesV2/$id/reply"

        /** Keyed on the attachment's storage UUID, not on the message id. */
        fun attachmentStorageUrl(storageId: String): String = "$messages/$storageId/attachmentstorageurl"

        /** Direct-download candidates, in the order the web frontend tries them. */
        fun attachmentCandidates(messageId: Int, storageId: String, attachmentId: Int): List<String> = buildList {
            if (storageId.isNotEmpty()) {
                add("$messages/$messageId/attachments/$storageId")
                add("$messages/$messageId/attachments/$storageId/content")
                add("$messages/$messageId/storage/$storageId")
            }
            if (attachmentId > 0) {
                add("$messages/$messageId/attachments/$attachmentId")
                add("$messages/$messageId/attachments/$attachmentId/content")
            }
        }

        // POKYH Backend
        const val authLogin = "/auth/login"
        const val authRegister = "/auth/register"
        const val authMe = "/auth/me"
        const val dishes = "/dishes"

        const val dishRatings = "/dish-ratings" // + /{id} | /batch
        const val dishComments = "/dish-comments" // + /{id}
        const val classesMine = "/classes/mine"

        /** Heartbeat for the admin usage statistics (foreground time per visit). */
        const val usagePing = "/usage/ping"

        /** Which privacy notice the account confirmed, and confirming the current one. */
        const val privacyStatus = "/privacy/status"
        const val privacyAcknowledge = "/privacy/acknowledge"

        /** The server's push (core/push): its key, and this phone's address. */
        const val pushKey = "/push/web-key"
        const val pushRegister = "/push/register"
        const val pushUnsubscribe = "/push/unsubscribe"

        /** The account's own activity: active days, sign-ins and, with consent, time in POKYH. */
        const val myActivity = "/users/me/activity"

        /** Admin announcement popups live right now. The app is always signed in, hence
         * `audience=user`; which ones are actually due is decided on-device. */
        const val popupsActive = "/popups/active?platform=android&audience=user"
        const val untisOutage = "/webuntis/outage"

        fun todos(username: String): String = "/users/$username/todos"
        fun reminders(classId: String): String = "/classes/$classId/reminders"

        // POKYH Backend — SSE (not in Config.swift; backend additionally exposes these)
        const val sseTodos = "/sse/todos"
        fun sseReminders(classId: String): String = "/sse/reminders/$classId"
        fun sseReminderComments(reminderId: String): String = "/sse/reminder-comments/$reminderId"
        fun sseDishRatings(dishId: String): String = "/sse/dish-ratings/$dishId"
        const val sseAllDishRatings = "/sse/dish-ratings"
        fun sseDishComments(dishId: String): String = "/sse/dish-comments/$dishId"
        const val sseDishCommentCounts = "/sse/dish-comment-counts"

        // Moderation: what moderators decided about the account (warning, mute, ban).
        const val moderationStanding = "/users/me/standing"
        const val moderationSeen = "/users/me/standing/seen"
        const val sseAccount = "/sse/account"
        const val social = "/users/me/social"
        const val notifyChoices = "/users/me/notifications"
        const val site = "/site"
        const val mySite = "/users/me/site"
        const val mensaRequests = "/mensa-requests"
        const val mensaRequestMine = "/mensa-requests/mine"
        /** ?device=; /key, /wraps, /messages[/{id}], /read, /typing */
        const val mensaChat = "/mensa-requests/mine/chat"
        const val chatDevice = "/chat-devices/me"
    }
}
