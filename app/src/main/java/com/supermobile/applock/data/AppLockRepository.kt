package com.supermobile.applock.data

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest
import java.security.SecureRandom

class AppLockRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("app_lock_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_PIN_HASH = "user_pin_hash"
        private const val KEY_PIN_SALT = "user_pin_salt"
        private const val KEY_LOCKED_APPS = "locked_apps"
        private const val KEY_SERVICE_ENABLED = "service_enabled"

        // Intentos fallidos y bloqueo
        private const val MAX_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 30_000L // 30 segundos bloqueado

        // Bloqueo extremo: sin sliding, sin gracia — se bloquea al ir a segundo plano
        // El servicio llama clearTempUnlocked() en cuanto otra app toma el frente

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

        fun hashPin(pin: String, salt: String): String {
            // VULNERABILIDAD #6 FIX: SHA-256 con sal única por dispositivo
            val digest = MessageDigest.getInstance("SHA-256")
            val input = "$salt:$pin"
            val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun generateSalt(): String {
            val bytes = ByteArray(32)
            SecureRandom().nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }

    // Obtener o generar sal persistente por dispositivo
    private fun getOrCreateSalt(): String {
        val existing = prefs.getString(KEY_PIN_SALT, null)
        if (existing != null) return existing
        val newSalt = generateSalt()
        prefs.edit().putString(KEY_PIN_SALT, newSalt).apply()
        return newSalt
    }

    // Setter: guarda hash con sal, nunca el PIN plano
    fun setPin(pin: String) {
        val salt = getOrCreateSalt()
        prefs.edit().putString(KEY_PIN_HASH, hashPin(pin, salt)).apply()
    }

    fun verifyPin(enteredPin: String): Boolean {
        val storedHash = prefs.getString(KEY_PIN_HASH, null) ?: return false
        val salt = prefs.getString(KEY_PIN_SALT, "") ?: ""
        return hashPin(enteredPin, salt) == storedHash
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
            // Marca como desbloqueada — sin tiempo de gracia
            tempUnlockedMap[packageName] = Pair(System.currentTimeMillis(), System.currentTimeMillis())
        }
    }

    fun isTempUnlocked(packageName: String): Boolean {
        synchronized(tempUnlockedMap) {
            // Bloqueo extremo: solo está desbloqueada si está en el mapa
            // El servicio borra la entrada en cuanto la app va a segundo plano
            return tempUnlockedMap.containsKey(packageName)
        }
    }

    fun clearTempUnlocked(packageName: String) {
        synchronized(tempUnlockedMap) {
            tempUnlockedMap.remove(packageName)
        }
    }
}
