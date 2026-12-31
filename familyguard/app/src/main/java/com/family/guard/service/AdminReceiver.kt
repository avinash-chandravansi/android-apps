package com.family.guard.service

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/** Being a device admin is what makes Android refuse to uninstall the app. It uses no other admin power. */
class AdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "This turns off Family Guard's uninstall protection. The master password is needed."
    override fun onEnabled(context: Context, intent: Intent) =
        com.family.guard.core.Owner.protect(context, com.family.guard.core.Store(context).blockReset)
    companion object { fun component(c: Context) = ComponentName(c, AdminReceiver::class.java) }
}
