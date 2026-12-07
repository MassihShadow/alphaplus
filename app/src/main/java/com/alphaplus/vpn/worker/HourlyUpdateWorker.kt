package com.alphaplus.vpn.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.alphaplus.vpn.R
import com.alphaplus.vpn.core.VpnManager
import com.alphaplus.vpn.db.Database
import com.alphaplus.vpn.model.Protocol
import com.alphaplus.vpn.net.Fetchers
import com.alphaplus.vpn.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Runs every 1 hour: refreshes the free-config pool for the selections the
 * user made in the "Free configs" screen, prunes stale free configs and
 * notifies about new ones.
 */
class HourlyUpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    companion object {
        const val UNIQUE_NAME = "alpha_hourly_free_update"
        private const val CHANNEL_ID = "alpha_updates"
        private const val NOTIF_ID = 2002
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = Prefs.get(applicationContext)
        if (!prefs.getBoolean(Prefs.KEY_AUTO_UPDATE, true)) return@withContext Result.success()

        val db = Database.get(applicationContext)
        val existing = db.getUris()
        val selections = readSelections(prefs)
        val subUrl = prefs.getString(Prefs.KEY_SUB_URL, null)

        var added = 0
        for (sel in selections) {
            val list = Fetchers.fetchFree(
                sel.optString("country", ""),
                Protocol.fromId(sel.optString("protocol", "")),
                10, existing, subUrl
            )
            val res = db.insertAll(list, isFree = true)
            added += res.first
            res.second
        }

        val active = prefs.getLong(Prefs.KEY_ACTIVE_PROFILE, -1)
        db.pruneFreeOlderThan(24L * 3600L * 1000L, active)

        prefs.edit().putLong(Prefs.KEY_LAST_FREE_UPDATE, System.currentTimeMillis()).apply()
        if (added > 0) notify(added)
        Result.success()
    }

    private fun readSelections(prefs: android.content.SharedPreferences): List<JSONObject> {
        val raw = prefs.getString(Prefs.KEY_SELECTIONS, null)
        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONArray(raw)
                val out = mutableListOf<JSONObject>()
                for (i in 0 until arr.length()) out.add(arr.getJSONObject(i))
                if (out.isNotEmpty()) return out
            } catch (_: Exception) {
            }
        }
        // default: one mixed selection (all countries, any protocol)
        return listOf(JSONObject().put("country", "").put("protocol", ""))
    }

    private fun notify(added: Int) {
        val ctx = applicationContext
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, ctx.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(ctx.getString(R.string.app_name))
            .setContentText(ctx.getString(R.string.free_result_partial, added))
            .setAutoCancel(true)
            .build()
        try { nm.notify(NOTIF_ID, n) } catch (_: Exception) {}
    }
}
