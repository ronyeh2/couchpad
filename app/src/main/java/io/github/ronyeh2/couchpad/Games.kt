package io.github.ronyeh2.couchpad

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
    /** False when Android doesn't let this app open it, or it is gone. */
    fun open(context: Context, app: String): Boolean = try { launchIntent(context, app)?.let { context.startActivity(it); Settings(context).play(app); true } ?: false } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }

    fun notOpened(context: Context, app: String) = if (launchIntent(context, app) == null) R.string.gone else R.string.failed_open

    /** Registers an app. One that says it supports gamepads keeps them, unless a mapping for it ships with CouchPad. */
    fun add(context: Context, app: String) = profiles(context).run { save(get(app).copy(mapped = hasPreset(context, app) || !supportsGamepads(context, app))) }
    fun supportsGamepads(context: Context, app: String) = runCatching { context.packageManager.getPackageInfo(app, PackageManager.GET_CONFIGURATIONS).reqFeatures.orEmpty().any { it.name == PackageManager.FEATURE_GAMEPAD } }.getOrDefault(false)

    /** The processes that an app's screens run in, which don't have to be named after the app. */
    fun processes(context: Context, app: String): List<String> = runCatching { context.packageManager.getPackageInfo(app, PackageManager.GET_ACTIVITIES).activities.orEmpty().map { it.processName } }.getOrDefault(emptyList())
    /** The home screen and CouchPad itself. */
    fun outside(context: Context): List<String> = listOfNotNull(context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.processName, context.packageName)

    fun label(context: Context, app: String): String = runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() } }.getOrDefault(app)
    fun app(context: Context, app: String): App? = runCatching { context.packageManager.run { App(app, label(context, app), getApplicationBanner(app) ?: getApplicationIcon(app)) } }.getOrNull()?.takeIf { launchIntent(context, app) != null }
    fun installed(context: Context): List<App> = listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
        .flatMap { context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }.map { it.activityInfo.packageName }.distinct()
        .filter { it != context.packageName }.mapNotNull { app(context, it) }.sortedBy { it.label.lowercase() }
}
