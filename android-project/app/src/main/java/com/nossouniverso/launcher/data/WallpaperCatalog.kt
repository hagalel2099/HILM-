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
    const val ID_SUPERFICIE_SOLAR = "wp_superficie_solar"
    const val ID_PORTAL_DIMENSIONAL = "wp_portal_dimensional"
    const val ID_ESTACAO_ORBITAL = "wp_estacao_orbital"
    const val ID_KITSUNE_ASTRAL = "wp_kitsune_astral"
    const val ID_DRAGAO_PLASMA = "wp_dragao_plasma"
    const val ID_LUMEN_SOLAR = "wp_lumen_solar"
    const val ID_AMORE_NEBULA = "amore_nebula"
    const val SYSTEM_DEFAULT_ID = "system_default"

    private val idAliases: Map<String, String> = mapOf(
        "wp_horizonte_nebulosa" to ID_HORIZONTE_NEBULOSA,
        "wp_nebulosa_azul" to ID_NEBULOSA_AZUL,
        "wp_planeta_violeta" to ID_PLANETA_VIOLETA,
        "superficie_solar" to ID_SUPERFICIE_SOLAR,
        "portal_dimensional" to ID_PORTAL_DIMENSIONAL,
        "estacao_orbital" to ID_ESTACAO_ORBITAL,
        "kitsune_astral" to ID_KITSUNE_ASTRAL,
        "dragao_plasma" to ID_DRAGAO_PLASMA,
        "lumen_solar" to ID_LUMEN_SOLAR,
        "wp_amore_nebula" to ID_AMORE_NEBULA
    )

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
        ),
        LauncherWallpaperSpec(
            id = ID_SUPERFICIE_SOLAR,
            title = "Superfície Solar",
            category = "Estrelas",
            drawableResId = R.drawable.wp_superficie_solar
        ),
        LauncherWallpaperSpec(
            id = ID_PORTAL_DIMENSIONAL,
            title = "Portal Dimensional",
            category = "Dimensões",
            drawableResId = R.drawable.wp_portal_dimensional
        ),
        LauncherWallpaperSpec(
            id = ID_ESTACAO_ORBITAL,
            title = "Estação Orbital",
            category = "Órbita",
            drawableResId = R.drawable.wp_estacao_orbital
        ),
        LauncherWallpaperSpec(
            id = ID_KITSUNE_ASTRAL,
            title = "Correntes Esmeralda",
            category = "MÍSTICO",
            drawableResId = R.drawable.wp_kitsune_astral
        ),
        LauncherWallpaperSpec(
            id = ID_DRAGAO_PLASMA,
            title = "Tempestade de Plasma",
            category = "ENERGIA",
            drawableResId = R.drawable.wp_dragao_plasma
        ),
        LauncherWallpaperSpec(
            id = ID_LUMEN_SOLAR,
            title = "Alvorada Dourada",
            category = "ESTRELAS",
            drawableResId = R.drawable.wp_lumen_solar
        ),
        LauncherWallpaperSpec(
            id = ID_AMORE_NEBULA,
            title = "Nebulosa Estelar — Amore",
            category = "Holograma",
            drawableResId = R.drawable.wallpaper_amore_nebula
        )
    )

    fun getAll(): List<LauncherWallpaperSpec> = items

    fun normalizeId(rawId: String?): String? {
        val clean = rawId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        if (clean == SYSTEM_DEFAULT_ID || clean == "null" || clean == "none") return null
        val canonical = idAliases[clean] ?: clean
        return items.firstOrNull { it.id == canonical }?.id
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
