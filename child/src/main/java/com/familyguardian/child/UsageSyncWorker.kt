package com.familyguardian.child

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.app.usage.UsageEvents
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.content.Context
import android.os.Process
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.work.Worker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import java.security.KeyStore

class UsageSyncWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): ListenableWorker.Result {
        val prefs = getApplicationContext().getSharedPreferences("device_identity", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("paired", false) || !prefs.getBoolean("usage_sync_enabled", false)) {
            return ListenableWorker.Result.success()
        }
        val key = try { readDeviceKey(prefs) } catch (_: Exception) { return ListenableWorker.Result.failure() }
        if (!hasUsageAccess()) return ListenableWorker.Result.success()
        return try {
            val now = System.currentTimeMillis()
            val start = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val manager = applicationContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val totalMs = estimateForegroundTime(manager, start, now)
            val minutes = (totalMs / 60000L).coerceIn(0L, 1440L).toInt()
            val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
            if (!prefs.getBoolean("paired", false) || !prefs.getBoolean("usage_sync_enabled", false)) {
                return ListenableWorker.Result.success()
            }
            val heartbeat = send("/devices/heartbeat", "POST", key, JSONObject())
            if (heartbeat == 401) return deactivateRevokedDevice(prefs)
            if (heartbeat !in 200..299) return if (shouldRetryHttpStatus(heartbeat)) ListenableWorker.Result.retry() else ListenableWorker.Result.failure()
            if (!prefs.getBoolean("paired", false) || !prefs.getBoolean("usage_sync_enabled", false)) {
                return ListenableWorker.Result.success()
            }
            val policy = getPolicy(key)
            if (!prefs.getBoolean("paired", false) || !prefs.getBoolean("usage_sync_enabled", false)) {
                return ListenableWorker.Result.success()
            }
            val policyData = policy.optJSONObject("policy")
            val dailyLimit = policyData?.optInt("daily_limit_minutes", 120) ?: 120
            val quietStart = policyData?.optString("quiet_start")?.takeIf { it.isNotBlank() && it != "null" }
            val quietEnd = policyData?.optString("quiet_end")?.takeIf { it.isNotBlank() && it != "null" }
            if (dailyLimit > 0 && minutes >= dailyLimit &&
                !isWithinQuietHours(java.time.LocalTime.now(), quietStart, quietEnd)) {
                notifyLimitReached(date, minutes, dailyLimit)
            }
            if (!prefs.getBoolean("paired", false) || !prefs.getBoolean("usage_sync_enabled", false)) {
                return ListenableWorker.Result.success()
            }
            val response = send("/devices/usage-report", "POST", key,
                JSONObject().put("reportDate", date).put("totalMinutes", minutes))
            if (response == 401) return deactivateRevokedDevice(prefs)
            if (response in 200..299) ListenableWorker.Result.success() else if (shouldRetryHttpStatus(response)) ListenableWorker.Result.retry() else ListenableWorker.Result.failure()
        } catch (e: HttpStatusException) {
            if (e.statusCode == 401) deactivateRevokedDevice(prefs)
            else if (shouldRetryHttpStatus(e.statusCode)) ListenableWorker.Result.retry()
            else ListenableWorker.Result.failure()
        } catch (_: Exception) {
            ListenableWorker.Result.retry()
        }
    }

    /**
     * Estimates the union of foreground intervals instead of summing per-app totals.
     * This avoids double-counting time when multiple apps have overlapping foreground
     * activities. Android may still omit or delay events, so this remains an estimate.
     */
    private fun estimateForegroundTime(manager: UsageStatsManager, dayStart: Long, now: Long): Long {
        val queryStart = (dayStart - 24L * 60L * 60L * 1000L).coerceAtLeast(0L)
        val events = manager.queryEvents(queryStart, now)
        val event = UsageEvents.Event()
        val estimator = ForegroundUsageEstimator(dayStart, now)
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val foreground = when (event.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND,
                UsageEvents.Event.ACTIVITY_RESUMED -> true
                UsageEvents.Event.MOVE_TO_BACKGROUND,
                UsageEvents.Event.ACTIVITY_PAUSED -> false
                else -> null
            } ?: continue
            estimator.accept(ForegroundUsageEvent(event.timeStamp, foreground, event.packageName.orEmpty(), event.className))
        }
        return estimator.finish()
    }

    private class HttpStatusException(val statusCode: Int) : Exception("HTTP $statusCode")

    private fun hasUsageAccess(): Boolean {
        val appOps = applicationContext.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(),
            applicationContext.packageName) == AppOpsManager.MODE_ALLOWED
    }

    private fun readDeviceKey(prefs: android.content.SharedPreferences): String {
        val encrypted = prefs.getString("enc", null) ?: error("Missing encrypted device key")
        val iv = prefs.getString("iv", null) ?: error("Missing IV")
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val secret = store.getKey("fg_device_key_v1", null) as javax.crypto.SecretKey
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        return String(cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP)), Charsets.UTF_8)
    }

    private fun send(path: String, method: String, key: String, body: JSONObject): Int {
        val base = BuildConfig.API_BASE_URL.trimEnd('/')
        require(base.startsWith("https://") && !base.contains("example.invalid")) { "API endpoint must use HTTPS" }
        val connection = (URL(base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12000
            readTimeout = 15000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Device-Key", key)
            if (method != "GET") {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        return try {
            if (method != "GET") {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            (if (status in 200..299) connection.inputStream else connection.errorStream)?.close()
            status
        } finally {
            connection.disconnect()
        }
    }

    private fun getPolicy(key: String): JSONObject {
        val base = BuildConfig.API_BASE_URL.trimEnd('/')
        require(base.startsWith("https://") && !base.contains("example.invalid"))
        val connection = (URL("$base/devices/policy").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 15000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Device-Key", key)
        }
        return try {
            val status = connection.responseCode
            val raw = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw HttpStatusException(status)
            JSONObject(raw)
        } finally {
            connection.disconnect()
        }
    }

    private fun notifyLimitReached(date: String, used: Int, limit: Int) {
        val prefs = getApplicationContext().getSharedPreferences("device_identity", Context.MODE_PRIVATE)
        // Re-check consent at the notification boundary: the user may have opted out
        // after the worker fetched policy but before it reached this method.
        if (!prefs.getBoolean("paired", false) || !prefs.getBoolean("usage_sync_enabled", false)) return
        if (limit <= 0 || used < limit) return
        if (prefs.getString("limit_notified_date", null) == date) return
        val manager = getApplicationContext().getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "family_guardian_usage"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(channelId, "تنبيهات وقت الاستخدام", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(getApplicationContext(), channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(getApplicationContext())
        }.setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("تنبيه وقت الاستخدام")
            .setContentText("بلغ الاستخدام $used دقيقة، والحد اليومي المحدد $limit دقيقة.")
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(1001, notification)
            prefs.edit().putString("limit_notified_date", date).apply()
        } catch (_: SecurityException) {
            // Notifications may be disabled by the device user.
        }
    }

    private fun deactivateRevokedDevice(prefs: android.content.SharedPreferences): ListenableWorker.Result {
        prefs.edit().putBoolean("paired", false).putBoolean("usage_sync_enabled", false).apply()
        // A revoked device must not keep waking up on the periodic schedule.
        androidx.work.WorkManager.getInstance(applicationContext)
            .cancelUniqueWork("family_guardian_usage_sync")
        return ListenableWorker.Result.success()
    }

}
