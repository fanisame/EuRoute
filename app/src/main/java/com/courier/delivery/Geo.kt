package com.courier.delivery

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.net.Uri
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

/** Γεωκωδικοποίηση με τον ενσωματωμένο Geocoder του Android (χωρίς API key). */
object Geo {

    suspend fun geocode(ctx: Context, s: Stop): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        try {
            if (!Geocoder.isPresent()) return@withContext null
            val geocoder = Geocoder(ctx, Locale("el", "GR"))
            val query = listOf("${s.street} ${s.number}".trim(), s.postalCode, s.city, "Greece")
                .filter { it.isNotBlank() }
                .joinToString(", ")
            @Suppress("DEPRECATION")
            val results = geocoder.getFromLocationName(query, 5)
            if (results.isNullOrEmpty()) return@withContext null
            // Αν υπάρχουν πολλοί δρόμοι με το ίδιο όνομα, προτιμάται αυτός με το ίδιο ΤΚ.
            val wanted = s.postalCode.replace(" ", "")
            val best = results.firstOrNull {
                wanted.isNotBlank() && (it.postalCode ?: "").replace(" ", "") == wanted
            } ?: results.first()
            Pair(best.latitude, best.longitude)
        } catch (e: Exception) {
            null
        }
    }
}

object LocationHelper {

    fun hasPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun current(ctx: Context): Location? {
        if (!hasPermission(ctx)) return null
        val client = LocationServices.getFusedLocationProviderClient(ctx)
        return suspendCancellableCoroutine<Location?> { cont ->
            val source = CancellationTokenSource()
            cont.invokeOnCancellation { source.cancel() }
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, source.token)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resume(null) }
        }
    }
}

object Nav {

    fun maps(ctx: Context, s: Stop) {
        val lat = s.lat
        val lng = s.lng
        val target = if (lat != null && lng != null) "$lat,$lng" else Uri.encode(s.addressLine)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$target"))
            .setPackage("com.google.android.apps.maps")
        try {
            ctx.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            try {
                ctx.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(s.addressLine)))
                )
            } catch (e2: Exception) {
                // καμία εφαρμογή χαρτών
            }
        }
    }

    fun waze(ctx: Context, s: Stop) {
        val lat = s.lat
        val lng = s.lng
        val target = if (lat != null && lng != null) "ll=$lat,$lng" else "q=" + Uri.encode(s.addressLine)
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?$target&navigate=yes")))
        } catch (e: Exception) {
            // καμία εφαρμογή
        }
    }
}
