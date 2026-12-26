package com.railtrace.app.journey

import java.time.LocalDate
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.util.Locale

/** Parses user-pasted ticket text locally. Reservations and passenger fields are ignored. */
data class TicketJourney(
    val trainNo: String,
    val date: LocalDate,
    val boardingCode: String?,
    val destinationCode: String? = null,
)

object TicketSearch {
    private const val trainLabel = """(?:train\s*(?:no\.?|number)(?:\s*/\s*(?:train\s+)?name)?|train|trn)"""
    private val trainNo = Regex("""(?i)\b$trainLabel\s*[:#-]?\s*(\d{5})(?!\d)""")
    // On the reservation slip the row of values follows the entire header row.
    private val trainColumn = Regex("""(?i)\b$trainLabel\s+class\s+(?:\d{10}\s+)?(\d{5})(?!\d)""")
    private const val dateValue = """(?:\d{4}[-/.]\d{1,2}[-/.]\d{1,2}|""" +
        """\d{1,2}[-/. ](?:\d{1,2}|[a-z]{3,9}),?[-/. ](?:\d{4}|\d{2}))\b"""
    private const val separator = """[\s*:.-]*"""
    private val boardingDate = Regex("""(?i)\b(?:boarding\s+date|date\s+of\s+boarding)$separator($dateValue)""")
    private val departureDate = Regex("""(?i)\bdeparture(?:\s+date)?$separator(?:\d{1,2}:\d{2}\s+)?($dateValue)""")
    private val journeyDate = Regex("""(?i)\b(?:date\s+of\s+journey|journey\s+date|DOJ|Dt|start\s+date)$separator($dateValue)""")
    private val formats = listOf("uuuu-M-d", "d-M-uuuu", "d-MMM-uuuu", "d-MMMM-uuuu", "d-M-uu", "d-MMM-uu").map { pattern ->
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(pattern)
            .toFormatter(Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT)
    }

    private const val boarding = """(?:boarding\s+(?:at|station|point)|board\s+at|boarding)"""
    private const val origin = """(?:from(?:\s+station)?|frm)"""
    private const val destination = """(?:booked\s+up\s*to|destination(?:\s+station)?|to\s+station|to)"""
    private const val code = """[A-Z][A-Z0-9]{1,4}"""
    private const val stationLabel = """(?:$boarding|$origin|$destination)"""
    private const val boundary = """(?=\s*(?:$|[,;|]|\b(?:$stationLabel|DOJ|date|class|PNR|departure)\b))"""
    // Try a bare code first so "From PNBE To Banaras (BSBS)" stays two separate fields.
    private val stationFields = Regex(
        """(?im)\b($stationLabel)\b[\s:=-]*(?:($code)$boundary|[^\r\n,;:|()]{0,65}\(\s*($code)\s*\))""",
    )
    private const val stationCell = """[\p{L}\d .'/-]{0,65}\(\s*($code)\s*\)"""
    private const val columnHeader = """(?i)\b(?:booked\s+)?from\s+(boarding\s+at\s+to|to\s+boarding\s+at)\b"""
    private val stationColumns = Regex("""$columnHeader(?:\s+$stationCell\s+$stationCell\s+$stationCell)?""")

    // Some printed slips omit the middle column heading in their extractable text.
    // Require exactly three parenthesized station codes before the date section.
    private val abbreviatedHeader = Regex("""(?im)^\s*Booked\s+From\s+To\s*$""")
    private val abbreviatedColumns = Regex(
        """(?i)\bBooked\s+From\s+To\s+$stationCell\s+$stationCell\s+$stationCell(?=\s+Start\s+Date)""",
    )

    fun parsePages(pages: List<String>): List<TicketJourney> =
        pages.asSequence().take(12).mapNotNull(::parse).distinct().toList()

    fun parse(text: String): TicketJourney? {
        val normalized = normalizeDigits(text.take(8_000)).replace('\u00a0', ' ')
            .replace('\u200b', ' ').replace(Regex("[ \t]{2,}"), " ")
        val number = (trainNo.findAll(normalized) + trainColumn.findAll(normalized))
            .map { it.groupValues[1] }.distinct().singleOrNull() ?: return null
        val dateText = (boardingDate.find(normalized) ?: departureDate.find(normalized) ?: journeyDate.find(normalized))
            ?.groupValues?.get(1) ?: return null
        val date = parseDate(dateText) ?: return null
        return parseStations(normalized, number, date)
    }

    private fun parseStations(text: String, number: String, date: LocalDate): TicketJourney {
        val boards = mutableSetOf<String>()
        val origins = mutableSetOf<String>()
        val destinations = mutableSetOf<String>()
        val expanded = abbreviatedColumns.replace(text) { row ->
            boards += row.groupValues[2].uppercase(Locale.ROOT)
            destinations += row.groupValues[3].uppercase(Locale.ROOT)
            "\n"
        }
        val labelled = stationColumns.replace(abbreviatedHeader.replace(expanded, "\n")) { row ->
            // Ignore truncated tables. A missing cell would shift the other stations.
            if (row.groups[4] == null) return@replace "\n"
            val boardingFirst = row.groupValues[1].startsWith("boarding", ignoreCase = true)
            boards += row.groupValues[if (boardingFirst) 3 else 4].uppercase(Locale.ROOT)
            destinations += row.groupValues[if (boardingFirst) 4 else 3].uppercase(Locale.ROOT)
            "\n"
        }
        var previousEnd = 0
        for (field in stationFields.findAll(labelled)) {
            val label = field.groupValues[1].lowercase(Locale.ROOT)
            // Only take an unpunctuated "to" after another field or at a line boundary.
            val prefix = labelled.substring(previousEnd, field.range.first)
            previousEnd = field.range.last + 1
            val before = prefix.substringAfterLast('\n').trimEnd()
            if (label == "to" && ':' !in field.value && before.isNotEmpty() && before.last() !in ",;|") continue
            val station = field.groupValues[2].ifEmpty { field.groupValues[3] }.uppercase(Locale.ROOT)
            when {
                label.startsWith("board") -> boards += station
                label.startsWith("fr") -> origins += station
                else -> destinations += station
            }
        }
        return TicketJourney(number, date, boards.ifEmpty { origins }.singleOrNull(), destinations.singleOrNull())
    }

    fun parseDate(text: String): LocalDate? {
        val normalized = normalizeDigits(text.trim()).replace(Regex(",?[/. ]+"), "-")
        return formats.firstNotNullOfOrNull { f -> runCatching { LocalDate.parse(normalized, f) }.getOrNull() }
    }

    fun normalizeDigits(value: String): String = value.map { char ->
        val digit = char.digitToIntOrNull()
        if (digit == null) char else '0' + digit
    }.joinToString("")
}
