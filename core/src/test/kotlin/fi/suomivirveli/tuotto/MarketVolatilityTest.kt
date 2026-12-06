// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MarketVolatilityTest {
    @Test fun realizedVolatilityOfAlternatingReturns() {
        // vuorotellen +1 % / -1 % log-tuotto: keskihajonta ≈ 0,01 -> vuositasolla ≈ 0,01 × √252 ≈ 15,9 %
        var p = 100.0
        val closes = mutableListOf(p)
        repeat(22) { i -> p *= exp(if (i % 2 == 0) 0.01 else -0.01); closes += p }
        val v = MarketVolatility.realized(closes)!!
        assertEquals(0.01 * sqrt(252.0), v, 0.005)
        assertNull(MarketVolatility.realized(listOf(100.0)))
    }

    @Test fun levelsAndPercentile() {
        // rauhallinen vuosi (0,3 % päiväheilunta) ja lopuksi myrsky (3 %)
        var p = 100.0
        val closes = mutableListOf(p)
        repeat(300) { i -> p *= exp(if (i % 2 == 0) 0.003 else -0.003); closes += p }
        repeat(25) { i -> p *= exp(if (i % 2 == 0) 0.03 else -0.03); closes += p }
        val mv = MarketVolatility.of(closes)!!
        assertEquals(VixZone.PANIC, mv.level)                          // ≈ 48 % -> OSTA (≥ 30)
        assertTrue(mv.percentile1y > 0.9)
        // samat rajat kuin VIX: <15 tyyni, 15–20 normaali, 20–30 kohonnut, ≥30 OSTA, ≥50 HUUTAVA OSTA
        assertEquals(VixZone.CALM, MarketVolatility.levelOf(0.12))
        assertEquals(VixZone.NORMAL, MarketVolatility.levelOf(0.199))
        assertEquals(VixZone.ELEVATED, MarketVolatility.levelOf(0.25))
        assertEquals(VixZone.PANIC, MarketVolatility.levelOf(0.30))
        assertEquals(VixZone.EXTREME, MarketVolatility.levelOf(0.55))
    }
}
