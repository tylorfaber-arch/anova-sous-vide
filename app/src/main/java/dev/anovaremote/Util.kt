package dev.anovaremote

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("anova", Context.MODE_PRIVATE)
    fun token(c: Context): String? = sp(c).getString("token", null)
    fun setToken(c: Context, t: String?) =
        sp(c).edit().apply { if (t == null) remove("token") else putString("token", t) }.apply()
}

data class Preset(val name: String, val note: String, val tempF: Double, val minutes: Int, val id: String = "")

val PRESETS = listOf(
    Preset("Steak", "Medium-rare", 131.0, 90),
    Preset("Steak", "Medium", 137.0, 90),
    Preset("Chicken breast", "Juicy, fully cooked", 147.0, 90),
    Preset("Pork chop", "Slightly pink", 140.0, 90),
    Preset("Salmon", "Silky, flaky", 125.0, 45),
    Preset("Eggs", "Soft and jammy", 145.0, 45),
    Preset("Burgers", "Medium", 137.0, 60),
    Preset("Vegetables", "Carrots, potatoes", 183.0, 60),
)

fun fToC(f: Double) = (f - 32) * 5 / 9
fun cToUnit(c: Double, unit: String) = if (unit == "F") c * 9 / 5 + 32 else c

fun fmtTemp(c: Double?, unit: String, decimals: Int = 1): String =
    c?.let { String.format(Locale.US, "%.${decimals}f°%s", cToUnit(it, unit), unit) } ?: "--°$unit"

fun fmtClock(sec: Int): String {
    val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

fun fmtLength(min: Int): String {
    val h = min / 60; val m = min % 60
    return when {
        h == 0 -> "$m min"
        m == 0 -> "$h h"
        else -> "$h h $m min"
    }
}

private val finishFmt = SimpleDateFormat("h:mm a", Locale.US)

fun fmtFinishTime(ms: Long): String = finishFmt.format(Date(ms))

/** One line describing what the cooker is doing, shared by the screen and the notification. */
fun statusLine(s: CookerState, now: Long = System.currentTimeMillis(), includeClock: Boolean = true): String = when {
    s.tokenRejected -> "Token rejected · update needed"
    s.conn == Conn.Off -> "Not connected"
    s.conn == Conn.Failed -> "Reconnecting…"
    !s.listReceived -> "Connecting…"
    !s.hasCooker -> "No cooker on this account"
    s.mode == null -> "Waiting for the cooker…"
    !s.online -> "Cooker is offline"
    !s.cooking -> "Ready to cook"
    s.timerStartedAtMs != null && !s.timerDone(now) ->
        if (includeClock) "Cooking · ${fmtClock(s.remainingSec(now) ?: 0)} left" else "Cooking"
    s.timerDone(now) -> {
        val overMin = (s.overtimeSec(now) ?: 0) / 60
        if (overMin >= 1) "Done · holding (+${fmtLength(overMin)})" else "Done · holding temperature"
    }
    !s.atTemp -> "Heating to ${fmtTemp(s.setpointC, s.unit, 0)}"
    else -> "At temperature"
}
