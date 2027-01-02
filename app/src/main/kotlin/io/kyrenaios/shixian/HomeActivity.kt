package io.kyrenaios.shixian

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Toast
import android.window.OnBackInvokedDispatcher

class HomeActivity : Activity() {
    private lateinit var book: BookView
    private var leaves: Leaves? = null
    private var bars = Rect()
    private var inFront = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.setDecorFitsSystemWindows(false)
        book = BookView(this, ::act)
        setContentView(book)
        book.setOnApplyWindowInsetsListener { _, insets ->
            val b = insets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val now = Rect(b.left, b.top, b.right, b.bottom)
            if (now != bars) { bars = now; rebuild() }
            insets
        }
        book.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob -> if (r - l != or - ol || b - t != ob - ot) book.post(::rebuild) }
        if (android.os.Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { book.back() }
        app.onChange = { what -> runOnUiThread { changed(what) } }
        app.work { Schedule.start(this); Tracker.refresh(this) }
        if (state == null && !Tracker.canLocate(this) && !app.store.askedToLocate) { app.store.askedToLocate = true; locate() }
    }

    override fun onDestroy() { app.onChange = null; super.onDestroy() }
    override fun onPause() { inFront = false; super.onPause() }
    override fun onResume() { super.onResume(); inFront = true; redrawHome() }

    @Deprecated("Android 12 only")
    override fun onBackPressed() { book.back() }

    /** The Home button. */
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); book.home(animated = inFront || hasWindowFocus()) }

    override fun onConfigurationChanged(config: Configuration) { super.onConfigurationChanged(config); rebuild() }

    private fun night() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun rebuild() {
        if (book.width == 0 || book.height == 0 || bars.top == 0 && bars.bottom == 0) return
        val night = night()
        val dark = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (night) 0 else dark, dark)
        val fresh = Leaves(app, book.width, book.height, bars.top, bars.bottom, night)
        leaves = fresh
        app.print {
            fresh.setHome(Almanac.page(app.store))
            runOnUiThread { if (leaves === fresh) book.show(fresh) }
        }
    }

    private fun redrawHome() {
        val l = leaves ?: return
        app.print { if (l.setHome(Almanac.page(app.store))) runOnUiThread { if (leaves === l) book.refresh() } }
    }

    private fun changed(what: App.Change) {
        if (what == App.Change.APPS) { leaves?.forget(); book.refresh() } else redrawHome()
    }

    private fun act(a: Act, from: Rect?) {
        when (a) {
            is Act.Open -> if (!app.apps.open(a.id, from)) toast("This app can't be opened")
            is Act.File -> { app.file(a.id, a.place); leaves?.forget(); book.jump(Page.Contents()) }
            is Act.Details -> app.apps.details(a.id)
            is Act.Remove -> app.apps.remove(a.id)
            is Act.Shortcut -> shortcut(a.slot, from)
            Act.Clock -> special(Store.CLOCK, from)
            Act.Weather -> if (Tracker.canLocate(this)) special(Store.WEATHER, from) else locate()
            Act.Locate -> locate()
            Act.Settings -> startActivity(Intent(this, SettingsActivity::class.java))
            else -> Unit
        }
    }

    /** Updates place and weather, first asking for what that needs. */
    private fun locate() {
        if (!Tracker.canLocate(this)) return requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
        toast("Updating place and weather…")
        app.work { Tracker.locate(this, forced = true) }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (code != 1 || !Tracker.canLocate(this)) return
        locate()
        if (!Tracker.canFollow(this)) toast("To follow you when the screen is off, allow location all the time in the settings: hold the seal")
    }

    private fun special(target: ComponentName, from: Rect?) { if (!app.apps.openShortcut(target, from)) toast("That app isn't installed") }

    private fun shortcut(slot: Int, from: Rect?) {
        val target = app.store.shortcut(slot).target
        if (target == null || !app.apps.openShortcut(target, from)) startActivity(Intent(this, SettingsActivity::class.java).putExtra("slot", slot))
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
