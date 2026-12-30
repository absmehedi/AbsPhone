package com.example.sipdialer.sip

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.PowerManager
import android.util.Log

/**
 * Turns the screen off (and ignores touches) while the phone is held to the ear during a call.
 *
 * It uses the system's PROXIMITY_SCREEN_OFF_WAKE_LOCK, which reads the TYPE_PROXIMITY sensor with
 * the device's own threshold, blanks the display, blocks touches and restores everything when the
 * phone moves away. The sensor is only watched while the lock is held, i.e. during an earpiece call,
 * so there is no listener to leak. Devices without a proximity sensor simply skip it.
 */
class ProximityController(context: Context) {
    private val wakeLock: PowerManager.WakeLock? = run {
        val sensors = context.getSystemService(SensorManager::class.java)
        val pm = context.getSystemService(PowerManager::class.java)
        val hasSensor = sensors?.getDefaultSensor(Sensor.TYPE_PROXIMITY) != null
        if (pm != null && hasSensor && pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "AbsPhone:proximity").apply { setReferenceCounted(false) }
        } else {
            Log.i("Proximity", "No proximity sensor / screen-off lock on this device")
            null
        }
    }

    fun setActive(active: Boolean) {
        val wl = wakeLock ?: return
        runCatching {
            if (active && !wl.isHeld) {
                // Safety timeout well beyond any normal call; released explicitly when the call ends.
                wl.acquire(4 * 60 * 60 * 1000L)
            } else if (!active && wl.isHeld) {
                // Keep the screen off until the phone actually leaves the ear, then release.
                wl.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
            }
        }.onFailure { Log.w("Proximity", "Wake lock change failed", it) }
    }
}
