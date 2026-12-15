package com.courier.delivery.util

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.SystemClock
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * The "last known" position can be hours old, so the route could start from the wrong place.
 * This returns a recent position (under a minute old) or asks the phone for a fresh one.
 */
object FreshLocation {

    @SuppressLint("MissingPermission")
    suspend fun get(context: Context): Location? {
        val last = LocationHelper.getLastKnownLocation(context)
        if (last != null && ageMs(last) < 60_000L) return last
        val fresh = try {
            withTimeoutOrNull(12_000L) {
                val client = LocationServices.getFusedLocationProviderClient(context)
                suspendCancellableCoroutine<Location?> { cont ->
                    val source = CancellationTokenSource()
                    cont.invokeOnCancellation { source.cancel() }
                    client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, source.token)
                        .addOnSuccessListener { cont.resume(it) }
                        .addOnFailureListener { cont.resume(null) }
                }
            }
        } catch (e: Exception) {
            null
        }
        return fresh ?: last
    }

    private fun ageMs(l: Location): Long =
        (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000L
}
