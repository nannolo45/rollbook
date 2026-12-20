package app.rollbook.meter

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat

/**
 * Where a frame was shot, from the freshest last-known fix across the phone's providers. No Play Services and no
 * waiting for a new fix: logging must stay instant. Null when permission is off or there's no recent fix.
 */
class Locator(context: Context) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(LocationManager::class.java)

    fun lastKnown(maxAgeMillis: Long = 10 * 60 * 1000L): Location? {
        val fine = ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse || manager == null) return null
        return try {
            manager.getProviders(true)
                .mapNotNull { manager.getLastKnownLocation(it) }
                .filter { System.currentTimeMillis() - it.time <= maxAgeMillis }
                .maxByOrNull { it.time }
        } catch (_: SecurityException) {
            null
        }
    }
}
