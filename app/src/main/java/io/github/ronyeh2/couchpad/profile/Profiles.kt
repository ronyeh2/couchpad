package io.github.ronyeh2.couchpad.profile

import java.io.File

/** The registered games: one file each. [preset] gives the text that ships with the app for a game, if there is one. */
class Profiles(private val dir: File, private val preset: (String) -> String?) {
    private fun file(app: String) = File(dir, "$app.conf")
    fun all(): List<String> = dir.listFiles { f -> f.name.endsWith(".conf") }.orEmpty().map { it.name.removeSuffix(".conf") }.sorted()
    fun get(app: String): Profile = read(app) { file(app).readText() } ?: read(app) { preset(app) ?: "" } ?: Profile.empty(app)
    private fun read(app: String, text: () -> String) = runCatching { Profile.parse(text()) }.getOrNull()?.takeIf { it.app == app }
    fun save(p: Profile) { dir.mkdirs(); val new = File(dir, "${p.app}.new"); new.writeText(p.text()); new.renameTo(file(p.app)) }
    fun remove(app: String) { file(app).delete() }
}
