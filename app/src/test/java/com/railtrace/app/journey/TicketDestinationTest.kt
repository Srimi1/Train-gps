package com.railtrace.app.journey

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TicketDestinationTest {
    private val date = LocalDate.of(2026, 12, 30)
    private val header = "Train No./Name: 15126 / Patna Kashi\nDOJ: 30-Dec-2026\n"

    @Test fun readsMixedInlineFieldsAndPrefersActualBoarding() {
        val text = header + "From PNBE To Banaras (BSBS)\nBoarding At: Danapur (DNR)"
        assertEquals(TicketJourney("15126", date, "DNR", "BSBS"), TicketSearch.parse(text))
    }

    @Test fun acceptsExplicitDestinationLabelsAndBareCodes() {
        for (field in listOf("Booked Upto", "Booked Up To", "To Station", "Destination Station", "To")) {
            val text = header + "Boarding Station: PNBE\n$field: bsb\nClass: AC (CC)"
            assertEquals(TicketJourney("15126", date, "PNBE", "BSB"), TicketSearch.parse(text))
        }
    }

    @Test fun readsTextColumnsWithoutTreatingReservationOrClassAsAStation() {
        val text = """
            Booked From   Boarding At   To
            PATNA JN (PNBE)   DANAPUR (DNR)   BANARAS (BSBS)
            Start Date* 29-Dec-2026   Departure* 00:15 30-Dec-2026   Arrival* 06:30 30-Dec-2026
            PNR Train No./Name Class
            1234567890 15126 / Patna Kashi SECOND SITTING (2S)
        """.trimIndent()
        assertEquals(TicketJourney("15126", date, "DNR", "BSBS"), TicketSearch.parse(text))
    }

    @Test fun handlesAlternateColumnOrderAndLocalizedDigits() {
        val text = "Train: १५१२६\nBoarding Date: ३०/१२/२०२६\n" +
            "Booked From To Boarding At\nPatna Jn (PNBE) Banaras (BSBS) Danapur (DNR)"
        assertEquals(TicketJourney("15126", date, "DNR", "BSBS"), TicketSearch.parse(text))
    }

    @Test fun readsSmsFieldsAndTwoDigitYears() {
        val text = "Trn:15126,Dt:30-12-26,Frm PNBE to BSB,Class:CC"
        assertEquals(TicketJourney("15126", date, "PNBE", "BSB"), TicketSearch.parse(text))
    }

    @Test fun leavesIncompleteStationTablesForManualSelection() {
        val text = header + "Booked From Boarding At To\nPatna Jn (PNBE) Banaras (BSBS)"
        assertEquals(TicketJourney("15126", date, null), TicketSearch.parse(text))
    }

    @Test fun keepsExplicitBoardingDateAndRejectsInvalidDates() {
        val text = header + "Boarding Date: 31 Dec, 2026\nTo: BSB"
        assertEquals(date.plusDays(1), TicketSearch.parse(text)!!.date)
        assertNull(TicketSearch.parse(text.replace("31 Dec", "31 Nov")))
    }

    @Test fun neverGuessFromUnrelatedCodesOrAmbiguousDestinations() {
        val ticket = TicketSearch.parse(header + "Boarding At: Danapur (DNR)\nClass: Chair Car (CC)\nHelp available to you")
        assertEquals(TicketJourney("15126", date, "DNR"), ticket)
        assertNull(TicketSearch.parse(header + "To: BSB\nBooked Upto: DDU")!!.destinationCode)
        assertNull(TicketSearch.parse(header + "To: Banaras\nQuota: General (GN)")!!.destinationCode)
        assertNull(TicketSearch.parse("PNR:1512612345 DOJ: 30-12-2026 From PNBE To BSB"))
        assertNull(TicketSearch.parse(header + "Train No: 15125"))
    }
}
