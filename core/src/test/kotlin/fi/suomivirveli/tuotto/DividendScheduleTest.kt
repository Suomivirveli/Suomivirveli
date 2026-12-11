// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DividendScheduleTest {
    private val today = LocalDate.of(2026, 12, 11)
    private fun d(s: String, a: Double = 0.2) = LocalDate.parse(s) to a

    @Test fun keskoQuarterly() {
        val s = DividendSchedule.fromDates(listOf(d("2025-10-13"), d("2026-01-12"), d("2026-03-27"), d("2026-07-15"), d("2026-10-14")), today)
        assertEquals(4, s.countLast12m); assertEquals(4, s.perYear)
        assertEquals(setOf(1, 3, 7, 10), s.months)
        assertEquals("Osinko 4×/v · irtoaa tammi, maalis, heinä, loka · maksukuukausi ei tiedossa", s.text())
    }

    @Test fun frequencies() {
        assertEquals(1, DividendSchedule.fromDates(listOf(d("2025-04-24"), d("2026-04-23")), today).perYear)         // Sampo
        assertEquals(2, DividendSchedule.fromDates(listOf(d("2026-03-25"), d("2026-08-05")), today).perYear)         // Nordea
        val monthly = (1..12).map { d("2026-%02d-01".format(it)) }.filter { !it.first.isAfter(today) } + d("2025-12-31")
        assertEquals(12, DividendSchedule.fromDates(monthly, today).perYear)
        assertEquals(0, DividendSchedule.fromDates(emptyList(), today).perYear)
    }

    @Test fun matching() {
        val kesko = DividendSchedule(setOf(1, 3, 7, 10), 4, null, null)
        assertTrue(DividendSchedule.matches(kesko, emptySet(), null))
        assertTrue(DividendSchedule.matches(kesko, setOf(3), null))
        assertTrue(!DividendSchedule.matches(kesko, setOf(5), null))
        assertTrue(DividendSchedule.matches(kesko, setOf(7), 4))
        assertTrue(!DividendSchedule.matches(kesko, emptySet(), 1))
        assertTrue(!DividendSchedule.matches(null, setOf(3), null))                  // ei tietoa -> ei kelpaa suodatukseen
        val monthly = DividendSchedule((1..12).toSet(), 12, null, null)
        assertTrue(DividendSchedule.matches(monthly, setOf(5), 12))
    }

    private fun e(ex: String, pay: String?, type: String = "QUARTERLY_DIVIDEND") =
        DividendEvent(LocalDate.parse(ex), pay?.let(LocalDate::parse), 0.2, type)

    @Test fun keskoPaymentMonthsFromInderes() {
        // Kesko B 2026 (Inderesin kalenteri): maaliskuun irtoaminen maksetaan huhtikuussa
        val s = DividendSchedule.fromEvents(listOf(e("2026-01-12", "2026-01-20"), e("2026-03-27", "2026-04-08"),
            e("2026-07-15", "2026-07-23"), e("2026-10-14", "2026-10-22")), today)!!
        assertEquals(4, s.perYear)
        assertEquals(setOf(1, 3, 7, 10), s.months)
        assertEquals(setOf(1, 4, 7, 10), s.payMonths)
        assertEquals("Osinko 4×/v · irtoaa tammi, maalis, heinä, loka · maksetaan tammi, huhti, heinä, loka", s.text())
        assertTrue(DividendSchedule.matches(s, setOf(4), null, byPayment = true))
        assertTrue(!DividendSchedule.matches(s, setOf(4), null, byPayment = false))
        assertTrue(!DividendSchedule.matches(s, setOf(3), null, byPayment = true))
        assertTrue(DividendSchedule.matches(s, setOf(3), null, byPayment = false))
    }

    @Test fun bonusDoesNotRaiseFrequency() {
        val s = DividendSchedule.fromEvents(listOf(e("2026-04-10", "2026-04-20", "ANNUAL_DIVIDEND"),
            e("2026-11-02", "2026-11-10", "BONUS_DIVIDEND")), today)!!
        assertEquals(1, s.perYear)
        assertEquals(setOf(4, 11), s.payMonths)
    }

    @Test fun unknownPaymentFailsPaymentFilter() {
        val yahooOnly = DividendSchedule(setOf(3), 1, null, null)            // payMonths = null
        assertTrue(!DividendSchedule.matches(yahooOnly, setOf(3), null, byPayment = true))
        assertTrue(DividendSchedule.matches(yahooOnly, setOf(3), null, byPayment = false))
        assertEquals(null, DividendSchedule.fromEvents(listOf(e("2024-04-10", "2024-04-20")), today))   // yli 12 kk vanha
    }

    @Test fun parsesInderesCalendar() {
        val body = """{"data":{"calendarEvents":{"edges":[{"node":{"date":"2026-03-25","type":"ANNUAL_DIVIDEND","dividend":0.96,"paymentDate":"2026-04-02","instrument":{"symbol":"NDA FI","marketplace":{"region":"FINLAND"}}}},{"node":{"date":"2026-02-16","type":"QUARTERLY_DIVIDEND","dividend":3.52,"paymentDate":"2026-02-27","instrument":{"symbol":"EQNR","marketplace":{"region":"NORWAY"}}}}],"pageInfo":{"hasNextPage":true,"endCursor":"EVENT:x"}}}}"""
        val p = InderesClient().parseDividendCalendar(body)!!
        assertEquals(listOf("NDA-FI.HE", "EQNR.OL"), p.events.map { it.first })
        assertEquals(LocalDate.parse("2026-04-02"), p.events[0].second.payDate)
        assertTrue(p.hasNext); assertEquals("EVENT:x", p.cursor)
    }

    @Test fun parsesYahooEvents() {
        val body = """{"chart":{"result":[{"events":{"dividends":{"1774396800":{"amount":0.96,"date":1774396800},"1785888000":{"amount":0.34,"date":1785888000}}}}]}}"""
        val list = DividendSchedule.parseYahoo(body)
        assertEquals(2, list.size)
        assertEquals(setOf(0.96, 0.34), list.map { it.second }.toSet())
    }
}
