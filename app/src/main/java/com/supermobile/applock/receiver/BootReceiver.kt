package com.supermobile.applock.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.supermobile.applock.data.AppLockRepository
import com.supermobile.applock.service.LockService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val repository = AppLockRepository.getInstance(context)
            if (repository.isServiceEnabled && repository.isPinSet) {
                LockService.startService(context)
            }
        }
    }
}
