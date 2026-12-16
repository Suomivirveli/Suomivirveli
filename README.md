# Tuotto-odotus (Android)

Android-sovellus, joka laskee omistamillesi yhtiöille **eteenpäin katsovat tuotto-odotukset**,
järjestää ne **parhaasta heikoimpaan**, näyttää **riskivaroitukset syineen** ja **VIX-pelkoindeksin**
tankkausajankohdan tueksi.

## Vastuuvapauslauseke
Ohjelma ainoastaan laskee tuotto-odotuksen analyytikkojen eteenpäin katsovista ennusteista ja asettaa
yhtiöt laskennallisen tuotto-odotuksen mukaiseen paremmuusjärjestykseen. **Tämä ei ole sijoitusneuvontaa,
vaan puhdasta matematiikkaa.** Ohjelma ei anna osto-, myynti- tai pitosuosituksia. Laskenta perustuu
kolmansien osapuolten (Inderes, Yahoo Finance, Cboe) tietoihin ja käyttäjän syöttämiin lukuihin, jotka
voivat olla virheellisiä tai vanhentuneita; ennusteet eivät ole tae tulevasta tuotosta. Kaikki
sijoituspäätökset ovat käyttäjän omalla vastuulla, eikä tekijä vastaa ohjelman käytöstä aiheutuvista
vahingoista.

**Analyysikortit eivät ole kehotus ostaa tai myydä osakkeita.** **Ennusteet eivät koskaan korvaa jalkatyötä.** Ohjelman avulla löydät yhtiöitä ja niiden analyytikkoennusteet,
mutta yhtiöiden tarkempi tutkiminen on sinun vastuullasi. Sijoituspäätökset teet vain sinä itse.
Sijoittamisessa on aina riski, ettet saa sijoittamiasi rahoja takaisin.

Sovellus pyytää hyväksymään lausekkeen ensimmäisellä käynnistyksellä ja uudelleen, kun sen sisältö muuttuu.

## Jakaminen
APK:n voi lähettää kenelle tahansa (sähköposti, viestisovellus, pilvikansio). Se toimii Android 8.0:ssa tai uudemmassa,
kaikilla suoritintyypeillä. Uusi asennus alkaa **tyhjällä salkulla** (ei kenenkään henkilökohtaisia tietoja);
aloituskortista voi lisätä omat yhtiöt tai esimerkkiyhtiöt (ilman hankintahintoja). Kaikki tiedot ja asetukset
tallentuvat vain vastaanottajan omaan puhelimeen. Vastaanottaja hyväksyy vastuuvapauslausekkeen ensimmäisellä käynnistyksellä.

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

## Pysyvä allekirjoitus (päivitykset vanhan päälle)
GitHub Actions allekirjoittaa APK:n salaisuudessa `SIGNING_KEYSTORE_BASE64` olevalla avaimella
(base64-koodattu keystore, alias `androiddebugkey`, salasanat oletuksena `android`; ne voi vaihtaa
salaisuuksilla `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`).
Ilman salaisuutta APK allekirjoitetaan väliaikaisella avaimella, jolloin se ei asennu aiemman version päälle.
Avaimen SHA-256-sormenjälki: `36:86:48:AD:FC:00:19:97:E8:16:EE:C5:60:80:3F:18:63:AD:83:2A:EB:F9:92:57:BB:A9:5E:F6:35:58:B2:DD`.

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
Inderesin liiketoimintariski 4/4.

**Velkavipu toimialan mukaan:**
- *Muut kuin rahoitusyhtiöt:* velka/oma pääoma > 150 % (vakava > 250 %), nettovelka/EBITDA > 3,5x (vakava > 5x).
- *Muut rahoitusyhtiöt* (leasing, kuluttajarahoitus, sijoituspalvelut): velka/oma pääoma > 300 % = korkea velkavipu,
  > 600 % = vakava; jos velkatietoa ei ole, omavaraisuus < 10 %. Esim. Far East Horizon: 441 %, omavaraisuus 14 %.
- *Pankit:* omavaraisuus (oma pääoma / tase) < 4 % (vipu > 25x). *Vakuuttajat:* omavaraisuus < 5 %.
Rahoitusyhtiöiden tase haetaan Yahoon taseaikasarjasta. Maailman parhaiden listalle pääsee vain, jos nämä tiedot löytyvät.

## Osinkoaikataulu
Jokaisessa yhtiössä näkyy osinkoaikataulu viimeisen 12 kk toteutuneista osingoista, esim.
"💶 Osinko 4×/v · irtoaa tammi, maalis, heinä, loka · maksetaan tammi, huhti, heinä, loka".
- **Pohjoismaiset yhtiöt:** irtoamis- ja maksupäivät Inderesin osinkokalenterista (inderes.fi/kalenteri).
- **Muut:** vain irtoamiskuukaudet Yahoon osinkohistoriasta ("maksukuukausi ei tiedossa").
Lisäosinko (bonus) näkyy kuukausissa, mutta ei kasvata osinkojen vuosimäärää.

## Toimiala
Jokaisessa yhtiökortissa, analyysissä ja maailmanhaun tuloksissa näkyy toimiala suomeksi (esim. 🏭 Teollisuus · Raskaat koneet).
Lähde: Yahoon sektori ja toimiala, varalla Inderesin luokitus. Tuntematon nimi näytetään alkuperäisenä.

## Tunnusluvut
Jokaisessa yhtiökortissa, analyysissä ja maailmanhaun tuloksissa:

| Luku | Lähde (ensisijainen → varalla) |
|---|---|
| Osinko 12 kk | % ja €/osake (sama 12 kk ennuste, Inderes/OP → Yahoo), samassa valuutassa kuin EPS; jako-osuus = osinko / EPS näkyy EPS:n alla |
| P/B | itse laskettu ja tarkistettu: Yahoon pääoma/osake on joskus tilinpäätösvaluutassa (Telia Hki: SEK), joskus jo kurssin valuutassa (Oslon USD-raportoijat, esim. Höegh Autoliners: NOK). Molemmat tulkinnat lasketaan ja valitaan se, joka vastaa identiteettiä P/B ≈ P/E × ROE; jos tarkistus ei onnistu, P/B jätetään tyhjäksi → Inderesin ennustevuoden oma pääoma |
| ROE | Inderesin ennustevuosi → Yahoo toteutunut |
| P/E 12 kk | aikapainotettu ennuste-EPS |
| EPS 12 kk | sama aikapainotettu ennuste kuin mallissa → Yahoo forward EPS → kurssi / P/E |
| PEG | P/E 12 kk / analyytikoiden EPS-kasvu % (Inderes 3 v → Yahoo +1 v); vain positiivisella kasvulla |
| Liikevaihto + kasvu | Inderesin ennustevuosi → Yahoon liikevaihtoennuste → toteutunut 12 kk; aina liikevaihdon omassa valuutassa (esim. Petrobras BRL, vaikka kurssi ja EPS ovat USD) |
| EBIT-% | Inderesin oikaistu EBIT / liikevaihto → Yahoo liikevoittomarginaali |

## Järjestys
Listan otsikon alla *Järjestä:* **Tuotto-odotus** (oletus), **Korkein osinkotuotto**, **Korkein ROE**,
**Matalin P/E**, **Matalin P/B** tai **Yhdistelmä (kaikki 4)**. Tuotto-odotus näkyy korteissa aina; kortissa
näkyy myös järjestyksen peruste (▲). Yhdistelmä: yhtiö saa sijan jokaisessa neljässä luvussa ja järjestys on
sijojen keskiarvo (puuttuva tai negatiivinen luku = huonoin sija; tasapelissä tuotto-odotus ratkaisee).
Maailmanhaussa sama valinta on hakuasetuksissa ja se myös valitsee, mitkä yhtiöt näytetään
(esim. maailman korkeimmat osinkotuotot ilman riskivaroituksia). Valinnat tallentuvat.

## Helsingin pörssin heilunta (OMXH25)
VIX-kortin alla: OMXH25:n **30 päivän toteutunut volatiliteetti** vuositasolla (21 kaupankäyntipäivän log-tuottojen
keskihajonta × √252, Yahoon päivädatasta), vuoden keskiarvo ja vertailu vuoden päiviin.
Rajat ja sanat ovat samat kuin VIX:llä: < 15 tyyni · 15–20 normaali · 20–30 kohonnut · ≥ 30 OSTA · ≥ 50 HUUTAVA OSTA.
Mittari katsoo **taaksepäin** – se ei ole VIX:n kaltainen markkinan odotus. Helsingille ei ole julkisesti saatavilla
VIX-tyyppistä (optioihin perustuvaa) indeksiä; VIX kertoo globaalista, tämä paikallisesta riskitasosta.

## Ennusteiden suunta
- **Ennusteiden suunta (Yahoo earningsTrend):** ensi vuoden EPS-konsensus nyt vs. 90 päivää sitten sekä
  nostojen/laskujen määrä 30 päivässä. Kortissa "EPS-ennuste 90 pv +x % ↑/↓". Riskivaroitus, jos ennustetta on
  laskettu ≥ 10 % (vakava ≥ 20 %).
- **Analyytikoiden määrä** näkyy kortissa (EPS-ennusteen laatijat).
- **Liikevaihto:** Inderesin ennuste → Yahoon liikevaihtoennuste (kuluva/ensi tilikausi) → vasta sitten toteutunut.
- **EPS-ennusteen suunta** (oma rivi kortissa, erillään luotettavuudesta): **Vahvasti nouseva** (≥ +10 %),
  **Nouseva** (+2…+10 %), **Neutraali** (−2…+2 %, EPS vakaa), **Laskeva** (−2…−10 %), **Vahvasti laskeva** (≤ −10 %).
  Ensisijaisesti ensi vuoden EPS-konsensuksen muutos 90 päivässä; jos sitä ei ole, ensi vuoden EPS vs. kuluvan
  vuoden EPS ennusteissa. Luokitus samalla 0,1 %:n tarkkuudella kuin luku näytetään.
- **Luotettavuus (Korkea / Kohtalainen / Matala)** jokaisessa kortissa ja analyysissä perusteluineen:
  Inderes (+2), OP (+1), analyytikoita ≥ 10 (+2) / 3–9 (+1) / 1–2 (0) / ei lainkaan (−2), Inderesin ennuste yli
  120 pv vanha (−1), Inderesin ja konsensuksen EPS-ero yli 25 % (−1), kasvuoletus mallin ylärajalla (−1),
  ennusteita laskettu ≥ 10 % / 90 pv (−1). Korkea ≥ 3, Kohtalainen 1–2, Matala ≤ 0.
  Kertoo datan pohjasta, ei ole sijoitussuositus.
- **Väärän yhtiön suoja:** jos Inderesin kurssi poikkeaa Yahoon kurssista (samassa valuutassa) yli 30 %,
  Inderesin ennustetta ei käytetä (todennäköisesti väärä tunniste).
- **Maailmanhaku:** asetus *Ennusteiden luotettavuus* (Kaikki / Vähintään kohtalainen (oletus) / Vain korkea).

**Miksi muita lähteitä ei ole kytketty:** MarketScreener (automaattinen haku todennäköisesti käyttöehtojen
vastaista, ei tarkistettu), TIKR ja Pinpoint (vaativat kirjautumisen; Pinpoint lisäksi omat ennusteet),
yhtiöiden ohjeistukset (vapaata tekstiä, ei koneluettavaa). Ennustettua vapaata kassavirtaa ei ole
saatavilla Inderesin julkisilta sivuilta eikä Yahoosta.

## VIX-hälytys (HUUTAVA OSTA)
VIX-kortin kytkimillä: **VIX ≥ 50 – HUUTAVA OSTA** (oletuksena päällä) ja **VIX ≥ 30 – OSTA** (valinnainen).
Taustatarkistus tunnin välein (WorkManager) myös sovelluksen ollessa kiinni; ilmoitus, kun taso nousee,
ja enintään kerran päivässä tason pysyessä. Kun VIX laskee alle rajan, seuraava nousu hälyttää heti.
Sovelluksen yläosaan tulee näkyvä banneri. *Testaa ilmoitus* -painikkeella voi varmistaa, että ilmoitukset
toimivat (Android 13+ kysyy ilmoitusluvan).

**Tarkistusväli tihenee VIX:n lähestyessä rajaa:** 60 min (rauhallinen) → 15 min (VIX ≥ 25 tai alle 10 pistettä
päällä olevasta rajasta) → **5 min** (enintään 3 pistettä alle rajan: 27–30 OSTA, 47–50 HUUTAVA OSTA). Androidin
toistuvan taustatyön minimi on 15 min, joten tiheä tarkistus tehdään itseään ajastavalla ketjulla; tunnin välein
toistuva tarkistus on varalla. Android voi silti viivästyttää töitä virransäästötilassa (ks. taustatoiminta).

**Taustatoiminta:** jotta virransäästö ei viivästytä taustatarkistusta, sovellus pyytää ensimmäisellä
käynnistyksellä (ilmoitusluvan jälkeen) lupaa ohittaa akun optimointi (Androidin oma kysely). VIX-kortissa näkyy
tila "Taustatoiminta: sallittu ✓" tai *Salli taustatoiminta* -painike. Joidenkin valmistajien (esim. Xiaomi,
Huawei, Samsung) omat virransäästöasetukset voivat vaatia lisäksi sovelluksen sallimisen niiden asetuksista.

## Varoitukselliset yhtiöt
Listan otsikon **Piilota ⚠ / Näytä ⚠** -napilla voi piilottaa riskivaroitukselliset yhtiöt.
Valinta tallentuu; sijoitusnumerot pysyvät koko salkun järjestyksen mukaisina.

## VIX
<15 tyyni · 15–20 normaali · 20–30 kohonnut (lisää osissa) · **≥30 OSTA** · **≥50 HUUTAVA OSTA**.
Tankkauspisteet: ≥30 vähintään 80/100, ≥50 aina 100/100.
Muuten tankkauspisteet 0–100 = 60 % VIX-taso + 40 % sijoitus vuoden vaihteluvälissä.

## Ulkomaiset listaukset
Jos yhtiön Helsingin listauksella ei ole Yahoossa ennusteita, yhtiölle voi antaa erillisen
"ennusteiden Yahoo-tunnuksen" (esim. SSAB: `SSAB-B.ST`). Kurssi ja oma tuotto näytetään silti pääsymbolista.

## Uudet yhtiöt
Paina **Lisää yhtiö** ja kirjoita pelkkä nimi tai tunnus (esim. `Neste`, `wartsila`, `KNEBV`, `AAPL`).
Tulokset ilmestyvät kirjoittaessa; napauta oikeaa. Sovellus täydentää automaattisesti:
- Yahoo-tunnuksen (Helsingin listaus ensin) – Inderesin yhtiöhakemisto (binäärihaku) + Yahoo-haku
- Inderes-tunnisteen (tarkistettu pörssitunnuksella)
- ennusteiden lähteen toiselta listaukselta, jos valitulla ei ole ennusteita (esim. SSABBH.HE → SSAB-B.ST)

"Lisää käsin" -painikkeella pääsee edelleen syöttämään kaiken itse.

## Maailman parhaat tuotto-odotukset (valinnainen)
Kortti **🌍 Maailman parhaat** → *Hakuasetukset* → *Etsi*:

**Säädettävät asetukset** (tallentuvat):
- **Markkina-arvo (USD):** pikavalinnat (mikro 50–300 M$, pieni 300 M–2 mrd$, keski 2–10 mrd$, suuri yli 10 mrd$ …)
  tai vapaa min/max. Raja muunnetaan kunkin maan valuuttaan; tarkka rajaus lasketaan itse (kurssi × osakemäärä),
  koska Yahoon markkina-arvon yksikkö vaihtelee (esim. Lontoo: punnat/pennit).
- **Analyytikkoseuranta:** vähintään 1, 2, 3 tai 5 analyytikkoa – tai Inderes-ennusteet.
- **Inderes:** mukaan myös Inderesin seuraamat pohjoismaiset yhtiöt ilman Yahoo-analyytikoita (pienyhtiöt).
- **Maat:** 26 maata, pikavalinnat Kaikki / Pohjoismaat / Eurooppa.
- **Määrä:** 4, 10 tai 20 parasta.

- **Tunnuslukurajat (säädettävät, tyhjä = ei rajaa):** osinkotuotto ≥ %, ROE ≥ %, P/E ≤, P/B ≤, tuotto-odotus ≥ %,
  velkaantumisaste ≤ % (nettovelka / oma pääoma), EPS-kasvu ≥ %/v, EPS-ennusteen suunta ja markkina-arvo ≥ / ≤ milj. $
  (tyhjä alaraja = normaali 2 mrd$). Kaikki ennusteista: ROE ja P/B ennustevuoden omasta pääomasta (Inderes, muuten nykyinen
  oma pääoma + ennuste-EPS − ennusteosinko). Velkaantumisasteen ennuste on vain Inderes-yhtiöillä; muille viimeisin tase.
  Luvut ovat samat kuin korteissa (osinko 12 kk ennuste, ennuste-P/E). Jos yhtiöltä puuttuu rajattu luku, se ei tule listalle.
- **Osinko:** kuukausi (yksi tai useampi) joko irtoamis- tai maksukuukautena, ja osinkoja vuodessa
  (1×, 2×, 4×, 12×). Lasketaan viimeisen 12 kk osingoista (Inderesin kalenteri, muuten Yahoo). Maksukuukausiehdon
  läpäisevät vain yhtiöt, joiden maksupäivät tiedetään (pohjoismaiset). Osinkohistoria haetaan ehdot
  täyttävistä järjestyksessä, kunnes haluttu määrä löytyy.

**Kattava haku:**
1. Jokaisen valitun maan pääpörssien KAIKKI yhtiöt valitulla välillä (sivu kerrallaan, ei kiinteää rajaa).
2. Seurannassa olevat: Yahoo-analyytikkoarvio tai Inderes-ennusteet.
3. Esikarsinta vain ehdoilla, jotka joka tapauksessa sulkisivat yhtiön pois (tappiollinen ennuste,
   P/E < 4 tai > 60, ADR-valuuttavirhe, kurssi ≥ 40 % alle vuoden huipun, myy-konsensus).
4. Kaikki läpäisevät analysoidaan täydellä mallilla tavoitehintoineen (pikapisteellä ei karsita).
5. Listalle vain yhtiöt ilman yhtään riskivaroitusta, riskitiedot saatavilla, ennuste-P/E 4–60.
   Sama yhtiö useassa pörssissä näytetään kerran.

Tulos näyttää kattavuuden (seulottu / seurannassa / analysoitu / ehdot täyttää). Jos Yahoo rajoittaa
pyyntöjä, haku keskeytyy hallitusti ja ilmoittaa sen; analysoidut muistetaan 6 h välimuistissa, joten
uusintahaku jatkuu nopeasti. Esimerkkejä: oletus (yli 2 mrd $, 26 maata) ≈ 10 000 seulottua,
≈ 2 700 analysoitua, ~2 min; Suomi 50 M–10 mrd $ ≈ 120 seulottua, ~30 s.

**Analyysi**-painike avaa kirjallisen analyysin (tuotto-odotus, arvostus, kasvu ja kannattavuus,
analyytikot, tase ja kassavirta, riskit, yhteenveto) ja *Lisää salkkuun* -painikkeen.
Sama analyysi aukeaa myös omien yhtiöiden korteista.

## Rakenne
- `core/` – puhdas Kotlin: malli, riskit, VIX, Yahoo-haku, yksikkötestit (`./gradlew -PcoreOnly=true :core:test`).
- `app/` – Jetpack Compose -käyttöliittymä.

Ruutukaappaus oikeasta sovelluksesta (Robolectric, hakee datan verkosta):
`./gradlew :app:testDebugUnitTest -Pscreenshot=true -ProbolectricDir=<android-all-jarit>` → `build/screenshots/main.png`

Live-tarkistus Inderes-hausta: `./gradlew -PcoreOnly=true -Plive=true :core:test --tests '*LiveInderesCheck*'`

Data: Inderes.fi, OP (käsin), Yahoo Finance (epävirallinen rajapinta), VIX varalla Cboe. Ei sijoitusneuvontaa – katso vastuuvapauslauseke yllä.

---
© 2026 Rauno Asp. Kaikki oikeudet pidätetään. Katso [LICENSE](LICENSE).
