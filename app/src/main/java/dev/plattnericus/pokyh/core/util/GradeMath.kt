package dev.plattnericus.pokyh.core.util

import dev.plattnericus.pokyh.data.model.GradeEntry
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.round

/** A mark and how much it counts in an average: 1 in full, 0.5 half. */
data class WeightedMark(val value: Double, val weight: Double = 1.0)

/** The grades with a mark, as the averages take them. */
fun Iterable<GradeEntry>.weighted(): List<WeightedMark> =
    filter { it.markDisplayValue > 0 }.map { WeightedMark(it.markDisplayValue, it.weight) }

/**
 * Noten-Mathematik — 1:1 portiert aus `GradeMath.swift` (dort wiederum aus `lib/grades.ts`).
 * Skala 1–10 (Südtirol), positiv ab 6.
 */
object GradeMath {

    /** The school's marks (core/util/GradeScale.kt): 1 to 10 in Italy, where 4 is the lowest mark given in practice. */
    private val scale get() = GradeScales.current
    private val highest get() = scale.max
    private val lowest get() = if (scale.kind == GradeScale.Kind.It10) 4.0 else scale.min

    fun round2(v: Double): Double = round(v * 100) / 100

    /** The average, every grade by its weight; 0 without any. */
    fun mean(grades: List<WeightedMark>): Double {
        val total = grades.sumOf { it.weight }
        return if (total > 0) grades.sumOf { it.value * it.weight } / total else 0.0
    }

    /** The average as it is shown, to two decimals. */
    fun averageOf(grades: List<WeightedMark>): Double = round2(mean(grades))

    /** "8,5" / "8.5" -> 8.5, nur gültig im Bereich 1…10. */
    fun parseGradeInput(raw: String): Double? {
        val normalized = raw.replace(',', '.').trim()
        if (normalized.isEmpty()) return null
        val parsed = normalized.toDoubleOrNull() ?: return null
        if (parsed < scale.min || parsed > scale.max) return null
        return round2(parsed)
    }

    /** Marks come in halves; the German upper school's points are whole. */
    private val gradeStep get() = if (scale.kind == GradeScale.Kind.De15) 1.0 else 0.5

    private fun roundToGradeStep(value: Double, up: Boolean): Double {
        val scaled = value / gradeStep
        val rounded = if (up) ceil(scaled - 1e-9) else floor(scaled + 1e-9)
        return round2(minOf(highest, maxOf(lowest, rounded * gradeStep)))
    }

    /** The whole marks of the scale, for the quick test: 4 to 10 in Italy, else all of them. */
    val wholeMarks: List<Int> get() = (ceil(lowest).toInt()..floor(highest).toInt()).toList()

    enum class TargetStatus { REACHED, REACHABLE, IMPOSSIBLE }

    data class TargetResult(
        val target: Double,
        val status: TargetStatus,
        val count: Int,
        val needed: Double,
    )

    /**
     * The target calculator: how many more grades (each counting in full) of which value it takes.
     * The web's lib/grade-target.ts; both run the cases of grade-math.json.
     */
    fun target(targetInput: String, grades: List<WeightedMark>): TargetResult? {
        val target = parseGradeInput(targetInput) ?: return null
        val n = grades.sumOf { it.weight }
        if (n <= 0) return null
        val sum = grades.sumOf { it.value * it.weight }
        val currentAvg = sum / n

        if (abs(currentAvg - target) < 1e-6) {
            return TargetResult(target, TargetStatus.REACHED, 0, 0.0)
        }
        if (currentAvg < target) {
            for (k in 1..50) {
                val kk = k.toDouble()
                val perGrade = (target * (n + kk) - sum) / kk
                if (perGrade <= highest + 1e-9) {
                    return TargetResult(
                        target = target,
                        status = TargetStatus.REACHABLE,
                        count = k,
                        needed = roundToGradeStep(perGrade, up = true),
                    )
                }
            }
            return TargetResult(target, TargetStatus.IMPOSSIBLE, 0, 0.0)
        } else {
            if (target <= lowest + 1e-6) return TargetResult(target, TargetStatus.IMPOSSIBLE, 0, 0.0)
            val kMin = ceil((sum - target * n) / (target - lowest) - 1e-9).toInt()
            if (kMin <= 0 || kMin > 50) return TargetResult(target, TargetStatus.IMPOSSIBLE, 0, 0.0)
            val kMinD = kMin.toDouble()
            val perGrade = (target * (n + kMinD) - sum) / kMinD
            return TargetResult(
                target = target,
                status = TargetStatus.REACHABLE,
                count = kMin,
                needed = roundToGradeStep(perGrade, up = false),
            )
        }
    }
}
