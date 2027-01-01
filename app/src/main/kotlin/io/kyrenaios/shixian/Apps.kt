package io.kyrenaios.shixian

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.util.Log
import org.xmlpull.v1.XmlPullParser

/** The installed apps and their icons. */
class Apps(private val context: Context) {
    private val launcher = context.getSystemService(LauncherApps::class.java)
    private val me: UserHandle = Process.myUserHandle()
    @Volatile var all: List<Entry> = emptyList()
        private set

    fun reload() {
        all = launcher.getActivityList(null, me)
            .map { Entry(it.componentName.flattenToString(), it.label.toString().trim()) }
        Log.i(TAG, "${all.size} apps")
    }

    /** Calls [changed] with the package's name whenever an app comes, goes or is updated. */
    fun watch(changed: (String) -> Unit) = launcher.registerCallback(object : LauncherApps.Callback() {
        override fun onPackageAdded(name: String, user: UserHandle) = changed(name)
        override fun onPackageRemoved(name: String, user: UserHandle) = changed(name)
        override fun onPackageChanged(name: String, user: UserHandle) = changed(name)
        override fun onPackagesAvailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = changed("")
        override fun onPackagesUnavailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = changed("")
    })

    fun entry(id: String) = all.find { it.id == id }

    /** True if the app could be started. */
    fun open(id: String, from: Rect?) = ComponentName.unflattenFromString(id)?.let { start(it, from) } ?: false

    private fun start(target: ComponentName, from: Rect?): Boolean {
        try {
            launcher.startMainActivity(target, me, from, null)
            return true
        } catch (e: RuntimeException) { // not installed, switched off, or its activity was renamed
            Log.w(TAG, "cannot open: ${e.javaClass.simpleName}")
            return false
        }
    }

    /** Opens a shortcut of the home page, falling back on the app's current entry point if its activity was renamed. */
    fun openShortcut(target: ComponentName, from: Rect?): Boolean {
        val own = launcher.getActivityList(target.packageName, me).map { it.componentName }
        val now = if (target in own) target else own.firstOrNull()
        return now != null && start(now, from)
    }

    fun details(id: String) = launcher.startAppDetailsActivity(ComponentName.unflattenFromString(id)!!, me, null, null)

    fun removable(id: String): Boolean = try {
        val info = context.packageManager.getApplicationInfo(id.substringBefore('/'), 0)
        info.flags and ApplicationInfo.FLAG_SYSTEM == 0
    } catch (_: PackageManager.NameNotFoundException) { false }

    fun remove(id: String) = context.startActivity(
        Intent(Intent.ACTION_DELETE, Uri.fromParts("package", id.substringBefore('/'), null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    // ---- Icons, from the 觀象 icon pack
    private class Pack(val resources: Resources, val names: Map<String, String>)

    private var pack: Pack? = null
    private var looked = false

    @Synchronized fun forgetIcons() { looked = false; pack = null }

    @Synchronized private fun pack(): Pack? {
        if (looked) return pack
        looked = true
        pack = try {
            val r = context.packageManager.getResourcesForApplication(PACK)
            val names = HashMap<String, String>()
            r.getXml(r.getIdentifier("appfilter", "xml", PACK)).use { x ->
                while (x.next() != XmlPullParser.END_DOCUMENT) if (x.eventType == XmlPullParser.START_TAG && x.name == "item") {
                    val component = x.getAttributeValue(null, "component")?.substringAfter('{')?.substringBefore('}') ?: continue
                    ComponentName.unflattenFromString(component)?.let { names[it.flattenToString()] = x.getAttributeValue(null, "drawable") }
                }
            }
            Pack(r, names)
        } catch (e: Exception) { // not installed, or not as expected: framed characters will do
            Log.w(TAG, "no icon pack: ${e.javaClass.simpleName}")
            null
        }
        return pack
    }

    /** In the light theme's colours; the page inks it in its own. Null if 觀象 has no drawing for this app. */
    fun icon(id: String): Drawable? {
        val p = pack() ?: return null
        val name = p.names[id] ?: return null
        val res = p.resources.getIdentifier(name, "drawable", PACK)
        return if (res == 0) null else p.resources.getDrawable(res, null)
    }

    /** Where the icon pack files the apps it knows; empty without one. */
    fun packCatalogue(): String = try {
        context.packageManager.getResourcesForApplication(PACK).assets.open("catalogue.txt").bufferedReader().use { it.readText() }
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) { "" } catch (_: java.io.IOException) { "" }

    companion object { const val PACK = "io.kyrenaios.shixian.icons" }
}
