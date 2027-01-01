package io.github.ronyeh2.couchpad

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import io.github.ronyeh2.couchpad.profile.Profiles
import java.io.File

/** The registered games and what Android knows about them. */
object Games {
    class App(val id: String, val label: String, val picture: Drawable?)

    private fun preset(context: Context, app: String) = runCatching { context.assets.open("presets/$app.conf").bufferedReader().readText() }.getOrNull()
    fun hasPreset(context: Context, app: String) = context.assets.list("presets").orEmpty().contains("$app.conf")
    fun profiles(context: Context): Profiles {
        val dir = File(context.filesDir, "profiles"); val all = Profiles(dir) { preset(context, it) }
        if (!dir.exists()) { dir.mkdirs(); context.assets.list("presets").orEmpty().map { it.removeSuffix(".conf") }.filter { launchIntent(context, it) != null }.forEach { all.save(all.get(it)) } }   // first start
        return all
    }
    fun picture(context: Context, app: String) = File(context.filesDir, "pictures/$app.png")
    fun launchIntent(context: Context, app: String): Intent? = context.packageManager.run { getLeanbackLaunchIntentForPackage(app) ?: getLaunchIntentForPackage(app) }?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    fun label(context: Context, app: String): String = runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() } }.getOrDefault(app)
    fun app(context: Context, app: String): App? = runCatching { context.packageManager.run { App(app, label(context, app), getApplicationBanner(app) ?: getApplicationIcon(app)) } }.getOrNull()?.takeIf { launchIntent(context, app) != null }
    fun installed(context: Context): List<App> = listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
        .flatMap { context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }.map { it.activityInfo.packageName }.distinct()
        .filter { it != context.packageName }.mapNotNull { app(context, it) }.sortedBy { it.label.lowercase() }
}
