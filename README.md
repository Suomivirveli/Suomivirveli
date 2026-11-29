# Tuotto-odotus (Android)

Android-sovellus, joka laskee omistamillesi yhtiöille **eteenpäin katsovat tuotto-odotukset**,
järjestää ne **parhaasta heikoimpaan**, näyttää **riskivaroitukset syineen** ja **VIX-pelkoindeksin**
tankkausajankohdan tueksi.

## Asennus puhelimeen
1. GitHubissa: **Actions → Build APK → viimeisin ajo → Artifacts → `tuotto-odotus-apk`**.
2. Pura zip ja siirrä `app-release.apk` puhelimeen, salli "Asenna tuntemattomista lähteistä".

## Laskentamalli (vuotuinen, ~5 v horisontti)
```
tuotto-odotus = ennustettu osinkotuotto + tuloskasvu + arvostuskertoimen muutos
```
- **Kasvu**: ½ × analyytikoiden ensi vuoden EPS-kasvuennuste (Yahoo earningsTrend "+1y",
  varalla forward EPS / trailing EPS) + ½ × 3 % pitkän aikavälin kasvu. Rajattu −10…+15 %.
- **Arvostus**: forward-P/E palautuu "normaaliin" P/E:hen (oletus 15, muokattavissa) 5 vuodessa:
  `(normaali P/E / forward P/E)^(1/5) − 1`, rajattu ±8 %/v.
- **Analyytikot**: jos ≥ 3 tavoitehintaa, lopputulos = 70 % malli + 30 % (tavoitehinnan nousuvara + osinko).
- Jokaiselle yhtiölle voi antaa omat oletukset (normaali P/E, kasvu, forward P/E, osinkotuotto).

## Riskivaroitukset
Vakava (punainen): tappiollinen tulosennuste, negatiivinen nettomarginaali, tulosennuste −30 % tai enemmän,
velka/oma pääoma > 250 %, nettovelka/EBITDA > 5x.
Kohonnut (oranssi): tulosennuste −15 %, jako-osuus > 100 %, liikevaihto −10 %, velka/oma pääoma > 150 %,
nettovelka/EBITDA > 3,5x, current ratio < 0,8, negatiivinen vapaa kassavirta, kurssi −40 % 52 vk huipusta,
analyytikkokonsensus myy. (Velkamittarit ohitetaan pankeilta ja vakuuttajilta.)

## VIX
<15 tyyni · 15–20 normaali · 20–30 kohonnut (lisää osissa) · ≥30 paniikki (historiallisesti hyvä tankkaushetki).
Tankkauspisteet 0–100 = 60 % VIX-taso + 40 % sijoitus vuoden vaihteluvälissä.

## Uudet yhtiöt
Paina **Lisää yhtiö** ja anna Yahoo-tunnus (Helsinki: `TUNNUS.HE`, esim. `NESTE.HE`; Tukholma `.ST`).

## Rakenne
- `core/` – puhdas Kotlin: malli, riskit, VIX, Yahoo-haku, yksikkötestit (`./gradlew -PcoreOnly=true :core:test`).
- `app/` – Jetpack Compose -käyttöliittymä.

Data: Yahoo Finance (epävirallinen rajapinta, viive mahdollinen). Ei sijoitusneuvontaa.
