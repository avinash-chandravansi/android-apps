package com.family.guard.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.family.guard.core.Owner
import com.family.guard.core.Store

/** Re-apply the Device Owner locks after a reboot (belt and braces; they already persist). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) Owner.protect(context, Store(context).blockReset)
    }
}
