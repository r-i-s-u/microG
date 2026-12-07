/*
 * Copyright (C) 2026 Morphe.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.microg.gms.ui.updater

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * Cancels a daily update alarm left by an older app version.
 */
object UpdateCheckScheduler {

    const val ACTION_CHECK = "org.microg.gms.ui.updater.CHECK"

    private const val REQUEST_CODE = 0x5A17
    /** Cancels a previously scheduled daily check from an older app version. */
    @JvmStatic
    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = pendingIntent(context)
        alarmManager.cancel(pending)
        pending.cancel()
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent().setClassName(
            context.packageName,
            "org.microg.gms.ui.updater.UpdateCheckReceiver"
        ).setAction(ACTION_CHECK)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
