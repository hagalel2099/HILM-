package com.nossouniverso.launcher.data

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.model.LauncherWallpaperSpec
import kotlin.math.max

object WallpaperCatalog {

    const val ID_HORIZONTE_NEBULOSA = "horizonte_nebulosa"
    const val ID_NEBULOSA_AZUL = "nebulosa_azul"
    const val ID_PLANETA_VIOLETA = "planeta_violeta"
    const val SYSTEM_DEFAULT_ID = "system_default"

    val items: List<LauncherWallpaperSpec> = listOf(
        LauncherWallpaperSpec(
            id = ID_HORIZONTE_NEBULOSA,
            title = "Horizonte Nebulosa",
            category = "Cosmos",
            drawableResId = R.drawable.wp_horizonte_nebulosa
        ),
        LauncherWallpaperSpec(
            id = ID_NEBULOSA_AZUL,
            title = "Nebulosa Profunda",
            category = "Espaço Profundo",
            drawableResId = R.drawable.wp_nebulosa_azul
        ),
        LauncherWallpaperSpec(
            id = ID_PLANETA_VIOLETA,
            title = "Planeta Violeta",
            category = "Planetas",
            drawableResId = R.drawable.wp_planeta_violeta
        )
    )

    fun getAll(): List<LauncherWallpaperSpec> = items

    fun normalizeId(rawId: String?): String? {
        val clean = rawId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        if (clean == SYSTEM_DEFAULT_ID || clean == "null" || clean == "none") return null
        return items.firstOrNull { it.id == clean }?.id
    }

    fun findById(id: String?): LauncherWallpaperSpec? {
        val clean = normalizeId(id) ?: return null
        return items.firstOrNull { it.id == clean }
    }

    fun calculateInSampleSize(
        options: BitmapFactory.Options,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        val height = options.outHeight
        val width = options.outWidth
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (
                halfHeight / inSampleSize >= max(1, reqHeight) &&
                halfWidth / inSampleSize >= max(1, reqWidth)
            ) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    fun decodeSampledBitmap(
        resources: Resources,
        @DrawableRes resId: Int,
        reqWidth: Int,
        reqHeight: Int,
        preferRgb565: Boolean = false
    ): Bitmap? {
        val safeReqW = reqWidth.coerceIn(64, 2160)
        val safeReqH = reqHeight.coerceIn(64, 3840)
        val boundsOpts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeResource(resources, resId, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
            return null
        }

        var sampleSize = calculateInSampleSize(boundsOpts, safeReqW, safeReqH)
        for (attempt in 0..2) {
            try {
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = if (preferRgb565) {
                        Bitmap.Config.RGB_565
                    } else {
                        Bitmap.Config.ARGB_8888
                    }
                }
                return BitmapFactory.decodeResource(resources, resId, decodeOpts)
            } catch (_: OutOfMemoryError) {
                sampleSize *= 2
            } catch (_: Exception) {
                return null
            }
        }
        return null
    }
}
