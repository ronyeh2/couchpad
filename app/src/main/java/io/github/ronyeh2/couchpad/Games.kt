package io.github.ronyeh2.couchpad

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import io.github.ronyeh2.couchpad.profile.Profiles
import java.io.File

/** The registered games and what Android knows about them. */
object Games {
    class App(val id: String, val label: String)

    private fun preset(context: Context, app: String) = runCatching { context.assets.open("presets/$app.conf").bufferedReader().readText() }.getOrNull()
    fun hasPreset(context: Context, app: String) = context.assets.list("presets").orEmpty().contains("$app.conf")
    fun profiles(context: Context): Profiles {
        val dir = File(context.filesDir, "profiles"); val all = Profiles(dir) { preset(context, it) }
        if (!dir.exists()) { dir.mkdirs(); context.assets.list("presets").orEmpty().map { it.removeSuffix(".conf") }.filter { launchIntent(context, it) != null }.forEach { all.save(all.get(it)) } }   // first start
        return all
    }
    /** Whether Select and Start together take a picture for editing. A game with a ready mapping doesn't need it. */
    fun takesPictures(context: Context, app: String) = (profiles(context).get(app).option("picture") ?: if (hasPreset(context, app)) "off" else "hold") == "hold"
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
    fun app(context: Context, app: String): App? = if (launchIntent(context, app) != null) App(app, label(context, app)) else null
    /** The app's banner or icon, no larger than asked for: some games bring icons that take 16 MB. */
    fun art(context: Context, app: String, width: Int, height: Int): Bitmap? = runCatching {
        val info = context.packageManager.getApplicationInfo(app, 0)   // a plain picture is read at the small size right away
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.packageManager.getResourcesForApplication(info), info.banner.takeIf { it != 0 } ?: info.icon)) { decoder, image, _ ->
            val scale = minOf(1f, width.toFloat() / image.size.width, height.toFloat() / image.size.height); decoder.setTargetSize((image.size.width * scale).toInt().coerceAtLeast(1), (image.size.height * scale).toInt().coerceAtLeast(1)); decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }.getOrNull() ?: runCatching {
        val full = context.packageManager.run { getApplicationBanner(app) ?: getApplicationIcon(app) }; val w = full.intrinsicWidth.coerceAtLeast(1); val h = full.intrinsicHeight.coerceAtLeast(1)
        val scale = minOf(1f, width.toFloat() / w, height.toFloat() / h); val small = Bitmap.createBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        full.setBounds(0, 0, small.width, small.height); full.draw(Canvas(small)); small
    }.getOrNull()
    fun installed(context: Context): List<App> = listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
        .flatMap { context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }.map { it.activityInfo.packageName }.distinct()
        .filter { it != context.packageName }.mapNotNull { app(context, it) }.sortedBy { it.label.lowercase() }
}
