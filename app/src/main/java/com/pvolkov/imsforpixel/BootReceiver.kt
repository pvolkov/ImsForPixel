package com.pvolkov.imsforpixel

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!VolteSettings.autoApplyOnBoot(context)) return
        if (!VolteSettings.isAdbPaired(context)) {
            Log.d(TAG, "Skipping boot auto-apply: ADB not paired")
            return
        }
        Log.d(TAG, "Scheduling boot auto-apply job")
        BootAutoApplyJobService.schedule(context)
    }

    private companion object {
        const val TAG = "BootReceiver"
    }
}
