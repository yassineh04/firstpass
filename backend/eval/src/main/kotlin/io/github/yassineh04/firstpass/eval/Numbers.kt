package io.github.yassineh04.firstpass.eval

import java.util.Locale

/** Number formats of the evaluation output, identical in every locale. */
internal object Numbers {
    const val NOT_AVAILABLE = "n/a"
    private const val NO_CHANGE = "no change"
    private const val PERCENT = 100

    /** [numerator] over [denominator], or null when there is nothing to divide by. */
    fun ratio(
        numerator: Int,
        denominator: Int,
    ): Double? = if (denominator == 0) null else numerator.toDouble() / denominator

    /** `75 %`, or `n/a` when there is nothing to measure. */
    fun percent(value: Double?): String =
        value?.let { String.format(Locale.ROOT, "%.0f %%", it * PERCENT) } ?: NOT_AVAILABLE

    /** `75 % (3/4)`, or `n/a` when there is nothing to measure. */
    fun fraction(
        value: Double?,
        numerator: Int,
        denominator: Int,
    ): String = value?.let { "${percent(it)} ($numerator/$denominator)" } ?: NOT_AVAILABLE

    /** `0.5`, or `n/a` when there is nothing to measure. */
    fun decimal(value: Double?): String = value?.let { String.format(Locale.ROOT, "%.1f", it) } ?: NOT_AVAILABLE

    /** `1.20`. */
    fun twoDecimals(value: Double): String = String.format(Locale.ROOT, "%.2f", value)

    /** The change between two ratios in percentage points: `-6.3 points`, `no change`, or `n/a`. */
    fun pointChange(
        before: Double?,
        after: Double?,
    ): String = change(before, after) { String.format(Locale.ROOT, "%+.1f points", it * PERCENT) }

    /** The change between two values: `+0.5`, `no change`, or `n/a`. */
    fun decimalChange(
        before: Double?,
        after: Double?,
    ): String = change(before, after) { String.format(Locale.ROOT, "%+.1f", it) }

    fun median(sorted: List<Double>): Double {
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
    }

    /**
     * Equal fractions give the same double, since division rounds correctly: 1/3 and 2/6 are
     * [NO_CHANGE].
     */
    private fun change(
        before: Double?,
        after: Double?,
        format: (Double) -> String,
    ): String =
        when {
            before == null || after == null -> NOT_AVAILABLE
            before == after -> NO_CHANGE
            else -> format(after - before)
        }
}
