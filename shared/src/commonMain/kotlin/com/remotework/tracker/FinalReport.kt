package com.remotework.tracker

/**
 * History helpers and the quarterly final report. Same rules as flask-tracker
 * (`services/final_report.py`) and the JavaScript apps:
 *  - a month is "over quota" when its remote hours exceed its remote limit at statement resolution (two decimals,
 *    "like SAP": 0.01 h = 36 s, see [TimeExact.centiAbove]); sums are exact to the second, only the decision is rounded;
 *  - the history is sorted by year and month;
 *  - the report groups months by quarter and rates each quarter by the share of the quarter's
 *    remote limit that was used: <= 90 % good, <= 100 % tight, above 100 % exceeded.
 */
object FinalReport {

    enum class Rating { GOOD, TIGHT, EXCEEDED }

    const val TIGHT_FROM = 0.9
    const val MIN_MONTHS_FOR_COMPLETE_QUARTER = 3

    data class MonthRow(
        val monat: String, val jahr: Int, val quote: Double, val remote: Double, val maxRemote: Double,
        val soll: Double, val gesamt: Double, val actualQuote: Double, val over: Boolean,
        /** Flextime at the end of the month / change in the month / traffic light; null without statement data. */
        val flexTotal: Double? = null, val flexChange: Double? = null, val flexStatus: FlexStatus? = null
    )

    data class QuarterReport(
        val quartal: String, val months: List<MonthRow>, val monthCount: Int, val complete: Boolean,
        val remote: Double, val maxRemote: Double, val soll: Double, val gesamt: Double,
        val actualQuote: Double, val monthsOver: Int, val usage: Double, val rating: Rating,
        /** Flextime at the end of the quarter (last month with data) and the change over its months. */
        val flexEnd: Double? = null, val flexChange: Double? = null, val flexStatus: FlexStatus? = null
    )

    /** The whole flextime series (for the trend chart) and its summary. */
    data class FlexReport(val series: List<FlexEntry>, val summary: FlexSummary)

    data class Overall(
        val months: Int, val monthsOver: Int, val quarters: Int, val quartersExceeded: Int,
        val remote: Double, val maxRemote: Double, val soll: Double, val actualQuote: Double,
        val rating: Rating?
    )

    data class Report(
        val quarters: List<QuarterReport>, val overall: Overall,
        val flex: FlexReport = FlexReport(emptyList(), Flextime.summarize(emptyList()))
    )

    private fun sec(hours: Double) = TimeExact.seconds(hours)

    /** Over the quota when the remote time, shown with two decimals, is above the limit shown the same way. */
    fun isOverQuota(m: MonthData): Boolean = TimeExact.centiAbove(sec(m.istRemoteStundenLaufend), sec(m.maxRemoteStunden))

    fun sortHistory(history: List<MonthData>, newestFirst: Boolean = false): List<MonthData> {
        val sorted = history.sortedWith(compareBy({ it.jahr }, { MonthNames.getMonthNumber(it.monat) }))
        return if (newestFirst) sorted.reversed() else sorted
    }

    /** Rating of [remote] against [limit], decided on two decimals (exceeded from 0.01 h above the limit). */
    fun rate(remote: Double, limit: Double): Rating = when {
        TimeExact.centiAbove(sec(remote), sec(limit)) -> Rating.EXCEEDED
        // tight: shown remote above 90 % (TIGHT_FROM) of the SHOWN limit, in whole centi-hours (same as desktop final_report.rate)
        limit > 0 && TimeExact.centiHours(sec(remote)) * 10 > TimeExact.centiHours(sec(limit)) * 9 -> Rating.TIGHT
        else -> Rating.GOOD
    }

    private fun quote(remote: Double, soll: Double) = TimeExact.percent(sec(remote), sec(soll))

    /** Sum of hour values, added up in whole seconds. */
    private fun sum(values: List<Double>) = TimeExact.sumHours(values)

    private fun row(m: MonthData, flex: FlexEntry? = null) = MonthRow(
        m.monat, m.jahr, m.individuelleQuote, m.istRemoteStundenLaufend, m.maxRemoteStunden,
        m.sollStundenGesamt, m.istArbeitszeitLaufend, quote(m.istRemoteStundenLaufend, m.sollStundenGesamt), isOverQuota(m),
        flexTotal = flex?.gesamt, flexChange = flex?.aktuell, flexStatus = Flextime.status(flex?.gesamt)
    )

    private fun quartalKey(label: String): Pair<Int, Int> {
        val parts = label.split("/")
        val q = parts.getOrNull(0)?.removePrefix("Q")?.toIntOrNull() ?: 0
        val y = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return y to q
    }

    /** [flexSeries] ([Flextime.series]) adds the flextime per month and quarter and the whole series for the chart. */
    fun build(history: List<MonthData>, flexSeries: List<FlexEntry> = emptyList()): Report {
        val flexByMonth = flexSeries.associateBy { it.jahr to it.monat }
        val seen = HashSet<Pair<String, Int>>()
        val groups = LinkedHashMap<String, MutableList<MonthData>>()
        for (m in sortHistory(history)) {
            if (!seen.add(m.monat to m.jahr)) continue
            val label = m.quartal ?: TrackerCalculations.getQuartalForMonth(m.monat, m.jahr)
            groups.getOrPut(label) { mutableListOf() }.add(m)
        }

        val quarters = groups.keys.sortedWith(compareBy({ quartalKey(it).first }, { quartalKey(it).second })).map { label ->
            val rows = groups.getValue(label).map { row(it, flexByMonth[it.jahr to MonthNames.getMonthNumber(it.monat)]) }
            val flexEnd = rows.lastOrNull { it.flexTotal != null }?.flexTotal
            val flexChanges = rows.mapNotNull { it.flexChange }
            val remote = sum(rows.map { it.remote })
            val limit = sum(rows.map { it.maxRemote })
            val soll = sum(rows.map { it.soll })
            QuarterReport(
                quartal = label, months = rows, monthCount = rows.size,
                complete = rows.size >= MIN_MONTHS_FOR_COMPLETE_QUARTER,
                remote = remote, maxRemote = limit, soll = soll, gesamt = sum(rows.map { it.gesamt }),
                actualQuote = quote(remote, soll), monthsOver = rows.count { it.over },
                usage = if (sec(limit) > 0) sec(remote).toDouble() / sec(limit) else 0.0, rating = rate(remote, limit),
                flexEnd = flexEnd, flexChange = if (flexChanges.isEmpty()) null else TimeExact.round2(flexChanges.sumOf { TimeExact.statementSeconds(it) }),
                flexStatus = Flextime.status(flexEnd)
            )
        }

        val remote = sum(quarters.map { it.remote })
        val limit = sum(quarters.map { it.maxRemote })
        val soll = sum(quarters.map { it.soll })
        val overall = Overall(
            months = quarters.sumOf { it.monthCount }, monthsOver = quarters.sumOf { it.monthsOver },
            quarters = quarters.size, quartersExceeded = quarters.count { it.rating == Rating.EXCEEDED },
            remote = remote, maxRemote = limit, soll = soll, actualQuote = quote(remote, soll),
            rating = if (quarters.isEmpty()) null else rate(remote, limit)
        )
        return Report(quarters, overall, FlexReport(flexSeries, Flextime.summarize(flexSeries)))
    }
}
