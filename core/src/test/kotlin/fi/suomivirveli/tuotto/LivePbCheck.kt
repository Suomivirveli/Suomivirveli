package fi.suomivirveli.tuotto
import kotlin.test.Test
class LivePbCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val y = YahooClient()
        val norm = CurrencyNormalizer(y::fxRate)
        for (s in (System.getProperty("pbsyms") ?: "HAUTO.OL,TELIA1.HE,TELIA.ST,SHEL.L,NDA-FI.HE,KESKOB.HE,SSABBH.HE,SSAB-B.ST,NVDA,EQNR.OL,FRO.OL").split(",")) {
            val f = runCatching { y.fundamentals(s) }.getOrNull() ?: continue
            val n = norm.fundamentals(f)
            val implied = if ((f.trailingPe ?: 0.0) > 0 && (f.returnOnEquity ?: 0.0) > 0) f.trailingPe!! * f.returnOnEquity!! else null
            println("PB $s px=${f.price} ${f.currency} fin=${f.financialCurrency} bvps=${f.bookValuePerShare} yahooPB=${f.priceToBook?.let(ReturnModel::fmt2)} ourPB=${n.priceToBook?.let(ReturnModel::fmt2)} tPE=${f.trailingPe?.let(ReturnModel::fmt1)} roe=${f.returnOnEquity} implied(PE*ROE)=${implied?.let(ReturnModel::fmt2)}")
        }
    }
}
