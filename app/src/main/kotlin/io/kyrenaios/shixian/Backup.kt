package io.kyrenaios.shixian

import android.content.ComponentName
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException

private const val MOST = 1 shl 20

/** The book as it is now. Apps are given the place they have, even by the catalogue, which may differ on another phone. */
private fun App.config(): Config {
    if (apps.all.isEmpty()) apps.reload()
    val shelf = shelf
    val ids = apps.all.map { it.id } + store.filed.keys // the latter may not be installed now
    return Config(
        shelf.categories,
        ids.associateWith(shelf::place).filterValues { it != UNFILED }.toSortedMap(),
        PHRASES.associate { it.key to store.phrase(it.key) },
        store.shortcuts().map { it.label to (it.target?.flattenToString() ?: "") },
    )
}

/** Writes the configuration to [to], a document the user chose. */
fun App.export(to: Uri) {
    val json = config().toJson().toByteArray()
    (contentResolver.openOutputStream(to, "wt") ?: throw IOException()).use { it.write(json) } // t: cut off what was there
}

/** Reads the document at [from]; nothing is changed yet. */
fun App.readConfig(from: Uri): Config {
    val out = ByteArrayOutputStream()
    (contentResolver.openInputStream(from) ?: throw IOException()).use {
        val buffer = ByteArray(8192)
        while (true) {
            val n = it.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MOST) throw BadConfig("This file is too large to be a 時憲書 backup.")
        }
    }
    return Config.parse(String(out.toByteArray()), store.categories)
}

/** Takes over every part that [config] has. */
fun App.adopt(config: Config) {
    val (categories, apps, phrases, shortcuts) = config
    if (apps != null) arrange(categories ?: store.categories, apps) else if (categories != null) setCategories(categories)
    shortcuts?.forEachIndexed { i, (label, app) -> store.setShortcut(i, label, ComponentName.unflattenFromString(app)) }
    if (phrases != null) store.phrases = (store.phrases + phrases).filter { (key, text) -> PHRASES.any { it.key == key && it.text != text } }
    wordsChanged()
}
