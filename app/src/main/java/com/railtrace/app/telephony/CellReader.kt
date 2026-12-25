package com.railtrace.app.telephony

import android.annotation.SuppressLint
import android.os.Build
import android.os.SystemClock
import android.telephony.CellIdentityNr
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.TelephonyManager
import com.railtrace.app.engine.CellKey
import com.railtrace.app.engine.Radio

data class CellObservation(val ts: Long, val keys: List<CellKey>, val registered: CellKey?)

/**
 * Converts Android's raw CellInfo objects into normalized [CellKey]s.
 * Every extraction is wrapped in try/catch because OEM telephony stacks are creative.
 */
object CellReader {

    @SuppressLint("MissingPermission")
    fun read(tm: TelephonyManager): List<CellInfo> = try {
        tm.allCellInfo ?: emptyList()
    } catch (_: Throwable) {
        emptyList()
    }

    fun toObservation(infos: List<CellInfo>, now: Long = System.currentTimeMillis()): CellObservation? {
        if (infos.isEmpty()) return null
        val keys = ArrayList<CellKey>(infos.size)
        var registered: CellKey? = null
        val elapsed = SystemClock.elapsedRealtimeNanos()
        var newestAge = Long.MAX_VALUE
        for (ci in infos) {
            @Suppress("DEPRECATION")
            val acquired = if (Build.VERSION.SDK_INT >= 30) ci.timestampMillis * 1_000_000L else ci.timeStamp
            val ageMs = (elapsed - acquired) / 1_000_000L
            if (acquired <= 0L || ageMs !in 0L..45_000L) continue
            newestAge = minOf(newestAge, ageMs)
            val key = extract(ci) ?: continue
            if (!keys.contains(key)) keys.add(key)
            if (ci.isRegistered && registered == null) registered = key
        }
        if (keys.isEmpty()) return null
        return CellObservation(now - newestAge, keys, registered)
    }

    private fun combine(strMcc: String?, strMnc: String?, legacyMcc: Int, legacyMnc: Int): Pair<Int, Int>? {
        var mcc = strMcc?.trim()?.toIntOrNull()
        var mnc = strMnc?.trim()?.toIntOrNull()
        if (mcc == null && legacyMcc in 1..999) mcc = legacyMcc
        if (mnc == null && legacyMnc in 0..999) mnc = legacyMnc
        if (mcc == null || mnc == null || mcc !in 1..999 || mnc !in 0..999) return null
        return mcc to mnc
    }

    @Suppress("DEPRECATION")
    private fun extract(ci: CellInfo): CellKey? = try {
        when (ci) {
            is CellInfoGsm -> {
                val id = ci.cellIdentity
                val mm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    combine(id.mccString, id.mncString, id.mcc, id.mnc)
                } else {
                    combine(null, null, id.mcc, id.mnc)
                }
                val lac = id.lac
                val cid = id.cid
                if (mm != null && lac in 0..65535 && cid in 0..65535) {
                    CellKey(Radio.GSM, mm.first, mm.second, lac, cid.toLong())
                } else null
            }

            is CellInfoWcdma -> {
                val id = ci.cellIdentity
                val mm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    combine(id.mccString, id.mncString, id.mcc, id.mnc)
                } else {
                    combine(null, null, id.mcc, id.mnc)
                }
                val lac = id.lac
                val cid = id.cid
                if (mm != null && lac in 0..65535 && cid in 0..0x0FFFFFFF) {
                    CellKey(Radio.UMTS, mm.first, mm.second, lac, cid.toLong() and 0xFFFFFFFFL)
                } else null
            }

            is CellInfoLte -> {
                val id = ci.cellIdentity
                val mm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    combine(id.mccString, id.mncString, id.mcc, id.mnc)
                } else {
                    combine(null, null, id.mcc, id.mnc)
                }
                val tac = id.tac
                val cid = id.ci
                if (mm != null && tac in 0..0xFFFFFF && cid in 0..0x0FFFFFFF) {
                    CellKey(Radio.LTE, mm.first, mm.second, tac, cid.toLong() and 0xFFFFFFFFL)
                } else null
            }

            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && ci is CellInfoNr) {
                    val id = ci.cellIdentity as? CellIdentityNr
                    if (id == null) {
                        null
                    } else {
                        val mm = combine(id.mccString, id.mncString, -1, -1)
                        val tac = id.tac
                        val nci = id.nci
                        if (mm != null && tac in 0..0xFFFFFF && nci in 0..0xFFFFFFFFFL) {
                            CellKey(Radio.NR, mm.first, mm.second, tac, nci)
                        } else null
                    }
                } else null
            }
        }
    } catch (_: Throwable) {
        null
    }
}
