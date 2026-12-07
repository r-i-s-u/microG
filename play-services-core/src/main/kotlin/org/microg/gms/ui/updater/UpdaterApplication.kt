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

import android.app.Application
import android.os.Build
import com.google.android.material.color.DynamicColors

/**
 * Applies the wallpaper colour scheme on Android 12+ and clears any daily update check
 * alarm left behind by an older app version. Updates remain available as a manual action.
 */
class UpdaterApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // The values-v31 theme pins the md_theme palette, and this overlay is applied on
        // top of it, so the wallpaper colours win wherever the system provides them.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            DynamicColors.applyToActivitiesIfAvailable(this)
        }
        UpdateCheckScheduler.cancel(this)
        AppUpdater.persistDevChannelIfNeeded(this)
    }
}
