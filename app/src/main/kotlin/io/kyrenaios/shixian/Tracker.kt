package io.kyrenaios.shixian

import java.security.MessageDigest
import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.icu.text.Transliterator
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.util.Log
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.Tasks
import io.kyrenaios.shixian.LookupPolicy.Decision
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Follows the phone and keeps place and weather current. Every function here runs on the app's worker thread. */
@SuppressLint("MissingPermission") // checked in canLocate and canFollow
object Tracker {
    private const val WEATHER_EVERY = 55 * 60_000L
    private const val WEATHER_GAP = 30 * 60_000L
    private const val WEATHER_RADIUS = 10_000.0
    /** After a fence wider than usual, look again: the trip may have ended inside it. */
    private const val SETTLE = 4 * 60_000L

    fun granted(context: Context, permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    fun canLocate(context: Context) = granted(context, Manifest.permission.ACCESS_COARSE_LOCATION)
    fun canFollow(context: Context) = granted(context, Manifest.permission.ACCESS_FINE_LOCATION) &&
        granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    /** Routine upkeep: finish what failed, renew the fence, fetch weather when it is due. */
    fun refresh(context: Context) {
        val store = context.app.store
        val at = store.position
        if (at == null || store.unresolvedSince != 0L || store.place == null || store.cannotFollow) return locate(context)
        fence(context, at, LookupPolicy.NEAR)
        weather(context, at)
    }

    /** Takes a fresh position and acts on it. */
    fun locate(context: Context, forced: Boolean = false) {
        if (!canLocate(context)) return
        val location = (if (forced) null else position(context, Priority.PRIORITY_BALANCED_POWER_ACCURACY))
            ?: position(context, Priority.PRIORITY_HIGH_ACCURACY)
        if (location != null) moved(context, location, forced) else Log.i(TAG, "no position yet")
    }

    private fun position(context: Context, priority: Int): Location? = try {
        val request = CurrentLocationRequest.Builder().setPriority(priority)
            .setMaxUpdateAgeMillis(if (priority == Priority.PRIORITY_HIGH_ACCURACY) 5_000 else 60_000).setDurationMillis(8_000).build()
        Tasks.await(LocationServices.getFusedLocationProviderClient(context).getCurrentLocation(request, null), 9, TimeUnit.SECONDS)
    } catch (e: Exception) {
        Log.w(TAG, "no position: ${e.javaClass.simpleName}")
        null
    }

    fun left(context: Context, location: Location?) = if (location != null) moved(context, location, false) else locate(context)

    fun stop(context: Context) { LocationServices.getGeofencingClient(context).removeGeofences(fenceIntent(context)) }

    private fun moved(context: Context, location: Location, forced: Boolean) {
        val store = context.app.store
        val fix = Fix(location.latitude, location.longitude, System.currentTimeMillis(), if (location.hasSpeed()) location.speed else 0f)
        store.position = fix
        val today = LocalDate.now()
        val day = today.toEpochDay(); val month = today.year * 12 + today.monthValue
        var radius = LookupPolicy.radius(fix.speed)
        when (val decision = LookupPolicy.decide(store.lookups, fix, day, month, forced || store.unresolvedSince != 0L || store.place == null)) {
            Decision.Keep -> radius = (LookupPolicy.NEAR - LookupPolicy.metres(store.lookups.last!!, fix)).coerceAtLeast(100.0)
            is Decision.Wait -> Schedule.checkAt(context, decision.at + 1_000)
            else -> lookUp(context, fix, decision == Decision.AskGoogle, day, month, fresh = forced)
        }
        Log.i(TAG, "moved: fence ${radius.toInt()} m, ${store.lookups.dayCount} lookups today")
        fence(context, fix, radius)
        if (radius > LookupPolicy.NEAR) Schedule.checkAt(context, fix.time + SETTLE)
        weather(context, fix)
    }

    private fun lookUp(context: Context, fix: Fix, budget: Boolean, day: Long, month: Int, fresh: Boolean) {
        val store = context.app.store
        val recent = store.recent
        try {
            // Asked for by hand: a remembered name would hide whether a new key works.
            val name = (if (fresh) null else recent.find(fix)) ?: run {
                val raw = (if (budget) askGoogle(context, fix, day, month) else null) ?: askPhone(context, fix)
                raw?.let(context.app.places::name).orEmpty().also { recent.add(fix, it); store.recent = recent }
            }
            store.lookups = store.lookups.copy(last = fix)
            store.unresolvedSince = 0
            if (name != store.place) { store.place = name; context.app.wordsChanged() }
        } catch (e: IOException) {
            if (store.unresolvedSince == 0L) store.unresolvedSince = fix.time
            Schedule.retryOnline(context)
        }
    }

    /** Null when there is no key or Google refuses it, so the phone's own geocoder can answer instead. */
    private fun askGoogle(context: Context, fix: Fix, day: Long, month: Int): RawPlace? {
        val store = context.app.store
        val key = store.apiKey() ?: return null
        store.lookups = LookupPolicy.counted(store.lookups, day, month) // before asking: failures may be billed too
        val url = String.format(Locale.ROOT, "https://maps.googleapis.com/maps/api/geocode/json?latlng=%.5f,%.5f&language=zh-TW&key=%s",
            fix.lat, fix.lng, java.net.URLEncoder.encode(key, "UTF-8"))
        return try {
            Places.parseGoogle(get(url, identity(context)))?.traditional(toTraditional::transliterate).also { store.geocodeNote = null }
        } catch (e: GeocodeException) {
            store.geocodeNote = e.status
            null
        }
    }

    @Suppress("DEPRECATION") // the blocking call suits this worker thread, and works on every version supported
    private fun askPhone(context: Context, fix: Fix): RawPlace? {
        if (!Geocoder.isPresent()) return null
        fun ask(locale: Locale): Address? = Geocoder(context, locale).getFromLocation(fix.lat, fix.lng, 1)?.firstOrNull()
        val zh = ask(Locale.TRADITIONAL_CHINESE) ?: return null
        val code = zh.countryCode.orEmpty()
        val said = RawPlace(code, zh.countryName.orEmpty(), zh.adminArea.orEmpty(), zh.locality ?: zh.subAdminArea ?: "", zh.subLocality.orEmpty())
            .traditional(toTraditional::transliterate) // before the tables are asked, which have only traditional names
        // The tables know these regions by postal code, which only the English name leads back to.
        val region = (if (code in RegionCodes.COUNTRIES) RegionCodes.find(code, ask(Locale.US)?.adminArea) else null) ?: said.region
        if (code == "CN" && region == "") context.app.places.province(said.locality)?.let { return said.copy(region = it) }
        return said.copy(region = region.ifEmpty { said.locality }, locality = if (said.locality == "舊金山") "SF" else said.locality)
    }

    private val toTraditional by lazy { Transliterator.getInstance("Hans-Hant") }

    private fun weather(context: Context, fix: Fix) {
        val store = context.app.store
        val last = store.weatherAt
        if (last != null) {
            val age = System.currentTimeMillis() - last.time
            val due = age >= WEATHER_EVERY || age >= WEATHER_GAP && LookupPolicy.metres(last, fix) >= WEATHER_RADIUS
            if (age >= 0 && !due) return
        }
        try {
            val fresh = OpenMeteo.parse(get(OpenMeteo.url(fix.lat, fix.lng)))
            val changed = fresh != store.weather || last == null || System.currentTimeMillis() - last.time > 3 * WEATHER_EVERY
            store.weather = fresh
            store.weatherAt = fix.copy(time = System.currentTimeMillis())
            if (changed) context.app.wordsChanged()
        } catch (e: IOException) {
            Schedule.retryOnline(context)
        }
    }

    /** Says which app is asking, so that a Google key can be restricted to this one. */
    private fun identity(context: Context): Map<String, String> {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val cert = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: return emptyMap()
        val sha1 = MessageDigest.getInstance("SHA-1").digest(cert.toByteArray()).joinToString("") { "%02X".format(it) }
        return mapOf("X-Android-Package" to context.packageName, "X-Android-Cert" to sha1)
    }

    private fun get(url: String, headers: Map<String, String> = emptyMap()): String {
        val c = URL(url).openConnection() as HttpURLConnection
        headers.forEach(c::setRequestProperty)
        c.connectTimeout = 8_000
        c.readTimeout = 8_000
        try {
            if (c.responseCode >= 500 || c.responseCode == 429) throw IOException("HTTP ${c.responseCode}")
            return (if (c.responseCode < 400) c.inputStream else c.errorStream).bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }

    private fun fence(context: Context, at: Fix, radius: Double) {
        if (!canFollow(context)) return
        val fence = Geofence.Builder().setRequestId("here").setCircularRegion(at.lat, at.lng, radius.toFloat())
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_EXIT).setExpirationDuration(Geofence.NEVER_EXPIRE).build()
        val request = GeofencingRequest.Builder().setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_EXIT).addGeofence(fence).build()
        try {
            Tasks.await(LocationServices.getGeofencingClient(context).addGeofences(request, fenceIntent(context)), 5, TimeUnit.SECONDS)
            context.app.store.cannotFollow = false
        } catch (e: Exception) {
            context.app.store.cannotFollow = true
            Log.w(TAG, "no fence: ${e.cause?.message ?: e.javaClass.simpleName}")
        }
    }

    /** Play services fills in the event, so this one has to be mutable. */
    private fun fenceIntent(context: Context) = PendingIntent.getBroadcast(
        context, 1, Intent(context, OwnEvents::class.java).setAction(OwnEvents.FENCE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
}
