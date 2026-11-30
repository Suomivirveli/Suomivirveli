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
vahingoista. Sovellus pyytää hyväksymään lausekkeen ensimmäisellä käynnistyksellä.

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
Inderesin liiketoimintariski 4/4. (Velkamittarit ohitetaan pankeilta ja vakuuttajilta.)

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
Kortti **🌍 Maailman parhaat** → *Etsi 4 parasta*:
1. Yahoo-osakeseulonta 26 maasta: kunkin maan suurimmat yhtiöt (markkina-arvo > 2 mrd USD, P/E 2–30).
2. Esikarsinta vain ehdoilla, jotka joka tapauksessa sulkisivat yhtiön pois (tappiollinen ennuste,
   P/E < 4 tai > 60, ADR-valuuttavirhe, kurssi ≥ 40 % alle vuoden huipun, ei analyytikkoseurantaa tai
   myy-konsensus). Kaikki läpäisevät (~700) analysoidaan täydellä mallilla tavoitehintoineen
   (Yahoo-tunnusluvut, pohjoismaisille myös Inderes). Pikapisteellä ei karsita, koska siitä puuttuu
   tavoitehinta – muuten esim. Nvidia (tavoite +62 %) jäisi pois.
3. Listalle vain riskittömät ja luotettavat: EI YHTÄÄN riskivaroitusta, riskiarvion tiedot saatavilla
   (vapaa kassavirta, velka – rahoitusyhtiöiltä ei velkaa), ≥ 3 analyytikkoa tai Inderes,
   ennuste-P/E ≥ 4 eikä alle puolet toteutuneesta (suojaa ADR-listausten valuuttavirheiltä).
   Sama yhtiö useassa pörssissä näytetään kerran.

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
