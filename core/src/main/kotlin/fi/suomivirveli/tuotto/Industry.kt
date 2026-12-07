// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

/**
 * Toimiala suomeksi: ensisijaisesti Yahoo (sektori + toimiala), varalla Inderes (ICB-luokitus).
 * Tuntematon nimi näytetään alkuperäisenä (englanniksi), jotta tieto ei katoa.
 */
object Industry {
    private val sectors = mapOf(
        // Yahoo
        "Basic Materials" to "Perusteollisuus", "Communication Services" to "Viestintäpalvelut",
        "Consumer Cyclical" to "Syklinen kulutus", "Consumer Defensive" to "Päivittäistavarat",
        "Energy" to "Energia", "Financial Services" to "Rahoitus", "Healthcare" to "Terveydenhuolto",
        "Industrials" to "Teollisuus", "Real Estate" to "Kiinteistöt", "Technology" to "Teknologia",
        "Utilities" to "Yhdyskuntapalvelut",
        // Inderes (ICB)
        "Consumer Goods & Services" to "Kulutustavarat ja -palvelut", "Consumer Discretionary" to "Kulutustavarat ja -palvelut",
        "Consumer Staples" to "Päivittäistavarat", "Financials" to "Rahoitus", "Health Care" to "Terveydenhuolto",
        "Telecommunications" to "Tietoliikenne", "Information Technology" to "Teknologia", "Materials" to "Perusteollisuus",
    )

    private val industries = mapOf(
        // Rahoitus
        "Banks - Regional" to "Pankit", "Banks - Diversified" to "Pankit", "Banks" to "Pankit",
        "Insurance - Life" to "Henkivakuutus", "Insurance - Property & Casualty" to "Vahinkovakuutus",
        "Insurance - Diversified" to "Vakuutus", "Insurance - Reinsurance" to "Jälleenvakuutus",
        "Insurance - Specialty" to "Vakuutus", "Insurance Brokers" to "Vakuutusmeklarit", "Insurance" to "Vakuutus",
        "Asset Management" to "Varainhoito", "Capital Markets" to "Pääomamarkkinat", "Credit Services" to "Luotto- ja rahoituspalvelut",
        "Financial Conglomerates" to "Rahoituskonglomeraatit", "Financial Data & Stock Exchanges" to "Pörssit ja rahoitusdata",
        "Mortgage Finance" to "Asuntorahoitus", "Shell Companies" to "Kuoriyhtiöt",
        // Teollisuus
        "Specialty Industrial Machinery" to "Teollisuuskoneet", "Farm & Heavy Construction Machinery" to "Raskaat koneet",
        "Industrial Distribution" to "Teollisuuskauppa", "Engineering & Construction" to "Rakentaminen ja suunnittelu",
        "Building Products & Equipment" to "Rakennustuotteet", "Electrical Equipment & Parts" to "Sähkölaitteet",
        "Aerospace & Defense" to "Ilmailu ja puolustus", "Marine Shipping" to "Merirahti", "Trucking" to "Maantiekuljetus",
        "Integrated Freight & Logistics" to "Logistiikka", "Railroads" to "Rautatiet", "Airlines" to "Lentoyhtiöt",
        "Airports & Air Services" to "Lentoasemat", "Rental & Leasing Services" to "Vuokraus ja leasing",
        "Staffing & Employment Services" to "Henkilöstöpalvelut", "Consulting Services" to "Konsultointi",
        "Specialty Business Services" to "Yrityspalvelut", "Security & Protection Services" to "Turvallisuuspalvelut",
        "Waste Management" to "Jätehuolto", "Pollution & Treatment Controls" to "Ympäristötekniikka",
        "Tools & Accessories" to "Työkalut", "Metal Fabrication" to "Metallituotteet", "Conglomerates" to "Konglomeraatit",
        "Business Equipment & Supplies" to "Toimistolaitteet", "Infrastructure Operations" to "Infrastruktuuri",
        // Perusteollisuus
        "Paper & Paper Products" to "Paperi ja sellu", "Lumber & Wood Production" to "Puutuotteet", "Steel" to "Teräs",
        "Specialty Chemicals" to "Erikoiskemikaalit", "Chemicals" to "Kemikaalit", "Agricultural Inputs" to "Lannoitteet",
        "Aluminum" to "Alumiini", "Copper" to "Kupari", "Gold" to "Kulta", "Silver" to "Hopea",
        "Other Industrial Metals & Mining" to "Kaivosteollisuus", "Other Precious Metals & Mining" to "Jalometallit",
        "Building Materials" to "Rakennusmateriaalit", "Coking Coal" to "Hiili", "Packaging & Containers" to "Pakkaukset",
        // Energia ja yhdyskuntapalvelut
        "Oil & Gas Integrated" to "Öljy ja kaasu", "Oil & Gas E&P" to "Öljyn ja kaasun tuotanto",
        "Oil & Gas Refining & Marketing" to "Öljynjalostus", "Oil & Gas Midstream" to "Öljyn ja kaasun kuljetus",
        "Oil & Gas Equipment & Services" to "Öljypalvelut", "Oil & Gas Drilling" to "Öljynporaus", "Thermal Coal" to "Hiili",
        "Uranium" to "Uraani", "Solar" to "Aurinkoenergia",
        "Utilities - Renewable" to "Uusiutuva energia", "Utilities - Diversified" to "Energiayhtiöt",
        "Utilities - Regulated Electric" to "Sähköyhtiöt", "Utilities - Independent Power Producers" to "Sähköntuotanto",
        "Utilities - Regulated Gas" to "Kaasuyhtiöt", "Utilities - Regulated Water" to "Vesihuolto",
        // Kulutus
        "Grocery Stores" to "Päivittäistavarakauppa", "Discount Stores" to "Halpakaupat", "Department Stores" to "Tavaratalot",
        "Specialty Retail" to "Erikoiskauppa", "Home Improvement Retail" to "Rautakauppa", "Internet Retail" to "Verkkokauppa",
        "Apparel Retail" to "Vaatekauppa", "Apparel Manufacturing" to "Vaatteet", "Footwear & Accessories" to "Jalkineet",
        "Luxury Goods" to "Luksustuotteet", "Auto Parts" to "Autonosat", "Auto Manufacturers" to "Autonvalmistajat",
        "Auto & Truck Dealerships" to "Autokauppa", "Recreational Vehicles" to "Vapaa-ajan ajoneuvot",
        "Furnishings, Fixtures & Appliances" to "Kodinkoneet ja sisustus", "Residential Construction" to "Asuntorakentaminen",
        "Leisure" to "Vapaa-aika", "Gambling" to "Rahapelit", "Lodging" to "Majoitus", "Restaurants" to "Ravintolat",
        "Resorts & Casinos" to "Lomakohteet", "Travel Services" to "Matkapalvelut", "Personal Services" to "Henkilöpalvelut",
        "Beverages - Brewers" to "Panimot", "Beverages - Non-Alcoholic" to "Virvoitusjuomat",
        "Beverages - Wineries & Distilleries" to "Viinit ja väkevät", "Packaged Foods" to "Elintarvikkeet",
        "Confectioners" to "Makeiset", "Farm Products" to "Maataloustuotteet", "Food Distribution" to "Elintarviketukku",
        "Household & Personal Products" to "Kodin ja hygienian tuotteet", "Tobacco" to "Tupakka",
        "Education & Training Services" to "Koulutus",
        // Terveys
        "Drug Manufacturers - General" to "Lääkkeet", "Drug Manufacturers - Specialty & Generic" to "Lääkkeet (erikois/geneeriset)",
        "Biotechnology" to "Bioteknologia", "Medical Devices" to "Lääkintälaitteet", "Medical Instruments & Supplies" to "Terveydenhuollon tarvikkeet",
        "Diagnostics & Research" to "Diagnostiikka", "Medical Care Facilities" to "Terveyspalvelut", "Health Information Services" to "Terveysteknologia",
        "Healthcare Plans" to "Terveysvakuutus", "Pharmaceutical Retailers" to "Apteekit", "Medical Distribution" to "Lääketukku",
        // Teknologia ja viestintä
        "Semiconductors" to "Puolijohteet", "Semiconductor Equipment & Materials" to "Puolijohdelaitteet",
        "Software - Application" to "Ohjelmistot", "Software - Infrastructure" to "Infrastruktuuriohjelmistot",
        "Information Technology Services" to "IT-palvelut", "Communication Equipment" to "Tietoliikennelaitteet",
        "Computer Hardware" to "Tietokonelaitteet", "Consumer Electronics" to "Kulutuselektroniikka",
        "Electronic Components" to "Elektroniikkakomponentit", "Scientific & Technical Instruments" to "Mittalaitteet",
        "Electronics & Computer Distribution" to "Elektroniikkatukku", "Solar Equipment" to "Aurinkopaneelit",
        "Telecom Services" to "Teleoperaattorit", "Internet Content & Information" to "Internetpalvelut",
        "Entertainment" to "Viihde", "Electronic Gaming & Multimedia" to "Pelit", "Broadcasting" to "Media",
        "Publishing" to "Kustannus", "Advertising Agencies" to "Mainonta",
        // Kiinteistöt
        "Real Estate Services" to "Kiinteistöpalvelut", "Real Estate - Development" to "Kiinteistökehitys",
        "Real Estate - Diversified" to "Kiinteistöt", "REIT - Residential" to "Asuntokiinteistöt",
        "REIT - Office" to "Toimistokiinteistöt", "REIT - Retail" to "Liikekiinteistöt", "REIT - Industrial" to "Logistiikkakiinteistöt",
        "REIT - Diversified" to "Kiinteistörahastot", "REIT - Healthcare Facilities" to "Hoivakiinteistöt",
        // Inderes (ICB) toimialoja
        "Retailers" to "Vähittäiskauppa", "Industrial Goods & Services" to "Teollisuustuotteet ja -palvelut",
        "Basic Resources" to "Perusteollisuus", "Construction & Materials" to "Rakentaminen ja materiaalit",
        "Food, Beverage & Tobacco" to "Elintarvikkeet ja juomat", "Personal Care, Drug & Grocery Stores" to "Päivittäistavarakauppa",
        "Travel & Leisure" to "Matkailu ja vapaa-aika", "Media" to "Media", "Automobiles & Parts" to "Autot ja osat",
        "Insurance" to "Vakuutus", "Financial Services" to "Rahoituspalvelut", "Real Estate" to "Kiinteistöt",
        "Technology" to "Teknologia", "Utilities" to "Energia ja vesi", "Energy" to "Energia",
        "Health Care" to "Terveydenhuolto", "Chemicals " to "Kemikaalit", "Consumer Products & Services" to "Kulutustuotteet",
    )

    fun sectorFi(s: String?): String? = s?.trim()?.takeIf { it.isNotEmpty() }?.let { sectors[it] ?: it }
    fun industryFi(s: String?): String? = s?.trim()?.takeIf { it.isNotEmpty() }?.let { industries[it] ?: it }

    /** "Teollisuus · Teollisuuskoneet" (Yahoo), varalla Inderes. null jos tietoa ei ole. */
    fun of(a: Analysis): String? {
        val f = a.fundamentals
        val y = listOfNotNull(sectorFi(f?.sector), industryFi(f?.industry)).distinct()
        if (y.isNotEmpty()) return y.joinToString(" · ")
        val e = a.estimates.firstOrNull { it.sectorName != null || it.industryName != null } ?: return null
        return listOfNotNull(sectorFi(e.sectorName), industryFi(e.industryName)).distinct().joinToString(" · ").ifEmpty { null }
    }
}
