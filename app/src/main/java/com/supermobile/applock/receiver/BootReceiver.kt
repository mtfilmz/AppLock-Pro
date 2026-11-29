package com.supermobile.applock.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.supermobile.applock.data.AppLockRepository
import com.supermobile.applock.service.LockService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        // VULNERABILIDAD #1 FIX: solo aceptar acciones exactas de boot
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != "android.intent.action.LOCKED_BOOT_COMPLETED") return

        val repository = AppLockRepository.getInstance(context)
        if (repository.isServiceEnabled && repository.isPinSet) {
            LockService.startService(context)
        }
    }
}
