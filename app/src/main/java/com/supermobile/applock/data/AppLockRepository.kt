package com.supermobile.applock.data

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest

class AppLockRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("app_lock_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_PIN_HASH = "user_pin_hash"
        private const val KEY_LOCKED_APPS = "locked_apps"
        private const val KEY_SERVICE_ENABLED = "service_enabled"

        // Intentos fallidos y bloqueo
        private const val MAX_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 30_000L // 30 segundos bloqueado

        // Unlock temporal: máximo 5 minutos absolutos, sliding 30s
        private const val UNLOCK_SLIDING_MS = 30_000L
        private const val UNLOCK_MAX_MS = 300_000L // 5 minutos máximo

        @Volatile
        private var instance: AppLockRepository? = null

        fun getInstance(context: Context): AppLockRepository {
            return instance ?: synchronized(this) {
                instance ?: AppLockRepository(context.applicationContext).also { instance = it }
            }
        }

        // packageName -> Pair(firstUnlockTime, lastActivityTime)
        private val tempUnlockedMap = mutableMapOf<String, Pair<Long, Long>>()

        // Contador de intentos fallidos (en memoria)
        private var failedAttempts = 0
        private var lockoutUntil = 0L

        fun hashPin(pin: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val bytes = digest.digest(pin.toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }

    // Setter: guarda solo el hash, nunca el PIN plano
    fun setPin(pin: String) {
        prefs.edit().putString(KEY_PIN_HASH, hashPin(pin)).apply()
    }

    fun verifyPin(enteredPin: String): Boolean {
        val storedHash = prefs.getString(KEY_PIN_HASH, null) ?: return false
        return hashPin(enteredPin) == storedHash
    }

    val isPinSet: Boolean
        get() = prefs.getString(KEY_PIN_HASH, null) != null

    var isServiceEnabled: Boolean
        get() = prefs.getBoolean(KEY_SERVICE_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SERVICE_ENABLED, value).apply()
        }

    // --- Control de intentos fallidos ---

    fun isLockedOut(): Boolean {
        return System.currentTimeMillis() < lockoutUntil
    }

    fun lockoutRemainingSeconds(): Long {
        val remaining = lockoutUntil - System.currentTimeMillis()
        return if (remaining > 0) remaining / 1000 else 0
    }

    fun recordFailedAttempt(): Int {
        synchronized(Companion) {
            failedAttempts++
            if (failedAttempts >= MAX_ATTEMPTS) {
                lockoutUntil = System.currentTimeMillis() + LOCKOUT_DURATION_MS
                failedAttempts = 0
            }
            return failedAttempts
        }
    }

    fun resetFailedAttempts() {
        synchronized(Companion) {
            failedAttempts = 0
            lockoutUntil = 0L
        }
    }

    // --- Gestión de apps bloqueadas ---

    fun getLockedPackages(): Set<String> {
        return prefs.getStringSet(KEY_LOCKED_APPS, emptySet()) ?: emptySet()
    }

    fun isAppLocked(packageName: String): Boolean {
        return getLockedPackages().contains(packageName)
    }

    fun setAppLocked(packageName: String, locked: Boolean) {
        val current = getLockedPackages().toMutableSet()
        if (locked) current.add(packageName) else current.remove(packageName)
        prefs.edit().putStringSet(KEY_LOCKED_APPS, current).apply()
    }

    // --- Unlock temporal con tiempo máximo absoluto ---

    fun setTempUnlocked(packageName: String) {
        synchronized(tempUnlockedMap) {
            val now = System.currentTimeMillis()
            val existing = tempUnlockedMap[packageName]
            val firstUnlock = existing?.first ?: now
            tempUnlockedMap[packageName] = Pair(firstUnlock, now)
        }
    }

    fun isTempUnlocked(packageName: String): Boolean {
        synchronized(tempUnlockedMap) {
            val entry = tempUnlockedMap[packageName] ?: return false
            val now = System.currentTimeMillis()
            val (firstUnlock, lastActivity) = entry

            // Expirado por tiempo máximo absoluto (5 min)
            if (now - firstUnlock > UNLOCK_MAX_MS) {
                tempUnlockedMap.remove(packageName)
                return false
            }

            // Expirado por inactividad (30 s sin actividad)
            if (now - lastActivity > UNLOCK_SLIDING_MS) {
                tempUnlockedMap.remove(packageName)
                return false
            }

            // Actualizar última actividad (sliding)
            tempUnlockedMap[packageName] = Pair(firstUnlock, now)
            return true
        }
    }

    fun clearTempUnlocked(packageName: String) {
        synchronized(tempUnlockedMap) {
            tempUnlockedMap.remove(packageName)
        }
    }
}
