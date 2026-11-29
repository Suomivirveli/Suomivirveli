# Tuotto-odotus (Android)

Android-sovellus, joka laskee omistamillesi yhtiöille **eteenpäin katsovat tuotto-odotukset**,
järjestää ne **parhaasta heikoimpaan**, näyttää **riskivaroitukset syineen** ja **VIX-pelkoindeksin**
tankkausajankohdan tueksi.

## Asennus puhelimeen
1. GitHubissa: **Actions → Build APK → viimeisin ajo → Artifacts → `tuotto-odotus-apk`**.
2. Pura zip ja siirrä `app-release.apk` puhelimeen, salli "Asenna tuntemattomista lähteistä".

## Ennusteiden lähteet
1. **Inderes + OP – keskiarvo** (suomalaiset osakkeet).
   - Inderes haetaan automaattisesti julkisilta yhtiösivuilta (`inderes.fi/companies/<tunniste>` ja
     `/financials-and-estimates`): tavoitehinta, suositus, EPS- ja osinkoennusteet usealle vuodelle, riskiluvut (1–4).
   - OP Analyysin luvut ovat OP-verkkopalvelun kirjautumisen takana, joten ne syötetään käsin yhtiön
     muokkausikkunassa (tavoitehinta, EPS kahdelle vuodelle, osinko, suositus, päivä).
   - Jos vain toinen on saatavilla, käytetään sitä.
2. **Yahoo Finance -konsensus**, jos Inderes/OP-ennusteita ei ole (esim. Olvi, SSAB, ulkomaiset).

## Laskentamalli (vuotuinen, ~5 v horisontti)
```
tuotto-odotus = 12 kk osinkotuotto + tuloskasvu + arvostuskertoimen muutos
```
- **12 kk EPS ja osinko**: kuluvan ja ensi vuoden ennusteen aikapainotettu keskiarvo.
- **Kasvu (Inderes/OP)**: EPS-ennusteiden vuosikasvu ensi vuodesta 3 vuotta eteenpäin (paino 3/5)
  + pitkän aikavälin 3 % (paino 2/5). Rajattu −10…+15 %.
- **Kasvu (Yahoo)**: ½ × ensi vuoden EPS-kasvuennuste + ½ × 3 %.
- **Arvostus**: forward-P/E palautuu "normaaliin" P/E:hen (oletus 15, muokattavissa) 5 vuodessa:
  `(normaali P/E / forward P/E)^(1/5) − 1`, rajattu ±8 %/v.
- **Tavoitehinta**: Inderesin/OP:n keskiarvo (tai Yahoo-konsensus, jos ≥ 3 analyytikkoa):
  lopputulos = 70 % malli + 30 % (tavoitehinnan nousuvara + osinko).
- Jokaiselle yhtiölle voi antaa omat oletukset (normaali P/E, kasvu, forward P/E, osinkotuotto).

## Riskivaroitukset
Vakava (punainen): tappiollinen tulosennuste, negatiivinen nettomarginaali, tulosennuste −30 % tai enemmän,
velka/oma pääoma > 250 %, nettovelka/EBITDA > 5x.
Kohonnut (oranssi): tulosennuste −15 %, jako-osuus > 100 %, liikevaihto −10 %, velka/oma pääoma > 150 %,
nettovelka/EBITDA > 3,5x, current ratio < 0,8, negatiivinen vapaa kassavirta, kurssi −40 % 52 vk huipusta,
analyytikkokonsensus myy, Inderes/OP-suositus Myy, Inderes/OP EPS-ennuste laskee ≥ 15 % ensi vuonna,
Inderesin liiketoimintariski 4/4. (Velkamittarit ohitetaan pankeilta ja vakuuttajilta.)

## VIX
<15 tyyni · 15–20 normaali · 20–30 kohonnut (lisää osissa) · ≥30 paniikki (historiallisesti hyvä tankkaushetki).
Tankkauspisteet 0–100 = 60 % VIX-taso + 40 % sijoitus vuoden vaihteluvälissä.

## Ulkomaiset listaukset
Jos yhtiön Helsingin listauksella ei ole Yahoossa ennusteita, yhtiölle voi antaa erillisen
"ennusteiden Yahoo-tunnuksen" (esim. SSAB: `SSAB-B.ST`). Kurssi ja oma tuotto näytetään silti pääsymbolista.

## Uudet yhtiöt
Paina **Lisää yhtiö** ja anna Yahoo-tunnus (Helsinki: `TUNNUS.HE`, esim. `NESTE.HE`; Tukholma `.ST`).

## Rakenne
- `core/` – puhdas Kotlin: malli, riskit, VIX, Yahoo-haku, yksikkötestit (`./gradlew -PcoreOnly=true :core:test`).
- `app/` – Jetpack Compose -käyttöliittymä.

Ruutukaappaus oikeasta sovelluksesta (Robolectric, hakee datan verkosta):
`./gradlew :app:testDebugUnitTest -Pscreenshot=true -ProbolectricDir=<android-all-jarit>` → `build/screenshots/main.png`

Live-tarkistus Inderes-hausta: `./gradlew -PcoreOnly=true -Plive=true :core:test --tests '*LiveInderesCheck*'`

Data: Inderes.fi, OP (käsin), Yahoo Finance (epävirallinen rajapinta), VIX varalla Cboe. Ei sijoitusneuvontaa.
