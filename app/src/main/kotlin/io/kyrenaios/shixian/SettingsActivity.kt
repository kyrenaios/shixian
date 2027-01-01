package io.kyrenaios.shixian

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Bundle
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate

class SettingsActivity : Activity() {
    private val store get() = app.store
    private lateinit var page: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(ScrollView(this).apply {
            addView(page)
            clipToPadding = false
            setOnApplyWindowInsetsListener { v, insets ->
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                v.setPadding(b.left + dp(20), b.top + dp(12), b.right + dp(20), b.bottom + dp(24))
                insets
            }
        })
        actionBar?.hide()
        if (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES) {
            val dark = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(dark, dark)
        }
        if (state == null) openSlot(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); openSlot(intent) }
    private fun openSlot(intent: Intent) { intent.getIntExtra("slot", -1).let { if (it in 0..9) edit(it) } }

    override fun onResume() { super.onResume(); show() }
    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (code == 1 && Tracker.canLocate(this)) app.work { Tracker.locate(this, forced = true); runOnUiThread { if (!isDestroyed) show() } }
        show()
    }

    private fun show() {
        page.removeAllViews()
        title("時憲書", 26f)

        title("Set up")
        val roles = getSystemService(RoleManager::class.java)
        val home = roles.isRoleHeld(RoleManager.ROLE_HOME)
        row("Home screen", if (home) "In use" else "Tap to make this your home screen") {
            if (!home) @Suppress("DEPRECATION") startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), 2)
            else startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        }
        if (packageManager.getLaunchIntentForPackage(Apps.PACK) == null) row("Icons", "觀象 is not installed, so apps show the first letter of their name", tap = null)
        val active = WallpaperManager.getInstance(this).wallpaperInfo?.packageName == packageName
        row("Lock screen paper", if (active) "In use" else "Paper by day, stone by night. Tap to choose it as wallpaper") {
            startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this, PageWallpaper::class.java)))
        }
        val precise = Tracker.granted(this, Manifest.permission.ACCESS_FINE_LOCATION)
        row("Location", when {
            Tracker.canFollow(this) && store.cannotFollow ->
                "Checked hourly only. To follow you as you move, turn on Location Accuracy in Android's location services. Tap to open"
            Tracker.canFollow(this) -> "Follows you in the background"
            precise -> "Only while this screen is open. Tap and choose “Allow all the time”"
            else -> "Off. Tap, then allow precise location"
        }) {
            when {
                !precise -> requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
                !Tracker.canFollow(this) -> requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 1)
                store.cannotFollow -> startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                else -> refresh()
            }
        }

        title("Shortcuts")
        store.shortcuts().forEachIndexed { i, s -> row(s.label.ifBlank { "（空）" }, appName(s.target)) { edit(i) } }
        row("Restore the original ten", null, action = true) {
            AlertDialog.Builder(this).setMessage("Replace all ten shortcuts with the original ones?")
                .setPositiveButton("Restore") { _, _ -> store.resetShortcuts(); redraw() }.setNegativeButton("Cancel", null).show()
        }

        title("Place names")
        row("Google API key", when {
            !store.hasApiKey -> "None. Using the phone's own geocoder"
            store.geocodeNote != null -> "Google answered ${store.geocodeNote}. Using the phone's own geocoder"
            else -> "Saved, encrypted on this phone"
        }) { editKey() }
        val now = LocalDate.now(); val l = store.lookups
        val day = if (l.day == now.toEpochDay()) l.dayCount else 0
        val month = if (l.month == now.year * 12 + now.monthValue) l.monthCount else 0
        row("Google lookups", "Today $day of ${LookupPolicy.DAY_CAP}, this month $month of ${LookupPolicy.MONTH_CAP}", tap = null)
        row("Update now", listOf(Almanac.page(store).place, Almanac.page(store).weather).joinToString("\n"), action = true) { refresh() }

        title("Apps")
        row("Put every app back where it was", "Forgets how you have sorted them", action = true) {
            AlertDialog.Builder(this).setMessage("Forget how you have sorted your apps?")
                .setPositiveButton("Forget") { _, _ -> app.unfile() }.setNegativeButton("Cancel", null).show()
        }
        text("Weather data by Open-Meteo.com (CC BY 4.0). Typefaces: 崇羲篆體, Academia Sinica; 開放康熙字典體, The OFL Kangxi Project Authors, and 源流明體, both under the SIL Open Font License 1.1.", 12f, R.color.faded)
    }

    private fun refresh() {
        toast("Updating…")
        app.work { Tracker.locate(this, forced = true); runOnUiThread { if (!isDestroyed) show() } }
    }

    private fun redraw() { app.wordsChanged(); show() }

    private fun edit(slot: Int) {
        val current = store.shortcut(slot)
        var target = current.target
        val label = EditText(this).apply {
            setText(current.label); hint = "Two characters"
            filters = arrayOf(InputFilter { src, a, b, dst, c, d ->
                val rest = dst.substring(0, c) + src.substring(a, b) + dst.substring(d)
                if (rest.codePointCount(0, rest.length) <= 2 || (b - a) <= (d - c)) null else ""
            })
        }
        val pick = Button(this).apply {
            text = appName(target)
            backgroundTintList = ColorStateList.valueOf(getColor(R.color.button)); setTextColor(getColor(R.color.paper))
        }
        pick.setOnClickListener { chooseApp { target = it; pick.text = appName(it) } }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(label); addView(pick) }
        dialog("Shortcut ${slot + 1}", box) {
            val s = label.text.toString().trim()
            store.setShortcut(slot, s, target)
            val missing = app.art.missing(s)
            if (missing.isNotEmpty()) toast("The seal font has no ${missing.joinToString("")}; an ordinary font is used instead")
            redraw()
        }
    }

    private fun chooseApp(done: (ComponentName?) -> Unit) {
        val apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.loadLabel(packageManager).toString() to ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
            .sortedBy { it.first.lowercase() }
        val names = listOf("No app") + apps.map { it.first }
        AlertDialog.Builder(this).setTitle("Opens")
            .setAdapter(ArrayAdapter(this, android.R.layout.simple_list_item_1, names)) { _, i -> done(if (i == 0) null else apps[i - 1].second) }
            .show()
    }

    private fun editKey() {
        val field = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = if (store.hasApiKey) "Saved. Type to replace it" else "Geocoding API key"
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        val b = AlertDialog.Builder(this).setTitle("Google API key").setView(padded(field))
            .setPositiveButton("Save") { _, _ ->
                if (field.text.isNotBlank()) { store.setApiKey(field.text.toString()); store.geocodeNote = null; refresh() }
            }.setNegativeButton("Cancel", null)
        if (store.hasApiKey) b.setNeutralButton("Remove") { _, _ -> store.setApiKey(null); store.geocodeNote = null; show() }
        b.show()
    }

    private fun appName(c: ComponentName?): String {
        if (c == null) return "No app"
        return try {
            packageManager.getApplicationInfo(c.packageName, 0).loadLabel(packageManager).toString()
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
            "Not installed (${c.packageName})"
        }
    }

    // ---- Small view helpers
    private fun dp(n: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, n.toFloat(), resources.displayMetrics).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun padded(v: View) = LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(v, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) }
    private fun dialog(title: String, v: View, done: () -> Unit) = AlertDialog.Builder(this).setTitle(title).setView(padded(v))
        .setPositiveButton("Save") { _, _ -> done() }.setNegativeButton("Cancel", null).show()

    private fun text(s: String, size: Float, color: Int = R.color.ink, to: ViewGroup = page) =
        TextView(this).apply { text = s; textSize = size; setTextColor(getColor(color)) }.also { to.addView(it) }
    private fun title(s: String, size: Float = 14f) = text(s, size).apply {
        setPadding(0, dp(20), 0, dp(4)); isAccessibilityHeading = true
        setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    /** [action] rows do something at once, so they are printed in cinnabar like the buttons. */
    private fun row(name: String, detail: String?, action: Boolean = false, tap: (() -> Unit)?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56); setPadding(0, dp(8), 0, dp(8))
        }
        text(name, 17f, if (action) R.color.button else R.color.ink, box)
        if (detail != null) text(detail, 14f, R.color.faded, box)
        if (tap != null) {
            box.setOnClickListener { tap() }
            val v = TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackground, v, true)
            box.setBackgroundResource(v.resourceId)
        }
        page.addView(box)
    }
}
