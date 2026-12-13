package com.sharp.aquosparts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_BOOT_COMPLETED
        ) {
            Log.i(TAG, "Applying saved AQUOS hardware settings on $action")
            AquosPrefs.applyAllOnBoot(context)
        }
    }

    companion object {
        private const val TAG = "AquosPartsBoot"
    }
}
