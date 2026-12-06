package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveVstoxxCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val mv = YahooClient().helsinkiVolatility()
        println("VS OMXH25 vol30=${mv?.current?.let { ReturnModel.fmt1(it * 100) }} % level=${mv?.level?.label} pct=${mv?.percentile1y?.let { ReturnModel.pct0(it) }} avg1y=${mv?.average1y?.let { ReturnModel.fmt1(it * 100) }} % n=${mv?.history?.size} index=${mv?.indexLast}")
    }
}
