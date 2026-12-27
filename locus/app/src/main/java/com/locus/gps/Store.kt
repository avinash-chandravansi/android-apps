package com.locus.gps

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.math.cos
import kotlin.random.Random

/** The hardcoded home point. Change these and rebuild for a different default. */
object Fixed {
    const val NAME = "Kanpur Airport"
    const val LAT = 26.404301       // Kanpur Airport (KNU), Chakeri
    const val LNG = 80.410103
    const val ACCURACY = 5f         // metres reported to apps
    const val ALTITUDE = 125.0      // metres above sea level (field elevation)
}

data class Spot(
    val name: String = Fixed.NAME,
    val lat: Double = Fixed.LAT,
    val lng: Double = Fixed.LNG,
    val accuracy: Float = Fixed.ACCURACY,
    val altitude: Double = Fixed.ALTITUDE,
    val jitter: Float = 0f,          // metres of random wobble, 0 = perfectly still
)

data class Place(val name: String, val lat: Double, val lng: Double, val builtIn: Boolean = false)

val BUILT_IN = listOf(
    Place(Fixed.NAME, Fixed.LAT, Fixed.LNG, true),
    Place("Kanpur Central", 26.4537, 80.3513, true),
    Place("India Gate, Delhi", 28.6129, 77.2295, true),
    Place("Gateway of India, Mumbai", 18.9220, 72.8347, true),
    Place("MG Road, Bengaluru", 12.9757, 77.6050, true),
)

object Geo {
    fun validLat(v: Double?) = v != null && v in -90.0..90.0
    fun validLng(v: Double?) = v != null && v in -180.0..180.0

    /** Pulls "lat, lng" out of pasted text such as "26.4043, 80.4101" or a maps link. */
    fun parsePair(text: String): Pair<Double, Double>? {
        val m = Regex("""(-?\d{1,2}(?:\.\d+)?)\s*[,;\s]\s*(-?\d{1,3}(?:\.\d+)?)""").find(text) ?: return null
        val lat = m.groupValues[1].toDoubleOrNull()
        val lng = m.groupValues[2].toDoubleOrNull()
        return if (validLat(lat) && validLng(lng)) lat!! to lng!! else null
    }

    /** A point within [metres] of the given one (uniform in a square, good enough for wobble). */
    fun jitter(lat: Double, lng: Double, metres: Float, rnd: Random = Random): Pair<Double, Double> {
        if (metres <= 0f) return lat to lng
        val r = metres / 111_320.0
        val dLat = (rnd.nextDouble() - 0.5) * 2 * r
        val dLng = (rnd.nextDouble() - 0.5) * 2 * r / cos(Math.toRadians(lat)).coerceAtLeast(1e-6)
        return (lat + dLat).coerceIn(-90.0, 90.0) to (lng + dLng).coerceIn(-180.0, 180.0)
    }

    fun encode(places: List<Place>) =
        places.joinToString("\n") { "${it.lat}|${it.lng}|${it.name.replace("\n", " ")}" }

    fun decode(text: String): List<Place> = text.lines().mapNotNull { line ->
        val p = line.split("|", limit = 3)
        val lat = p.getOrNull(0)?.toDoubleOrNull()
        val lng = p.getOrNull(1)?.toDoubleOrNull()
        val name = p.getOrNull(2)?.trim().orEmpty()
        if (validLat(lat) && validLng(lng) && name.isNotEmpty()) Place(name, lat!!, lng!!) else null
    }
}

private val Context.ds: DataStore<Preferences> by preferencesDataStore("locus")

class Store(ctx: Context) {
    private val ds = ctx.applicationContext.ds
    private val kName = stringPreferencesKey("name")
    private val kLat = doublePreferencesKey("lat")
    private val kLng = doublePreferencesKey("lng")
    private val kAcc = floatPreferencesKey("acc")
    private val kJit = floatPreferencesKey("jit")
    private val kPlaces = stringPreferencesKey("places")

    val spot: Flow<Spot> = ds.data.map {
        Spot(
            name = it[kName] ?: Fixed.NAME,
            lat = it[kLat] ?: Fixed.LAT,
            lng = it[kLng] ?: Fixed.LNG,
            accuracy = it[kAcc] ?: Fixed.ACCURACY,
            jitter = it[kJit] ?: 0f,
        )
    }

    val places: Flow<List<Place>> = ds.data.map { BUILT_IN + Geo.decode(it[kPlaces].orEmpty()) }

    suspend fun save(s: Spot) {
        ds.edit {
            it[kName] = s.name; it[kLat] = s.lat; it[kLng] = s.lng
            it[kAcc] = s.accuracy; it[kJit] = s.jitter
        }
    }

    suspend fun addPlace(p: Place) {
        ds.edit {
            val cur = Geo.decode(it[kPlaces].orEmpty()).filterNot { c -> c.name.equals(p.name, true) }
            it[kPlaces] = Geo.encode(cur + p.copy(builtIn = false))
        }
    }

    suspend fun removePlace(p: Place) {
        ds.edit { it[kPlaces] = Geo.encode(Geo.decode(it[kPlaces].orEmpty()).filterNot { c -> c.name == p.name }) }
    }
}
