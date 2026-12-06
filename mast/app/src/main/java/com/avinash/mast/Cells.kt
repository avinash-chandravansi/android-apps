package com.avinash.mast

import android.annotation.SuppressLint
import android.content.Context
import android.telephony.*
import kotlinx.coroutines.*
import kotlin.coroutines.resume

data class CellRow(
    val serving: Boolean, val earfcn: Int, val pci: Int, val band: Int,
    val rsrp: Int?, val rsrq: Int?, val snr: Int?, val tac: Int?, val ci: Int?, val plmn: String?, val bwMhz: Int?,
) {
    val key get() = "$earfcn/$pci"
}

data class Radio(
    val sim: Boolean = true, val operator: String = "", val plmn: String = "", val roaming: Boolean = false,
    val inService: Boolean = false, val dataUp: Boolean = false, val tech: String = "",
)

/** Live cells from Android's own fresh cell scan (requestCellInfoUpdate), plus the live signal for the serving cell. */
class CellRepo(private val ctx: Context) {
    private val tm get() = ctx.getSystemService(TelephonyManager::class.java).let { t ->
        val sub = SubscriptionManager.getDefaultDataSubscriptionId()
        if (sub == SubscriptionManager.INVALID_SUBSCRIPTION_ID) t else t.createForSubscriptionId(sub)
    }

    @SuppressLint("MissingPermission")
    suspend fun cells(): List<CellRow> {
        // Android 10's requestCellInfoUpdate crashes the app when the radio is off (framework NPE in onError),
        // so on 10 read the list directly; 11+ asks the modem for a fresh scan.
        val infos: List<CellInfo> = if (android.os.Build.VERSION.SDK_INT < 30) (runCatching { tm.allCellInfo }.getOrNull() ?: emptyList())
        else withTimeoutOrNull(4000) {
            suspendCancellableCoroutine { k ->
                try {
                    tm.requestCellInfoUpdate(ctx.mainExecutor, object : TelephonyManager.CellInfoCallback() {
                        override fun onCellInfo(list: MutableList<CellInfo>) { if (k.isActive) k.resume(list) }
                        override fun onError(errorCode: Int, detail: Throwable?) { if (k.isActive) k.resume(emptyList()) }
                    })
                } catch (e: Exception) { if (k.isActive) k.resume(emptyList()) }
            }
        } ?: (runCatching { tm.allCellInfo }.getOrNull() ?: emptyList())
        val live = runCatching { tm.signalStrength?.getCellSignalStrengths(CellSignalStrengthLte::class.java)?.firstOrNull() }.getOrNull()
        val rows = infos.filterIsInstance<CellInfoLte>().mapNotNull { c ->
            val id = c.cellIdentity; val s = c.cellSignalStrength
            val earfcn = id.earfcn; if (earfcn <= 0 || earfcn == Int.MAX_VALUE) return@mapNotNull null
            val useLive = c.isRegistered && live != null && ok(live.rsrp)
            CellRow(
                serving = c.isRegistered, earfcn = earfcn, pci = id.pci.takeIf { ok(it) } ?: -1, band = Bands.lteBand(earfcn),
                rsrp = (if (useLive) live!!.rsrp else s.rsrp).takeIf { ok(it) }, rsrq = (if (useLive) live!!.rsrq else s.rsrq).takeIf { ok(it) },
                snr = (if (useLive) live!!.rssnr else s.rssnr).takeIf { ok(it) }?.let { if (it < -40 || it > 40) it / 10 else it },   // MediaTek reports tenths of a dB
                tac = id.tac.takeIf { ok(it) }, ci = id.ci.takeIf { ok(it) },
                plmn = id.mccString?.let { m -> id.mncString?.let { "$m$it" } }, bwMhz = id.bandwidth.takeIf { ok(it) && it > 0 }?.div(1000),
            )
        }
        return rows.distinctBy { it.key }.sortedWith(compareByDescending<CellRow> { it.serving }.thenByDescending { it.rsrp ?: -999 })
    }

    @SuppressLint("MissingPermission")
    fun radio(): Radio = runCatching {
        val t = tm; val ss = t.serviceState
        val sim = t.simState != TelephonyManager.SIM_STATE_ABSENT
        Radio(
            sim = sim, operator = if (!sim) "No SIM" else t.networkOperatorName.ifBlank { t.simOperatorName },
            plmn = t.networkOperator ?: "", roaming = t.isNetworkRoaming,
            inService = ss?.state == ServiceState.STATE_IN_SERVICE,
            dataUp = t.dataState == TelephonyManager.DATA_CONNECTED,
            tech = when (t.dataNetworkType) { TelephonyManager.NETWORK_TYPE_LTE -> "4G"; TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_HSPA -> "3G"; TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_GPRS -> "2G"; else -> "" },
        )
    }.getOrDefault(Radio())

    private fun ok(x: Int) = x != Int.MAX_VALUE && x != CellInfo.UNAVAILABLE
}
