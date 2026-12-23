package dev.plattnericus.pokyh.data.untis

import dev.plattnericus.pokyh.core.util.GradeScales
import dev.plattnericus.pokyh.data.model.SubjectGrades
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.storage.OfflineStore
import kotlinx.serialization.builtins.serializer

/** The school whose marks settled [GradeScales.current]. */
private var settledFor: String? = null

/**
 * Works out the account's grading scale from the grades just loaded and makes it the one every
 * screen colours by ([GradeScales.current]): the marks, the school's postcode (its address from
 * the school search at sign-in) and the last day of the school year, as WebUntis dates it (kept
 * on the device, so it holds offline too).
 */
suspend fun UntisClient.updateGradeScale(
    session: UserSession,
    subjects: List<SubjectGrades>,
    schoolYear: Int,
    current: Boolean,
    offlineStore: OfflineStore,
) {
    // The register marks 1 to 10 everywhere, with 6 to pass.
    if (session.isRegister) {
        GradeScales.current = GradeScales.Italian
        settledFor = null
        return
    }
    val marks = subjects.flatMap { s -> s.grades.map { it.markDisplayValue to it.markName } }
    val school = session.schoolRef.loginName
    // No marks say nothing about the scale (another year, an empty answer): what this school's marks
    // settled before stays, or every grade on screen would lose its colour.
    if (marks.none { it.first > 0 } && settledFor == school) return
    val yearEnd = runCatching {
        offlineStore.load(
            key = "schoolyear-end-${session.schoolRef.loginName.lowercase()}-$schoolYear",
            serializer = Int.serializer(),
        ) { schoolYearEnd(session, if (current) null else schoolYear) ?: error("no school year end") }.value
    }.getOrNull()
    val scale = GradeScales.infer(marks, GradeScales.postcodeDigits(session.school?.address), yearEnd)
    GradeScales.current = scale
    settledFor = school.takeIf { scale.certain }
}
