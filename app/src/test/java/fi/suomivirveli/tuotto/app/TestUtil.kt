// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto.app

import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick

/** Hyväksyy ensimmäisen käynnistyksen vastuuvapauslausekkeen, jos se on näkyvissä. */
fun AndroidComposeTestRule<*, *>.acceptDisclaimer() {
    waitForIdle()
    if (onAllNodesWithText("Ymmärrän ja hyväksyn").fetchSemanticsNodes().isEmpty()) return // jo hyväksytty
    onNodeWithText("Ymmärrän ja hyväksyn").performClick()
    waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Ymmärrän ja hyväksyn").fetchSemanticsNodes().isEmpty() }
}

/** Uusi asennus alkaa tyhjällä salkulla: lisätään esimerkkiyhtiöt testejä varten. */
fun AndroidComposeTestRule<*, *>.addExamplesIfEmpty() {
    waitForIdle()
    if (onAllNodesWithText("Salkkusi on tyhjä").fetchSemanticsNodes().isNotEmpty()) {
        onNodeWithText("Lisää esimerkkiyhtiöt").performClick()
        waitForIdle()
    }
}
