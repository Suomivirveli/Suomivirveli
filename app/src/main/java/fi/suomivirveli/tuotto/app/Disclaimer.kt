// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Vastuuvapauslauseke. Versionumeroa nostetaan, jos tekstiä muutetaan olennaisesti (pyydetään uusi hyväksyntä). */
object Disclaimer {
    const val VERSION = 3   // 2: jalkatyö ja riski, 3: analyysikortit eivät ole kehotus -> hyväksyntä uudelleen
    const val TITLE = "Vastuuvapauslauseke"
    const val CARDS = "Analyysikortit eivät ole kehotus ostaa tai myydä osakkeita."
    const val SHORT = "Analyysikortit eivät ole kehotus ostaa tai myydä osakkeita – puhdasta laskentaa analyytikkojen ennusteista."

    val PARAGRAPHS = listOf(
        "Tämä ohjelma ainoastaan laskee tuotto-odotuksen analyytikkojen eteenpäin katsovista ennusteista " +
            "ja asettaa yhtiöt laskennallisen tuotto-odotuksen mukaiseen paremmuusjärjestykseen.",
        "Tämä ei ole sijoitusneuvontaa, vaan puhdasta matematiikkaa. Ohjelma ei anna osto-, myynti- " +
            "tai pitosuosituksia, eikä mikään sen esittämä luku, järjestys, varoitus, VIX-tulkinta tai " +
            "kirjallinen analyysi ole henkilökohtainen sijoitussuositus.",
        "Laskenta perustuu kolmansien osapuolten (mm. Inderes, Yahoo Finance, Cboe) julkisesti saatavilla " +
            "oleviin tietoihin ja käyttäjän itse syöttämiin lukuihin. Tiedot voivat olla virheellisiä, " +
            "puutteellisia tai vanhentuneita, ja laskentamalli on yksinkertaistus. Ennusteet eivät ole tae " +
            "tulevasta tuotosta, ja sijoittamiseen liittyy aina riski pääoman menettämisestä.",
        "Analyysikortit eivät ole kehotus ostaa tai myydä osakkeita.",
        "Ennusteet eivät koskaan korvaa jalkatyötä. Ohjelman avulla löydät yhtiöitä ja niiden analyytikkoennusteet, " +
            "mutta yhtiöiden tarkempi tutkiminen on sinun vastuullasi. Sijoituspäätökset teet vain sinä itse.",
        "Sijoittamisessa on aina riski, ettet saa sijoittamiasi rahoja takaisin.",
        "Kaikki sijoituspäätökset ja niiden seuraukset ovat käyttäjän omalla vastuulla. Ohjelman tekijä " +
            "ei vastaa mistään välittömistä tai välillisistä vahingoista, jotka aiheutuvat ohjelman tai sen " +
            "tietojen käytöstä.",
    )
}

/**
 * Vastuuvapauslauseke-ikkuna. [onAccept] != null: ensimmäinen käynnistys, hyväksyntä pakollinen
 * (ikkunaa ei voi sulkea ohi). Muuten pelkkä lukunäkymä.
 */
@Composable
fun DisclaimerDialog(onAccept: (() -> Unit)?, onDismiss: () -> Unit = {}) {
    AlertDialog(
        onDismissRequest = { if (onAccept == null) onDismiss() },
        title = { Text(Disclaimer.TITLE, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Disclaimer.PARAGRAPHS.forEach { Text(it, fontSize = 14.sp) }
                Text("© 2026 Rauno Asp", fontSize = 12.sp)
            }
        },
        confirmButton = {
            if (onAccept != null) Button(onClick = onAccept) { Text("Ymmärrän ja hyväksyn") }
            else TextButton(onClick = onDismiss) { Text("Sulje") }
        },
    )
}
