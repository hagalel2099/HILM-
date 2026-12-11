package com.nossouniverso.launcher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.annotation.StringRes
import com.nossouniverso.launcher.R
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class ThemeWallpaperConfig(
    val themeId: String,
    val filePath: String,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f
)

object ThemeWallpaperManager {

    private const val DIR_WALLPAPERS = "theme_wallpapers"
    private const val MAX_WALLPAPER_EDGE_PX = 2560
    const val MIN_ZOOM = 1.0f
    const val MAX_ZOOM = 3.0f

    fun normalizeThemeId(themeId: String): String {
        return when (themeId) {
            ShortcutStorage.THEME_LUNA, "luna-entre-luz-e-sombra" -> ShortcutStorage.THEME_LUNA
            ShortcutStorage.THEME_MAYA, "maya-holographic-presence", "maya_holographic_presence" ->
                ShortcutStorage.THEME_MAYA
            ShortcutStorage.THEME_IRIS, "iris-lumen", "iris-lumen-holographic-presence", "iris_lumen_holographic_presence" ->
                ShortcutStorage.THEME_IRIS
            ShortcutStorage.THEME_HAGALEL, "hagalel-protocolo-tatico", "hagalel-tatico", "hagalel" ->
                ShortcutStorage.THEME_HAGALEL
            ShortcutStorage.THEME_AURA_QUARTZ, "aura-quartz-rose-crystal", "aura_quartz_rose_crystal", "aura-quartz", "aura_quartz" ->
                ShortcutStorage.THEME_AURA_QUARTZ
            ShortcutStorage.THEME_FLORA_ETEREA, "flora-eterea-bioluminescent", "flora_eterea_bioluminescent", "flora-eterea", "flora_eterea", "flora eterea", "flora" ->
                ShortcutStorage.THEME_FLORA_ETEREA
            ShortcutStorage.THEME_KINTSUGI_LUNAR, "kintsugi-lunar-porcelain", "kintsugi_lunar_porcelain", "kintsugi-lunar", "kintsugi_lunar", "kintsugi lunar", "kintsugi" ->
                ShortcutStorage.THEME_KINTSUGI_LUNAR
            ShortcutStorage.THEME_RELOJOARIA_ASTRAL, "relojoaria-astral-horology", "relojoaria_astral_horology", "relojoaria-astral", "relojoaria_astral", "relojoaria astral", "astral-horology", "astral_horology" ->
                ShortcutStorage.THEME_RELOJOARIA_ASTRAL
            else -> ShortcutStorage.THEME_DEFAULT
        }
    }

    @StringRes
    fun getThemeDisplayNameRes(themeId: String): Int {
        return when (normalizeThemeId(themeId)) {
            ShortcutStorage.THEME_LUNA -> R.string.theme_display_luna
            ShortcutStorage.THEME_MAYA -> R.string.theme_display_maya
            ShortcutStorage.THEME_IRIS -> R.string.theme_display_iris
            ShortcutStorage.THEME_HAGALEL -> R.string.theme_display_hagalel
            ShortcutStorage.THEME_AURA_QUARTZ -> R.string.theme_display_aura_quartz
            ShortcutStorage.THEME_FLORA_ETEREA -> R.string.theme_display_flora_eterea
            ShortcutStorage.THEME_KINTSUGI_LUNAR -> R.string.theme_display_kintsugi_lunar
            ShortcutStorage.THEME_RELOJOARIA_ASTRAL -> R.string.theme_display_relojoaria_astral
            else -> R.string.theme_display_default
        }
    }

    fun getThemeDisplayName(context: Context, themeId: String): String {
        return context.getString(getThemeDisplayNameRes(themeId))
    }

    private fun wallpapersDir(context: Context): File {
        return File(context.filesDir, DIR_WALLPAPERS).apply {
            if (!exists()) mkdirs()
        }
    }

    fun targetFileForTheme(context: Context, themeId: String): File {
        val clean = normalizeThemeId(themeId).replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(wallpapersDir(context), "wallpaper_$clean.jpg")
    }

    fun importImageToTempPreview(context: Context, uri: Uri): File? {
        val rawTemp = File(context.cacheDir, "theme_wp_raw_${System.currentTimeMillis()}.tmp")
        val previewOut = File(context.cacheDir, "theme_wp_preview_${System.currentTimeMillis()}.jpg")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(rawTemp).use { output ->
                    input.copyTo(output, 16 * 1024)
                }
            } ?: return null

            if (!rawTemp.exists() || rawTemp.length() <= 0L) {
                rawTemp.delete()
                return null
            }

            val orientation = try {
                ExifInterface(rawTemp.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }

            val decoded = decodeWallpaperBitmap(rawTemp.absolutePath, MAX_WALLPAPER_EDGE_PX)
                ?: return null
            val oriented = applyExifOrientation(decoded, orientation)
            if (oriented !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }

            FileOutputStream(previewOut).use { fos ->
                oriented.compress(Bitmap.CompressFormat.JPEG, 94, fos)
            }
            if (!oriented.isRecycled) {
                oriented.recycle()
            }
            if (previewOut.exists() && previewOut.length() > 0L) previewOut else null
        } catch (_: Exception) {
            previewOut.delete()
            null
        } finally {
            rawTemp.delete()
        }
    }

    fun commitPreviewWallpaper(
        context: Context,
        storage: ShortcutStorage,
        themeId: String,
        previewFile: File,
        zoom: Float,
        panX: Float,
        panY: Float
    ): Boolean {
        if (!previewFile.exists() || previewFile.length() <= 0L) return false
        val cleanTheme = normalizeThemeId(themeId)
        val destFile = targetFileForTheme(context, cleanTheme)
        val tempDest = File(destFile.parentFile, "${destFile.name}.tmp")
        return try {
            previewFile.inputStream().use { input ->
                FileOutputStream(tempDest).use { output ->
                    input.copyTo(output, 16 * 1024)
                }
            }
            if (destFile.exists()) {
                destFile.delete()
            }
            if (!tempDest.renameTo(destFile)) {
                tempDest.copyTo(destFile, overwrite = true)
                tempDest.delete()
            }
            storage.setThemeWallpaperConfig(
                ThemeWallpaperConfig(
                    themeId = cleanTheme,
                    filePath = destFile.absolutePath,
                    zoom = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM),
                    panX = panX.coerceIn(-1f, 1f),
                    panY = panY.coerceIn(-1f, 1f)
                )
            )
            previewFile.delete()
            true
        } catch (_: Exception) {
            tempDest.delete()
            false
        }
    }

    fun restoreDefaultWallpaper(
        context: Context,
        storage: ShortcutStorage,
        themeId: String
    ) {
        val cleanTheme = normalizeThemeId(themeId)
        storage.getThemeWallpaperConfig(cleanTheme)?.let { existing ->
            try {
                File(existing.filePath).delete()
            } catch (_: Exception) {
            }
        }
        try {
            targetFileForTheme(context, cleanTheme).delete()
        } catch (_: Exception) {
        }
        storage.clearThemeWallpaper(cleanTheme)
    }

    fun decodeWallpaperBitmap(filePath: String, maxEdgePx: Int = MAX_WALLPAPER_EDGE_PX): Bitmap? {
        val file = File(filePath)
        if (!file.exists() || file.length() <= 0L) return null

        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(filePath, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        var sampleSize = 1
        while ((srcW / sampleSize) > maxEdgePx * 1.4f || (srcH / sampleSize) > maxEdgePx * 1.4f) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val sampled = BitmapFactory.decodeFile(filePath, decodeOpts) ?: return null
        val curMax = max(sampled.width, sampled.height)
        if (curMax <= maxEdgePx) return sampled

        val scale = maxEdgePx.toFloat() / curMax.toFloat()
        val dstW = (sampled.width * scale).roundToInt().coerceAtLeast(1)
        val dstH = (sampled.height * scale).roundToInt().coerceAtLeast(1)
        val resized = Bitmap.createScaledBitmap(sampled, dstW, dstH, true)
        if (resized !== sampled && !sampled.isRecycled) {
            sampled.recycle()
        }
        return resized
    }

    fun computeMaxOffsets(
        viewW: Float,
        viewH: Float,
        bmpW: Float,
        bmpH: Float,
        zoom: Float
    ): Pair<Float, Float> {
        if (viewW <= 0f || viewH <= 0f || bmpW <= 0f || bmpH <= 0f) {
            return 0f to 0f
        }
        val clampedZoom = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val baseScale = max(viewW / bmpW, viewH / bmpH)
        val effScale = baseScale * clampedZoom
        val scaledW = bmpW * effScale
        val scaledH = bmpH * effScale
        val maxOffsetX = max(0f, (scaledW - viewW) * 0.5f)
        val maxOffsetY = max(0f, (scaledH - viewH) * 0.5f)
        return maxOffsetX to maxOffsetY
    }

    fun computeCoverMatrix(
        viewW: Float,
        viewH: Float,
        bmpW: Float,
        bmpH: Float,
        zoom: Float,
        panX: Float,
        panY: Float
    ): Matrix {
        val matrix = Matrix()
        if (viewW <= 0f || viewH <= 0f || bmpW <= 0f || bmpH <= 0f) {
            return matrix
        }
        val clampedZoom = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val baseScale = max(viewW / bmpW, viewH / bmpH)
        val effScale = baseScale * clampedZoom
        val scaledW = bmpW * effScale
        val scaledH = bmpH * effScale
        val maxOffsetX = max(0f, (scaledW - viewW) * 0.5f)
        val maxOffsetY = max(0f, (scaledH - viewH) * 0.5f)
        val tx = (viewW - scaledW) * 0.5f + panX.coerceIn(-1f, 1f) * maxOffsetX
        val ty = (viewH - scaledH) * 0.5f + panY.coerceIn(-1f, 1f) * maxOffsetY
        matrix.setScale(effScale, effScale)
        matrix.postTranslate(tx, ty)
        return matrix
    }

    private fun applyExifOrientation(src: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return src
        }
        return try {
            Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        } catch (_: Exception) {
            src
        }
    }
}
