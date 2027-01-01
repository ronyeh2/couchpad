package io.github.ronyeh2.couchpad.profile

import java.io.File

/** The registered games: one file each. [preset] gives the text that ships with the app for a game, if there is one. */
class Profiles(private val dir: File, private val preset: (String) -> String?) {
    private fun file(app: String) = File(dir, "$app.conf")
    fun all(): List<String> = dir.listFiles { f -> f.name.endsWith(".conf") }.orEmpty().map { it.name.removeSuffix(".conf") }.sorted()
    fun get(app: String): Profile {
        val saved = read(app) { file(app).readText() }; if (saved != null && saved != Profile.empty(app)) return saved
        return read(app) { preset(app) ?: "" } ?: Profile.empty(app)   // also for a game that was added before its preset existed
    }
    private fun read(app: String, text: () -> String) = runCatching { Profile.parse(text()) }.getOrNull()?.takeIf { it.app == app }
    /** One that is just as it came is saved empty, so that it gets what a later version brings. */
    fun save(p: Profile) { dir.mkdirs(); val new = File(dir, "${p.app}.new"); new.writeText((if (p == read(p.app) { preset(p.app) ?: "" }) Profile.empty(p.app) else p).text()); new.renameTo(file(p.app)) }
    fun remove(app: String) { file(app).delete() }
}
