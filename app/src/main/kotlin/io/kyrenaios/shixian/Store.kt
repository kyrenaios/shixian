package io.kyrenaios.shixian

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Shortcut(val label: String, val target: ComponentName?)

/** All saved state. */
class Store(context: Context) {
    val prefs: SharedPreferences = context.getSharedPreferences("state", Context.MODE_PRIVATE)

    // ---- Shortcuts
    fun shortcuts(): List<Shortcut> = DEFAULTS.indices.map(::shortcut)

    fun shortcut(i: Int): Shortcut {
        val label = prefs.getString("label$i", null) ?: DEFAULTS[i].first
        val target = prefs.getString("target$i", null) ?: DEFAULTS[i].second
        return Shortcut(label, ComponentName.unflattenFromString(target))
    }

    fun setShortcut(i: Int, label: String, target: ComponentName?) =
        prefs.edit().putString("label$i", label).putString("target$i", target?.flattenToString() ?: "").apply()

    fun resetShortcuts() = prefs.edit().apply { DEFAULTS.indices.forEach { remove("label$it"); remove("target$it") } }.apply()

    // ---- Place
    var lookups: LookupState
        get() = prefs.getString("lookups", null)?.let { s ->
            val o = JSONObject(s)
            LookupState(o.optJSONObject("last")?.let(::fix), o.getLong("day"), o.getInt("dayCount"), o.getInt("month"), o.getInt("monthCount"))
        } ?: LookupState()
        set(v) = put("lookups", JSONObject().put("last", v.last?.let(::json)).put("day", v.day).put("dayCount", v.dayCount)
            .put("month", v.month).put("monthCount", v.monthCount).toString())

    var recent: RecentPlaces
        get() = RecentPlaces(JSONArray(prefs.getString("recent", "[]")).let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map { RecentPlaces.Entry(fix(it), it.getString("name")) }.toMutableList()
        })
        set(v) = put("recent", JSONArray(v.all().map { json(it.fix).put("name", it.name) }).toString())

    var place: String?
        get() = prefs.getString("place", null)
        set(v) = put("place", v)

    /** When we noticed a move whose new name could not be fetched; 0 when the name is current. */
    var unresolvedSince: Long
        get() = prefs.getLong("unresolvedSince", 0)
        set(v) = prefs.edit().putLong("unresolvedSince", v).apply()

    /** The last position seen, which may be closer to the truth than the last one looked up. */
    var position: Fix?
        get() = prefs.getString("position", null)?.let { fix(JSONObject(it)) }
        set(v) = put("position", v?.let { json(it).toString() })

    var geocodeNote: String?
        get() = prefs.getString("geocodeNote", null)
        set(v) = put("geocodeNote", v)

    /** Android refuses to watch for movement, usually because Google Location Accuracy is off. */
    var cannotFollow: Boolean
        get() = prefs.getBoolean("cannotFollow", false)
        set(v) = prefs.edit().putBoolean("cannotFollow", v).apply()

    /** The home screen asks for location by itself once; after that only when place or weather is tapped. */
    var askedToLocate: Boolean
        get() = prefs.getBoolean("askedToLocate", false)
        set(v) = prefs.edit().putBoolean("askedToLocate", v).apply()

    // ---- Weather
    var weather: Weather?
        get() = prefs.getString("condition", null)?.let { Weather(prefs.getInt("temperature", 0), it) }
        set(v) { if (v != null) prefs.edit().putString("condition", v.condition).putInt("temperature", v.temperature).apply() }

    var weatherAt: Fix?
        get() = prefs.getString("weatherAt", null)?.takeIf { prefs.contains("condition") }?.let { fix(JSONObject(it)) } // before 2.1 only the phrase was kept
        set(v) = put("weatherAt", v?.let { json(it).toString() })

    /** The user's own wording, by the key of the weather; only what differs from [PHRASES]. */
    var phrases: Map<String, String>
        get() = JSONObject(prefs.getString("phrases", "{}")!!).let { o -> o.keys().asSequence().associateWith { o.getString(it) } }
        set(v) = put("phrases", JSONObject(v).toString())

    fun phrase(condition: String): String = phrases[condition] ?: (PHRASES.find { it.key == condition } ?: PHRASES.last()).text

    // ---- The categories of the 目錄, in order
    var categories: List<Category>
        get() = prefs.getString("categories", null)?.let { s ->
            JSONArray(s).let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Category(it.getInt("id"), it.getString("name"), it.getString("seal")) } }
        } ?: ORIGINAL
        set(v) = put("categories", if (v == ORIGINAL) null else
            JSONArray(v.map { JSONObject().put("id", it.id).put("name", it.name).put("seal", it.seal) }).toString())

    // ---- Where the user has filed apps, over the catalogue
    var filed: Map<String, Int>
        get() = JSONObject(prefs.getString("filed", "{}")!!).let { o -> o.keys().asSequence().associateWith { o.getInt(it) } }
        set(v) = put("filed", JSONObject(v).toString())

    // ---- Google key: AES-GCM under a key that never leaves the Android Keystore
    val hasApiKey get() = prefs.contains("apiKey")

    fun setApiKey(key: String?) {
        if (key.isNullOrBlank()) return prefs.edit().remove("apiKey").apply()
        val c = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, vaultKey()) }
        put("apiKey", Base64.encodeToString(c.iv + c.doFinal(key.trim().toByteArray()), Base64.NO_WRAP))
    }

    fun apiKey(): String? {
        val raw = Base64.decode(prefs.getString("apiKey", null) ?: return null, Base64.NO_WRAP)
        return try {
            val c = Cipher.getInstance(CIPHER).apply { init(Cipher.DECRYPT_MODE, vaultKey(), GCMParameterSpec(128, raw, 0, 12)) }
            String(c.doFinal(raw, 12, raw.size - 12))
        } catch (_: GeneralSecurityException) {
            null // the Keystore entry is gone; the key has to be typed again
        }
    }

    private fun vaultKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    private fun put(key: String, value: String?) = prefs.edit().putString(key, value).apply()
    private fun json(f: Fix) = JSONObject().put("lat", f.lat).put("lng", f.lng).put("time", f.time)
    private fun fix(o: JSONObject) = Fix(o.getDouble("lat"), o.getDouble("lng"), o.getLong("time"))

    companion object {
        private const val CIPHER = "AES/GCM/NoPadding"
        private const val ALIAS = "geocoding"

        /** The ten shortcuts of the original widget. */
        private val DEFAULTS = listOf(
            "經緯" to "com.google.android.apps.maps/com.google.android.maps.MapsActivity",
            "絡繹" to "org.mozilla.fenix/.App",
            "動畫" to "InfinityLoop1309.NewPipeEnhanced/org.schabi.newpipe.MainActivity",
            "漢典" to "com.osfans.mcpdict/.MainActivity",
            "傳聲" to "com.google.android.dialer/.extensions.GoogleDialtactsActivity",
            "照影" to "com.google.android.GoogleCamera/com.android.camera.CameraLauncher",
            "文書" to "com.fastmail.app/.ui.webview.WebViewActivity",
            "奏樂" to "com.spotify.music/.MainActivity",
            "梵典" to "com.dbwinston.monier/.ActivityMain",
            "小敘" to "org.thoughtcrime.securesms/.RoutingActivity",
        )
        val CLOCK = ComponentName("com.google.android.deskclock", "com.android.deskclock.DeskClock")
        val WEATHER = ComponentName("com.google.android.apps.weather", "com.google.android.apps.weather.home.HomeActivity")
    }
}
