package tz.co.ravu.rider.booking

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import android.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** A user-initiated foreground fix. Approximate or denied permissions leave manual selection available. */
internal fun freshCoordinates(latitude:Double, longitude:Double, ageMillis:Long, accuracyMeters:Float):PlacePoint? {
    if(!latitude.isFinite()||!longitude.isFinite()||latitude !in -90.0..90.0||longitude !in -180.0..180.0 ||
        ageMillis !in 0..30_000 || !accuracyMeters.isFinite() || accuracyMeters !in 0f..1000f) return null
    return PlacePoint(String.format(Locale.ROOT,"%.5f, %.5f",latitude,longitude),latitude,longitude)
}

@SuppressLint("MissingPermission")
internal suspend fun foregroundLocation(context:Context):PlacePoint? {
    val fine=ContextCompat.checkSelfPermission(context,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED
    val coarse=ContextCompat.checkSelfPermission(context,Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED
    if(!fine&&!coarse)return null
    val manager=context.getSystemService(LocationManager::class.java)?:return null
    val provider=try {
        listOfNotNull(LocationManager.GPS_PROVIDER.takeIf{fine},LocationManager.NETWORK_PROVIDER)
            .firstOrNull{manager.isProviderEnabled(it)}
    }catch(_:RuntimeException){null}?:return null
    val result:Location?=withTimeoutOrNull(12_000){
        suspendCancellableCoroutine<Location?>{continuation->
            val cancel=CancellationSignal()
            continuation.invokeOnCancellation{cancel.cancel()}
            try {
                LocationManagerCompat.getCurrentLocation(manager,provider,cancel,ContextCompat.getMainExecutor(context)){location->
                    if(continuation.isActive)continuation.resume(location)
                }
            }catch(_:RuntimeException){if(continuation.isActive)continuation.resume(null)}
        }
    }
    return result?.let{location->
        val age=(SystemClock.elapsedRealtimeNanos()-location.elapsedRealtimeNanos)/1_000_000
        freshCoordinates(location.latitude,location.longitude,age,if(location.hasAccuracy())location.accuracy else Float.NaN)
    }
}
