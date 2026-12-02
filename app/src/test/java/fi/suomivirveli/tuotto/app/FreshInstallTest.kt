// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import fi.suomivirveli.tuotto.DefaultPortfolio
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Jaettava sovellus: uusi asennus ei sisällä kenenkään henkilökohtaisia tietoja. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FreshInstallTest {
    @Test fun emptyPortfolioAndNoPersonalData() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("tuotto", Context.MODE_PRIVATE).edit().clear().commit()
        val vm = MainViewModel(app)
        assertTrue("uusi asennus alkaa tyhjällä salkulla", vm.state.value.holdings.isEmpty())
        assertTrue("vastuuvapaus kysytään", !vm.state.value.disclaimerAccepted)
        // esimerkkiyhtiöissä ei hankintahintoja eikä väliaikaista Kesko Uudet -lajia
        assertTrue(DefaultPortfolio.holdings.all { it.avgPrice == null })
        assertTrue(DefaultPortfolio.holdings.none { it.name.contains("Uudet") })
        vm.addExamples()
        assertTrue(vm.state.value.holdings.size == DefaultPortfolio.holdings.size)
        vm.addExamples()   // ei tuplia
        assertTrue(vm.state.value.holdings.size == DefaultPortfolio.holdings.size)
    }
}
