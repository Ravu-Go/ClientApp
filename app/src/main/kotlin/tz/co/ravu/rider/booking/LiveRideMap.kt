package tz.co.ravu.rider.booking

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import kotlin.math.*
import tz.co.ravu.rider.R
import tz.co.ravu.rider.designsystem.RavuColors as C
import tz.co.ravu.rider.designsystem.RavuType as T

internal fun tilePoint(latitude: Double, longitude: Double, zoom: Int): Pair<Double, Double> {
    val scale = 2.0.pow(zoom)
    val radians = Math.toRadians(latitude.coerceIn(-85.0511, 85.0511))
    return ((longitude + 180) / 360 * scale) to ((1 - ln(tan(radians) + 1 / cos(radians)) / PI) / 2 * scale)
}
internal fun tileLocation(x: Double, y: Double, zoom: Int): PlacePoint {
    val scale = 2.0.pow(zoom)
    val longitude = (x / scale * 360 - 180).coerceIn(-180.0, 180.0)
    val latitude = Math.toDegrees(atan(sinh(PI * (1 - 2 * y / scale)))).coerceIn(-85.0511, 85.0511)
    return PlacePoint(String.format(java.util.Locale.ROOT, "%.5f, %.5f", latitude, longitude), latitude, longitude)
}

private object MapTiles {
    @Volatile private var client: OkHttpClient? = null
    @Synchronized fun client(cacheDir: File): OkHttpClient = client ?: OkHttpClient.Builder()
        .cache(Cache(File(cacheDir, "rider-map-tiles"), 32L * 1024 * 1024))
        .callTimeout(8, java.util.concurrent.TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build().also { client = it }

    suspend fun visible(client: OkHttpClient, zoom: Int, left: Int, top: Int): Map<Pair<Int, Int>, ImageBitmap> =
        withContext(Dispatchers.IO) {
            val max = 1 shl zoom
            val tiles = mutableMapOf<Pair<Int, Int>, ImageBitmap>()
            for (y in top..top + 2) for (x in left..left + 2) {
                if (x !in 0 until max || y !in 0 until max) continue
                try {
                    val url = "https://tile.openstreetmap.org/" + zoom + "/" + x + "/" + y + ".png"
                    client.newCall(Request.Builder().url(url).header("User-Agent", "RavuRider-Staging/0.3.1 (+https://ravultd.com)").build()).execute().use { response ->
                        val body = response.body
                        if (response.isSuccessful && body != null && !body.source().request(1_048_577)) {
                            val bytes = body.bytes()
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let {
                                tiles[x to y] = it.asImageBitmap()
                            }
                        }
                    }
                } catch (_: java.io.IOException) { /* Failed tiles retain the fallback surface. */ }
            }
            tiles
        }
}

/** The closest zoom that keeps both points in view. */
internal fun zoomToFit(a: PlacePoint, b: PlacePoint): Int {
    val span = maxOf(kotlin.math.abs(a.latitude - b.latitude), kotlin.math.abs(a.longitude - b.longitude), 0.0001)
    return (15 - ceil(kotlin.math.log2(span / 0.007)).toInt()).coerceIn(8, 15)
}

/** [driver] is a moving vehicle, drawn darker than the fixed points; the map follows it. */
@Composable
internal fun LiveRideMap(pickup: PlacePoint?, destination: PlacePoint?, route: List<PlacePoint>, enabled: Boolean = true, onPick: ((PlacePoint) -> Unit)? = null, mapHeight: androidx.compose.ui.unit.Dp = 220.dp, driver: PlacePoint? = null) {
    val context = LocalContext.current
    val points = listOfNotNull(pickup, destination, driver) + route
    val centralLat = if (points.isEmpty()) -6.7924 else points.map { it.latitude }.average()
    val centralLon = if (points.isEmpty()) 39.2083 else points.map { it.longitude }.average()
    var zoom by remember(pickup, destination, driver) { mutableIntStateOf(if (destination == null) 15 else if (driver != null) zoomToFit(driver, destination) else 12) }
    var center by remember(pickup, destination, driver) { mutableStateOf(centralLat to centralLon) }
    val projected = tilePoint(center.first, center.second, zoom)
    val left = floor(projected.first).toInt() - 1
    val top = floor(projected.second).toInt() - 1
    var tiles by remember { mutableStateOf<Map<Pair<Int, Int>, ImageBitmap>>(emptyMap()) }
    LaunchedEffect(zoom, left, top, enabled) {
        tiles = if (enabled) MapTiles.visible(MapTiles.client(context.cacheDir), zoom, left, top) else emptyMap()
    }
    Column {
        Box(Modifier.fillMaxWidth().height(mapHeight).clip(RoundedCornerShape(16.dp)).background(C.Surface)) {
            val click = if (onPick == null) Modifier else Modifier.pointerInput(zoom, left, top) {
                detectTapGestures { pos -> onPick(tileLocation((left + pos.x / (size.width / 3f)).toDouble(), (top + (pos.y + (size.width - size.height) / 2f) / (size.width / 3f)).toDouble(), zoom)) }
            }
            Canvas(Modifier.matchParentSize().then(click)) {
                val w = size.width / 3
                val h = w
                val verticalOffset = (size.height - size.width) / 2
                tiles.forEach { (coordinate, bitmap) ->
                    if (coordinate.first in left..left + 2 && coordinate.second in top..top + 2) {
                        drawImage(bitmap, dstOffset = IntOffset(((coordinate.first-left)*w).roundToInt(), ((coordinate.second-top)*h + verticalOffset).roundToInt()),
                            dstSize = IntSize(ceil(w).toInt(), ceil(h).toInt()))
                    }
                }
                fun screen(point: PlacePoint): Offset {
                    val xy = tilePoint(point.latitude, point.longitude, zoom)
                    return Offset(((xy.first-left)*w).toFloat(), ((xy.second-top)*h + verticalOffset).toFloat())
                }
                route.zipWithNext().forEach { (a,b) -> drawLine(C.Blue, screen(a), screen(b), strokeWidth = 4.dp.toPx()) }
                listOfNotNull(pickup, destination).forEach { drawCircle(C.Blue, 6.dp.toPx(), screen(it)); drawCircle(C.White, 2.dp.toPx(), screen(it)) }
                driver?.let { drawCircle(C.White, 11.dp.toPx(), screen(it)); drawCircle(C.Navy, 9.dp.toPx(), screen(it)) }
            }
            if (tiles.isEmpty()) Text(stringResource(R.string.booking_map_unavailable), modifier = Modifier.align(Alignment.Center), color = C.Muted, style = T.Supporting)
            Text("© OpenStreetMap contributors", color = C.Ink, style = T.Tag, modifier = Modifier.align(Alignment.BottomEnd).background(C.White).padding(4.dp))
        }
        if (enabled && onPick != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { zoom = (zoom-1).coerceAtLeast(8) }) { Text("−") }
            TextButton(onClick = { zoom = (zoom+1).coerceAtMost(18) }) { Text("+") }
            TextButton(onClick = { val p = tileLocation(projected.first-1, projected.second, zoom); center = p.latitude to p.longitude }) { Text("←") }
            TextButton(onClick = { val p = tileLocation(projected.first+1, projected.second, zoom); center = p.latitude to p.longitude }) { Text("→") }
            TextButton(onClick = { val p = tileLocation(projected.first, projected.second-1, zoom); center = p.latitude to p.longitude }) { Text("↑") }
            TextButton(onClick = { val p = tileLocation(projected.first, projected.second+1, zoom); center = p.latitude to p.longitude }) { Text("↓") }
        }
        if (onPick != null) Text(stringResource(R.string.booking_map_pick), style = T.Supporting, color = C.Muted)
    }
}
