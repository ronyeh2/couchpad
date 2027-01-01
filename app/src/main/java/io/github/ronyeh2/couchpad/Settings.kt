package io.github.ronyeh2.couchpad

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** What the person chose for CouchPad as a whole. */
class Settings(context: Context) {
    private val saved = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private fun <T : Enum<T>> read(name: String, all: List<T>) = all.find { it.name == saved.getString(name, null) } ?: all[0]
    private fun write(name: String, value: Enum<*>) = saved.edit().putString(name, value.name).apply()

    /** The first of each is how CouchPad starts out. */
    enum class Press(val text: Int) { PAGE(R.string.press_page), PLAY(R.string.press_play) }
    enum class Order(val text: Int) { NAME(R.string.order_name), RECENT(R.string.order_recent) }
    enum class Size(val text: Int, val columns: Int) { MEDIUM(R.string.size_medium, 4), LARGE(R.string.size_large, 3), SMALL(R.string.size_small, 5) }
    enum class Accent(val text: Int, val color: Int) { ORANGE(R.string.orange, R.color.orange), BLUE(R.string.blue, R.color.blue), GREEN(R.string.green, R.color.green), PINK(R.string.pink, R.color.pink), YELLOW(R.string.yellow, R.color.yellow) }
    enum class Language(val text: Int, val tag: String) { SYSTEM(R.string.language_system, ""), ENGLISH(R.string.language_english, "en"), HEBREW(R.string.language_hebrew, "iw") }
    enum class Reminder(val text: Int) { ON(R.string.on), OFF(R.string.off) }

    var press get() = read("press", Press.entries); set(v) = write("press", v)
    var order get() = read("order", Order.entries); set(v) = write("order", v)
    var size get() = read("size", Size.entries); set(v) = write("size", v)
    var accent get() = read("accent", Accent.entries); set(v) = write("accent", v)
    var language get() = read("language", Language.entries); set(v) = write("language", v)
    var reminder get() = read("reminder", Reminder.entries); set(v) = write("reminder", v)

    fun played(app: String) = saved.getLong("played $app", 0)
    fun play(app: String) = saved.edit().putLong("played $app", System.currentTimeMillis()).apply()
    fun forget(app: String) = saved.edit().remove("played $app").apply()
}

/** This context in the language chosen in the settings. */
fun Context.inChosenLanguage(): Context {
    val tag = Settings(this).language.tag; if (tag.isEmpty()) return this
    return createConfigurationContext(Configuration(resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) })
}
