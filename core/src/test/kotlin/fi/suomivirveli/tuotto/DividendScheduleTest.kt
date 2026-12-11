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
        assertEquals("Osinko 4×/v · tammi, maalis, heinä, loka (irtoaminen)", s.text())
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

    @Test fun parsesYahooEvents() {
        val body = """{"chart":{"result":[{"events":{"dividends":{"1774396800":{"amount":0.96,"date":1774396800},"1785888000":{"amount":0.34,"date":1785888000}}}}]}}"""
        val list = DividendSchedule.parseYahoo(body)
        assertEquals(2, list.size)
        assertEquals(setOf(0.96, 0.34), list.map { it.second }.toSet())
    }
}
