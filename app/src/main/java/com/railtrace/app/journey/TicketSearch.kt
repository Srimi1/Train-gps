package com.railtrace.app.journey

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.util.Locale

/** Parses user-pasted ticket text locally. Reservations and passenger fields are ignored. */
data class TicketJourney(val trainNo: String, val date: LocalDate, val boardingCode: String?)

object TicketSearch {
    private val trainNo = Regex(
        """(?im)\b(?:train\s*(?:no\.?|number)(?:\s*/\s*(?:train\s+)?name)?|train)\s*[:#-]?\s*(\d{5})(?!\d)""",
    )
    private val dateValue = """(?:\d{4}[-/]\d{1,2}[-/]\d{1,2}|\d{1,2}[-/ ](?:\d{1,2}|[a-z]{3,9})[-/ ]\d{4})"""
    private val boardingDate = Regex("""(?im)\b(?:boarding\s+date|date\s+of\s+boarding)\s*:?\s*($dateValue)""")
    private val journeyDate = Regex("""(?im)\b(?:date\s+of\s+journey|journey\s+date|DOJ)\s*:?\s*($dateValue)""")
    private val board = Regex("""(?im)\b(?:boarding\s+(?:at|station)|board\s+at|from)\s*:\s*([^\r\n,;]{2,65})""")
    private val stationCode = Regex("""\(([A-Z0-9]{2,5})\)|^([A-Z0-9]{2,5})$""")
    private val formats = listOf("uuuu-M-d", "d-M-uuuu", "d-MMM-uuuu", "d-MMMM-uuuu").map { pattern ->
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(pattern)
            .toFormatter(Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT)
    }

    fun parse(text: String): TicketJourney? {
        val normalized = normalizeDigits(text.take(8_000))
        val number = trainNo.findAll(normalized).map { it.groupValues[1] }.distinct().toList().singleOrNull()
            ?: return null
        val dateText = (boardingDate.find(normalized) ?: journeyDate.find(normalized))?.groupValues?.get(1)
            ?: return null
        val date = parseDate(dateText) ?: return null
        val boardText = board.find(normalized)?.groupValues?.get(1)?.trim()?.uppercase(Locale.ROOT)
        val code = boardText?.let { stationCode.find(it) }?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
        return TicketJourney(number, date, code)
    }

    fun parseDate(text: String): LocalDate? {
        val normalized = normalizeDigits(text.trim()).replace(Regex("[/ ]+"), "-")
        return formats.firstNotNullOfOrNull { f -> runCatching { LocalDate.parse(normalized, f) }.getOrNull() }
    }

    fun normalizeDigits(value: String): String = value.map { char ->
        val digit = char.digitToIntOrNull()
        if (digit == null) char else '0' + digit
    }.joinToString("")
}
