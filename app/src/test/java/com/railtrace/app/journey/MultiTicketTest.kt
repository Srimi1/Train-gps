package com.railtrace.app.journey

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class MultiTicketTest {
    private val outbound = """
        Booked From                   To
        North (NTH)     Middle (MID)    South (STH)
        Start Date* 10-Jan-2027  Departure* 01:25 11-Jan-2027  Arrival* 10:45 11-Jan-2027
        PNR      Train No./Name       Class
        0000000000    12345/Sample Express  Second Seating (2S)
    """.trimIndent()
    private val inbound = "Train No: 54321\nDOJ: 13-01-2027\nFrom: STH\nTo: MID"

    @Test fun returnsDistinctJourneysInDocumentOrderAcrossTermsPages() {
        val pages = listOf(outbound, "Conditions of travel", inbound, "Terms", outbound)
        assertEquals(listOf(
            TicketJourney("12345", LocalDate.of(2027, 1, 11), "MID", "STH"),
            TicketJourney("54321", LocalDate.of(2027, 1, 13), "STH", "MID"),
        ), TicketSearch.parsePages(pages))
    }

    @Test fun neverPairsTrainWithDateOnAnotherPage() {
        assertEquals(emptyList<TicketJourney>(), TicketSearch.parsePages(listOf("Train No: 12345", "DOJ: 13-01-2027")))
    }

    @Test fun incompleteColumnsDoNotGuessTheDestination() {
        val partial = outbound.replace("Middle (MID)", "")
        assertEquals(TicketJourney("12345", LocalDate.of(2027, 1, 11), null), TicketSearch.parsePages(listOf(partial)).single())
    }
}
