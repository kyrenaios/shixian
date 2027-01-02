package io.kyrenaios.shixian

import android.app.Application
import android.content.BroadcastReceiver
import android.util.Log
import java.util.concurrent.Executor
import java.util.concurrent.Executors

const val TAG = "shixian"

class App : Application() {
    enum class Change { WORDS, APPS }

    val store by lazy { Store(this) }
    val art by lazy { PageArt(this) }
    val places by lazy { Places(assets.open("atlas.json").bufferedReader().readText()) }
    val apps by lazy { Apps(this) }
    @Volatile private var arranged: Shelf? = null
    /** Our own catalogue comes first, so the icon pack's only adds to it. */
    val shelf: Shelf get() = arranged ?: synchronized(this) {
        arranged ?: Shelf(assets.open("catalogue.txt").bufferedReader().readText() + "\n" + apps.packCatalogue(), store.filed, store.categories).also { arranged = it }
    }

    /** Set by the home screen while it exists. May be called on any thread. */
    @Volatile var onChange: ((Change) -> Unit)? = null

    /** One thread, so refreshes never race each other. */
    private val worker = Executors.newSingleThreadExecutor()
    /** Apart from the worker: that one may wait half a minute for a position, and the page must not wait with it. */
    private val printer = Executors.newSingleThreadExecutor()
    private val shelving = Executors.newSingleThreadExecutor()

    override fun onCreate() {
        super.onCreate()
        reload("")
        apps.watch(::reload)
    }

    private fun reload(changed: String) = shelving.execute {
        if (changed == Apps.PACK) { apps.forgetIcons(); arranged = null }
        try { apps.reload() } catch (e: RuntimeException) { Log.w(TAG, "apps not read: ${e.javaClass.simpleName}") }
        onChange?.invoke(Change.APPS)
    }

    fun file(id: String, place: Int) { shelf.file(id, place); store.filed = shelf.filed() }

    fun unfile() { shelf.unfile(); store.filed = emptyMap(); onChange?.invoke(Change.APPS) }

    /** Everything about the order of the book at once: [filed] may only use ids of [categories]. */
    fun arrange(categories: List<Category>, filed: Map<String, Int>) {
        store.categories = categories
        store.filed = filed
        arranged = null
        onChange?.invoke(Change.APPS)
    }

    /** New categories, in this order. Apps of one that is gone return to the catalogue's place for them, or become 未編. */
    fun setCategories(categories: List<Category>) {
        val kept = categories.mapTo(HashSet()) { it.id }
        arrange(categories, store.filed.filterValues { it == ASIDE || it in kept })
    }

    /** The words on the first page may have changed. */
    fun wordsChanged() { onChange?.invoke(Change.WORDS) }

    fun work(task: () -> Unit) = run(worker, task)
    fun print(task: () -> Unit) = run(printer, task)

    private fun run(on: Executor, task: () -> Unit) = on.execute {
        try { task() } catch (e: Exception) { Log.w(TAG, "background work failed: ${e.javaClass.simpleName}") }
    }

    /** Runs [task] in the background while keeping the broadcast alive. */
    fun work(receiver: BroadcastReceiver, task: () -> Unit) {
        val pending = receiver.goAsync()
        work { try { task() } finally { pending.finish() } }
    }
}

val android.content.Context.app get() = applicationContext as App
