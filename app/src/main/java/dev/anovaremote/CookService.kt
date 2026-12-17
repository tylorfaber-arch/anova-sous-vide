package dev.anovaremote

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs while a cook is active so the phone keeps listening to the cooker with the app closed.
 * Shows a live notification and alerts when the water is ready, the time is up, or water is low.
 */
class CookService : Service() {
    companion object {
        @Volatile var running = false
            private set

        private const val CH_STATUS = "cook_status"
        private const val CH_ALERT = "cook_alerts"
        private const val ID_ONGOING = 1
        private const val ID_READY = 2
        private const val ID_DONE = 3
        private const val ID_LOW = 4
        private const val ACTION_STOP_COOK = "dev.anovaremote.STOP_COOK"

        fun start(ctx: Context) {
            if (!running) ContextCompat.startForegroundService(ctx, Intent(ctx, CookService::class.java))
        }

        fun ensureChannels(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH_STATUS, "Cook in progress", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "Live temperature and timer while cooking" },
            )
            nm.createNotificationChannel(
                NotificationChannel(CH_ALERT, "Cook alerts", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "Water ready, cook done, low water" },
            )
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var readyFor: Double? = null
    private var doneFor: Long? = null
    private var lowAlerted = false
    private var idleSince: Long? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        running = true
        ensureChannels(this)
        ServiceCompat.startForeground(
            this, ID_ONGOING, ongoing(Anova.state.value),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        Prefs.token(this)?.let { Anova.connect(it) }
        scope.launch { Anova.state.collect { onState(it) } }
        scope.launch { Store.autoStop.collect { onState(Anova.state.value) } }
        scope.launch {
            while (true) {
                val s = Anova.state.value
                val rem = s.remainingSec()
                val waitMs = if (s.cooking && Store.autoStop.value && rem != null && rem in 1..20) {
                    (rem * 1000L + 500L).coerceAtMost(15_000L)
                } else {
                    15_000L
                }
                delay(waitMs)
                onState(Anova.state.value)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_COOK) scope.launch { Anova.stopCook() }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        super.onDestroy()
    }

    private fun onState(s: CookerState) {
        val now = System.currentTimeMillis()
        // Stop once the cooker has been confirmed idle for a few seconds.
        if (s.conn == Conn.Connected && s.mode != null && !s.cooking) {
            val since = idleSince ?: now.also { idleSince = it }
            if (now - since > 5_000) return finish()
        } else {
            idleSince = null
        }

        if (s.cooking) {
            logHistory(s, now)
            if (s.atTemp && readyFor != s.setpointC) {
                readyFor = s.setpointC
                alert(ID_READY, "Water is ready", "It's at ${fmtTemp(s.waterC, s.unit)}. Time to add your food.")
            }
            if (s.timerDone(now) && doneFor != (s.timerStartedAtMs ?: -1L)) {
                doneFor = s.timerStartedAtMs ?: -1L
                if (Store.autoStop.value) {
                    scope.launch {
                        var err: String? = null
                        repeat(3) { attempt ->
                            err = Anova.stopCook()
                            if (err == null) return@repeat
                            if (attempt < 2) delay(3_000)
                        }
                        if (err == null) {
                            alert(ID_DONE, "Cook finished · cooker stopped", "Timer ended and the cooker was turned off.")
                        } else {
                            alert(ID_DONE, "Cook finished · couldn't stop cooker", "Auto-stop failed ($err). Open the app to stop it.")
                        }
                    }
                } else {
                    alert(ID_DONE, "Cook time is up", "Holding at ${fmtTemp(s.setpointC, s.unit, 0)}. Take it out whenever you're ready.")
                }
            }
            if (s.lowWater && !lowAlerted) {
                lowAlerted = true
                alert(ID_LOW, "Water is low", "Top up the pot so the cooker stays covered.")
            } else if (!s.lowWater) {
                lowAlerted = false
            }
        }
        post(ID_ONGOING, ongoing(s))
    }

    /** Opens a history entry for the running cook, naming it from what this app just started. */
    private fun logHistory(s: CookerState, now: Long) {
        val setpoint = s.setpointC ?: return
        val open = Store.openEntry
        val pending = Store.takePending()
        when {
            pending != null && (open == null || pending.second > open.startedAt) ->
                Store.openCook(pending.first, setpoint, s.timerInitialSec, pending.second)
            open == null -> Store.openCook("Sous vide cook", setpoint, s.timerInitialSec, now)
            // The state that named the entry may have been the previous cook's; correct it shortly after.
            now - open.startedAt < 120_000 && (open.tempC != setpoint || open.timerSec != s.timerInitialSec) ->
                Store.updateEntry(open.copy(tempC = setpoint, timerSec = s.timerInitialSec))
        }
    }

    private fun finish() {
        Store.closeCook()
        Store.setAutoStop(Store.defaultAutoStop)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        if (!Anova.uiVisible) Anova.disconnect()
    }

    private fun openApp() = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun ongoing(s: CookerState): android.app.Notification {
        val now = System.currentTimeMillis()
        val countingDown = s.cooking && s.timerStartedAtMs != null && !s.timerDone(now) && s.timerInitialSec > 0
        val cookName = Store.openEntry?.name?.takeIf { s.cooking && it != "Sous vide cook" }
        val title = when {
            countingDown && cookName != null -> "Cooking · $cookName"
            countingDown -> "Cooking"
            cookName != null -> "${statusLine(s, now)} · $cookName"
            else -> statusLine(s, now)
        }
        val autoStopNote = if (s.cooking && Store.autoStop.value && !s.timerDone(now)) " · Auto-stop on" else ""
        val b = NotificationCompat.Builder(this, CH_STATUS)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText("Water ${fmtTemp(s.waterC, s.unit)} · Target ${fmtTemp(s.setpointC, s.unit, 0)}$autoStopNote")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openApp())
            .addAction(
                0, "Stop cooking",
                PendingIntent.getService(
                    this, 1, Intent(this, CookService::class.java).setAction(ACTION_STOP_COOK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        if (countingDown) {
            b.setWhen((s.timerStartedAtMs ?: now) + s.timerInitialSec * 1000L)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        } else {
            b.setShowWhen(false).setUsesChronometer(false)
        }
        return b.build()
    }

    private fun alert(id: Int, title: String, text: String) = post(
        id,
        NotificationCompat.Builder(this, CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build(),
    )

    private fun post(id: Int, n: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        NotificationManagerCompat.from(this).notify(id, n)
    }
}
