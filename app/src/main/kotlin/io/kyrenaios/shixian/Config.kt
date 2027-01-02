package io.kyrenaios.shixian

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The file is not one we can take over; [message] tells the user why. */
class BadConfig(override val message: String) : Exception(message)

/**
 * What can be taken to another phone as a file. A part that is null was not in the file, and stays as it is.
 * The Google key, positions and place names have no part here, so they can never end up in the file.
 */
data class Config(
    val categories: List<Category>? = null,
    /** The category of each app by its component, or [ASIDE]. */
    val apps: Map<String, Int>? = null,
    /** The wording by the key of the weather, default or not. */
    val phrases: Map<String, String>? = null,
    /** Label and flattened component, which is empty for no app. */
    val shortcuts: List<Pair<String, String>>? = null,
) {
    fun toJson(): String {
        val o = JSONObject().put("format", FORMAT).put("version", VERSION)
        categories?.let { all -> o.put("categories", JSONArray(all.map { JSONObject().put("id", it.id).put("name", it.name).put("seal", it.seal) })) }
        apps?.let { all -> o.put("apps", JSONObject().also { for ((id, place) in all) it.put(id, if (place == ASIDE) "-" else place) }) }
        phrases?.let { all -> o.put("weather", JSONObject().also { for ((key, text) in all) it.put(key, text) }) }
        shortcuts?.let { all -> o.put("shortcuts", JSONArray(all.map { (label, app) -> JSONObject().put("label", label).put("app", app) })) }
        // Android writes \/ for every slash, and each app has one. Going by whole escapes leaves \\/ alone.
        return o.toString(2).replace(Regex("""\\(.)""")) { if (it.groupValues[1] == "/") "/" else it.value } + "\n"
    }

    /** "15 categories, 112 apps and 10 shortcuts" */
    fun summary(): String {
        val parts = listOfNotNull(
            categories?.let { count(it.size, "category", "categories") }, apps?.let { count(it.size, "app", "apps") },
            phrases?.let { count(it.size, "weather phrase", "weather phrases") }, shortcuts?.let { count(it.size, "shortcut", "shortcuts") },
        )
        return if (parts.size < 2) parts.joinToString() else parts.dropLast(1).joinToString() + " and " + parts.last()
    }

    private fun count(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

    companion object {
        private const val FORMAT = "shixian"
        private const val VERSION = 1
        private const val SHORTCUTS = 10
        private const val MOST_ID = 999_999 // new categories count on from the highest

        /** Reads a file, or throws [BadConfig]. [present] are the categories its apps belong to if it brings none. */
        fun parse(text: String, present: List<Category> = ORIGINAL): Config {
            val o = try {
                JSONObject(text.removePrefix("\uFEFF"))
            } catch (_: JSONException) {
                throw BadConfig("This is not a JSON file.")
            } catch (_: StackOverflowError) { // nested thousands deep
                throw BadConfig("This is not a JSON file.")
            }
            if (o.opt("format") != FORMAT) throw BadConfig("This file was not exported from 時憲書.")
            val version = o.opt("version") as? Number ?: throw BadConfig("The file does not say which version it is.")
            if (version.toDouble() > VERSION) throw BadConfig("This file comes from a newer 時憲書. Update the app first.")
            if (version != VERSION) throw BadConfig("The file has an unknown version.")

            val categories = o.array("categories")?.let(::categories)
            val ids = (categories ?: present).mapTo(HashSet()) { it.id }
            val config = Config(categories, o.section("apps")?.let { apps(it, ids) }, o.section("weather")?.let(::phrases), o.array("shortcuts")?.let(::shortcuts))
            if (config == Config()) throw BadConfig("There is nothing to import in this file.")
            return config
        }

        private fun categories(a: JSONArray): List<Category> {
            if (a.length() == 0) throw BadConfig("There must be at least one category.")
            val seen = HashSet<Int>()
            return a.objects("Category").mapIndexed { i, o ->
                val n = i + 1
                val id = o.opt("id") as? Int
                if (id == null || id !in 0..MOST_ID) throw BadConfig("Category $n needs a whole number from 0 up as its id.")
                if (!seen.add(id)) throw BadConfig("Two categories have the id $id.")
                val name = o.opt("name") as? String
                if (name.isNullOrBlank() || length(name) > 2) throw BadConfig("The name of category $n must have one or two characters.")
                val seal = o.opt("seal") as? String
                if (seal.isNullOrBlank() || length(seal) != 1) throw BadConfig("The seal of category $n must have exactly one character.")
                Category(id, name, seal)
            }
        }

        /** Leaves out what is no app, and apps of a category that is not there. */
        private fun apps(o: JSONObject, ids: Set<Int>): Map<String, Int> {
            val apps = LinkedHashMap<String, Int>()
            for (id in o.keys()) {
                val place = o.opt(id).let { if (it == "-") ASIDE else (it as? Int)?.takeIf { n -> n in ids } }
                if (place != null && component(id)) apps[id] = place
            }
            return apps
        }

        private fun phrases(o: JSONObject): Map<String, String> {
            val phrases = LinkedHashMap<String, String>()
            for (p in PHRASES) if (o.has(p.key)) {
                val text = o.opt(p.key) as? String
                if (text == null || length(text) !in 1..LONGEST_PHRASE || text.any(Char::isWhitespace)) throw BadConfig("The weather phrase “${p.key}” must have one to $LONGEST_PHRASE characters, without spaces.")
                phrases[p.key] = text
            }
            return phrases
        }

        private fun shortcuts(a: JSONArray): List<Pair<String, String>> {
            if (a.length() != SHORTCUTS) throw BadConfig("There must be exactly $SHORTCUTS shortcuts, not ${a.length()}.")
            return a.objects("Shortcut").mapIndexed { i, o ->
                val label = o.opt("label") as? String
                if (label == null || length(label) > 2) throw BadConfig("The label of shortcut ${i + 1} must have at most two characters.")
                val app = o.opt("app") as? String
                if (app == null || app != "" && !component(app)) throw BadConfig("The app of shortcut ${i + 1} must be written as package/activity, or left empty.")
                label to app
            }
        }

        private fun length(s: String) = s.codePointCount(0, s.length)

        /** package/activity, with something on both sides. */
        private fun component(s: String) = s.indexOf('/') in 1 until s.length - 1

        private fun JSONObject.section(name: String) = if (!has(name)) null else opt(name) as? JSONObject ?: throw BadConfig("The part “$name” is not in the expected form.")
        private fun JSONObject.array(name: String) = if (!has(name)) null else opt(name) as? JSONArray ?: throw BadConfig("The part “$name” is not in the expected form.")
        private fun JSONArray.objects(what: String) = (0 until length()).map { opt(it) as? JSONObject ?: throw BadConfig("$what ${it + 1} is not in the expected form.") }
    }
}
