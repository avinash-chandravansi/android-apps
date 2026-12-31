package com.family.guard.core

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.UserManager
import com.family.guard.service.AdminReceiver

/**
 * Device Owner: the one mechanism on stock Android that truly stops removal. Set once from a
 * computer on a freshly reset phone:
 *   adb shell dpm set-device-owner com.family.guard/.service.AdminReceiver
 * Then the app is un-uninstallable (even in safe mode) until a parent releases it with the
 * master password. Fully visible to the phone's user; it hides nothing.
 */
object Owner {
    fun isOwner(c: Context) = runCatching { c.getSystemService(DevicePolicyManager::class.java).isDeviceOwnerApp(c.packageName) }.getOrDefault(false)

    /** Apply the locks. [blockReset] is the heavy one (also blocks factory reset from Settings). */
    fun protect(c: Context, blockReset: Boolean) {
        if (!isOwner(c)) return
        val dpm = c.getSystemService(DevicePolicyManager::class.java); val admin = AdminReceiver.component(c)
        runCatching { dpm.setUninstallBlocked(admin, c.packageName, true) }
        runCatching { dpm.addUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT) }     // no safe-mode escape
        runCatching {
            if (blockReset) dpm.addUserRestriction(admin, UserManager.DISALLOW_FACTORY_RESET)
            else dpm.clearUserRestriction(admin, UserManager.DISALLOW_FACTORY_RESET)
        }
    }

    /** Parent releases everything so the app can be removed. Needs the master password upstream. */
    fun release(c: Context) {
        if (!isOwner(c)) return
        val dpm = c.getSystemService(DevicePolicyManager::class.java); val admin = AdminReceiver.component(c)
        runCatching { dpm.setUninstallBlocked(admin, c.packageName, false) }
        runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT) }
        runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_FACTORY_RESET) }
        runCatching { dpm.clearDeviceOwnerApp(c.packageName) }      // stop being device owner
    }
}
