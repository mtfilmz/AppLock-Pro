package com.supermobile.applock.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.supermobile.applock.LockActivity
import com.supermobile.applock.data.AppLockRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class LockService : Service() {

    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.Default + serviceJob)
    private lateinit var repository: AppLockRepository
    private var lastPromptedPackage: String? = null

    companion object {
        private const val CHANNEL_ID = "AppLockServiceChannel"
        private const val NOTIFICATION_ID = 1001
        const val EXTRA_LOCKED_PACKAGE = "extra_locked_package"

        fun startService(context: Context) {
            val intent = Intent(context, LockService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, LockService::class.java)
            context.stopService(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        repository = AppLockRepository.getInstance(this)
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        startMonitoring()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceJob.cancel()
        super.onDestroy()
    }

    private fun startMonitoring() {
        serviceScope.launch {
            while (isActive) {
                try {
                    checkForegroundApp()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                delay(1000)
            }
        }
    }

    private fun checkForegroundApp() {
        if (!repository.isServiceEnabled || !repository.isPinSet) return

        val foregroundPackage = getForegroundPackageName() ?: return

        // Nuestra propia UI está al frente (pantalla de PIN) — resetear y esperar
        if (foregroundPackage == packageName) {
            lastPromptedPackage = null
            return
        }

        // BLOQUEO EXTREMO: si había una app desbloqueada y ahora hay otra app al frente,
        // revocar el unlock inmediatamente
        if (lastPromptedPackage != null && lastPromptedPackage != foregroundPackage) {
            repository.clearTempUnlocked(lastPromptedPackage!!)
            lastPromptedPackage = null
        }

        if (repository.isAppLocked(foregroundPackage)) {
            if (!repository.isTempUnlocked(foregroundPackage)) {
                // App bloqueada sin unlock válido — mostrar pantalla de PIN
                if (lastPromptedPackage != foregroundPackage) {
                    lastPromptedPackage = foregroundPackage
                    launchLockScreen(foregroundPackage)
                }
            } else {
                // App desbloqueada actualmente — mantener registro
                lastPromptedPackage = foregroundPackage
            }
        } else {
            // App no bloqueada al frente — limpiar registro
            // (el unlock de cualquier app bloqueada ya fue revocado arriba)
            lastPromptedPackage = null
        }
    }

    private fun getForegroundPackageName(): String? {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val endTime = System.currentTimeMillis()
        // Use a wider window (3 s) so we never miss a RESUME event between polling ticks
        val startTime = endTime - 3000
        val usageEvents = usm.queryEvents(startTime, endTime) ?: return null

        val event = UsageEvents.Event()
        var topPackage: String? = null

        while (usageEvents.hasNextEvent()) {
            usageEvents.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            ) {
                topPackage = event.packageName
            }
        }
        return topPackage
    }

    private fun launchLockScreen(lockedPackage: String) {
        val intent = Intent(this, LockActivity::class.java).apply {
            putExtra(EXTRA_LOCKED_PACKAGE, lockedPackage)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AppLock Protection Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Monitors active applications for security"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("AppLock Pro Active")
            .setContentText("Protecting your locked applications")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }
}
