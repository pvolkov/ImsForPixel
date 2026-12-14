package com.pvolkov.imsforpixel

import android.Manifest
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import com.flyfishxu.kadb.Kadb
import com.pvolkov.imsforpixel.adb.AdbDiscovery
import com.pvolkov.imsforpixel.system.ConnectivityMonitor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class BootAutoApplyJobService : JobService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        if (!VolteSettings.autoApplyOnBoot(this) || !VolteSettings.isAdbPaired(this)) {
            return false
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            var reschedule = false
            try {
                reschedule = runAutoApply()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Boot auto-apply failed unexpectedly", e)
            } finally {
                jobFinished(params, reschedule)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        activeJob?.cancel()
        activeJob = null
        return true
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    private suspend fun runAutoApply(): Boolean {
        if (!ConnectivityMonitor(this).isWifiConnected()) {
            Log.d(TAG, "Wi-Fi not connected yet; rescheduling")
            return true
        }

        val alreadyEnabled = Settings.Global.getInt(contentResolver, ADB_WIFI_ENABLED, 0) == 1
        var enabledByUs = false
        if (!alreadyEnabled) {
            if (!hasWriteSecureSettings(this)) {
                Log.w(TAG, "WRITE_SECURE_SETTINGS not granted; cannot enable Wireless Debugging")
                return false
            }
            try {
                Settings.Global.putInt(contentResolver, ADB_WIFI_ENABLED, 1)
                enabledByUs = true
                Log.d(TAG, "Enabled Wireless Debugging for boot auto-apply")
            } catch (e: SecurityException) {
                Log.e(TAG, "Failed to enable Wireless Debugging via Settings.Global", e)
                return false
            }
        }

        try {
            val port = AdbDiscovery(this).awaitConnectPort(timeoutMs = 20_000)
            if (port == null) {
                Log.w(TAG, "ADB connect port not discovered within timeout; rescheduling")
                return true
            }
            Log.d(TAG, "Discovered ADB connect port $port; running instrumentation")
            val response = Kadb.create("127.0.0.1", port, 120_000, 120_000).use { kadb ->
                val cmd = InstrumentationHelper.instrumentCommand(clear = false, slot = null)
                kadb.shell(cmd)
            }
            if (response.exitCode == 0) {
                VolteSettings.setLastAdbPort(this, port)
                Log.d(TAG, "Boot auto-apply completed successfully")
            } else {
                Log.e(TAG, "Boot auto-apply failed (${response.exitCode}): ${response.output}")
            }
            return false
        } finally {
            if (enabledByUs) {
                runCatching {
                    Settings.Global.putInt(contentResolver, ADB_WIFI_ENABLED, 0)
                    Log.d(TAG, "Disabled Wireless Debugging after boot auto-apply")
                }.onFailure {
                    Log.w(TAG, "Failed to disable Wireless Debugging after boot auto-apply", it)
                }
            }
        }
    }

    companion object {
        private const val TAG = "BootAutoApplyJob"
        private const val JOB_ID = 1001
        private const val ADB_WIFI_ENABLED = "adb_wifi_enabled"

        fun hasWriteSecureSettings(context: Context): Boolean {
            return context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
                PackageManager.PERMISSION_GRANTED
        }

        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            val component = ComponentName(context, BootAutoApplyJobService::class.java)
            val info = JobInfo.Builder(JOB_ID, component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .setBackoffCriteria(30_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .setPersisted(false)
                .build()
            scheduler.schedule(info)
        }

        fun cancel(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            scheduler.cancel(JOB_ID)
        }
    }
}
