package com.supermobile.applock.data

import android.content.Context
import android.content.SharedPreferences

class AppLockRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("app_lock_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_PIN = "user_pin"
        private const val KEY_LOCKED_APPS = "locked_apps"
        private const val KEY_SERVICE_ENABLED = "service_enabled"

        @Volatile
        private var instance: AppLockRepository? = null

        fun getInstance(context: Context): AppLockRepository {
            return instance ?: synchronized(this) {
                instance ?: AppLockRepository(context.applicationContext).also { instance = it }
            }
        }

        // In-memory set of temporarily unlocked packages during active session
        private val tempUnlockedMap = mutableMapOf<String, Long>()
        private const val UNLOCK_TIMEOUT_MS = 30_000L // 30 seconds after closing app
    }

    var pin: String?
        get() = prefs.getString(KEY_PIN, null)
        set(value) {
            prefs.edit().putString(KEY_PIN, value).apply()
        }

    val isPinSet: Boolean
        get() = !pin.isNull_or_Empty()

    private fun String?.isNull_or_Empty(): Boolean = this.isNullOrEmpty()

    var isServiceEnabled: Boolean
        get() = prefs.getBoolean(KEY_SERVICE_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SERVICE_ENABLED, value).apply()
        }

    fun getLockedPackages(): Set<String> {
        return prefs.getStringSet(KEY_LOCKED_APPS, emptySet()) ?: emptySet()
    }

    fun isAppLocked(packageName: String): Boolean {
        return getLockedPackages().contains(packageName)
    }

    fun setAppLocked(packageName: String, locked: Boolean) {
        val current = getLockedPackages().toMutableSet()
        if (locked) {
            current.add(packageName)
        } else {
            current.remove(packageName)
        }
        prefs.edit().putStringSet(KEY_LOCKED_APPS, current).apply()
    }

    fun setTempUnlocked(packageName: String) {
        synchronized(tempUnlockedMap) {
            tempUnlockedMap[packageName] = System.currentTimeMillis()
        }
    }

    fun isTempUnlocked(packageName: String): Boolean {
        synchronized(tempUnlockedMap) {
            val lastUnlockedTime = tempUnlockedMap[packageName] ?: return false
            if (System.currentTimeMillis() - lastUnlockedTime < UNLOCK_TIMEOUT_MS) {
                // Update time so continuous use keeps it unlocked
                tempUnlockedMap[packageName] = System.currentTimeMillis()
                return true
            } else {
                tempUnlockedMap.remove(packageName)
                return false
            }
        }
    }

    fun clearTempUnlocked(packageName: String) {
        synchronized(tempUnlockedMap) {
            tempUnlockedMap.remove(packageName)
        }
    }
}
