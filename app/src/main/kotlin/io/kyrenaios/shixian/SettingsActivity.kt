package io.kyrenaios.shixian

import android.Manifest
import android.app.AlertDialog
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import java.time.LocalDate

class SettingsActivity : ListActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state == null) openSlot(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); openSlot(intent) }
    private fun openSlot(intent: Intent) { intent.getIntExtra("slot", -1).let { if (it in 0..9) edit(it) } }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (code == 1 && Tracker.canLocate(this)) app.work { Tracker.locate(this, forced = true); runOnUiThread { if (!isDestroyed) redraw() } }
        redraw()
    }

    override fun show() {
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
                .setPositiveButton("Restore") { _, _ -> store.resetShortcuts(); reworded() }.setNegativeButton("Cancel", null).show()
        }

        title("Weather")
        val own = store.phrases.size
        row("Phrases", if (own == 0) "The original ${PHRASES.size}" else "$own of ${PHRASES.size} are yours") { startActivity(Intent(this, WeatherActivity::class.java)) }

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
        row("Categories", app.shelf.categories.joinToString("、") { it.name }) { startActivity(Intent(this, CategoriesActivity::class.java)) }
        row("Put every app back where it was", "Forgets how you have sorted them", action = true) {
            AlertDialog.Builder(this).setMessage("Forget how you have sorted your apps?")
                .setPositiveButton("Forget") { _, _ -> app.unfile() }.setNegativeButton("Cancel", null).show()
        }

        title("Backup")
        row("Export", "Categories, where each app is, weather wording and shortcuts. The Google key is not included", action = true) {
            pickFile(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").putExtra(Intent.EXTRA_TITLE, "shixian-${LocalDate.now()}.json"), EXPORT)
        }
        row("Import", "Replaces them with those of an exported file", action = true) {
            pickFile(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), IMPORT) // some providers do not know JSON when they see it
        }
        text("Weather data by Open-Meteo.com (CC BY 4.0). Typefaces: 崇羲篆體, Academia Sinica; 開放康熙字典體, The OFL Kangxi Project Authors, and 源流明體, both under the SIL Open Font License 1.1.", 12f, R.color.faded)
    }

    private fun pickFile(intent: Intent, code: Int) = try {
        @Suppress("DEPRECATION") startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE), code)
    } catch (_: ActivityNotFoundException) { toast("This phone has no file picker") }

    @Deprecated("The new way needs a library")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        val uri = data?.data
        if (result != RESULT_OK || uri == null) return
        if (code == EXPORT) app.print { // not app.work, which may be waiting for a position
            val said = try { app.export(uri); "Exported" } catch (_: Exception) { "The file could not be written" } // a provider may throw anything
            runOnUiThread { toast(said) }
        }
        if (code == IMPORT) app.print {
            try {
                val config = app.readConfig(uri)
                runOnUiThread { if (isDestroyed) toast("The import was interrupted. Please try again") else confirm(config) }
            } catch (e: Exception) {
                runOnUiThread { toast((e as? BadConfig)?.message ?: "The file could not be read") }
            }
        }
    }

    private fun confirm(config: Config) {
        AlertDialog.Builder(this).setTitle("Import").setMessage("${config.summary()}. This replaces your present ones.")
            .setPositiveButton("Import") { _, _ -> app.adopt(config); redraw(); toast("Imported") }.setNegativeButton("Cancel", null).show()
    }

    private fun refresh() {
        toast("Updating…")
        app.work { Tracker.locate(this, forced = true); runOnUiThread { if (!isDestroyed) redraw() } }
    }

    private fun reworded() { app.wordsChanged(); redraw() }

    private fun edit(slot: Int) {
        val current = store.shortcut(slot)
        var target = current.target
        val label = field(current.label, 2, "Two characters")
        val pick = Button(this).apply {
            text = appName(target)
            backgroundTintList = ColorStateList.valueOf(getColor(R.color.button)); setTextColor(getColor(R.color.paper))
        }
        pick.setOnClickListener { chooseApp { target = it; pick.text = appName(it) } }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(label); addView(pick) }
        dialog("Shortcut ${slot + 1}", box) {
            val s = label.text.toString().trim()
            store.setShortcut(slot, s, target)
            warn(s)
            reworded()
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
        if (store.hasApiKey) b.setNeutralButton("Remove") { _, _ -> store.setApiKey(null); store.geocodeNote = null; redraw() }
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

    private companion object { const val EXPORT = 3; const val IMPORT = 4 }
}
