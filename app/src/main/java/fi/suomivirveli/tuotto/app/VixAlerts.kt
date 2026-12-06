// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import fi.suomivirveli.tuotto.VixAlert
import fi.suomivirveli.tuotto.YahooClient
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** VIX-hälytysten asetukset, ajastus ja ilmoitukset. */
object VixAlerts {
    private const val CHANNEL = "vix_alerts"
    private const val WORK = "vix_alert_check"
    private const val PREFS = "tuotto"
    const val KEY_SCREAMING = "alert_vix50"
    const val KEY_BUY = "alert_vix30"
    private const val KEY_LAST_LEVEL = "alert_last_level"
    private const val KEY_LAST_DAY = "alert_last_day"

    fun screamingEnabled(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SCREAMING, true)
    fun buyEnabled(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_BUY, false)

    fun setEnabled(c: Context, screaming: Boolean, buy: Boolean) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SCREAMING, screaming).putBoolean(KEY_BUY, buy).apply()
        schedule(c)
    }

    /** Ajastaa tunnin välein toistuvan tarkistuksen (tai peruu, jos hälytykset pois). */
    private const val WORK_NEXT = "vix_alert_next"
    private const val KEY_INTERVAL = "alert_interval_min"
    private const val KEY_LAST_VIX = "alert_last_vix"

    /**
     * Ajastus: (1) tunnin välein toistuva varmistustarkistus ja (2) itseään ajastava ketju, jonka väli
     * tihenee VIX:n lähestyessä hälytysrajaa (60 / 15 / 5 min). Android ei salli alle 15 min toistuvaa työtä,
     * joten tiheä tarkistus tehdään kertaluonteisilla töillä, jotka ajastavat seuraavan.
     */
    fun schedule(c: Context) {
        val wm = runCatching { WorkManager.getInstance(c) }.getOrElse { return } // ei kaadeta käynnistystä
        if (!screamingEnabled(c) && !buyEnabled(c)) { wm.cancelUniqueWork(WORK); wm.cancelUniqueWork(WORK_NEXT); return }
        val req = PeriodicWorkRequestBuilder<VixAlertWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
        scheduleNext(c, lastVix(c))
    }

    /** Ajastaa seuraavan tarkistuksen VIX-tason mukaan. Palauttaa välin minuutteina. */
    fun scheduleNext(c: Context, vix: Double?): Int {
        val min = VixAlert.nextCheckMinutes(vix, buyEnabled(c), screamingEnabled(c))
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_INTERVAL, min).apply()
        val wm = runCatching { WorkManager.getInstance(c) }.getOrElse { return min }
        if (!screamingEnabled(c) && !buyEnabled(c)) { wm.cancelUniqueWork(WORK_NEXT); return min }
        val next = androidx.work.OneTimeWorkRequestBuilder<VixAlertWorker>()
            .setInitialDelay(min.toLong(), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniqueWork(WORK_NEXT, androidx.work.ExistingWorkPolicy.REPLACE, next)
        return min
    }

    fun currentIntervalMinutes(c: Context): Int =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_INTERVAL,
            VixAlert.nextCheckMinutes(lastVix(c), buyEnabled(c), screamingEnabled(c)))

    fun lastVix(c: Context): Double? =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(KEY_LAST_VIX, -1f).toDouble().takeIf { it > 0 }

    fun rememberVix(c: Context, vix: Double) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putFloat(KEY_LAST_VIX, vix.toFloat()).apply()
    }

    /** Onko sovellus vapautettu akun optimoinnista (taustatarkistus ei viivästy virransäästön takia). */
    fun backgroundAllowed(c: Context): Boolean {
        val pm = c.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        return pm.isIgnoringBatteryOptimizations(c.packageName)
    }

    /** Avaa Androidin "Salli taustatoiminta" -kyselyn (varalla akun optimoinnin asetussivu). */
    fun requestBackground(c: Context) {
        val ask = Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            android.net.Uri.parse("package:" + c.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            c.startActivity(ask)
        } catch (e: Exception) {
            runCatching {
                c.startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private const val KEY_BG_ASKED = "alert_bg_asked"

    /** Kysytäänkö taustatoiminnan lupaa automaattisesti (vain kerran, kun hälytykset ovat päällä). */
    fun shouldAutoAskBackground(c: Context): Boolean {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return (screamingEnabled(c) || buyEnabled(c)) && !backgroundAllowed(c) && !p.getBoolean(KEY_BG_ASKED, false)
    }

    fun markBackgroundAsked(c: Context) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_BG_ASKED, true).apply()
    }

    fun canNotify(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun ensureChannel(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = c.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "VIX-hälytykset", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Ilmoitus, kun VIX ylittää OSTA (30) tai HUUTAVA OSTA (50) -rajan"
                })
            }
        }
    }

    /** Näyttää ilmoituksen. Palauttaa false, jos lupaa ei ole. */
    fun notify(c: Context, level: VixAlert.Level, vix: Double, test: Boolean = false): Boolean {
        if (!canNotify(c)) return false
        ensureChannel(c)
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val title = (if (test) "TESTI: " else "") + "🚨 VIX ${level.title}"
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(title)
            .setContentText(VixAlert.message(level, vix))
            .setStyle(NotificationCompat.BigTextStyle().bigText(VixAlert.message(level, vix) + "\n" + "Ei sijoitusneuvontaa – laskennallinen VIX-tulkinta."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(c).notify(if (test) 2 else 1, n)
        } catch (e: SecurityException) {
            return false
        }
        return true
    }

    /** Tarkistaa VIX:n ja ilmoittaa tarvittaessa. Palauttaa ilmoitetun tason tai null. */
    /** Testejä varten: nollaa viimeisimmän hälytyksen tilan. */
    fun resetState(c: Context) { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_LAST_LEVEL).remove(KEY_LAST_DAY).apply() }

    fun check(c: Context, vix: Double, today: LocalDate = LocalDate.now()): VixAlert.Level? {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = runCatching { VixAlert.Level.valueOf(p.getString(KEY_LAST_LEVEL, "NONE")!!) }.getOrDefault(VixAlert.Level.NONE)
        val lastDay = p.getString(KEY_LAST_DAY, null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val eff = VixAlert.effective(vix, buyEnabled(c), screamingEnabled(c))
        if (eff == VixAlert.Level.NONE) {
            // Alle rajan: nollataan, jotta seuraava nousu hälyttää heti
            if (last != VixAlert.Level.NONE) p.edit().putString(KEY_LAST_LEVEL, "NONE").apply()
            return null
        }
        val lvl = VixAlert.decide(vix, last, lastDay, today, buyEnabled(c), screamingEnabled(c)) ?: return null
        if (notify(c, lvl, vix)) p.edit().putString(KEY_LAST_LEVEL, lvl.name).putString(KEY_LAST_DAY, today.toString()).apply()
        return lvl
    }
}

/** Taustatyö: hakee VIX:n (Yahoo, varalla Cboe) ja hälyttää. */
class VixAlertWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val vix = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { YahooClient().vix().current }.getOrNull()
        }
        if (vix == null) {
            VixAlerts.scheduleNext(applicationContext, null)   // ei dataa -> uusi yritys 15 min päästä
            return Result.success()
        }
        VixAlerts.rememberVix(applicationContext, vix)
        VixAlerts.check(applicationContext, vix)
        // Seuraava tarkistus: tiheämpi, kun VIX lähestyy hälytysrajaa
        VixAlerts.scheduleNext(applicationContext, vix)
        return Result.success()
    }
}
