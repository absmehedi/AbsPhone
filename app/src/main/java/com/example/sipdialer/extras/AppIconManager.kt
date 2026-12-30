package com.example.sipdialer.extras

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.example.sipdialer.data.preferences.AppIconOption
import com.example.sipdialer.data.preferences.AppPreferences

/**
 * Premium launcher icon: one <activity-alias> per icon in the manifest, exactly one enabled.
 * Some launchers take a few seconds to show the new icon.
 */
object AppIconManager {
    fun apply(context: Context, option: AppIconOption) {
        val pm = context.packageManager
        val pkg = context.packageName
        // Enable the new alias first so the app always has a launcher entry.
        AppIconOption.entries.sortedBy { if (it == option) 0 else 1 }.forEach { o ->
            val cn = ComponentName(pkg, "com.example.sipdialer" + o.alias)
            val state = if (o == option) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            runCatching { pm.setComponentEnabledSetting(cn, state, PackageManager.DONT_KILL_APP) }
        }
        AppPreferences.setAppIcon(option)
    }
}
