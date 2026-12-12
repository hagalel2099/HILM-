package com.nossouniverso.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.LruCache
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.i18n.withHilmLocale
import com.nossouniverso.launcher.model.HudAccentPalette
import com.nossouniverso.launcher.model.IconPackInfo
import com.nossouniverso.launcher.model.IconPackKind
import com.nossouniverso.launcher.model.IconPackPreviewItem
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.ArrayDeque
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class IconPackManager(
    private val context: Context,
    private val storage: ShortcutStorage
) {
    private data class PackIconEntry(
        val key: String,
        val label: String,
        val fileName: String,
        val packages: Set<String>,
        val keywords: List<String>
    )

    private data class ParsedPack(
        val info: IconPackInfo,
        val isAsset: Boolean,
        val folderPath: String,
        val entries: List<PackIconEntry>,
        val packageToFile: Map<String, String>
    )

    private val packageManager: PackageManager = context.packageManager
    private var cachedPackPackage: String? = null
    private var cachedResources: Resources? = null
    private val componentToDrawable = mutableMapOf<String, String>()

    @Volatile
    private var cachedManagedPacks: Map<String, ParsedPack>? = null

    private val importedRootDir: File
        get() = File(context.filesDir, "imported_icon_packs")

    private val renderDiskCacheDir: File
        get() = File(context.cacheDir, "hilm_icon_cache_v3")

    private val bitmapCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(
        ((Runtime.getRuntime().maxMemory() / 1024L).toInt() / 16).coerceIn(2048, 8192)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    private fun localizedCtx(): Context = context.withHilmLocale(storage)

    private fun localizeManagedPackInfo(pack: ParsedPack, resCtx: Context): IconPackInfo {
        val info = pack.info
        return when (info.id) {
            "asset_pack:cyberpunk_holo" -> info.copy(
                title = resCtx.getString(R.string.icon_pack_asset_cyberpunk_title),
                subtitle = resCtx.getString(R.string.icon_pack_asset_cyberpunk_subtitle),
                author = resCtx.getString(R.string.icon_pack_author_studio)
            )
            "asset_pack:hilm_artifacts" -> info.copy(
                title = resCtx.getString(R.string.icon_pack_asset_hilm_artifacts_title),
                subtitle = resCtx.getString(R.string.icon_pack_asset_hilm_artifacts_subtitle),
                author = resCtx.getString(R.string.icon_pack_author_studio)
            )
            "asset_pack:liquid_gold_obsidian" -> info.copy(
                title = resCtx.getString(R.string.icon_pack_asset_liquid_gold_title),
                subtitle = resCtx.getString(R.string.icon_pack_asset_liquid_gold_subtitle),
                author = resCtx.getString(R.string.icon_pack_author_studio)
            )
            "asset_pack:obsidian_core" -> info.copy(
                title = resCtx.getString(R.string.icon_pack_asset_obsidian_core_title),
                subtitle = resCtx.getString(R.string.icon_pack_asset_obsidian_core_subtitle),
                author = resCtx.getString(R.string.icon_pack_author_studio)
            )
            "asset_pack:titanium_liquid" -> info.copy(
                title = resCtx.getString(R.string.icon_pack_asset_titanium_liquid_title),
                subtitle = resCtx.getString(R.string.icon_pack_asset_titanium_liquid_subtitle),
                author = resCtx.getString(R.string.icon_pack_author_studio)
            )
            "asset_pack:tron_neon" -> info.copy(
                title = resCtx.getString(R.string.icon_pack_asset_tron_neon_title),
                subtitle = resCtx.getString(R.string.icon_pack_asset_tron_neon_subtitle),
                author = resCtx.getString(R.string.icon_pack_author_studio)
            )
            "asset_pack:plasma_chrome" -> info.copy(
                title = resCtx.getString(R.string.icon_pack_asset_plasma_chrome_title),
                subtitle = resCtx.getString(R.string.icon_pack_asset_plasma_chrome_subtitle),
                author = resCtx.getString(R.string.icon_pack_author_studio)
            )
            else -> {
                if (info.kind == IconPackKind.IMPORTED_PACK && info.author == "Importado localmente") {
                    info.copy(author = resCtx.getString(R.string.icon_pack_author_imported_local))
                } else {
                    info
                }
            }
        }
    }

    fun getAvailableIconPacks(): List<IconPackInfo> {
        val resCtx = localizedCtx()
        val packs = mutableListOf<IconPackInfo>()

        loadAllManagedPacks().values
            .map { localizeManagedPackInfo(it, resCtx) }
            .sortedWith(
                compareBy<IconPackInfo> { it.kind != IconPackKind.IMPORTED_PACK }
                    .thenBy { it.id != IconPackInfo.STYLE_HILM_ARTIFACTS }
                    .thenBy { it.title.lowercase() }
            )
            .forEach { packs.add(it) }

        packs.add(
            IconPackInfo(
                id = IconPackInfo.STYLE_AURA_ROSE,
                title = resCtx.getString(R.string.icon_pack_builtin_aura_rose_title),
                subtitle = resCtx.getString(R.string.icon_pack_builtin_aura_rose_subtitle),
                author = "IRIUNAYA",
                kind = IconPackKind.BUILT_IN_STYLE,
                isBuiltIn = true,
                fallbackStyle = "aura_rose"
            )
        )
        packs.add(
            IconPackInfo(
                id = IconPackInfo.STYLE_CYBER_SAKURA,
                title = resCtx.getString(R.string.icon_pack_builtin_cyber_sakura_title),
                subtitle = resCtx.getString(R.string.icon_pack_builtin_cyber_sakura_subtitle),
                author = "IRIUNAYA",
                kind = IconPackKind.BUILT_IN_STYLE,
                isBuiltIn = true,
                fallbackStyle = "cyber_sakura"
            )
        )
        packs.add(
            IconPackInfo(
                id = IconPackInfo.STYLE_PEARL_IVORY,
                title = resCtx.getString(R.string.icon_pack_builtin_pearl_ivory_title),
                subtitle = resCtx.getString(R.string.icon_pack_builtin_pearl_ivory_subtitle),
                author = "IRIUNAYA",
                kind = IconPackKind.BUILT_IN_STYLE,
                isBuiltIn = true,
                fallbackStyle = "pearl_ivory"
            )
        )
        packs.add(
            IconPackInfo(
                id = IconPackInfo.STYLE_HEARTBEAT_PULSE,
                title = resCtx.getString(R.string.icon_pack_builtin_heartbeat_pulse_title),
                subtitle = resCtx.getString(R.string.icon_pack_builtin_heartbeat_pulse_subtitle),
                author = "IRIUNAYA",
                kind = IconPackKind.BUILT_IN_STYLE,
                isBuiltIn = true,
                fallbackStyle = "heartbeat_pulse"
            )
        )
        packs.add(
            IconPackInfo(
                id = IconPackInfo.STYLE_HAGALEL_CARBON_STENCIL,
                title = resCtx.getString(R.string.icon_pack_builtin_hagalel_title),
                subtitle = resCtx.getString(R.string.icon_pack_builtin_hagalel_subtitle),
                author = "IRIUNAYA",
                kind = IconPackKind.BUILT_IN_STYLE,
                isBuiltIn = true,
                fallbackStyle = "hagalel_carbon_stencil"
            )
        )
        packs.add(
            IconPackInfo(
                id = IconPackInfo.STYLE_AURA_QUARTZ,
                title = resCtx.getString(R.string.icon_pack_builtin_aura_quartz_title),
                subtitle = resCtx.getString(R.string.icon_pack_builtin_aura_quartz_subtitle),
                author = "IRIUNAYA",
                kind = IconPackKind.BUILT_IN_STYLE,
                isBuiltIn = true,
                fallbackStyle = "aura_quartz"
            )
        )
        packs.add(
            IconPackInfo(
                id = IconPackInfo.STYLE_FLORA_BIOLUMINESCENT,
                title = resCtx.getString(R.string.icon_pack_builtin_flora_bioluminescent_title),
                subtitle = resCtx.getString(R.string.icon_pack_builtin_flora_bioluminescent_subtitle),
                author = "IRIUNAYA",
                kind = IconPackKind.BUILT_IN_STYLE,
                isBuiltIn = true,
                fallbackStyle = "flora_bioluminescent"
            )
        )
        packs.add(
            IconPackInfo(
                id = IconPackInfo.STYLE_KINTSUGI_LUNAR,
                title = resCtx.getString(R.string.icon_pack_builtin_kintsugi_lunar_title),
                subtitle = resCtx.getString(R.string.icon_pack_builtin_kintsugi_lunar_subtitle),
                author = "IRIUNAYA",
                kind = IconPackKind.BUILT_IN_STYLE,
                isBuiltIn = true,
                fallbackStyle = "kintsugi_lunar"
            )
        )
        packs.add(
            IconPackInfo(
                id = IconPackInfo.STYLE_ASTRAL_HOROLOGY,
                title = resCtx.getString(R.string.icon_pack_builtin_astral_horology_title),
                subtitle = resCtx.getString(R.string.icon_pack_builtin_astral_horology_subtitle),
                author = "IRIUNAYA",
                kind = IconPackKind.BUILT_IN_STYLE,
                isBuiltIn = true,
                fallbackStyle = "astral_horology"
            )
        )

        packs.add(
            IconPackInfo(
                id = IconPackInfo.STYLE_NOSSO_UNIVERSO,
                title = resCtx.getString(R.string.icon_pack_builtin_default_title),
                subtitle = resCtx.getString(R.string.icon_pack_builtin_default_subtitle),
                kind = IconPackKind.BUILT_IN_STYLE,
                isBuiltIn = true
            )
        )
        packs.add(
            IconPackInfo(
                id = IconPackInfo.STYLE_MONOCHROME_HUD,
                title = resCtx.getString(R.string.icon_pack_builtin_mono_title),
                subtitle = resCtx.getString(R.string.icon_pack_builtin_mono_subtitle),
                kind = IconPackKind.BUILT_IN_STYLE,
                isBuiltIn = true
            )
        )
        packs.add(
            IconPackInfo(
                id = IconPackInfo.STYLE_SYSTEM_DEFAULT,
                title = resCtx.getString(R.string.icon_pack_builtin_system_title),
                subtitle = resCtx.getString(R.string.icon_pack_builtin_system_subtitle),
                kind = IconPackKind.SYSTEM_DEFAULT,
                isBuiltIn = true
            )
        )

        val themeActions = listOf(
            "org.adw.ActivityStarter.THEMES",
            "com.gau.go.launcherex.theme",
            "com.novalauncher.THEME"
        )
        val discoveredPackages = mutableSetOf<String>()

        themeActions.forEach { action ->
            val intent = Intent(action)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(intent, 0)
            }
            resolved.forEach { info ->
                val pkg = info.activityInfo.packageName
                if (discoveredPackages.add(pkg)) {
                    val label = info.loadLabel(packageManager)?.toString() ?: pkg
                    packs.add(
                        IconPackInfo(
                            id = pkg,
                            title = label,
                            subtitle = resCtx.getString(R.string.icon_pack_external_subtitle_format, pkg),
                            author = resCtx.getString(R.string.icon_pack_external_author),
                            packageName = pkg,
                            isBuiltIn = false,
                            kind = IconPackKind.EXTERNAL_APK
                        )
                    )
                }
            }
        }
        return packs
    }

    fun getSelectedPackInfo(): IconPackInfo {
        val selectedId = storage.getSelectedIconPackId()
        return getAvailableIconPacks().firstOrNull { it.id == selectedId }
            ?: getAvailableIconPacks().firstOrNull { it.id == IconPackInfo.STYLE_HILM_ARTIFACTS }
            ?: getAvailableIconPacks().firstOrNull { it.id == IconPackInfo.STYLE_NOSSO_UNIVERSO }
            ?: IconPackInfo(
                id = IconPackInfo.STYLE_SYSTEM_DEFAULT,
                title = localizedCtx().getString(R.string.icon_pack_builtin_system_title),
                kind = IconPackKind.SYSTEM_DEFAULT
            )
    }

    fun getPreviewItemsForPack(packId: String): List<IconPackPreviewItem> {
        val parsed = loadAllManagedPacks()[packId] ?: return emptyList()
        return parsed.entries.map { entry ->
            IconPackPreviewItem(
                key = entry.key,
                label = entry.label,
                sourcePath = buildIconSourcePath(parsed, entry.fileName),
                isAsset = parsed.isAsset
            )
        }
    }

    fun loadPreviewDrawable(item: IconPackPreviewItem, targetSizePx: Int = 160): Drawable? {
        return loadPackDrawable(item.sourcePath, item.isAsset, targetSizePx)
    }

    fun loadPackDrawable(sourcePath: String, isAsset: Boolean, targetSizePx: Int = 192): Drawable? {
        val cacheKey = "${if (isAsset) "asset" else "file"}:$sourcePath#$targetSizePx"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        return try {
            val decoded = if (isAsset) {
                context.assets.open(sourcePath).use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            } else {
                FileInputStream(File(sourcePath)).use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            } ?: return null

            val finalBitmap = if (decoded.width > targetSizePx || decoded.height > targetSizePx) {
                Bitmap.createScaledBitmap(decoded, targetSizePx, targetSizePx, true).also {
                    if (it != decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            bitmapCache.put(cacheKey, finalBitmap)
            BitmapDrawable(context.resources, finalBitmap)
        } catch (_: Exception) {
            null
        }
    }

    fun importIconPackZip(uri: Uri): Result<IconPackInfo> {
        val resCtx = localizedCtx()
        val messages = IconPackInstallMessages(
            tempDirError = resCtx.getString(R.string.icon_pack_error_temp_dir),
            openZipError = resCtx.getString(R.string.icon_pack_error_open_zip),
            invalidZipError = resCtx.getString(R.string.icon_pack_error_invalid_zip),
            tooManyFilesError = resCtx.getString(R.string.icon_pack_error_too_many_files),
            invalidEntryError = resCtx.getString(R.string.icon_pack_error_invalid_entry),
            maxSizeError = resCtx.getString(R.string.icon_pack_error_max_size),
            noImagesError = resCtx.getString(R.string.icon_pack_error_no_images),
            invalidManifestError = resCtx.getString(R.string.icon_pack_error_invalid_manifest),
            invalidImageError = resCtx.getString(R.string.icon_pack_error_invalid_image),
            installFailedError = resCtx.getString(R.string.icon_pack_error_install_failed)
        )
        val outcome = IconPackPackageValidator.importIconPack(
            streamProvider = { context.contentResolver.openInputStream(uri) },
            importedRootDir = importedRootDir,
            cacheExtractParentDir = context.cacheDir,
            displayName = resolveZipDisplayName(uri),
            autoManifestBuilder = ::buildAutoManifestJson,
            messages = messages
        ).getOrElse { err ->
            return Result.failure(err)
        }

        clearCache()
        val loaded = loadAllManagedPacks()["${IconPackInfo.IMPORTED_PACK_PREFIX}${outcome.packId}"]?.let {
            localizeManagedPackInfo(it, resCtx)
        } ?: return Result.failure(IllegalStateException(resCtx.getString(R.string.icon_pack_error_read_manifest)))
        return Result.success(loaded)
    }

    fun deleteImportedPack(packId: String): Boolean {
        if (!packId.startsWith(IconPackInfo.IMPORTED_PACK_PREFIX)) return false
        val parsed = loadAllManagedPacks()[packId] ?: return false
        val dir = File(parsed.folderPath)
        val deleted = dir.deleteRecursively()
        if (deleted) {
            if (storage.getSelectedIconPackId() == packId) {
                storage.setSelectedIconPackId(IconPackInfo.STYLE_HILM_ARTIFACTS)
            }
            clearCache()
        }
        return deleted
    }

    fun getRecommendedHudAccentPalette(packId: String?): HudAccentPalette? {
        return Companion.getRecommendedHudAccentPalette(packId)
    }

    fun getPendingHudAccentSyncPalette(packId: String?): HudAccentPalette? {
        val recommended = Companion.getRecommendedHudAccentPalette(packId) ?: return null
        val isCustomEnabled = storage.isHudCustomAccentEnabled()
        val currentPrimary = storage.getHudPrimaryAccentHex()
        val currentSecondary = storage.getHudSecondaryAccentHex()
        val alreadyMatches = isCustomEnabled &&
            currentPrimary.equals(recommended.primaryHex, ignoreCase = true) &&
            currentSecondary.equals(recommended.secondaryHex, ignoreCase = true)
        return if (alreadyMatches) null else recommended
    }

    fun clearCache() {
        bitmapCache.evictAll()
        cachedManagedPacks = null
        try {
            if (renderDiskCacheDir.exists()) {
                renderDiskCacheDir.deleteRecursively()
            }
        } catch (_: Exception) {
            // Ignore disk cache cleanup issues
        }
    }

    fun resolveCustomUriDrawable(uriString: String?): Drawable? {
        if (uriString.isNullOrBlank()) return null
        return try {
            val uri = Uri.parse(uriString)
            context.contentResolver.openInputStream(uri)?.use { stream ->
                Drawable.createFromStream(stream, uriString)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun resolveAppIcon(packageName: String, activityName: String, fallback: Drawable): Drawable {
        val activeTheme = storage.getLauncherTheme()
        if (activeTheme == ShortcutStorage.THEME_LUNA) {
            return renderUnifiedLunaHolographicIcon(
                cacheIdentity = "theme_luna:${packageName.lowercase()}/${activityName.lowercase()}",
                packageName = packageName,
                fallback = fallback
            )
        }
        if (activeTheme == ShortcutStorage.THEME_MAYA) {
            return renderUnifiedMayaCeramicIcon(
                cacheIdentity = "theme_maya:${packageName.lowercase()}/${activityName.lowercase()}",
                packageName = packageName,
                fallback = fallback
            )
        }
        if (activeTheme == ShortcutStorage.THEME_IRIS) {
            return renderUnifiedIrisLumenIcon(
                cacheIdentity = "theme_iris:${packageName.lowercase()}/${activityName.lowercase()}",
                packageName = packageName,
                activityName = activityName,
                fallback = fallback
            )
        }
        if (activeTheme == ShortcutStorage.THEME_HAGALEL) {
            return renderUnifiedHagalelCarbonStencilIcon(
                cacheIdentity = "theme_hagalel:${packageName.lowercase()}/${activityName.lowercase()}",
                fallback = fallback
            )
        }
        if (activeTheme == ShortcutStorage.THEME_AURA_QUARTZ) {
            return renderUnifiedAuraQuartzCrystalIcon(
                cacheIdentity = "theme_aura_quartz:${packageName.lowercase()}/${activityName.lowercase()}",
                fallback = fallback
            )
        }
        if (activeTheme == ShortcutStorage.THEME_FLORA_ETEREA) {
            return renderUnifiedFloraBioluminescentIcon(
                cacheIdentity = "theme_flora_eterea:${packageName.lowercase()}/${activityName.lowercase()}",
                fallback = fallback
            )
        }
        if (activeTheme == ShortcutStorage.THEME_KINTSUGI_LUNAR) {
            return renderUnifiedKintsugiLunarIcon(
                cacheIdentity = "theme_kintsugi_lunar:${packageName.lowercase()}/${activityName.lowercase()}",
                fallback = fallback
            )
        }
        if (activeTheme == ShortcutStorage.THEME_RELOJOARIA_ASTRAL) {
            return renderUnifiedAstralHorologyIcon(
                cacheIdentity = "theme_relojoaria_astral:${packageName.lowercase()}/${activityName.lowercase()}",
                fallback = fallback
            )
        }
        val selectedId = storage.getSelectedIconPackId()
        return resolveForPack(selectedId, packageName, activityName, fallback)
    }

    fun resolveForPack(
        packId: String,
        packageName: String,
        activityName: String,
        fallback: Drawable
    ): Drawable {
        return when {
            packId == IconPackInfo.STYLE_SYSTEM_DEFAULT -> fallback
            packId == IconPackInfo.STYLE_LUNA_HOLOGRAPHIC -> renderUnifiedLunaHolographicIcon(
                cacheIdentity = "${packageName.lowercase()}/${activityName.lowercase()}",
                packageName = packageName,
                fallback = fallback
            )
            packId == IconPackInfo.STYLE_MAYA_CERAMIC_GOLD -> renderUnifiedMayaCeramicIcon(
                cacheIdentity = "${packageName.lowercase()}/${activityName.lowercase()}",
                packageName = packageName,
                fallback = fallback
            )
            packId == IconPackInfo.STYLE_AURA_ROSE -> renderUnifiedAuraRoseIcon(
                cacheIdentity = "${packageName.lowercase()}/${activityName.lowercase()}",
                fallback = fallback
            )
            packId == IconPackInfo.STYLE_CYBER_SAKURA -> renderUnifiedCyberSakuraIcon(
                cacheIdentity = "${packageName.lowercase()}/${activityName.lowercase()}",
                fallback = fallback
            )
            packId == IconPackInfo.STYLE_PEARL_IVORY -> renderUnifiedPearlIvoryIcon(
                cacheIdentity = "${packageName.lowercase()}/${activityName.lowercase()}",
                fallback = fallback
            )
            packId == IconPackInfo.STYLE_HEARTBEAT_PULSE -> renderUnifiedHeartbeatPulseIcon(
                cacheIdentity = "${packageName.lowercase()}/${activityName.lowercase()}",
                fallback = fallback
            )
            packId == IconPackInfo.STYLE_HAGALEL_CARBON_STENCIL -> renderUnifiedHagalelCarbonStencilIcon(
                cacheIdentity = "${packageName.lowercase()}/${activityName.lowercase()}",
                fallback = fallback
            )
            packId == IconPackInfo.STYLE_AURA_QUARTZ -> renderUnifiedAuraQuartzCrystalIcon(
                cacheIdentity = "${packageName.lowercase()}/${activityName.lowercase()}",
                fallback = fallback
            )
            packId == IconPackInfo.STYLE_FLORA_BIOLUMINESCENT -> renderUnifiedFloraBioluminescentIcon(
                cacheIdentity = "${packageName.lowercase()}/${activityName.lowercase()}",
                fallback = fallback
            )
            packId == IconPackInfo.STYLE_KINTSUGI_LUNAR -> renderUnifiedKintsugiLunarIcon(
                cacheIdentity = "${packageName.lowercase()}/${activityName.lowercase()}",
                fallback = fallback
            )
            packId == IconPackInfo.STYLE_ASTRAL_HOROLOGY -> renderUnifiedAstralHorologyIcon(
                cacheIdentity = "${packageName.lowercase()}/${activityName.lowercase()}",
                fallback = fallback
            )
            packId == IconPackInfo.LEGACY_STYLE_HILM_ARTIFACTS -> resolveFromManagedPack(
                IconPackInfo.STYLE_HILM_ARTIFACTS,
                packageName,
                activityName,
                fallback
            )
            packId == IconPackInfo.LEGACY_STYLE_LIQUID_GOLD_OBSIDIAN -> resolveFromManagedPack(
                IconPackInfo.STYLE_LIQUID_GOLD_OBSIDIAN,
                packageName,
                activityName,
                fallback
            )
            packId == IconPackInfo.STYLE_NOSSO_UNIVERSO -> applyHudCyanTint(fallback)
            packId == IconPackInfo.STYLE_MONOCHROME_HUD -> applyMonochromeSilver(fallback)
            packId.startsWith(IconPackInfo.ASSET_PACK_PREFIX) ||
                packId.startsWith(IconPackInfo.IMPORTED_PACK_PREFIX) -> {
                resolveFromManagedPack(packId, packageName, activityName, fallback)
            }
            else -> loadFromExternalPack(packId, packageName, activityName) ?: fallback
        }
    }

    private fun resolveFromManagedPack(
        packId: String,
        appPackage: String,
        activityName: String,
        fallback: Drawable
    ): Drawable {
        val parsed = loadAllManagedPacks()[packId] ?: return fallback
        val normalizedPkg = appPackage.lowercase()
        val normalizedAct = activityName.lowercase()

        val exactFile = parsed.packageToFile[normalizedPkg]
        if (exactFile != null) {
            loadPackDrawable(buildIconSourcePath(parsed, exactFile), parsed.isAsset)?.let { return it }
        }

        val keywordMatch = parsed.entries.firstOrNull { entry ->
            entry.keywords.any { kw ->
                normalizedPkg.contains(kw) || normalizedAct.contains(kw)
            }
        }
        if (keywordMatch != null) {
            loadPackDrawable(buildIconSourcePath(parsed, keywordMatch.fileName), parsed.isAsset)
                ?.let { return it }
        }

        // Automatically sculpt ANY unmapped / future third-party app into unified HILM style
        return when (parsed.info.fallbackStyle.lowercase()) {
            "none", "original", "system" -> fallback
            "hud_cyan" -> applyHudCyanTint(fallback)
            "monochrome" -> applyMonochromeSilver(fallback)
            "luna_holographic", "luna-holographic" -> renderUnifiedLunaHolographicIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                packageName = appPackage,
                fallback = fallback
            )
            "liquid_gold_obsidian", "liquid-gold-obsidian" -> renderUnifiedLiquidGoldObsidianIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
            "hilm_artifacts" -> renderHilmArtifactIcon(
                packageName = appPackage,
                activityName = activityName,
                fallback = fallback
            )
            "tron_neon", "tron-neon" -> renderUnifiedTronNeonIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
            "plasma_chrome", "plasma-chrome" -> renderUnifiedPlasmaChromeIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
            "aura_rose", "aura-rose" -> renderUnifiedAuraRoseIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
            "cyber_sakura", "cyber-sakura" -> renderUnifiedCyberSakuraIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
            "pearl_ivory", "pearl-ivory" -> renderUnifiedPearlIvoryIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
            "heartbeat_pulse", "heartbeat-pulse" -> renderUnifiedHeartbeatPulseIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
            "hagalel_carbon_stencil", "hagalel-carbon-stencil" -> renderUnifiedHagalelCarbonStencilIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
            "aura_quartz", "aura-quartz", "aura_crystal" -> renderUnifiedAuraQuartzCrystalIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
            "flora_bioluminescent", "flora-bioluminescent", "flora_eterea", "flora-eterea" -> renderUnifiedFloraBioluminescentIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
            "kintsugi_lunar", "kintsugi-lunar", "kintsugi_obsidian_gold", "kintsugi-obsidian-gold" -> renderUnifiedKintsugiLunarIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
            "astral_horology", "astral-horology", "relojoaria_astral", "relojoaria-astral" -> renderUnifiedAstralHorologyIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
            "cyberpunk_holo", "cyberpunk-holo" -> renderUnifiedCyberpunkHoloIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
            "obsidian_core", "obsidian-core" -> renderUnifiedObsidianCoreIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
            else -> renderUnifiedTitaniumLiquidIcon(
                cacheIdentity = "$packId:$normalizedPkg/$normalizedAct",
                fallback = fallback
            )
        }
    }

    private enum class ArtifactArchetype(val baseFileName: String) {
        OPTICAL_LENS("base_optical_lens.png"),
        ACOUSTIC_WAVES("base_acoustic_waves.png"),
        GLASS_PLANES("base_glass_planes.png"),
        COMMUNICATION_PULSES("base_communication_pulses.png"),
        ORBITAL_GLASS_ORB("base_orbital_glass_orb.png"),
        PRECISION_MECHANICS("base_precision_mechanics.png")
    }

    private fun classifyAppArtifact(packageName: String, activityName: String): ArtifactArchetype {
        val id = "$packageName/$activityName".lowercase()
        return when {
            listOf(
                "camera", "gcam", "cam", "lens", "scanner", "lightroom", "vsco",
                "capcut", "youtube", "netflix", "twitch", "prime", "disney", "video"
            ).any { id.contains(it) } -> ArtifactArchetype.OPTICAL_LENS

            listOf(
                "music", "spotify", "deezer", "tidal", "soundcloud", "podcast",
                "shazam", "audio", "radio", "recorder", "bandlab", "sound"
            ).any { id.contains(it) } -> ArtifactArchetype.ACOUSTIC_WAVES

            listOf(
                "gallery", "galeria", "photos", "album", "pinterest", "canva",
                "figma", "notes", "keep", "notion", "obsidian", "docs", "drive",
                "files", "documentsui", "myfiles", "snapseed"
            ).any { id.contains(it) } -> ArtifactArchetype.GLASS_PLANES

            listOf(
                "message", "mensagens", "mms", "sms", "whatsapp", "telegram",
                "discord", "slack", "teams", "signal", "messenger", "instagram",
                "facebook", "twitter", "threads", "reddit", "tiktok", "dialer",
                "phone", "contacts", "gmail", "outlook", "mail"
            ).any { id.contains(it) } -> ArtifactArchetype.COMMUNICATION_PULSES

            listOf(
                "browser", "chrome", "firefox", "brave", "opera", "edge",
                "duckduckgo", "maps", "waze", "uber", "99", "moovit", "earth",
                "weather", "clima", "booking", "airbnb", "compass", "vpn"
            ).any { id.contains(it) } -> ArtifactArchetype.ORBITAL_GLASS_ORB

            listOf(
                "settings", "configuracoes", "github", "gitlab", "androidide",
                "termux", "vscode", "calculator", "clock", "alarm", "calendar",
                "vending", "playstore", "nubank", "inter", "itau", "bradesco",
                "santander", "mercadopago", "picpay", "paypal", "wallet", "bank",
                "pix", "steam", "game"
            ).any { id.contains(it) } -> ArtifactArchetype.PRECISION_MECHANICS

            else -> {
                val values = ArtifactArchetype.values()
                values[abs(packageName.hashCode()) % values.size]
            }
        }
    }

    private fun loadArtifactBaseBitmap(archetype: ArtifactArchetype, targetSize: Int): Bitmap? {
        val assetPath = "icon_packs/hilm_artifacts/bases/${archetype.baseFileName}"
        val cacheKey = "hilm_base:$assetPath#$targetSize"
        bitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        return try {
            val decoded = context.assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return null
            val scaled = if (decoded.width != targetSize || decoded.height != targetSize) {
                Bitmap.createScaledBitmap(decoded, targetSize, targetSize, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            bitmapCache.put(cacheKey, scaled)
            scaled
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Universal HILM 3D Artifact renderer for EVERY unmapped third-party Android app:
     * composites the preserved colorful app symbol directly over a photorealistic 3D CGI
     * sculptural base (optical glass lens, volumetric acoustic waves, layered glass planes,
     * orbital glass orb, or precision titanium mechanics) with real depth shadows and zero square cards.
     */
    private fun renderHilmArtifactIcon(
        packageName: String,
        activityName: String,
        fallback: Drawable
    ): Drawable {
        val size = 224
        val normalizedPkg = packageName.lowercase()
        val normalizedAct = activityName.lowercase()
        val cacheKey = "hilm_artifact_cgi_v3:$normalizedPkg/$normalizedAct#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly
            }
        }

        val archetype = classifyAppArtifact(normalizedPkg, normalizedAct)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cx = size / 2f
        val cy = size / 2f

        // 1. Real photorealistic 3D CGI sculptural base (pre-rendered RGBA 256px asset)
        val baseBitmap = loadArtifactBaseBitmap(archetype, size)
        if (baseBitmap != null && !baseBitmap.isRecycled) {
            canvas.drawBitmap(
                baseBitmap,
                null,
                RectF(0f, 0f, size.toFloat(), size.toFloat()),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
        }

        // 2. Soft dark central optical vignette on wave bases so third-party icons pop sharply
        if (archetype == ArtifactArchetype.ACOUSTIC_WAVES ||
            archetype == ArtifactArchetype.COMMUNICATION_PULSES
        ) {
            val cushionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx,
                    cy,
                    size * 0.34f,
                    intArrayOf(
                        Color.argb(195, 5, 9, 18),
                        Color.argb(120, 6, 12, 24),
                        Color.argb(0, 6, 12, 24)
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(cx, cy, size * 0.34f, cushionPaint)
        }

        // 3. Extract & composite full-color recognizable app symbol (preserving colors + shape)
        val prepared = prepareColorfulForegroundSymbol(fallback, 148)
        drawPreservedColorfulSymbol(canvas, prepared, size, archetype)
        if (!prepared.bitmap.isRecycled) {
            prepared.bitmap.recycle()
        }

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Disk cache write is best-effort
        }
        return BitmapDrawable(context.resources, out)
    }

    private fun prepareColorfulForegroundSymbol(drawable: Drawable, targetSize: Int): PreparedSymbol {
        var brandColor: Int? = null
        val raw: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && drawable is AdaptiveIconDrawable) {
            val fg = drawable.foreground
            val bg = drawable.background
            if (fg != null) {
                val bmp = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val pad = (targetSize * 0.19f).toInt()
                fg.setBounds(-pad, -pad, targetSize + pad, targetSize + pad)
                fg.draw(c)
                if (bg != null && isLowSaturationBitmap(bmp)) {
                    brandColor = sampleDominantBrandColor(bg)
                }
                bmp
            } else {
                drawableToBitmap(drawable, targetSize)
            }
        } else {
            drawableToBitmap(drawable, targetSize)
        }

        val transparentRatio = countTransparentPixels(raw).toFloat() / (raw.width * raw.height).toFloat()
        val isolated = if (transparentRatio >= 0.14f) {
            val trimmed = trimTransparentToSquare(raw, targetSize)
            if (trimmed !== raw) raw.recycle()
            PreparedSymbol(trimmed, true, brandColor)
        } else {
            val stripped = stripUniformCornerBackground(raw)
            val postRatio = countTransparentPixels(stripped).toFloat() / (stripped.width * stripped.height).toFloat()
            if (postRatio in 0.16f..0.94f) {
                if (stripped !== raw) raw.recycle()
                val trimmed = trimTransparentToSquare(stripped, targetSize)
                if (trimmed !== stripped) stripped.recycle()
                PreparedSymbol(trimmed, true, brandColor)
            } else {
                if (stripped !== raw) stripped.recycle()
                PreparedSymbol(raw, false, brandColor)
            }
        }

        // If adaptive icon had a white glyph over a colored background (e.g. WhatsApp, YouTube, Nubank),
        // weave a tight contour-hugging brand color halo/tint behind the white symbol (NO square plate!)
        val extractedBrand = isolated.brandColor
        if (isolated.isIsolatedSilhouette && extractedBrand != null) {
            val tinted = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
            val tc = Canvas(tinted)
            val mask = isolated.bitmap.extractAlpha()
            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = extractedBrand
                maskFilter = BlurMaskFilter(9f, BlurMaskFilter.Blur.NORMAL)
            }
            tc.drawBitmap(mask, 0f, 0f, haloPaint)

            val crispBackingPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(blendTowardsWhite(extractedBrand, 0.22f), PorterDuff.Mode.SRC_IN)
            }
            // Subtle crisp brand contour slightly behind foreground glyph
            val expandedRect = RectF(-2.5f, -2.5f, targetSize + 2.5f, targetSize + 2.5f)
            tc.drawBitmap(isolated.bitmap, null, expandedRect, crispBackingPaint)
            tc.drawBitmap(isolated.bitmap, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            mask.recycle()
            if (!isolated.bitmap.isRecycled) isolated.bitmap.recycle()
            return PreparedSymbol(tinted, true, extractedBrand)
        }

        return isolated
    }

    private fun isLowSaturationBitmap(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        val step = max(1, w / 18)
        val hsv = FloatArray(3)
        var opaqueSamples = 0
        var satSum = 0f
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = bmp.getPixel(x, y)
                if (Color.alpha(px) > 120) {
                    Color.colorToHSV(px, hsv)
                    satSum += hsv[1]
                    opaqueSamples++
                }
                x += step
            }
            y += step
        }
        if (opaqueSamples == 0) return false
        return (satSum / opaqueSamples) < 0.20f
    }

    private fun sampleDominantBrandColor(bg: Drawable): Int? {
        val sample = drawableToBitmap(bg, 48)
        val hsv = FloatArray(3)
        var bestScore = -1f
        var bestColor: Int? = null
        for (y in 8 until 40 step 4) {
            for (x in 8 until 40 step 4) {
                val px = sample.getPixel(x, y)
                if (Color.alpha(px) < 180) continue
                Color.colorToHSV(px, hsv)
                val score = hsv[1] * (0.4f + hsv[2] * 0.6f)
                if (hsv[1] > 0.22f && score > bestScore) {
                    bestScore = score
                    bestColor = Color.rgb(Color.red(px), Color.green(px), Color.blue(px))
                }
            }
        }
        sample.recycle()
        return bestColor
    }

    private fun blendTowardsWhite(color: Int, ratio: Float): Int {
        val r = (Color.red(color) + (255 - Color.red(color)) * ratio).toInt().coerceIn(0, 255)
        val g = (Color.green(color) + (255 - Color.green(color)) * ratio).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) + (255 - Color.blue(color)) * ratio).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun drawPreservedColorfulSymbol(
        canvas: Canvas,
        prepared: PreparedSymbol,
        canvasSize: Int,
        archetype: ArtifactArchetype
    ) {
        val symbolScale = when (archetype) {
            ArtifactArchetype.OPTICAL_LENS -> 0.44f
            ArtifactArchetype.ORBITAL_GLASS_ORB -> 0.48f
            else -> 0.54f
        }
        val drawSize = (canvasSize * symbolScale).toInt()
        val shiftX = if (archetype == ArtifactArchetype.OPTICAL_LENS) canvasSize * 0.065f else 0f
        val offset = (canvasSize - drawSize) / 2f
        val destRect = RectF(offset + shiftX, offset, offset + shiftX + drawSize, offset + drawSize)

        if (prepared.isIsolatedSilhouette) {
            val mask = prepared.bitmap.extractAlpha()
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(190, 2, 6, 14)
                maskFilter = BlurMaskFilter(7f, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawBitmap(
                mask,
                null,
                RectF(destRect.left + 3f, destRect.top + 6f, destRect.right + 3f, destRect.bottom + 6f),
                shadowPaint
            )
            mask.recycle()
            canvas.drawBitmap(
                prepared.bitmap,
                null,
                destRect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
        } else {
            // Non-isolated full-bleed legacy bitmap: clip into organic bevelled circular optical aperture (never a square tile)
            val cx = canvasSize / 2f + shiftX
            val cy = canvasSize / 2f
            val r = drawSize * 0.48f
            val aperture = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }

            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(180, 2, 6, 14)
                maskFilter = BlurMaskFilter(7f, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawCircle(cx + 2.5f, cy + 5f, r, shadowPaint)

            canvas.save()
            canvas.clipPath(aperture)
            canvas.drawBitmap(
                prepared.bitmap,
                null,
                destRect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            canvas.restore()

            val glassRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.2f
                shader = LinearGradient(
                    cx - r,
                    cy - r,
                    cx + r,
                    cy + r,
                    Color.argb(195, 255, 255, 255),
                    Color.argb(110, 34, 211, 238),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(cx, cy, r, glassRim)
        }
    }

    /**
     * Converts any third-party or future app icon into the exact Titanium Liquid aesthetic:
     * glossy obsidian squircle, liquid-titanium chrome bevel, electric cyan/violet rim glow,
     * and sculpted liquid-silver foreground artwork.
     */
    private fun renderUnifiedTitaniumLiquidIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 192
        val cacheKey = "liquid_auto:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly if disk entry was corrupted
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val margin = size * 0.06f
        val rect = RectF(margin, margin, size - margin, size - margin)
        val radius = size * 0.23f
        val squirclePath = Path().apply {
            addRoundRect(rect, radius, radius, Path.Direction.CW)
        }

        // 1. Soft outer cyan & violet rim bloom clipped safely inside canvas margin
        val cyanBloomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = Color.argb(115, 34, 211, 238)
            maskFilter = BlurMaskFilter(7f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawPath(squirclePath, cyanBloomPaint)

        // 2. Deep glossy obsidian interior gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                intArrayOf(
                    Color.rgb(20, 27, 42),
                    Color.rgb(5, 8, 15),
                    Color.rgb(10, 14, 28)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(squirclePath, bgPaint)

        // 3. Extract & sculpt app foreground symbol into liquid titanium chrome
        val prepared = prepareForegroundSymbol(fallback, 128)
        if (prepared.isIsolatedSilhouette) {
            drawSculptedLiquidSilverSymbol(canvas, prepared.bitmap, size)
        } else {
            drawMetallicFramedArtwork(canvas, prepared.bitmap, size)
        }
        if (!prepared.bitmap.isRecycled) {
            prepared.bitmap.recycle()
        }

        // 4. Glossy glass dome specular reflection overlay inside squircle
        canvas.save()
        canvas.clipPath(squirclePath)
        val domePath = Path().apply {
            addOval(
                RectF(
                    rect.left - size * 0.12f,
                    rect.top - size * 0.35f,
                    rect.right + size * 0.12f,
                    rect.top + rect.height() * 0.52f
                ),
                Path.Direction.CW
            )
        }
        val domePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                rect.top,
                0f,
                rect.top + rect.height() * 0.45f,
                Color.argb(42, 255, 255, 255),
                Color.argb(0, 255, 255, 255),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(domePath, domePaint)
        canvas.restore()

        // 5. Molten liquid-titanium chrome bevel border + neon cyan/violet rim
        val outerChromePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 7f
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                intArrayOf(
                    Color.parseColor("#F8FAFC"),
                    Color.parseColor("#64748B"),
                    Color.parseColor("#22D3EE"),
                    Color.parseColor("#8B5CF6"),
                    Color.parseColor("#E2E8F0")
                ),
                floatArrayOf(0f, 0.28f, 0.55f, 0.80f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(squirclePath, outerChromePaint)

        // Crisp inner bevel highlight
        val innerRect = RectF(
            rect.left + 4.5f,
            rect.top + 4.5f,
            rect.right - 4.5f,
            rect.bottom - 4.5f
        )
        val innerRadius = max(4f, radius - 4.5f)
        val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
            shader = LinearGradient(
                innerRect.left,
                innerRect.top,
                innerRect.right,
                innerRect.bottom,
                intArrayOf(
                    Color.argb(215, 255, 255, 255),
                    Color.argb(90, 34, 211, 238),
                    Color.argb(170, 139, 92, 246),
                    Color.argb(130, 34, 211, 238)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(innerRect, innerRadius, innerRadius, innerRimPaint)

        // Bright top-left specular catchlight dot/glow matching Titanium Liquid style
        val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                rect.left + rect.width() * 0.16f,
                rect.top + rect.height() * 0.15f,
                size * 0.14f,
                intArrayOf(Color.argb(195, 255, 255, 255), Color.argb(0, 255, 255, 255)),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(
            rect.left + rect.width() * 0.16f,
            rect.top + rect.height() * 0.15f,
            size * 0.14f,
            glintPaint
        )

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Disk cache write is best-effort
        }
        return BitmapDrawable(context.resources, out)
    }

    /**
     * Liquid Gold & Obsidian 3D SDF + Height-Field Pixel Shader replicating Titanium Liquid's
     * true 3D construction: thick molded double-refraction liquid-gold squircle border, deep
     * smoked-obsidian concave glass well (#06070A), sharp optical specular flares, and
     * normal-mapped 3D carved liquid-gold internal symbols (#FFF3B0 / #D4AF37 / #785513).
     */
    private fun renderUnifiedLiquidGoldObsidianIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 224
        val cacheKey = "liquid_gold_obsidian_v2:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly if disk entry was corrupted
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)

        val hashShift = ((cacheIdentity.hashCode() and 0x1F) - 16) * 0.04f
        val half = size * 0.5f
        val margin = size * 0.052f
        val boxHalf = half - margin
        val cornerR = size * 0.225f
        val innerBox = boxHalf - cornerR
        val rimWidth = size * 0.088f

        fun roundedBoxSdf(px: Float, py: Float): Float {
            val dx = abs(px - half) - innerBox
            val dy = abs(py - half) - innerBox
            val ox = max(dx, 0f)
            val oy = max(dy, 0f)
            return sqrt(ox * ox + oy * oy) + min(max(dx, dy), 0f) - cornerR
        }

        for (y in 0 until size) {
            val fy = y + 0.5f
            val rowOff = y * size
            for (x in 0 until size) {
                val fx = x + 0.5f
                val d = roundedBoxSdf(fx, fy)

                if (d > 8.0f) {
                    continue
                }

                if (d > 0.7f) {
                    // Soft 3D external contact shadow + subtle molten-gold refractive halo
                    val shadowD = roundedBoxSdf(fx - 1.2f, fy - 2.8f)
                    val shadowAlpha = if (shadowD > 0f) (0.58f * kotlin.math.exp(-shadowD * 0.42f)) else 0.45f
                    val goldBloom = 0.24f * kotlin.math.exp(-d * 0.46f)
                    val a = ((shadowAlpha + goldBloom) * 255f).toInt().coerceIn(0, 235)
                    val br = (goldBloom * 212f).toInt().coerceIn(0, 255)
                    val bg = (goldBloom * 175f).toInt().coerceIn(0, 255)
                    val bb = (goldBloom * 55f).toInt().coerceIn(0, 255)
                    pixels[rowOff + x] = Color.argb(a, br, bg, bb)
                    continue
                }

                // Compute exact SDF normal via finite differences
                val gx = roundedBoxSdf(fx + 0.8f, fy) - roundedBoxSdf(fx - 0.8f, fy)
                val gy = roundedBoxSdf(fx, fy + 0.8f) - roundedBoxSdf(fx, fy - 0.8f)
                val glen = max(1e-4f, sqrt(gx * gx + gy * gy))
                val enx = gx / glen
                val eny = gy / glen

                val edgeAA = ((0.7f - d) / 1.4f).coerceIn(0f, 1f)
                val angle = atan2(fy - half, fx - half) + hashShift

                if (d >= -rimWidth) {
                    // Thick 3D sculpted toroidal liquid-gold + glass double-bevel bezel
                    val t = (-d / rimWidth).coerceIn(0f, 1f) // 0 at outer edge, 1 at inner obsidian well
                    val u = t * 2f - 1f // -1..+1 across bezel cross-section
                    val nz = sqrt((1f - u * u * 0.86f).coerceIn(0.05f, 1f))
                    val nx = enx * u * 0.88f
                    val ny = eny * u * 0.88f

                    // Key light (top-left) + secondary caustic bounce (bottom-right)
                    val diff1 = max(0f, nx * -0.60f + ny * -0.66f + nz * 0.45f)
                    val diff2 = max(0f, nx * 0.56f + ny * 0.58f + nz * 0.50f)

                    // Half-vectors for razor-sharp specular lens flares & anisotropic sheen
                    val spec1 = (nx * -0.34f + ny * -0.38f + nz * 0.86f).coerceAtLeast(0f).pow(26f)
                    val spec2 = (nx * 0.34f + ny * 0.36f + nz * 0.87f).coerceAtLeast(0f).pow(30f)

                    // Organic liquid-glass double refraction ridge along bezel
                    val doubleRidge = 0.5f + 0.5f * cos((t - 0.5f) * 6.28318f * 1.45f)
                    val sweep = 0.5f + 0.5f * cos(angle * 2f - 0.72f)
                    val cornerFlare = (0.5f + 0.5f * sin(angle * 2f + 1.57f)).pow(3.5f) * (0.35f + 0.65f * doubleRidge)

                    val metalEnergy = (
                        0.16f +
                            0.44f * diff1 +
                            0.24f * diff2 +
                            0.18f * sweep * doubleRidge +
                            0.36f * cornerFlare +
                            0.85f * spec1 +
                            0.65f * spec2
                        ).coerceIn(0f, 1.15f)

                    val rgb = sampleGoldRampRgb(metalEnergy.coerceIn(0f, 1f))
                    // Deepen outer perimeter silhouette slightly for physical 3D glass rim separation
                    val outerLipShade = if (t < 0.08f) 0.55f + (t / 0.08f) * 0.45f else 1f
                    val a = (edgeAA * 255f).toInt().coerceIn(0, 255)
                    pixels[rowOff + x] = Color.argb(
                        a,
                        (rgb[0] * outerLipShade).toInt().coerceIn(0, 255),
                        (rgb[1] * outerLipShade).toInt().coerceIn(0, 255),
                        (rgb[2] * outerLipShade).toInt().coerceIn(0, 255)
                    )
                } else {
                    // Inner recessed smoked-obsidian glass cavity (#06070A) with depth & dome gloss
                    val wellDepth = (-d - rimWidth) / (boxHalf - rimWidth)
                    val nxNorm = (fx - half) / boxHalf
                    val nyNorm = (fy - half) / boxHalf
                    val radialDist = sqrt(nxNorm * nxNorm + nyNorm * nyNorm).coerceIn(0f, 1.4f)

                    // Smoked obsidian floor with ultra-subtle concave specular dome
                    val dome = if (nyNorm < 0.12f) {
                        val arc = (1f - ((nyNorm + 0.48f) * 1.25f).pow(2f)).coerceIn(0f, 1f)
                        arc * (0.28f + 0.72f * (1f - abs(nxNorm * 0.7f))).coerceIn(0f, 1f)
                    } else 0f

                    // Delicate refractive golden hairline right inside the glass bevel lip
                    val innerLipGlow = kotlin.math.exp(-((-d - rimWidth - 2.2f).let { it * it }) * 0.32f) *
                        (0.28f + 0.72f * (0.5f + 0.5f * cos(angle * 2f - 0.6f)))

                    val rObs = 6f + dome * 24f + innerLipGlow * 212f - radialDist * 2.5f
                    val gObs = 7f + dome * 18f + innerLipGlow * 175f - radialDist * 2.5f
                    val bObs = 10f + dome * 8f + innerLipGlow * 55f - radialDist * 2.0f

                    // Subtle inner concave vignette near glass walls
                    val wallShade = (0.72f + 0.28f * (wellDepth * 3.5f).coerceIn(0f, 1f))
                    pixels[rowOff + x] = Color.argb(
                        (edgeAA * 255f).toInt().coerceIn(0, 255),
                        (rObs * wallShade).toInt().coerceIn(0, 255),
                        (gObs * wallShade).toInt().coerceIn(0, 255),
                        (bObs * wallShade).toInt().coerceIn(0, 255)
                    )
                }
            }
        }
        out.setPixels(pixels, 0, size, 0, 0, size, size)

        val canvas = Canvas(out)

        // 2. Sculpted 3D height-field molten liquid-gold internal symbol
        val prepared = prepareForegroundSymbol(fallback, 148)
        if (prepared.isIsolatedSilhouette) {
            drawSculptedLiquidGoldSymbol(canvas, prepared.bitmap, size, hashShift)
        } else {
            drawGoldMetallicFramedArtwork(canvas, prepared.bitmap, size, hashShift)
        }
        if (!prepared.bitmap.isRecycled) {
            prepared.bitmap.recycle()
        }

        // 3. Sharp optical catchlight lens flare on top-left & bottom-right liquid glass rim
        val marginPx = margin + rimWidth * 0.45f
        val flareTLX = marginPx + size * 0.11f
        val flareTLY = marginPx + size * 0.11f
        val flareTLPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                flareTLX,
                flareTLY,
                size * 0.13f,
                intArrayOf(
                    Color.argb(235, 255, 252, 232),
                    Color.argb(125, 255, 243, 176),
                    Color.argb(28, 212, 175, 55),
                    Color.argb(0, 212, 175, 55)
                ),
                floatArrayOf(0f, 0.22f, 0.56f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(flareTLX, flareTLY, size * 0.13f, flareTLPaint)

        val flareBRX = size - marginPx - size * 0.11f
        val flareBRY = size - marginPx - size * 0.11f
        val flareBRPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                flareBRX,
                flareBRY,
                size * 0.105f,
                intArrayOf(
                    Color.argb(200, 255, 248, 210),
                    Color.argb(72, 212, 175, 55),
                    Color.argb(0, 120, 85, 19)
                ),
                floatArrayOf(0f, 0.36f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(flareBRX, flareBRY, size * 0.105f, flareBRPaint)

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Disk cache write is best-effort
        }
        return BitmapDrawable(context.resources, out)
    }

    private fun sampleGoldRampRgb(tRaw: Float): IntArray {
        val t = tRaw.coerceIn(0f, 1f)
        val stopsT = floatArrayOf(0.00f, 0.14f, 0.30f, 0.45f, 0.62f, 0.77f, 0.90f, 1.00f)
        val stopsR = intArrayOf(6, 36, 92, 120, 186, 212, 248, 255)
        val stopsG = intArrayOf(7, 24, 62, 85, 144, 175, 226, 246)
        val stopsB = intArrayOf(10, 7, 13, 19, 34, 55, 142, 204)
        for (i in 0 until stopsT.size - 1) {
            val t0 = stopsT[i]
            val t1 = stopsT[i + 1]
            if (t <= t1) {
                val u = ((t - t0) / max(1e-5f, t1 - t0)).coerceIn(0f, 1f)
                val s = u * u * (3f - 2f * u)
                return intArrayOf(
                    (stopsR[i] + (stopsR[i + 1] - stopsR[i]) * s).toInt(),
                    (stopsG[i] + (stopsG[i + 1] - stopsG[i]) * s).toInt(),
                    (stopsB[i] + (stopsB[i + 1] - stopsB[i]) * s).toInt()
                )
            }
        }
        return intArrayOf(255, 246, 204)
    }

    /**
     * Converts any unmapped native or third-party app icon into the TRON Neon aesthetic:
     * deep obsidian-teal 3D beveled tile, electric cyan neon double rim, glossy top glass specular,
     * warm amber micro-accent bar, and luminous cyan/amber sculpted foreground symbol.
     */
    private fun renderUnifiedTronNeonIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 192
        val cacheKey = "tron_neon_auto_v1:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly if disk entry was corrupted
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val margin = size * 0.08f
        val rect = RectF(margin, margin - 2f, size - margin, size - margin - 2f)
        val radius = size * 0.22f
        val squirclePath = Path().apply {
            addRoundRect(rect, radius, radius, Path.Direction.CW)
        }

        // 1. Subtle 3D stacked back-slab edge matching TRON dimensional tiles
        val backRect = RectF(rect.left + 3f, rect.top + 5.5f, rect.right + 3f, rect.bottom + 5.5f)
        val backFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(4, 34, 46)
        }
        canvas.drawRoundRect(backRect, radius, radius, backFillPaint)
        val backStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.6f
            color = Color.argb(145, 14, 165, 233)
        }
        canvas.drawRoundRect(backRect, radius, radius, backStrokePaint)

        // 2. Electric cyan outer neon aura
        val cyanAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            color = Color.argb(150, 34, 211, 238)
            maskFilter = BlurMaskFilter(7.5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawPath(squirclePath, cyanAuraPaint)

        // 3. Deep obsidian-teal interior gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                intArrayOf(
                    Color.rgb(11, 46, 60),
                    Color.rgb(4, 18, 26),
                    Color.rgb(2, 9, 14)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(squirclePath, bgPaint)

        // 4. Extract & render foreground app symbol in glowing TRON Neon style
        val prepared = prepareForegroundSymbol(fallback, 128)
        if (prepared.isIsolatedSilhouette) {
            drawSculptedTronNeonSymbol(canvas, prepared.bitmap, size)
        } else {
            drawTronFramedArtwork(canvas, prepared.bitmap, size)
        }
        if (!prepared.bitmap.isRecycled) {
            prepared.bitmap.recycle()
        }

        // 5. Glossy cyan glass top specular reflection inside tile
        canvas.save()
        canvas.clipPath(squirclePath)
        val domePath = Path().apply {
            addOval(
                RectF(
                    rect.left - size * 0.14f,
                    rect.top - size * 0.34f,
                    rect.right + size * 0.14f,
                    rect.top + rect.height() * 0.46f
                ),
                Path.Direction.CW
            )
        }
        val domePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                rect.top,
                0f,
                rect.top + rect.height() * 0.44f,
                Color.argb(72, 103, 232, 249),
                Color.argb(0, 34, 211, 238),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(domePath, domePaint)

        // Signature warm amber status micro-pill at top-right corner of tile
        val pillW = size * 0.145f
        val pillH = size * 0.048f
        val pillRect = RectF(
            rect.right - size * 0.11f - pillW,
            rect.top + size * 0.095f,
            rect.right - size * 0.11f,
            rect.top + size * 0.095f + pillH
        )
        val amberGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(145, 245, 158, 11)
            maskFilter = BlurMaskFilter(4f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, amberGlowPaint)
        val amberPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                pillRect.left,
                pillRect.top,
                pillRect.right,
                pillRect.bottom,
                Color.parseColor("#FDE68A"),
                Color.parseColor("#F59E0B"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, amberPillPaint)
        canvas.restore()

        // 6. Electric cyan outer neon border + crisp ice-cyan inner bevel
        val outerNeonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5.4f
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                intArrayOf(
                    Color.parseColor("#A5F3FC"),
                    Color.parseColor("#22D3EE"),
                    Color.parseColor("#06B6D4"),
                    Color.parseColor("#67E8F9")
                ),
                floatArrayOf(0f, 0.35f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(squirclePath, outerNeonPaint)

        val innerRect = RectF(
            rect.left + 4f,
            rect.top + 4f,
            rect.right - 4f,
            rect.bottom - 4f
        )
        val innerRadius = max(4f, radius - 4f)
        val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            color = Color.argb(200, 224, 249, 255)
        }
        canvas.drawRoundRect(innerRect, innerRadius, innerRadius, innerRimPaint)

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Disk cache write is best-effort
        }
        return BitmapDrawable(context.resources, out)
    }

    private fun drawSculptedTronNeonSymbol(
        canvas: Canvas,
        symbolBmp: Bitmap,
        canvasSize: Int
    ) {
        val drawSize = (canvasSize * 0.56f).toInt()
        val offset = (canvasSize - drawSize) / 2f
        val destRect = RectF(offset, offset + 2f, offset + drawSize, offset + drawSize + 2f)

        val alphaMask = symbolBmp.extractAlpha()

        // Drop shadow for floating 3D separation
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(220, 0, 0, 0)
            maskFilter = BlurMaskFilter(6f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 3f, destRect.top + 5f, destRect.right + 3f, destRect.bottom + 5f),
            shadowPaint
        )

        // Electric cyan neon halo behind symbol
        val cyanGlow = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(185, 34, 211, 238)
            maskFilter = BlurMaskFilter(6.5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(alphaMask, null, destRect, cyanGlow)

        // Subtle warm amber back-rim bounce on bottom-right edge
        val amberBounce = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(115, 245, 158, 11)
            maskFilter = BlurMaskFilter(3.5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 2f, destRect.top + 2f, destRect.right + 2f, destRect.bottom + 2f),
            amberBounce
        )

        // Sculpted ice-cyan to electric-cyan glowing symbol preserving internal luminance details
        val sculpted = Bitmap.createBitmap(drawSize, drawSize, Bitmap.Config.ARGB_8888)
        val sCanvas = Canvas(sculpted)
        val lumaMatrix = ColorMatrix(
            floatArrayOf(
                0.15f, 0.30f, 0.08f, 0f, 95f,
                0.28f, 0.56f, 0.14f, 0f, 115f,
                0.32f, 0.62f, 0.18f, 0f, 125f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(lumaMatrix)
        }
        sCanvas.drawBitmap(symbolBmp, null, RectF(0f, 0f, drawSize.toFloat(), drawSize.toFloat()), basePaint)

        val neonFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            shader = LinearGradient(
                0f,
                0f,
                drawSize.toFloat(),
                drawSize.toFloat(),
                intArrayOf(
                    Color.argb(190, 236, 254, 255),
                    Color.argb(165, 103, 232, 249),
                    Color.argb(155, 34, 211, 238),
                    Color.argb(165, 6, 182, 212)
                ),
                floatArrayOf(0f, 0.32f, 0.70f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        sCanvas.drawRect(0f, 0f, drawSize.toFloat(), drawSize.toFloat(), neonFillPaint)

        canvas.drawBitmap(sculpted, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        sculpted.recycle()
        alphaMask.recycle()
    }

    private fun drawTronFramedArtwork(
        canvas: Canvas,
        artworkBmp: Bitmap,
        canvasSize: Int
    ) {
        val inset = canvasSize * 0.18f
        val innerRect = RectF(inset, inset + 1f, canvasSize - inset, canvasSize - inset + 1f)
        val innerRadius = canvasSize * 0.16f
        val clipPath = Path().apply {
            addRoundRect(innerRect, innerRadius, innerRadius, Path.Direction.CW)
        }

        canvas.save()
        canvas.clipPath(clipPath)
        val tronSatMatrix = ColorMatrix().apply { setSaturation(0.72f) }
        val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(tronSatMatrix)
        }
        canvas.drawBitmap(artworkBmp, null, innerRect, artPaint)

        val rimTint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                innerRect.left,
                innerRect.top,
                innerRect.right,
                innerRect.bottom,
                Color.argb(46, 34, 211, 238),
                Color.argb(32, 245, 158, 11),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(innerRect, rimTint)
        canvas.restore()

        val wellBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(145, 34, 211, 238)
        }
        canvas.drawRoundRect(innerRect, innerRadius, innerRadius, wellBorderPaint)
    }

    /**
     * Converts any unmapped native or future third-party app icon into the Cyberpunk Holo aesthetic:
     * 3D translucent holographic glass cube housing, subtle internal micro-circuit lines,
     * electric cyan + neon magenta edge aura, and glowing cyan/magenta symbol.
     */
    private fun renderUnifiedCyberpunkHoloIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 192
        val cacheKey = "cyberpunk_holo_auto_v1:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly if disk entry was corrupted
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val margin = size * 0.085f
        val rect = RectF(margin - 2f, margin, size - margin - 2f, size - margin)
        val radius = size * 0.21f
        val cubePath = Path().apply {
            addRoundRect(rect, radius, radius, Path.Direction.CW)
        }

        // 1. 3D glass cube back-depth edge on right/bottom
        val depthRect = RectF(rect.left + 5f, rect.top + 3.5f, rect.right + 5f, rect.bottom + 3.5f)
        val depthFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                depthRect.left,
                depthRect.top,
                depthRect.right,
                depthRect.bottom,
                Color.argb(120, 14, 116, 144),
                Color.argb(120, 131, 24, 67),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(depthRect, radius, radius, depthFillPaint)
        val depthStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            color = Color.argb(165, 34, 211, 238)
        }
        canvas.drawRoundRect(depthRect, radius, radius, depthStrokePaint)

        // 2. Dual cyan + neon pink outer holographic aura
        val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                Color.argb(145, 236, 72, 153),
                Color.argb(155, 34, 211, 238),
                Shader.TileMode.CLAMP
            )
            maskFilter = BlurMaskFilter(7f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawPath(cubePath, auraPaint)

        // 3. Translucent dark holographic glass cube interior
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                intArrayOf(
                    Color.rgb(13, 35, 58),
                    Color.rgb(7, 15, 34),
                    Color.rgb(26, 14, 44)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(cubePath, bgPaint)

        // 4. Subtle internal micro-circuit traces + corner holo nodes
        canvas.save()
        canvas.clipPath(cubePath)
        val circuitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
            color = Color.argb(72, 34, 211, 238)
        }
        val innerInset = size * 0.16f
        val innerBox = RectF(
            rect.left + innerInset,
            rect.top + innerInset,
            rect.right - innerInset,
            rect.bottom - innerInset
        )
        canvas.drawRoundRect(innerBox, radius * 0.65f, radius * 0.65f, circuitPaint)
        canvas.drawLine(rect.left + size * 0.12f, rect.centerY(), innerBox.left, rect.centerY(), circuitPaint)
        canvas.drawLine(innerBox.right, rect.centerY(), rect.right - size * 0.12f, rect.centerY(), circuitPaint)
        canvas.drawLine(rect.centerX(), rect.top + size * 0.12f, rect.centerX(), innerBox.top, circuitPaint)
        canvas.drawLine(rect.centerX(), innerBox.bottom, rect.centerX(), rect.bottom - size * 0.12f, circuitPaint)

        val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(145, 244, 114, 182)
        }
        val nodeOffset = size * 0.13f
        val nodeR = 2.6f
        canvas.drawCircle(rect.left + nodeOffset, rect.top + nodeOffset, nodeR, nodePaint)
        canvas.drawCircle(rect.right - nodeOffset, rect.top + nodeOffset, nodeR, nodePaint)
        canvas.drawCircle(rect.left + nodeOffset, rect.bottom - nodeOffset, nodeR, nodePaint)
        canvas.drawCircle(rect.right - nodeOffset, rect.bottom - nodeOffset, nodeR, nodePaint)
        canvas.restore()

        // 5. Render foreground symbol or framed third-party artwork inside glass cube
        val prepared = prepareForegroundSymbol(fallback, 128)
        if (prepared.isIsolatedSilhouette) {
            drawSculptedCyberpunkNeonSymbol(canvas, prepared.bitmap, size)
        } else {
            drawCyberpunkFramedArtwork(canvas, prepared.bitmap, size)
        }
        if (!prepared.bitmap.isRecycled) {
            prepared.bitmap.recycle()
        }

        // 6. Specular holographic glass sheen across top-left face
        canvas.save()
        canvas.clipPath(cubePath)
        val sheenPath = Path().apply {
            addOval(
                RectF(
                    rect.left - size * 0.16f,
                    rect.top - size * 0.34f,
                    rect.right + size * 0.10f,
                    rect.top + rect.height() * 0.48f
                ),
                Path.Direction.CW
            )
        }
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.top + rect.height() * 0.45f,
                Color.argb(64, 165, 243, 252),
                Color.argb(0, 236, 72, 153),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(sheenPath, sheenPaint)
        canvas.restore()

        // 7. Outer cyan-magenta neon cube border + crisp inner glass edge
        val outerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4.6f
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                intArrayOf(
                    Color.parseColor("#F472B6"),
                    Color.parseColor("#22D3EE"),
                    Color.parseColor("#A855F7"),
                    Color.parseColor("#67E8F9")
                ),
                floatArrayOf(0f, 0.35f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(cubePath, outerBorderPaint)

        val innerGlassRect = RectF(rect.left + 4f, rect.top + 4f, rect.right - 4f, rect.bottom - 4f)
        val innerGlassRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            color = Color.argb(185, 224, 242, 254)
        }
        canvas.drawRoundRect(innerGlassRect, max(4f, radius - 4f), max(4f, radius - 4f), innerGlassRim)

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Disk cache write is best-effort
        }
        return BitmapDrawable(context.resources, out)
    }

    private fun drawSculptedCyberpunkNeonSymbol(
        canvas: Canvas,
        symbolBmp: Bitmap,
        canvasSize: Int
    ) {
        val drawSize = (canvasSize * 0.54f).toInt()
        val offset = (canvasSize - drawSize) / 2f
        val destRect = RectF(offset - 1f, offset, offset + drawSize - 1f, offset + drawSize)

        val alphaMask = symbolBmp.extractAlpha()

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(215, 0, 0, 0)
            maskFilter = BlurMaskFilter(5.5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 3f, destRect.top + 4f, destRect.right + 3f, destRect.bottom + 4f),
            shadowPaint
        )

        val pinkGlow = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(190, 236, 72, 153)
            maskFilter = BlurMaskFilter(7f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(alphaMask, null, destRect, pinkGlow)

        val cyanEcho = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(135, 34, 211, 238)
            maskFilter = BlurMaskFilter(4f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left - 1.5f, destRect.top - 1.5f, destRect.right - 1.5f, destRect.bottom - 1.5f),
            cyanEcho
        )

        val sculpted = Bitmap.createBitmap(drawSize, drawSize, Bitmap.Config.ARGB_8888)
        val sCanvas = Canvas(sculpted)
        val lumaMatrix = ColorMatrix(
            floatArrayOf(
                0.28f, 0.50f, 0.16f, 0f, 115f,
                0.14f, 0.28f, 0.10f, 0f, 88f,
                0.26f, 0.48f, 0.18f, 0f, 125f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(lumaMatrix)
        }
        sCanvas.drawBitmap(symbolBmp, null, RectF(0f, 0f, drawSize.toFloat(), drawSize.toFloat()), basePaint)

        val neonTubePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            shader = LinearGradient(
                0f,
                0f,
                drawSize.toFloat(),
                drawSize.toFloat(),
                intArrayOf(
                    Color.argb(195, 253, 242, 248),
                    Color.argb(175, 244, 114, 182),
                    Color.argb(165, 168, 85, 247),
                    Color.argb(170, 34, 211, 238)
                ),
                floatArrayOf(0f, 0.35f, 0.70f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        sCanvas.drawRect(0f, 0f, drawSize.toFloat(), drawSize.toFloat(), neonTubePaint)

        canvas.drawBitmap(sculpted, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        sculpted.recycle()
        alphaMask.recycle()
    }

    private fun drawCyberpunkFramedArtwork(
        canvas: Canvas,
        artworkBmp: Bitmap,
        canvasSize: Int
    ) {
        val inset = canvasSize * 0.19f
        val innerRect = RectF(inset - 1f, inset, canvasSize - inset - 1f, canvasSize - inset)
        val innerRadius = canvasSize * 0.15f
        val clipPath = Path().apply {
            addRoundRect(innerRect, innerRadius, innerRadius, Path.Direction.CW)
        }

        canvas.save()
        canvas.clipPath(clipPath)
        val holoSatMatrix = ColorMatrix().apply { setSaturation(0.82f) }
        val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(holoSatMatrix)
        }
        canvas.drawBitmap(artworkBmp, null, innerRect, artPaint)

        val rimTint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                innerRect.left,
                innerRect.top,
                innerRect.right,
                innerRect.bottom,
                Color.argb(42, 236, 72, 153),
                Color.argb(42, 34, 211, 238),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(innerRect, rimTint)
        canvas.restore()

        val wellBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            shader = LinearGradient(
                innerRect.left,
                innerRect.top,
                innerRect.right,
                innerRect.bottom,
                Color.argb(160, 244, 114, 182),
                Color.argb(160, 34, 211, 238),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(innerRect, innerRadius, innerRadius, wellBorderPaint)
    }

    private fun buildChamferedOctagonPath(rect: RectF, chamfer: Float): Path {
        return Path().apply {
            moveTo(rect.left + chamfer, rect.top)
            lineTo(rect.right - chamfer, rect.top)
            lineTo(rect.right, rect.top + chamfer)
            lineTo(rect.right, rect.bottom - chamfer)
            lineTo(rect.right - chamfer, rect.bottom)
            lineTo(rect.left + chamfer, rect.bottom)
            lineTo(rect.left, rect.bottom - chamfer)
            lineTo(rect.left, rect.top + chamfer)
            close()
        }
    }

    /**
     * Converts any unmapped native or future third-party app icon into the refined OBSIDIAN CORE
     * aesthetic: deep pitch-black faceted volcanic obsidian stone, glowing incandescent amber core
     * depth, fine glowing volcanic energy fissures escaping from inside, and warm edge reflections.
     */
    private fun renderUnifiedObsidianCoreIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 192
        val cacheKey = "obsidian_core_auto_v2:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly if disk entry was corrupted
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val margin = size * 0.08f
        val outerRect = RectF(margin, margin - 1.5f, size - margin, size - margin - 1.5f)
        val chamfer = size * 0.19f
        val stonePath = buildChamferedOctagonPath(outerRect, chamfer)

        // 1. Heavy volcanic slab shadow + 3D stone depth base
        val backRect = RectF(outerRect.left + 2.5f, outerRect.top + 5f, outerRect.right + 2.5f, outerRect.bottom + 5f)
        val backPath = buildChamferedOctagonPath(backRect, chamfer)
        val backShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(195, 0, 0, 0)
            maskFilter = BlurMaskFilter(5.5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawPath(backPath, backShadowPaint)
        val backSlabPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(7, 8, 11)
        }
        canvas.drawPath(backPath, backSlabPaint)

        // 2. Faceted dark graphite-obsidian chamfer bevel exterior catching warm ember edge bounce
        val bevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                outerRect.left,
                outerRect.top,
                outerRect.right,
                outerRect.bottom,
                intArrayOf(
                    Color.rgb(44, 39, 36),
                    Color.rgb(17, 19, 24),
                    Color.rgb(5, 6, 8)
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(stonePath, bevelPaint)

        // 3. Recessed deep pitch-black volcanic obsidian core face inside faceted bevels
        val faceInset = size * 0.06f
        val faceRect = RectF(
            outerRect.left + faceInset,
            outerRect.top + faceInset,
            outerRect.right - faceInset,
            outerRect.bottom - faceInset
        )
        val faceChamfer = max(8f, chamfer - faceInset * 0.72f)
        val facePath = buildChamferedOctagonPath(faceRect, faceChamfer)
        val obsidianFacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                faceRect.left,
                faceRect.top,
                faceRect.right,
                faceRect.bottom,
                intArrayOf(
                    Color.rgb(16, 18, 22),
                    Color.rgb(7, 8, 11),
                    Color.rgb(3, 4, 5)
                ),
                floatArrayOf(0f, 0.46f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(facePath, obsidianFacePaint)

        // Subsurface volcanic amber internal core aura pulsing behind the symbol
        canvas.save()
        canvas.clipPath(facePath)
        val internalCoreGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                faceRect.centerX(),
                faceRect.centerY() + size * 0.02f,
                faceRect.width() * 0.56f,
                intArrayOf(
                    Color.argb(95, 255, 158, 27),
                    Color.argb(46, 234, 88, 12),
                    Color.argb(0, 124, 45, 18)
                ),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(faceRect, internalCoreGlow)

        // Fine jagged volcanic hairline energy fissures seeded deterministically per app
        val seed = (cacheIdentity.hashCode() and 0x7FFFFFFF)
        val fissurePath = Path().apply {
            val topX = faceRect.left + faceRect.width() * (0.24f + ((seed % 5) * 0.07f))
            moveTo(topX, faceRect.top)
            lineTo(topX + size * 0.045f, faceRect.top + size * 0.09f)
            lineTo(topX + size * 0.015f, faceRect.top + size * 0.16f)

            val rightY = faceRect.top + faceRect.height() * (0.30f + (((seed / 7) % 4) * 0.08f))
            moveTo(faceRect.right, rightY)
            lineTo(faceRect.right - size * 0.09f, rightY + size * 0.035f)
            lineTo(faceRect.right - size * 0.15f, rightY + size * 0.01f)

            val botX = faceRect.left + faceRect.width() * (0.28f + (((seed / 13) % 4) * 0.08f))
            moveTo(botX, faceRect.bottom)
            lineTo(botX - size * 0.035f, faceRect.bottom - size * 0.095f)
            lineTo(botX + size * 0.025f, faceRect.bottom - size * 0.155f)
        }
        val fissureGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 4.2f
            color = Color.argb(170, 234, 88, 12)
            maskFilter = BlurMaskFilter(4f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawPath(fissurePath, fissureGlowPaint)
        val fissureCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 1.55f
            color = Color.parseColor("#FFCC66")
        }
        canvas.drawPath(fissurePath, fissureCorePaint)

        // Subtle warm volcanic reflection sweep across polished obsidian facets
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                faceRect.left,
                faceRect.top,
                faceRect.centerX() + size * 0.12f,
                faceRect.centerY() + size * 0.12f,
                intArrayOf(
                    Color.argb(38, 255, 214, 153),
                    Color.argb(12, 245, 158, 11),
                    Color.argb(0, 0, 0, 0)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(faceRect, sheenPaint)
        canvas.restore()

        // 4. Warm incandescent amber inner seam glow along beveled perimeter
        val seamAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.8f
            color = Color.argb(115, 249, 115, 22)
            maskFilter = BlurMaskFilter(3.5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawPath(facePath, seamAuraPaint)

        val amberBevelRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            shader = LinearGradient(
                faceRect.left,
                faceRect.top,
                faceRect.right,
                faceRect.bottom,
                intArrayOf(
                    Color.parseColor("#FFB020"),
                    Color.parseColor("#C2410C"),
                    Color.parseColor("#57240A"),
                    Color.parseColor("#FF9E1B")
                ),
                floatArrayOf(0f, 0.34f, 0.70f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(facePath, amberBevelRimPaint)

        // 5. Render foreground symbol glowing with incandescent volcanic amber energy
        val prepared = prepareForegroundSymbol(fallback, 128)
        if (prepared.isIsolatedSilhouette) {
            drawSculptedObsidianBronzeSymbol(canvas, prepared.bitmap, size)
        } else {
            drawObsidianFramedArtwork(canvas, prepared.bitmap, size)
        }
        if (!prepared.bitmap.isRecycled) {
            prepared.bitmap.recycle()
        }

        // 6. Active incandescent volcanic core node set into lower-right facet
        val coreCx = faceRect.right - size * 0.115f
        val coreCy = faceRect.bottom - size * 0.115f
        val coreBezelR = size * 0.048f
        val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 16, 12)
        }
        canvas.drawCircle(coreCx, coreCy, coreBezelR, bezelPaint)

        val coreGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                coreCx,
                coreCy,
                coreBezelR * 2.15f,
                intArrayOf(
                    Color.argb(215, 255, 176, 32),
                    Color.argb(115, 249, 115, 22),
                    Color.argb(0, 234, 88, 12)
                ),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(coreCx, coreCy, coreBezelR * 2.15f, coreGlowPaint)

        val coreJewelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                coreCx - coreBezelR * 0.16f,
                coreCy - coreBezelR * 0.16f,
                coreBezelR * 0.72f,
                intArrayOf(
                    Color.parseColor("#FFF4C2"),
                    Color.parseColor("#FFB020"),
                    Color.parseColor("#EA580C")
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(coreCx, coreCy, coreBezelR * 0.68f, coreJewelPaint)

        // Warm amber-lit catchlight along chamfered outer stone edge
        val edgeHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            shader = LinearGradient(
                outerRect.left,
                outerRect.top,
                outerRect.right,
                outerRect.bottom,
                intArrayOf(
                    Color.argb(155, 255, 198, 112),
                    Color.argb(45, 234, 88, 12),
                    Color.argb(90, 255, 176, 32)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(stonePath, edgeHighlightPaint)

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Disk cache write is best-effort
        }
        return BitmapDrawable(context.resources, out)
    }

    private fun drawSculptedObsidianBronzeSymbol(
        canvas: Canvas,
        symbolBmp: Bitmap,
        canvasSize: Int
    ) {
        val drawSize = (canvasSize * 0.54f).toInt()
        val offset = (canvasSize - drawSize) / 2f
        val destRect = RectF(offset, offset - 1f, offset + drawSize, offset + drawSize - 1f)

        val alphaMask = symbolBmp.extractAlpha()

        // Deep carved obsidian cavity shadow behind incandescent symbol
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(240, 0, 0, 0)
            maskFilter = BlurMaskFilter(5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 2.5f, destRect.top + 4.5f, destRect.right + 2.5f, destRect.bottom + 4.5f),
            shadowPaint
        )

        // Intense volcanic amber core bloom escaping from beneath symbol edges
        val amberAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(195, 255, 128, 16)
            maskFilter = BlurMaskFilter(6.5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(alphaMask, null, destRect, amberAuraPaint)

        // Sculpted incandescent amber energy core preserving internal glyph shading
        val sculpted = Bitmap.createBitmap(drawSize, drawSize, Bitmap.Config.ARGB_8888)
        val sCanvas = Canvas(sculpted)
        val lumaMatrix = ColorMatrix(
            floatArrayOf(
                0.30f, 0.56f, 0.14f, 0f, 130f,
                0.20f, 0.36f, 0.10f, 0f, 70f,
                0.08f, 0.14f, 0.04f, 0f, 12f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(lumaMatrix)
        }
        sCanvas.drawBitmap(symbolBmp, null, RectF(0f, 0f, drawSize.toFloat(), drawSize.toFloat()), basePaint)

        val incandescentFinishPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            shader = LinearGradient(
                0f,
                0f,
                drawSize.toFloat(),
                drawSize.toFloat(),
                intArrayOf(
                    Color.argb(210, 255, 232, 163),
                    Color.argb(195, 255, 176, 32),
                    Color.argb(190, 234, 88, 12),
                    Color.argb(205, 255, 198, 75)
                ),
                floatArrayOf(0f, 0.35f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        sCanvas.drawRect(0f, 0f, drawSize.toFloat(), drawSize.toFloat(), incandescentFinishPaint)

        // Crisp hot-amber upper rim catchlight
        val bevelHighlight = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(145, 255, 224, 150)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left - 0.8f, destRect.top - 0.8f, destRect.right - 0.8f, destRect.bottom - 0.8f),
            bevelHighlight
        )
        canvas.drawBitmap(sculpted, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        sculpted.recycle()
        alphaMask.recycle()
    }

    private fun drawObsidianFramedArtwork(
        canvas: Canvas,
        artworkBmp: Bitmap,
        canvasSize: Int
    ) {
        val inset = canvasSize * 0.21f
        val innerRect = RectF(inset, inset - 1f, canvasSize - inset, canvasSize - inset - 1f)
        val innerChamfer = canvasSize * 0.10f
        val clipPath = buildChamferedOctagonPath(innerRect, innerChamfer)

        val wellAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = Color.argb(145, 249, 115, 22)
            maskFilter = BlurMaskFilter(4f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawPath(clipPath, wellAuraPaint)

        canvas.save()
        canvas.clipPath(clipPath)
        val warmContrastMatrix = ColorMatrix().apply { setSaturation(0.84f) }
        val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(warmContrastMatrix)
        }
        canvas.drawBitmap(artworkBmp, null, innerRect, artPaint)
        canvas.restore()

        val wellBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            shader = LinearGradient(
                innerRect.left,
                innerRect.top,
                innerRect.right,
                innerRect.bottom,
                Color.parseColor("#FFB020"),
                Color.parseColor("#EA580C"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(clipPath, wellBorderPaint)
    }

    /**
     * Converts any unmapped native or third-party app icon into the Plasma Chrome aesthetic:
     * extracts only the foreground silhouette (never keeping heavy square backgrounds),
     * sculpts it into high-contrast dark brushed gunmetal/chrome (safe for white, yellow, or dark icons),
     * and wraps plasma lightning, cyan star flare, and vertical floor reflection directly around the silhouette.
     */
    private fun renderUnifiedPlasmaChromeIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 192
        val cacheKey = "plasma_chrome_auto_v3:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly if disk entry was corrupted
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // 1. Extract clean foreground silhouette (~70% symbol proportion so surrounding flames stay unclipped)
        val silhouette = extractPlasmaChromeSilhouette(fallback, 128)
        val drawSize = (size * 0.69f).toInt()
        val destLeft = (size - drawSize) / 2f
        val destTop = size * 0.085f
        val destRect = RectF(destLeft, destTop, destLeft + drawSize, destTop + drawSize)

        val scaledSilhouette = Bitmap.createScaledBitmap(silhouette, drawSize, drawSize, true)
        if (silhouette !== scaledSilhouette && !silhouette.isRecycled) {
            silhouette.recycle()
        }
        val alphaMask = scaledSilhouette.extractAlpha()
        val field = buildSilhouetteHeightField(scaledSilhouette)
        val cx = destRect.centerX()
        val cy = destRect.centerY()

        // 2. Multi-layered volumetric electric-blue plasma aura around entire perimeter
        val silhouetteGlowOuter = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(195, 0, 92, 255)
            maskFilter = BlurMaskFilter(15f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(alphaMask, null, destRect, silhouetteGlowOuter)

        val silhouetteGlowMid = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(215, 0, 152, 255)
            maskFilter = BlurMaskFilter(7.5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(alphaMask, null, destRect, silhouetteGlowMid)

        val silhouetteGlowTight = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(235, 56, 189, 248)
            maskFilter = BlurMaskFilter(3.5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(alphaMask, null, destRect, silhouetteGlowTight)

        // 3. Fractal plasma flame plumes, branching electric lightning wisps & cyan sparks around perimeter
        val seed = (cacheIdentity.hashCode() and 0x7FFFFFFF)
        val rng = java.util.Random(seed.toLong() + 4099L)
        val flameGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val arcPath = Path()
        val forkPath = Path()
        val maxPlasmaY = size * 0.80f

        if (field.perimeterPoints.isNotEmpty()) {
            val desiredSectors = 18
            val sectorPts = arrayOfNulls<Pair<Int, Int>>(desiredSectors)
            for (pt in field.perimeterPoints) {
                val dx = (destLeft + pt.first) - cx
                val dy = (destTop + pt.second) - cy
                var angle = atan2(dy.toDouble(), dx.toDouble()).toFloat()
                if (angle < 0f) angle += (Math.PI.toFloat() * 2f)
                val sec = ((angle / (Math.PI.toFloat() * 2f)) * desiredSectors).toInt()
                    .coerceIn(0, desiredSectors - 1)
                if (sectorPts[sec] == null || rng.nextFloat() < 0.25f) {
                    sectorPts[sec] = pt
                }
            }

            // Swirling fractal plasma flame tongues radiating cleanly outward around the silhouette
            for (sec in 0 until desiredSectors) {
                val pt = sectorPts[sec] ?: continue
                val startX = destLeft + pt.first
                val startY = destTop + pt.second
                val outAngle = atan2((startY - cy).toDouble(), (startX - cx).toDouble()).toFloat()
                val curl = (rng.nextFloat() - 0.5f) * 0.55f
                val plumeSteps = 4
                for (pStep in 1..plumeSteps) {
                    val t = pStep / plumeSteps.toFloat()
                    val distOut = size * (0.018f + t * (0.078f + rng.nextFloat() * 0.032f))
                    val px = (startX + cos(outAngle + curl * t) * distOut).coerceIn(size * 0.05f, size * 0.95f)
                    val py = (startY + sin(outAngle + curl * t) * distOut).coerceIn(size * 0.05f, maxPlasmaY)
                    val plumeRad = size * (0.048f * (1f - t * 0.58f))
                    val coreA = ((1f - t * 0.72f) * 165f).toInt().coerceIn(24, 175)
                    flameGlowPaint.shader = RadialGradient(
                        px,
                        py,
                        plumeRad.coerceAtLeast(2f),
                        intArrayOf(
                            Color.argb(coreA, 56, 200, 255),
                            Color.argb((coreA * 0.75f).toInt(), 0, 118, 255),
                            Color.argb(0, 0, 48, 180)
                        ),
                        floatArrayOf(0f, 0.45f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(px, py, plumeRad, flameGlowPaint)
                }

                // Crisp jagged plasma lightning tendril + mid-branch fork
                val arcLen = size * (0.075f + rng.nextFloat() * 0.060f)
                arcPath.moveTo(startX, startY)
                var curX = startX
                var curY = startY
                var curAngle = outAngle
                val steps = 4
                for (s in 1..steps) {
                    curAngle += (rng.nextFloat() - 0.5f) * 0.95f
                    val stepDist = arcLen / steps.toFloat()
                    curX = (curX + cos(curAngle) * stepDist).coerceIn(size * 0.04f, size * 0.96f)
                    curY = (curY + sin(curAngle) * stepDist).coerceIn(size * 0.04f, maxPlasmaY)
                    arcPath.lineTo(curX, curY)
                    if (s == 2 && rng.nextFloat() < 0.60f) {
                        val bAngle = curAngle + if (rng.nextBoolean()) 0.72f else -0.72f
                        val bx = (curX + cos(bAngle) * stepDist * 1.15f).coerceIn(size * 0.04f, size * 0.96f)
                        val by = (curY + sin(bAngle) * stepDist * 1.15f).coerceIn(size * 0.04f, maxPlasmaY)
                        forkPath.moveTo(curX, curY)
                        forkPath.lineTo(bx, by)
                    }
                }
            }

            // Luminous cyan pinpoint sparks scattered in perimeter plasma
            val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            for (i in 0 until 16) {
                val pt = field.perimeterPoints[rng.nextInt(field.perimeterPoints.size)]
                val sx0 = destLeft + pt.first
                val sy0 = destTop + pt.second
                val ang = atan2((sy0 - cy).toDouble(), (sx0 - cx).toDouble()).toFloat() + (rng.nextFloat() - 0.5f) * 0.55f
                val dOut = size * (0.025f + rng.nextFloat() * 0.085f)
                val sx = (sx0 + cos(ang) * dOut).coerceIn(size * 0.05f, size * 0.95f)
                val sy = (sy0 + sin(ang) * dOut).coerceIn(size * 0.05f, maxPlasmaY)
                val sr = size * (0.011f + rng.nextFloat() * 0.010f)
                sparkPaint.shader = RadialGradient(
                    sx,
                    sy,
                    sr * 2.2f,
                    intArrayOf(
                        Color.argb(245, 224, 250, 255),
                        Color.argb(160, 0, 178, 255),
                        Color.argb(0, 0, 102, 255)
                    ),
                    floatArrayOf(0f, 0.40f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(sx, sy, sr * 2.2f, sparkPaint)
            }
        }

        val arcOuterGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 3.8f
            color = Color.argb(195, 0, 122, 255)
            maskFilter = BlurMaskFilter(4.2f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawPath(arcPath, arcOuterGlow)
        canvas.drawPath(forkPath, arcOuterGlow)

        val arcCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 1.25f
            color = Color.argb(240, 200, 248, 255)
        }
        canvas.drawPath(arcPath, arcCorePaint)
        canvas.drawPath(forkPath, arcCorePaint)

        // 4. Silhouette-mirrored vertical electric-blue floor reflection directly beneath bottom edge
        drawSilhouetteFloorReflection(
            canvas = canvas,
            size = size,
            alphaMask = alphaMask,
            destRect = destRect,
            field = field,
            mirrorTintColor = Color.argb(215, 0, 140, 255),
            streakTopColor = Color.argb(210, 136, 224, 255),
            streakMidColor = Color.argb(165, 0, 118, 255),
            streakBottomColor = Color.argb(0, 0, 32, 128),
            lineEdgeColor = Color.argb(0, 0, 140, 255),
            lineMidColor = Color.argb(200, 56, 189, 248),
            lineCoreColor = Color.argb(235, 200, 248, 255),
            mirrorAlphaScale = 1f,
            drawStreaks = true
        )

        // 5. Sculpt 3D normal-mapped radial brushed dark gunmetal chrome silhouette with #0088FF -> #66CCFF neon bevel rim
        drawSculptedPlasmaChromeSymbol(canvas, field, alphaMask, destRect)

        // 6. Signature 4-point cyan-white lens flare glint anchored on the silhouette's top-left edge
        val flareX = (destLeft + field.anchorFlareLocalX).coerceIn(size * 0.14f, size * 0.44f)
        val flareY = (destTop + field.anchorFlareLocalY).coerceIn(size * 0.12f, size * 0.42f)
        val flareBloom = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                flareX,
                flareY,
                size * 0.135f,
                intArrayOf(
                    Color.argb(245, 236, 254, 255),
                    Color.argb(180, 56, 189, 248),
                    Color.argb(75, 0, 102, 255),
                    Color.argb(0, 0, 60, 180)
                ),
                floatArrayOf(0f, 0.25f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(flareX, flareY, size * 0.135f, flareBloom)

        val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                flareX,
                flareY,
                size * 0.13f,
                intArrayOf(
                    Color.argb(255, 255, 255, 255),
                    Color.argb(180, 103, 232, 249),
                    Color.argb(0, 0, 140, 255)
                ),
                floatArrayOf(0f, 0.35f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val rayLong = size * 0.125f
        val rayThick = size * 0.014f
        val flarePath = Path().apply {
            moveTo(flareX - rayLong, flareY)
            lineTo(flareX - rayThick, flareY - rayThick)
            lineTo(flareX, flareY - rayLong)
            lineTo(flareX + rayThick, flareY - rayThick)
            lineTo(flareX + rayLong, flareY)
            lineTo(flareX + rayThick, flareY + rayThick)
            lineTo(flareX, flareY + rayLong)
            lineTo(flareX - rayThick, flareY + rayThick)
            close()
        }
        canvas.drawPath(flarePath, rayPaint)

        alphaMask.recycle()
        if (!scaledSilhouette.isRecycled) {
            scaledSilhouette.recycle()
        }

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Disk cache write is best-effort
        }
        return BitmapDrawable(context.resources, out)
    }

    private data class SilhouetteHeightField(
        val size: Int,
        val srcPx: IntArray,
        val dist: FloatArray,
        val luma: FloatArray,
        val minLuma: Float,
        val maxLuma: Float,
        val isNearlyFlat: Boolean,
        val nx: FloatArray,
        val ny: FloatArray,
        val nz: FloatArray,
        val perimeterPoints: List<Pair<Int, Int>>,
        val minOpaqueX: Int,
        val maxOpaqueX: Int,
        val maxOpaqueY: Int,
        val anchorFlareLocalX: Int,
        val anchorFlareLocalY: Int
    )

    private fun buildSilhouetteHeightField(scaledSilhouette: Bitmap): SilhouetteHeightField {
        val w = scaledSilhouette.width
        val nPixels = w * w
        val srcPx = IntArray(nPixels)
        scaledSilhouette.getPixels(srcPx, 0, w, 0, 0, w, w)

        val luma = FloatArray(nPixels)
        val dist = FloatArray(nPixels)
        var minLuma = 1f
        var maxLuma = 0f
        var opaqueCount = 0
        val perimeterPoints = ArrayList<Pair<Int, Int>>()
        var minOpaqueX = w
        var maxOpaqueX = -1
        var maxOpaqueY = -1
        var bestTopLeftScore = Int.MAX_VALUE
        var anchorFlareLocalX = (w * 0.22f).toInt()
        var anchorFlareLocalY = (w * 0.18f).toInt()
        val maxDist = 18f

        for (y in 0 until w) {
            val row = y * w
            for (x in 0 until w) {
                val idx = row + x
                val px = srcPx[idx]
                val a = (px ushr 24) and 0xFF
                if (a >= 32) {
                    dist[idx] = maxDist
                    val l = (0.299f * Color.red(px) + 0.587f * Color.green(px) + 0.114f * Color.blue(px)) / 255f
                    luma[idx] = l
                    if (l < minLuma) minLuma = l
                    if (l > maxLuma) maxLuma = l
                    opaqueCount++
                }
                if (a >= 48) {
                    if (x < minOpaqueX) minOpaqueX = x
                    if (x > maxOpaqueX) maxOpaqueX = x
                    if (y > maxOpaqueY) maxOpaqueY = y

                    val isEdge = x == 0 || x == w - 1 || y == 0 || y == w - 1 ||
                        ((srcPx[row + x - 1] ushr 24) and 0xFF) < 32 ||
                        ((srcPx[row + x + 1] ushr 24) and 0xFF) < 32 ||
                        ((srcPx[(y - 1) * w + x] ushr 24) and 0xFF) < 32 ||
                        ((srcPx[(y + 1) * w + x] ushr 24) and 0xFF) < 32

                    if (isEdge) {
                        perimeterPoints.add(x to y)
                        if (x <= w * 0.58f && y <= w * 0.58f) {
                            val score = x + y
                            if (score < bestTopLeftScore) {
                                bestTopLeftScore = score
                                anchorFlareLocalX = x
                                anchorFlareLocalY = y
                            }
                        }
                    }
                }
            }
        }
        if (maxOpaqueY < 0) {
            minOpaqueX = (w * 0.18f).toInt()
            maxOpaqueX = (w * 0.82f).toInt()
            maxOpaqueY = (w * 0.84f).toInt()
        }

        val lumaRange = (maxLuma - minLuma).coerceAtLeast(0.01f)
        val isNearlyFlat = opaqueCount == 0 || (maxLuma - minLuma) < 0.18f

        // 2-pass Chamfer Euclidean distance transform
        for (y in 1 until w - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                if (dist[idx] > 0f) {
                    val dUp = dist[idx - w] + 1f
                    val dLeft = dist[idx - 1] + 1f
                    val dDiag = dist[idx - w - 1] + 1.414f
                    dist[idx] = min(dist[idx], min(dUp, min(dLeft, dDiag)))
                }
            }
        }
        for (y in w - 2 downTo 1) {
            val row = y * w
            for (x in w - 2 downTo 1) {
                val idx = row + x
                if (dist[idx] > 0f) {
                    val dDown = dist[idx + w] + 1f
                    val dRight = dist[idx + 1] + 1f
                    val dDiag = dist[idx + w + 1] + 1.414f
                    dist[idx] = min(dist[idx], min(dDown, min(dRight, dDiag)))
                }
            }
        }

        val rawH = FloatArray(nPixels)
        for (i in 0 until nPixels) {
            if (dist[i] > 0f) {
                val normD = (dist[i] / 9.2f).coerceIn(0f, 1f)
                val pillow = sqrt(normD * (2f - normD))
                val normL = if (isNearlyFlat) 0.5f else ((luma[i] - minLuma) / lumaRange).coerceIn(0f, 1f)
                rawH[i] = pillow * 0.80f + normL * 0.24f
            }
        }

        val smoothH = FloatArray(nPixels)
        for (y in 1 until w - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                smoothH[idx] = (
                    rawH[idx - w - 1] + 2f * rawH[idx - w] + rawH[idx - w + 1] +
                        2f * rawH[idx - 1] + 4f * rawH[idx] + 2f * rawH[idx + 1] +
                        rawH[idx + w - 1] + 2f * rawH[idx + w] + rawH[idx + w + 1]
                    ) / 16f
            }
        }

        val nxArr = FloatArray(nPixels)
        val nyArr = FloatArray(nPixels)
        val nzArr = FloatArray(nPixels)
        for (y in 0 until w) {
            val row = y * w
            val yUp = max(0, y - 1) * w
            val yDn = min(w - 1, y + 1) * w
            for (x in 0 until w) {
                val idx = row + x
                val xL = max(0, x - 1)
                val xR = min(w - 1, x + 1)
                val dhdx = (smoothH[row + xR] - smoothH[row + xL]) * 4.2f
                val dhdy = (smoothH[yDn + x] - smoothH[yUp + x]) * 4.2f
                val invLen = 1f / sqrt(dhdx * dhdx + dhdy * dhdy + 1f)
                nxArr[idx] = -dhdx * invLen
                nyArr[idx] = -dhdy * invLen
                nzArr[idx] = invLen
            }
        }

        return SilhouetteHeightField(
            size = w,
            srcPx = srcPx,
            dist = dist,
            luma = luma,
            minLuma = minLuma,
            maxLuma = maxLuma,
            isNearlyFlat = isNearlyFlat,
            nx = nxArr,
            ny = nyArr,
            nz = nzArr,
            perimeterPoints = perimeterPoints,
            minOpaqueX = minOpaqueX,
            maxOpaqueX = maxOpaqueX,
            maxOpaqueY = maxOpaqueY,
            anchorFlareLocalX = anchorFlareLocalX,
            anchorFlareLocalY = anchorFlareLocalY
        )
    }

    private fun drawSilhouetteFloorReflection(
        canvas: Canvas,
        size: Int,
        alphaMask: Bitmap,
        destRect: RectF,
        field: SilhouetteHeightField,
        mirrorTintColor: Int,
        streakTopColor: Int,
        streakMidColor: Int,
        streakBottomColor: Int,
        lineEdgeColor: Int,
        lineMidColor: Int,
        lineCoreColor: Int,
        mirrorAlphaScale: Float = 1f,
        drawStreaks: Boolean = true
    ) {
        val cx = destRect.centerX()
        val destLeft = destRect.left
        val destTop = destRect.top
        val bottomEdgeY = (destTop + field.maxOpaqueY + 2f).coerceAtMost(size * 0.82f)
        val reflLeft = destLeft + field.minOpaqueX
        val reflRight = destLeft + field.maxOpaqueX
        val reflSpanW = max(size * 0.24f, reflRight - reflLeft)
        val reflCenterX = (reflLeft + reflRight) / 2f
        val reflHeight = (size * 0.95f - bottomEdgeY).coerceIn(size * 0.12f, size * 0.22f)

        val mirrorBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val mCanvas = Canvas(mirrorBmp)
        mCanvas.save()
        mCanvas.translate(0f, 2f)
        mCanvas.scale(1f, -0.34f, cx, bottomEdgeY)
        val mirrorPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = mirrorTintColor
            maskFilter = BlurMaskFilter(3.5f, BlurMaskFilter.Blur.NORMAL)
        }
        mCanvas.drawBitmap(alphaMask, null, destRect, mirrorPaint)
        mCanvas.restore()

        val fadeTopAlpha = (225f * mirrorAlphaScale).toInt().coerceIn(0, 255)
        val fadeMidAlpha = (115f * mirrorAlphaScale).toInt().coerceIn(0, 255)
        val fadeMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            shader = LinearGradient(
                0f,
                bottomEdgeY,
                0f,
                bottomEdgeY + reflHeight,
                intArrayOf(
                    Color.argb(fadeTopAlpha, 255, 255, 255),
                    Color.argb(fadeMidAlpha, 255, 255, 255),
                    Color.argb(0, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        mCanvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), fadeMaskPaint)
        canvas.drawBitmap(mirrorBmp, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        mirrorBmp.recycle()

        if (drawStreaks) {
            val streakOffsets = floatArrayOf(-0.28f, 0f, 0.28f)
            for (offsetRatio in streakOffsets) {
                val sx = reflCenterX + reflSpanW * offsetRatio
                val streakRect = RectF(
                    sx - size * 0.036f,
                    bottomEdgeY,
                    sx + size * 0.036f,
                    min(size * 0.96f, bottomEdgeY + reflHeight * 0.95f)
                )
                val streakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        sx,
                        streakRect.top,
                        sx,
                        streakRect.bottom,
                        intArrayOf(streakTopColor, streakMidColor, streakBottomColor),
                        floatArrayOf(0f, 0.45f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    maskFilter = BlurMaskFilter(3f, BlurMaskFilter.Blur.NORMAL)
                }
                canvas.drawOval(streakRect, streakPaint)
            }
        }

        val floorGlowLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                reflCenterX - reflSpanW * 0.48f,
                bottomEdgeY,
                reflCenterX + reflSpanW * 0.48f,
                bottomEdgeY,
                intArrayOf(lineEdgeColor, lineMidColor, lineCoreColor, lineMidColor, lineEdgeColor),
                floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f),
                Shader.TileMode.CLAMP
            )
            strokeWidth = if (drawStreaks) 1.8f else 1.3f
        }
        canvas.drawLine(
            reflCenterX - reflSpanW * 0.48f,
            bottomEdgeY,
            reflCenterX + reflSpanW * 0.48f,
            bottomEdgeY,
            floorGlowLine
        )
    }

    private fun interpolateRgbRamp(stopsT: FloatArray, stopsRgb: Array<IntArray>, tRaw: Float): IntArray {
        val t = tRaw.coerceIn(0f, 1f)
        for (i in 0 until stopsT.size - 1) {
            val t0 = stopsT[i]
            val t1 = stopsT[i + 1]
            if (t <= t1) {
                val u = ((t - t0) / (t1 - t0).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
                val c0 = stopsRgb[i]
                val c1 = stopsRgb[i + 1]
                return intArrayOf(
                    (c0[0] + (c1[0] - c0[0]) * u).toInt().coerceIn(0, 255),
                    (c0[1] + (c1[1] - c0[1]) * u).toInt().coerceIn(0, 255),
                    (c0[2] + (c1[2] - c0[2]) * u).toInt().coerceIn(0, 255)
                )
            }
        }
        val last = stopsRgb.last()
        return intArrayOf(last[0], last[1], last[2])
    }

    /**
     * Sculpts a floating foreground silhouette with a true pack material shader while preserving
     * internal glyph clarity (via luma + RGB boundary detection `edgeScore` and `signedDetail`
     * relief carving so bright or multi-color icons like Chrome, Mercado Livre, and ColorNote
     * remain crisp and never collapse into flat blobs).
     */
    private fun sculptMaterialShaderSymbol(
        field: SilhouetteHeightField,
        rimWidthPx: Float,
        rimDarkColor: Int,
        rimMidColor: Int,
        rimBrightColor: Int,
        rimDualAccentColor: Int?,
        perimeterAccentColor: Int?,
        surfaceStopsT: FloatArray,
        surfaceStopsRgb: Array<IntArray>,
        specularBoost: Float,
        specularPower: Float,
        fresnelBoost: Float,
        specularTintRgb: IntArray,
        prismaticHueBleed: Float = 0f,
        isDarkCeramic: Boolean = false
    ): Bitmap {
        val w = field.size
        val outPx = IntArray(w * w)
        val halfW = w * 0.5f
        val lumaRange = (field.maxLuma - field.minLuma).coerceAtLeast(0.01f)

        val darkR = Color.red(rimDarkColor).toFloat()
        val darkG = Color.green(rimDarkColor).toFloat()
        val darkB = Color.blue(rimDarkColor).toFloat()
        val midR = Color.red(rimMidColor).toFloat()
        val midG = Color.green(rimMidColor).toFloat()
        val midB = Color.blue(rimMidColor).toFloat()
        val hiR = Color.red(rimBrightColor).toFloat()
        val hiG = Color.green(rimBrightColor).toFloat()
        val hiB = Color.blue(rimBrightColor).toFloat()

        val accR = if (rimDualAccentColor != null) Color.red(rimDualAccentColor).toFloat() else midR
        val accG = if (rimDualAccentColor != null) Color.green(rimDualAccentColor).toFloat() else midG
        val accB = if (rimDualAccentColor != null) Color.blue(rimDualAccentColor).toFloat() else midB

        val solidEdgeLimit = (rimWidthPx * 0.48f).coerceAtLeast(1.1f)
        val fadeSpan = (rimWidthPx - solidEdgeLimit).coerceAtLeast(0.6f)

        for (y in 0 until w) {
            val row = y * w
            val yUp = max(0, y - 1) * w
            val yDn = min(w - 1, y + 1) * w
            for (x in 0 until w) {
                val idx = row + x
                val px = field.srcPx[idx]
                val a = (px ushr 24) and 0xFF
                if (a < 8) continue

                val nx = field.nx[idx]
                val ny = field.ny[idx]
                val nz = field.nz[idx]
                val d = field.dist[idx]

                val diffKey = max(0f, nx * -0.56f + ny * -0.62f + nz * 0.54f)
                val diffFill = max(0f, nx * 0.46f + ny * 0.48f + nz * 0.44f)
                val spec = (nx * -0.34f + ny * -0.38f + nz * 0.86f).coerceAtLeast(0f).pow(specularPower)
                val fresnel = (1f - nz).pow(1.9f)

                var edgeScore = 0f
                var signedDetail = 0f
                if (x in 1 until w - 1 && y in 1 until w - 1) {
                    val idxL = row + (x - 1)
                    val idxR = row + (x + 1)
                    val idxU = yUp + x
                    val idxD = yDn + x

                    val aL = (field.srcPx[idxL] ushr 24) and 0xFF
                    val aR = (field.srcPx[idxR] ushr 24) and 0xFF
                    val aU = (field.srcPx[idxU] ushr 24) and 0xFF
                    val aD = (field.srcPx[idxD] ushr 24) and 0xFF

                    if (aL >= 24 && aR >= 24 && aU >= 24 && aD >= 24) {
                        val gradLuma = max(
                            abs(field.luma[idxL] - field.luma[idxR]),
                            abs(field.luma[idxU] - field.luma[idxD])
                        )
                        val gradRgb = max(
                            SilhouetteExtractionEngine.colorDistanceRgb(field.srcPx[idxL], field.srcPx[idxR]),
                            SilhouetteExtractionEngine.colorDistanceRgb(field.srcPx[idxU], field.srcPx[idxD])
                        ) / 360f
                        edgeScore = max(gradLuma, gradRgb).coerceIn(0f, 1f)
                        val neighborAvgLuma = (field.luma[idxL] + field.luma[idxR] + field.luma[idxU] + field.luma[idxD]) * 0.25f
                        signedDetail = (field.luma[idx] - neighborAvgLuma).coerceIn(-0.45f, 0.45f)
                    }
                }

                // Micro-satin grain / crystal wave for authentic 3D tactile surface
                val diagWave = 0.5f + 0.5f * cos((x * 0.65f + y * 0.45f) * 0.10f)
                val fineSatin = 0.5f + 0.5f * sin((y * 0.95f - x * 0.35f) * 0.28f)
                val satinTex = (diagWave * 0.68f + fineSatin * 0.32f - 0.5f) * 0.08f

                val normL = if (field.isNearlyFlat) {
                    if (field.maxLuma > 0.65f) 0.64f else 0.46f
                } else {
                    ((field.luma[idx] - field.minLuma) / lumaRange).coerceIn(0f, 1f)
                }

                val baseTone = if (isDarkCeramic) {
                    when {
                        normL < 0.24f && signedDetail <= 0.02f -> normL * 0.60f
                        normL > 0.64f || signedDetail > 0.05f -> 0.52f + normL * 0.34f + edgeScore * 0.22f
                        else -> 0.24f + normL * 0.44f + edgeScore * 0.18f
                    }
                } else {
                    // Bright translucent crystal / matte ivory tone curve preserving inner grooves
                    when {
                        signedDetail < -0.05f -> (0.12f + normL * 0.35f + signedDetail * 0.65f).coerceIn(0.04f, 0.55f)
                        edgeScore > 0.18f && normL < 0.55f -> (0.18f + normL * 0.42f).coerceIn(0.10f, 0.62f)
                        else -> (0.28f + normL * 0.46f + signedDetail * 0.35f).coerceIn(0.14f, 0.86f)
                    }
                }

                val detailShift = when {
                    signedDetail < -0.03f -> signedDetail * 0.78f
                    signedDetail > 0.04f -> signedDetail * 0.48f
                    else -> if (isDarkCeramic) edgeScore * 0.14f else -edgeScore * 0.10f
                }

                val materialTone = (
                    baseTone +
                        detailShift +
                        satinTex +
                        diffKey * 0.18f +
                        diffFill * 0.05f +
                        spec * specularBoost * 0.45f
                    ).coerceIn(0f, 1f)

                val sampled = interpolateRgbRamp(surfaceStopsT, surfaceStopsRgb, materialTone)
                var surfR = sampled[0].toFloat()
                var surfG = sampled[1].toFloat()
                var surfB = sampled[2].toFloat()

                if (prismaticHueBleed > 0.005f) {
                    val origR = ((px ushr 16) and 0xFF).toFloat()
                    val origG = ((px ushr 8) and 0xFF).toFloat()
                    val origB = (px and 0xFF).toFloat()
                    val bleed = prismaticHueBleed.coerceIn(0f, 0.18f)
                    surfR = surfR * (1f - bleed) + origR * bleed
                    surfG = surfG * (1f - bleed) + origG * bleed
                    surfB = surfB * (1f - bleed) + origB * bleed
                }

                val specHighlight = (spec * specularBoost + fresnel * fresnelBoost).coerceIn(0f, 0.65f)
                if (specHighlight > 0.01f) {
                    surfR = surfR * (1f - specHighlight) + specularTintRgb[0] * specHighlight
                    surfG = surfG * (1f - specHighlight) + specularTintRgb[1] * specHighlight
                    surfB = surfB * (1f - specHighlight) + specularTintRgb[2] * specHighlight
                }

                if (d <= rimWidthPx) {
                    val rimTone = (0.28f + 0.46f * diffKey + 0.18f * diffFill + 0.52f * spec + 0.22f * fresnel)
                        .coerceIn(0f, 1f)
                    val baseRimR: Float
                    val baseRimG: Float
                    val baseRimB: Float
                    if (rimTone < 0.52f) {
                        val t = rimTone / 0.52f
                        baseRimR = darkR + (midR - darkR) * t
                        baseRimG = darkG + (midG - darkG) * t
                        baseRimB = darkB + (midB - darkB) * t
                    } else {
                        val t = (rimTone - 0.52f) / 0.48f
                        baseRimR = midR + (hiR - midR) * t
                        baseRimG = midG + (hiG - midG) * t
                        baseRimB = midB + (hiB - midB) * t
                    }

                    val finalRimR: Float
                    val finalRimG: Float
                    val finalRimB: Float
                    if (rimDualAccentColor != null) {
                        val angBlend = (0.5f + 0.5f * cos(atan2((y - halfW).toDouble(), (x - halfW).toDouble()).toFloat() - 0.65f))
                            .coerceIn(0f, 1f)
                        val boost = (0.80f + 0.22f * spec + 0.14f * fresnel).coerceIn(0.75f, 1.12f)
                        finalRimR = ((baseRimR * (1f - angBlend) + accR * angBlend) * boost).coerceIn(0f, 255f)
                        finalRimG = ((baseRimG * (1f - angBlend) + accG * angBlend) * boost).coerceIn(0f, 255f)
                        finalRimB = ((baseRimB * (1f - angBlend) + accB * angBlend) * boost).coerceIn(0f, 255f)
                    } else {
                        finalRimR = baseRimR
                        finalRimG = baseRimG
                        finalRimB = baseRimB
                    }

                    val bevelMask = if (d <= solidEdgeLimit) {
                        0.95f
                    } else {
                        (1f - ((d - solidEdgeLimit) / fadeSpan)).coerceIn(0f, 1f) * 0.78f
                    }
                    surfR = surfR * (1f - bevelMask) + finalRimR * bevelMask
                    surfG = surfG * (1f - bevelMask) + finalRimG * bevelMask
                    surfB = surfB * (1f - bevelMask) + finalRimB * bevelMask
                }

                outPx[idx] = Color.argb(
                    a,
                    surfR.toInt().coerceIn(0, 255),
                    surfG.toInt().coerceIn(0, 255),
                    surfB.toInt().coerceIn(0, 255)
                )
            }
        }

        if (perimeterAccentColor != null) {
            val pRgb = perimeterAccentColor and 0x00FFFFFF
            for ((px, py) in field.perimeterPoints) {
                val idx = py * w + px
                val a = (field.srcPx[idx] ushr 24) and 0xFF
                if (a >= 96) {
                    outPx[idx] = (a shl 24) or pRgb
                }
            }
        }

        return Bitmap.createBitmap(outPx, w, w, Bitmap.Config.ARGB_8888)
    }

    /**
     * Aura Rosé · IRIUNAYA:
     * Translucent pearlescent crystal silhouette (#FFF0F3) sculpted in 3D with a metallic
     * rose-gold bevel border (#E5989B -> #FFB5A7), warm floor reflection with light streaks,
     * signature crystal catchlight flare, and fine golden/rosé stardust particles.
     */
    private fun renderUnifiedAuraRoseIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 256
        val cacheKey = "aura_rose_v5:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val silhouette = extractPlasmaChromeSilhouette(fallback, 192)
        val drawSize = (size * 0.67f).toInt()
        val destLeft = (size - drawSize) / 2f
        val destTop = size * 0.085f
        val destRect = RectF(destLeft, destTop, destLeft + drawSize, destTop + drawSize)

        val scaledSilhouette = Bitmap.createScaledBitmap(silhouette, drawSize, drawSize, true)
        if (silhouette !== scaledSilhouette && !silhouette.isRecycled) {
            silhouette.recycle()
        }
        val alphaMask = scaledSilhouette.extractAlpha()
        val field = buildSilhouetteHeightField(scaledSilhouette)

        // 1. Warm rose-gold & pearl ambient halo behind floating crystal silhouette
        canvas.drawBitmap(
            alphaMask,
            null,
            destRect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(132, 229, 152, 155) // #E5989B
                maskFilter = BlurMaskFilter(13.5f, BlurMaskFilter.Blur.NORMAL)
            }
        )
        canvas.drawBitmap(
            alphaMask,
            null,
            destRect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(155, 255, 181, 167) // #FFB5A7
                maskFilter = BlurMaskFilter(4.8f, BlurMaskFilter.Blur.NORMAL)
            }
        )

        // 2. Warm rose-gold lower floor reflection with subtle light streaks
        drawSilhouetteFloorReflection(
            canvas = canvas,
            size = size,
            alphaMask = alphaMask,
            destRect = destRect,
            field = field,
            mirrorTintColor = Color.argb(190, 255, 181, 167),
            streakTopColor = Color.argb(165, 255, 240, 243),
            streakMidColor = Color.argb(122, 229, 152, 155),
            streakBottomColor = Color.argb(0, 120, 56, 70),
            lineEdgeColor = Color.argb(0, 229, 152, 155),
            lineMidColor = Color.argb(170, 255, 181, 167),
            lineCoreColor = Color.argb(215, 255, 240, 243),
            mirrorAlphaScale = 0.84f,
            drawStreaks = true
        )

        // 3. Soft drop shadow + metallic rose-gold / champagne bevel rim depth
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 2.4f, destRect.top + 4.2f, destRect.right + 2.4f, destRect.bottom + 4.2f),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(188, 28, 10, 18)
                maskFilter = BlurMaskFilter(5.6f, BlurMaskFilter.Blur.NORMAL)
            }
        )
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left - 1.3f, destRect.top - 1.3f, destRect.right - 1.3f, destRect.bottom - 1.3f),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(215, 255, 232, 226)
            }
        )
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 1.3f, destRect.top + 1.3f, destRect.right + 1.3f, destRect.bottom + 1.3f),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(210, 229, 152, 155)
            }
        )

        // 4. Translucent pearlescent crystal (#FFF0F3) shader + metallic rose-gold bevel rim (#E5989B -> #FFB5A7)
        val crystalStopsT = floatArrayOf(0.0f, 0.25f, 0.54f, 0.78f, 1.0f)
        val crystalStopsRgb = arrayOf(
            intArrayOf(124, 66, 78),   // Deep crystal facet shadow & sharp inner line grooves
            intArrayOf(190, 126, 138), // Rose-quartz translucent refraction
            intArrayOf(232, 184, 194), // Pearlescent pink-champagne crystal body
            intArrayOf(250, 224, 231), // Soft translucent pearl glow
            intArrayOf(255, 240, 243)  // #FFF0F3 luminous pearlescent crystal crest
        )
        val sculpted = sculptMaterialShaderSymbol(
            field = field,
            rimWidthPx = 2.9f,
            rimDarkColor = Color.rgb(158, 78, 88),
            rimMidColor = Color.rgb(229, 152, 155), // #E5989B
            rimBrightColor = Color.rgb(255, 181, 167), // #FFB5A7
            rimDualAccentColor = Color.rgb(255, 212, 200),
            perimeterAccentColor = Color.rgb(255, 205, 196),
            surfaceStopsT = crystalStopsT,
            surfaceStopsRgb = crystalStopsRgb,
            specularBoost = 0.34f,
            specularPower = 18f,
            fresnelBoost = 0.28f,
            specularTintRgb = intArrayOf(255, 240, 243),
            prismaticHueBleed = 0.08f,
            isDarkCeramic = false
        )
        canvas.drawBitmap(sculpted, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        sculpted.recycle()

        // 5. Crystal rim catchlight flare + fine golden & rosé stardust particles
        val flareX = (destLeft + field.anchorFlareLocalX).coerceIn(size * 0.14f, size * 0.44f)
        val flareY = (destTop + field.anchorFlareLocalY).coerceIn(size * 0.12f, size * 0.42f)
        canvas.drawCircle(
            flareX,
            flareY,
            size * 0.095f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    flareX,
                    flareY,
                    size * 0.095f,
                    intArrayOf(
                        Color.argb(215, 255, 246, 248),
                        Color.argb(120, 255, 181, 167),
                        Color.argb(0, 229, 152, 155)
                    ),
                    floatArrayOf(0f, 0.35f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )

        val seed = (cacheIdentity.hashCode() and 0x7FFFFFFF)
        val rng = java.util.Random(seed.toLong() + 7331L)
        val cx = destRect.centerX()
        val cy = destRect.centerY()
        val stardustGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            maskFilter = BlurMaskFilter(2.2f, BlurMaskFilter.Blur.NORMAL)
        }
        val stardustCorePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val stardustAngles = floatArrayOf(-2.72f, -2.18f, -1.48f, -0.92f, -0.35f, 0.28f, 0.85f, 2.20f, 2.78f, 3.05f)
        for (i in stardustAngles.indices) {
            val ang = stardustAngles[i] + (rng.nextFloat() - 0.5f) * 0.24f
            val distR = size * (0.378f + (i % 3) * 0.030f)
            val gx = (cx + cos(ang) * distR).coerceIn(size * 0.06f, size * 0.94f)
            val gy = (cy + sin(ang) * distR * 0.90f).coerceIn(size * 0.06f, size * 0.81f)
            val isGold = i % 2 == 1
            val dustR = size * (0.0052f + (i % 3) * 0.0016f)
            stardustGlowPaint.color = if (isGold) Color.argb(125, 253, 230, 138) else Color.argb(135, 255, 181, 167)
            canvas.drawCircle(gx, gy, dustR * 2.2f, stardustGlowPaint)
            stardustCorePaint.color = if (isGold) Color.argb(240, 255, 246, 206) else Color.argb(235, 255, 240, 243)
            canvas.drawCircle(gx, gy, dustR, stardustCorePaint)
        }

        alphaMask.recycle()
        if (!scaledSilhouette.isRecycled) scaledSilhouette.recycle()

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos -> out.compress(Bitmap.CompressFormat.PNG, 100, fos) }
        } catch (_: Exception) {
        }
        return BitmapDrawable(context.resources, out)
    }

    /**
     * Cyber-Sakura · IRIUNAYA:
     * Dark satin ceramic 3D silhouette sculpted with soft neon magenta (#FF66C4) & lilac (#B388FF)
     * dual-tone contour rim, curving fluid neon energy waves, vibrant lower reflection, and
     * glowing pink-lavender sparkles.
     */
    private fun renderUnifiedCyberSakuraIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 256
        val cacheKey = "cyber_sakura_v5:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val silhouette = extractPlasmaChromeSilhouette(fallback, 192)
        val drawSize = (size * 0.67f).toInt()
        val destLeft = (size - drawSize) / 2f
        val destTop = size * 0.085f
        val destRect = RectF(destLeft, destTop, destLeft + drawSize, destTop + drawSize)

        val scaledSilhouette = Bitmap.createScaledBitmap(silhouette, drawSize, drawSize, true)
        if (silhouette !== scaledSilhouette && !silhouette.isRecycled) {
            silhouette.recycle()
        }
        val alphaMask = scaledSilhouette.extractAlpha()
        val field = buildSilhouetteHeightField(scaledSilhouette)
        val cx = destRect.centerX()
        val cy = destRect.centerY()

        // 1. Vibrant lilac & magenta ambient neon halo behind floating dark ceramic silhouette
        canvas.drawBitmap(
            alphaMask,
            null,
            destRect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(145, 179, 136, 255) // #B388FF
                maskFilter = BlurMaskFilter(13.5f, BlurMaskFilter.Blur.NORMAL)
            }
        )
        canvas.drawBitmap(
            alphaMask,
            null,
            destRect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(172, 255, 102, 196) // #FF66C4
                maskFilter = BlurMaskFilter(4.8f, BlurMaskFilter.Blur.NORMAL)
            }
        )

        // 2. Signature fluid magenta-lilac energy waves curving around the floating icon
        val seed = (cacheIdentity.hashCode() and 0x7FFFFFFF)
        val rng = java.util.Random(seed.toLong() + 9127L)
        val waveGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 5.5f
            maskFilter = BlurMaskFilter(4.8f, BlurMaskFilter.Blur.NORMAL)
        }
        val waveCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 2.0f
        }

        val orbitRadii = floatArrayOf(size * 0.375f, size * 0.415f, size * 0.445f)
        for (wIdx in orbitRadii.indices) {
            val baseAngle = (wIdx * 2.15f) + rng.nextFloat() * 0.9f
            val arcSpan = 1.45f + rng.nextFloat() * 0.75f
            val r = orbitRadii[wIdx]
            val p0x = cx + cos(baseAngle) * r
            val p0y = (cy + sin(baseAngle) * r * 0.88f).coerceIn(size * 0.06f, size * 0.82f)
            val midAngle = baseAngle + arcSpan * 0.5f
            val cpx = cx + cos(midAngle) * (r * 1.12f)
            val cpy = (cy + sin(midAngle) * (r * 0.96f)).coerceIn(size * 0.05f, size * 0.82f)
            val p1Angle = baseAngle + arcSpan
            val p1x = cx + cos(p1Angle) * (r * 0.96f)
            val p1y = (cy + sin(p1Angle) * (r * 0.86f)).coerceIn(size * 0.06f, size * 0.82f)

            val ribbon = Path().apply {
                moveTo(p0x, p0y)
                quadTo(cpx, cpy, p1x, p1y)
            }
            waveGlowPaint.shader = LinearGradient(
                p0x, p0y, p1x, p1y,
                intArrayOf(
                    Color.argb(0, 179, 136, 255),
                    Color.argb(190, 255, 102, 196),
                    Color.argb(180, 179, 136, 255),
                    Color.argb(0, 255, 102, 196)
                ),
                floatArrayOf(0f, 0.35f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
            waveCorePaint.shader = LinearGradient(
                p0x, p0y, p1x, p1y,
                intArrayOf(
                    Color.argb(0, 255, 214, 242),
                    Color.argb(235, 255, 228, 248),
                    Color.argb(215, 214, 194, 255),
                    Color.argb(0, 179, 136, 255)
                ),
                floatArrayOf(0f, 0.35f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(ribbon, waveGlowPaint)
            canvas.drawPath(ribbon, waveCorePaint)
        }

        // 3. Magenta-lilac lower floor reflection with subtle light streaks
        drawSilhouetteFloorReflection(
            canvas = canvas,
            size = size,
            alphaMask = alphaMask,
            destRect = destRect,
            field = field,
            mirrorTintColor = Color.argb(195, 255, 102, 196),
            streakTopColor = Color.argb(175, 255, 179, 232),
            streakMidColor = Color.argb(132, 179, 136, 255),
            streakBottomColor = Color.argb(0, 72, 24, 108),
            lineEdgeColor = Color.argb(0, 179, 136, 255),
            lineMidColor = Color.argb(185, 255, 102, 196),
            lineCoreColor = Color.argb(220, 255, 224, 246),
            mirrorAlphaScale = 0.88f,
            drawStreaks = true
        )

        // 4. Drop shadow + dual-tone neon magenta/lilac bevel contour behind floating ceramic icon
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 2.4f, destRect.top + 4.2f, destRect.right + 2.4f, destRect.bottom + 4.2f),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(215, 6, 3, 12)
                maskFilter = BlurMaskFilter(5.4f, BlurMaskFilter.Blur.NORMAL)
            }
        )
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left - 1.4f, destRect.top - 1.4f, destRect.right - 1.4f, destRect.bottom - 1.4f),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(225, 255, 102, 196) // #FF66C4
            }
        )
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 1.4f, destRect.top + 1.4f, destRect.right + 1.4f, destRect.bottom + 1.4f),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(215, 179, 136, 255) // #B388FF
            }
        )

        // 5. Dark satin ceramic 3D shader + soft magenta/lilac dual-tone neon bevel rim
        val ceramicStopsT = floatArrayOf(0.0f, 0.25f, 0.52f, 0.78f, 1.0f)
        val ceramicStopsRgb = arrayOf(
            intArrayOf(16, 8, 26),    // Deep plum-obsidian ceramic recess / carved strokes
            intArrayOf(38, 18, 58),   // Dark smoked violet ceramic shadow
            intArrayOf(68, 34, 98),   // Satin dark sakura-plum ceramic midtone
            intArrayOf(122, 68, 158), // Satin lavender-plum sheen
            intArrayOf(228, 152, 224) // Luminous raised glyph & edge ridge highlight
        )
        val sculpted = sculptMaterialShaderSymbol(
            field = field,
            rimWidthPx = 2.8f,
            rimDarkColor = Color.rgb(174, 48, 136),
            rimMidColor = Color.rgb(255, 102, 196), // #FF66C4
            rimBrightColor = Color.rgb(255, 214, 244),
            rimDualAccentColor = Color.rgb(179, 136, 255), // #B388FF
            perimeterAccentColor = Color.rgb(255, 148, 224),
            surfaceStopsT = ceramicStopsT,
            surfaceStopsRgb = ceramicStopsRgb,
            specularBoost = 0.36f,
            specularPower = 20f,
            fresnelBoost = 0.26f,
            specularTintRgb = intArrayOf(255, 214, 246),
            prismaticHueBleed = 0.0f,
            isDarkCeramic = true
        )
        canvas.drawBitmap(sculpted, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        sculpted.recycle()

        // 6. Crisp pink-lavender sparkles orbiting along energy waves
        val moteGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            maskFilter = BlurMaskFilter(2.6f, BlurMaskFilter.Blur.NORMAL)
        }
        val moteCore = Paint(Paint.ANTI_ALIAS_FLAG)
        val moteAngles = floatArrayOf(-2.55f, -1.72f, -0.88f, 0.12f, 0.85f, 2.08f, 2.85f)
        for (i in moteAngles.indices) {
            val ang = moteAngles[i] + (rng.nextFloat() - 0.5f) * 0.22f
            val distR = size * (0.392f + (i % 3) * 0.028f)
            val px = (cx + cos(ang) * distR).coerceIn(size * 0.06f, size * 0.94f)
            val py = (cy + sin(ang) * distR * 0.90f).coerceIn(size * 0.06f, size * 0.81f)
            val isMagenta = i % 2 == 0
            val sparkR = size * (0.0065f + (i % 2) * 0.0020f)
            moteGlow.color = if (isMagenta) Color.argb(145, 255, 102, 196) else Color.argb(145, 179, 136, 255)
            canvas.drawCircle(px, py, sparkR * 2.3f, moteGlow)
            moteCore.color = if (isMagenta) Color.argb(240, 255, 224, 246) else Color.argb(240, 234, 220, 255)
            canvas.drawCircle(px, py, sparkR, moteCore)
        }

        alphaMask.recycle()
        if (!scaledSilhouette.isRecycled) scaledSilhouette.recycle()

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos -> out.compress(Bitmap.CompressFormat.PNG, 100, fos) }
        } catch (_: Exception) {
        }
        return BitmapDrawable(context.resources, out)
    }

    /**
     * Pearl & Ivory · IRIUNAYA:
     * Minimalist matte ivory/cream (#FFF8F0) 3D sculpted relief with soft bevels, cast shadow,
     * warm diffuse halo, and subtle satin base reflection (zero harsh laser rays or noisy particles).
     */
    private fun renderUnifiedPearlIvoryIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 256
        val cacheKey = "pearl_ivory_v5:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val silhouette = extractPlasmaChromeSilhouette(fallback, 192)
        val drawSize = (size * 0.68f).toInt()
        val destLeft = (size - drawSize) / 2f
        val destTop = size * 0.085f
        val destRect = RectF(destLeft, destTop, destLeft + drawSize, destTop + drawSize)

        val scaledSilhouette = Bitmap.createScaledBitmap(silhouette, drawSize, drawSize, true)
        if (silhouette !== scaledSilhouette && !silhouette.isRecycled) {
            silhouette.recycle()
        }
        val alphaMask = scaledSilhouette.extractAlpha()
        val field = buildSilhouetteHeightField(scaledSilhouette)

        // 1. Warm pearlescent diffuse halo behind the floating matte ivory silhouette
        canvas.drawBitmap(
            alphaMask,
            null,
            destRect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(112, 232, 206, 176)
                maskFilter = BlurMaskFilter(14f, BlurMaskFilter.Blur.NORMAL)
            }
        )
        canvas.drawBitmap(
            alphaMask,
            null,
            destRect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(122, 255, 248, 240) // #FFF8F0
                maskFilter = BlurMaskFilter(5.8f, BlurMaskFilter.Blur.NORMAL)
            }
        )

        // 2. Soft muted champagne-ivory lower floor reflection
        drawSilhouetteFloorReflection(
            canvas = canvas,
            size = size,
            alphaMask = alphaMask,
            destRect = destRect,
            field = field,
            mirrorTintColor = Color.argb(145, 255, 242, 224),
            streakTopColor = Color.argb(84, 255, 248, 240),
            streakMidColor = Color.argb(50, 229, 206, 178),
            streakBottomColor = Color.argb(0, 120, 102, 82),
            lineEdgeColor = Color.argb(0, 255, 248, 240),
            lineMidColor = Color.argb(112, 242, 226, 204),
            lineCoreColor = Color.argb(155, 255, 248, 240),
            mirrorAlphaScale = 0.62f,
            drawStreaks = false
        )

        // 3. Soft sculptural cast shadow + subtle champagne top-left relief lip
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 2.6f, destRect.top + 4.8f, destRect.right + 2.6f, destRect.bottom + 4.8f),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(190, 16, 12, 8)
                maskFilter = BlurMaskFilter(6.8f, BlurMaskFilter.Blur.NORMAL)
            }
        )
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left - 1.1f, destRect.top - 1.1f, destRect.right - 1.1f, destRect.bottom - 1.1f),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(175, 255, 248, 240)
            }
        )

        // 4. Matte ivory/cream (#FFF8F0) 3D relief shader with crisp carved internal strokes
        val ivoryStopsT = floatArrayOf(0.0f, 0.24f, 0.52f, 0.78f, 1.0f)
        val ivoryStopsRgb = arrayOf(
            intArrayOf(148, 124, 100), // Sculpted warm umber-ivory shadow & inner line grooves
            intArrayOf(192, 166, 138), // Warm champagne-taupe recess
            intArrayOf(224, 202, 178), // Soft matte cream body
            intArrayOf(244, 230, 212), // Satin ivory mid-highlight
            intArrayOf(255, 248, 240)  // #FFF8F0 matte ivory crest
        )
        val sculpted = sculptMaterialShaderSymbol(
            field = field,
            rimWidthPx = 2.6f,
            rimDarkColor = Color.rgb(176, 150, 122),
            rimMidColor = Color.rgb(232, 214, 192),
            rimBrightColor = Color.rgb(255, 248, 240), // #FFF8F0
            rimDualAccentColor = null,
            perimeterAccentColor = Color.rgb(248, 236, 220),
            surfaceStopsT = ivoryStopsT,
            surfaceStopsRgb = ivoryStopsRgb,
            specularBoost = 0.14f,
            specularPower = 10f,
            fresnelBoost = 0.12f,
            specularTintRgb = intArrayOf(255, 248, 240),
            prismaticHueBleed = 0.0f,
            isDarkCeramic = false
        )
        canvas.drawBitmap(sculpted, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        sculpted.recycle()

        alphaMask.recycle()
        if (!scaledSilhouette.isRecycled) scaledSilhouette.recycle()

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos -> out.compress(Bitmap.CompressFormat.PNG, 100, fos) }
        } catch (_: Exception) {
        }
        return BitmapDrawable(context.resources, out)
    }

    /**
     * Heartbeat Pulse · IRIUNAYA:
     * Free silhouette sculpted in dark brushed ruby-red metal (#800F2F -> #C9184A) with sharp
     * specular reflections, vibrant neon red contour (#FF2A5F), luminous ruby ECG waveform (#FF4D6D)
     * above the mirrored floor reflection, and upward-drifting luminous micro-hearts (#FF758F / #FFB3C1).
     */
    private fun renderUnifiedHeartbeatPulseIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 192
        val cacheKey = "heartbeat_pulse_v3:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val silhouette = extractPlasmaChromeSilhouette(fallback, 160)
        val drawSize = (size * 0.68f).toInt()
        val destLeft = (size - drawSize) / 2f
        val destTop = size * 0.095f
        val destRect = RectF(destLeft, destTop, destLeft + drawSize, destTop + drawSize)

        val scaledSilhouette = Bitmap.createScaledBitmap(silhouette, drawSize, drawSize, true)
        if (silhouette !== scaledSilhouette && !silhouette.isRecycled) {
            silhouette.recycle()
        }
        val alphaMask = scaledSilhouette.extractAlpha()
        val field = buildSilhouetteHeightField(scaledSilhouette)
        val cx = destRect.centerX()

        // 1. Controlled edge-concentrated ruby neon rim glow (no muddy diffuse bloom)
        canvas.drawBitmap(
            alphaMask,
            null,
            destRect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(88, 128, 15, 47) // #800F2F tight ruby depth halo
                maskFilter = BlurMaskFilter(3.2f, BlurMaskFilter.Blur.NORMAL)
            }
        )
        canvas.drawBitmap(
            alphaMask,
            null,
            destRect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(138, 255, 42, 95) // #FF2A5F crisp contour glow
                maskFilter = BlurMaskFilter(1.5f, BlurMaskFilter.Blur.NORMAL)
            }
        )

        // 2. Subtle dark polished glass reflection beneath silhouette base (never brighter than icon)
        drawSilhouetteFloorReflection(
            canvas = canvas,
            size = size,
            alphaMask = alphaMask,
            destRect = destRect,
            field = field,
            mirrorTintColor = Color.argb(105, 128, 15, 47),
            streakTopColor = Color.argb(65, 201, 24, 74),
            streakMidColor = Color.argb(36, 128, 15, 47),
            streakBottomColor = Color.TRANSPARENT,
            lineEdgeColor = Color.argb(0, 128, 15, 47),
            lineMidColor = Color.argb(72, 201, 24, 74),
            lineCoreColor = Color.argb(96, 255, 42, 95),
            mirrorAlphaScale = 0.42f,
            drawStreaks = false
        )

        // 3. Clean drop shadow behind the sculpted silhouette (no blurred offset rim stamps)
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 1.8f, destRect.top + 3.2f, destRect.right + 1.8f, destRect.bottom + 3.2f),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(200, 8, 0, 4)
                maskFilter = BlurMaskFilter(3.8f, BlurMaskFilter.Blur.NORMAL)
            }
        )

        // 4. Sculpted dark brushed ruby steel (#800F2F -> #C9184A) with sharp internal details
        //    and crisp #FF2A5F neon perimeter contour
        val w = field.size
        val outPixels = SilhouetteExtractionEngine.shadeHeartbeatPulsePixels(
            srcPx = field.srcPx,
            w = w,
            dist = field.dist,
            luma = field.luma,
            nx = field.nx,
            ny = field.ny,
            nz = field.nz,
            perimeterPoints = field.perimeterPoints
        )

        val sculpted = Bitmap.createBitmap(outPixels, w, w, Bitmap.Config.ARGB_8888)
        canvas.drawBitmap(sculpted, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        sculpted.recycle()

        // 5. Restrained thin ECG heartbeat hairline positioned strictly BELOW the icon bottom
        val ecgLayout = SilhouetteExtractionEngine.computeStaticEcgLayout(
            canvasSize = size,
            iconBottomY = destTop + field.maxOpaqueY
        )
        val ecgBaseY = ecgLayout.baselineY
        val ecgSpanW = max(size * 0.50f, (field.maxOpaqueX - field.minOpaqueX).toFloat())
            .coerceAtMost(size * 0.74f)
        val ecgStartX = (cx - ecgSpanW * 0.5f).coerceAtLeast(size * 0.13f)
        val ecgEndX = (cx + ecgSpanW * 0.5f).coerceAtMost(size * 0.87f)
        val ecgW = ecgEndX - ecgStartX
        val amp = ecgLayout.maxPeakUpwardAmplitude

        val ecgPath = Path().apply {
            moveTo(ecgStartX, ecgBaseY)
            lineTo(ecgStartX + ecgW * 0.22f, ecgBaseY)
            lineTo(ecgStartX + ecgW * 0.27f, ecgBaseY - amp * 0.20f)
            lineTo(ecgStartX + ecgW * 0.32f, ecgBaseY)
            lineTo(ecgStartX + ecgW * 0.38f, ecgBaseY)
            lineTo(ecgStartX + ecgW * 0.42f, ecgBaseY + amp * 0.22f)
            lineTo(ecgStartX + ecgW * 0.47f, ecgBaseY - amp * 1.00f)
            lineTo(ecgStartX + ecgW * 0.52f, ecgBaseY + amp * 0.30f)
            lineTo(ecgStartX + ecgW * 0.56f, ecgBaseY)
            lineTo(ecgStartX + ecgW * 0.62f, ecgBaseY - amp * 0.54f)
            lineTo(ecgStartX + ecgW * 0.66f, ecgBaseY + amp * 0.16f)
            lineTo(ecgStartX + ecgW * 0.71f, ecgBaseY)
            lineTo(ecgEndX, ecgBaseY)
        }
        val ecgGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = ecgLayout.glowStrokeWidth
            color = Color.argb(72, 255, 42, 95) // #FF2A5F restrained glow
            maskFilter = BlurMaskFilter(1.1f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawPath(ecgPath, ecgGlowPaint)
        val ecgCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = ecgLayout.coreStrokeWidth
            shader = LinearGradient(
                ecgStartX, ecgBaseY, ecgEndX, ecgBaseY,
                intArrayOf(
                    Color.argb(18, 128, 15, 47),
                    Color.argb(145, 201, 24, 74),
                    Color.argb(190, 255, 77, 109),
                    Color.argb(145, 201, 24, 74),
                    Color.argb(18, 128, 15, 47)
                ),
                floatArrayOf(0f, 0.25f, 0.50f, 0.75f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(ecgPath, ecgCorePaint)

        // Subtle tiny ruby spark at primary R-peak crest
        val peakX = ecgStartX + ecgW * 0.47f
        val peakY = ecgBaseY - amp * 1.00f
        canvas.drawCircle(
            peakX,
            peakY,
            size * 0.011f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    peakX, peakY, size * 0.011f,
                    intArrayOf(Color.argb(150, 255, 107, 139), Color.argb(75, 255, 42, 95), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )

        // 6. Discrete, small ruby-rose micro-hearts along the upper outer margin (<= 2)
        val seed = (cacheIdentity.hashCode() and 0x7FFFFFFF)
        val rng = java.util.Random(seed.toLong() + 5209L)
        val heartRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(48, 255, 42, 95)
            maskFilter = BlurMaskFilter(1.0f, BlurMaskFilter.Blur.NORMAL)
        }
        val heartFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val heartPath = Path()
        val heartAngles = floatArrayOf(
            -Math.PI.toFloat() * 0.80f + (rng.nextFloat() - 0.5f) * 0.10f,
            -Math.PI.toFloat() * 0.20f + (rng.nextFloat() - 0.5f) * 0.10f
        )

        for (i in 0 until SilhouetteExtractionEngine.HEARTBEAT_MAX_MICRO_HEARTS) {
            val ang = heartAngles[i % heartAngles.size]
            val rad = size * (0.42f + (i % 2) * 0.02f)
            val px = (cx + cos(ang) * rad).coerceIn(size * 0.09f, size * 0.91f)
            val py = (destRect.centerY() + sin(ang) * rad).coerceIn(size * 0.06f, size * 0.58f)
            val hr = size * 0.0145f

            heartPath.rewind()
            heartPath.moveTo(px, py + hr * 0.72f)
            heartPath.cubicTo(
                px - hr * 1.12f, py + hr * 0.06f,
                px - hr * 0.96f, py - hr * 0.88f,
                px, py - hr * 0.24f
            )
            heartPath.cubicTo(
                px + hr * 0.96f, py - hr * 0.88f,
                px + hr * 1.12f, py + hr * 0.06f,
                px, py + hr * 0.72f
            )
            heartPath.close()

            canvas.drawPath(heartPath, heartRimPaint)
            heartFillPaint.color = if (i % 2 == 0) Color.argb(140, 255, 117, 143) else Color.argb(150, 201, 24, 74)
            canvas.drawPath(heartPath, heartFillPaint)
        }

        alphaMask.recycle()
        if (!scaledSilhouette.isRecycled) scaledSilhouette.recycle()

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos -> out.compress(Bitmap.CompressFormat.PNG, 100, fos) }
        } catch (_: Exception) {
        }
        return BitmapDrawable(context.resources, out)
    }

    /**
     * Extracts ONLY the foreground silhouette by evaluating foreground vs Android 13+ monochrome
     * detail richness, uniform/gradient outer plate stripping, faint-stroke alpha reinforcement,
     * and minimum-visibility fallback—never returning a blank or invisible silhouette.
     */
    private fun extractPlasmaChromeSilhouette(drawable: Drawable, targetSize: Int): Bitmap {
        var monoCandidate: Bitmap? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && drawable is AdaptiveIconDrawable) {
            val mono = drawable.monochrome
            if (mono != null) {
                val monoBmp = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
                val mc = Canvas(monoBmp)
                val pad = (targetSize * 0.19f).toInt()
                mono.setBounds(-pad, -pad, targetSize + pad, targetSize + pad)
                mono.draw(mc)
                if (isBitmapSilhouetteUsable(monoBmp, minOpaqueRatio = 0.025f, maxOpaqueRatio = 0.86f)) {
                    monoCandidate = monoBmp
                } else {
                    monoBmp.recycle()
                }
            }
        }

        // Evaluate AdaptiveIconDrawable.foreground (zoomed to safe zone) or full drawable
        val fgRaw: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && drawable is AdaptiveIconDrawable) {
            val fg = drawable.foreground
            if (fg != null) {
                val bmp = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val pad = (targetSize * 0.19f).toInt()
                fg.setBounds(-pad, -pad, targetSize + pad, targetSize + pad)
                fg.draw(c)
                if (isBitmapSilhouetteUsable(bmp, minOpaqueRatio = 0.015f, maxOpaqueRatio = 1.0f, minSpanRatio = 0.10f)) {
                    bmp
                } else {
                    bmp.recycle()
                    null
                }
            } else {
                null
            }
        } else {
            null
        }

        val raw = fgRaw ?: drawableToBitmap(drawable, targetSize)

        // Strip solid/uniform outer plate and gradient plates cleanly
        val afterUniformStrip = stripOuterPlateBackground(raw)
        if (afterUniformStrip !== raw) raw.recycle()

        val postUniformMetrics = measureBitmapContrast(afterUniformStrip)
        val strippedCandidate = if (postUniformMetrics.opaqueRatio > 0.62f) {
            val strippedGrad = stripGradientBorderPlate(afterUniformStrip)
            if (strippedGrad !== afterUniformStrip) afterUniformStrip.recycle()
            strippedGrad
        } else {
            afterUniformStrip
        }

        val candidateMetrics = measureBitmapContrast(strippedCandidate)
        val chosen = when {
            // Prefer foreground when it has clear tonal contrast (preserves internal eyes/letters like Snapchat)
            !candidateMetrics.isTooTransparent &&
                (monoCandidate == null || candidateMetrics.lumaRange >= 0.18f || candidateMetrics.opaqueRatio in 0.04f..0.78f) -> {
                monoCandidate?.recycle()
                strippedCandidate
            }
            monoCandidate != null -> {
                strippedCandidate.recycle()
                monoCandidate
            }
            else -> {
                // Retry full composite drawable if isolated foreground collapsed
                strippedCandidate.recycle()
                val fullComposite = drawableToBitmap(drawable, targetSize)
                val fullStripped = stripOuterPlateBackground(fullComposite)
                if (fullStripped !== fullComposite) fullComposite.recycle()
                val fullMetrics = measureBitmapContrast(fullStripped)
                if (!fullMetrics.isTooTransparent) {
                    fullStripped
                } else {
                    fullStripped.recycle()
                    createFallbackEmblemBitmap(targetSize)
                }
            }
        }

        val reinforced = reinforceFaintStrokeBitmap(chosen)
        if (reinforced !== chosen) chosen.recycle()

        val trimmed = trimTransparentToSquare(reinforced, targetSize)
        if (trimmed !== reinforced) reinforced.recycle()
        return trimmed
    }

    private fun isBitmapSilhouetteUsable(
        bmp: Bitmap,
        minOpaqueRatio: Float = 0.022f,
        maxOpaqueRatio: Float = 0.90f,
        minSpanRatio: Float = 0.16f
    ): Boolean {
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return SilhouetteExtractionEngine.hasUsableSilhouettePixels(
            pixels = pixels,
            w = bmp.width,
            h = bmp.height,
            minOpaqueRatio = minOpaqueRatio,
            maxOpaqueRatio = maxOpaqueRatio,
            minSpanRatio = minSpanRatio
        )
    }

    private fun measureBitmapContrast(bmp: Bitmap): SilhouetteExtractionEngine.ContrastMetrics {
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return SilhouetteExtractionEngine.analyzeContrast(pixels, bmp.width, bmp.height)
    }

    private fun reinforceFaintStrokeBitmap(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = SilhouetteExtractionEngine.reinforceFaintStrokes(pixels)
        if (out === pixels) return src
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun createFallbackEmblemBitmap(size: Int): Bitmap {
        val pixels = SilhouetteExtractionEngine.buildFallbackEmblemPixels(size)
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    /**
     * Strips uniform-colored outer background plates (white, yellow like Snapchat, blue, etc.)
     * even when surrounded by transparent rounded/circular margins.
     */
    private fun stripOuterPlateBackground(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val stripped = SilhouetteExtractionEngine.stripOuterPlatePixels(pixels, w, h) ?: return src
        return Bitmap.createBitmap(stripped, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Fallback extractor for icons with multi-color gradient square backgrounds (e.g. Messenger, Instagram):
     * strips outer pixels matching their angular sector's border gradient while preserving distinct inner glyphs & edges.
     */
    private fun stripGradientBorderPlate(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val stripped = SilhouetteExtractionEngine.stripGradientBorderPixels(pixels, w, h)
        if (stripped != null) {
            return Bitmap.createBitmap(stripped, w, h, Bitmap.Config.ARGB_8888)
        }

        // Last-resort safeguard for inseparable full-bleed photos/illustrations:
        // clip softly to a sleek circular emblem so NO heavy square frame ever appears.
        val cx = (w - 1) / 2f
        val cy = (h - 1) / 2f
        val circular = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cc = Canvas(circular)
        val clipPath = Path().apply {
            addCircle(cx, cy, min(w, h) * 0.44f, Path.Direction.CW)
        }
        cc.clipPath(clipPath)
        cc.drawBitmap(src, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return circular
    }

    /**
     * Sculpts the extracted silhouette into 3D radial-brushed dark gunmetal chrome:
     * - Uses SilhouetteHeightField normals & distance bevels for specular metallic depth
     * - Enforces rich dark gunmetal steel contrast (no washed-out greys or dark cutouts)
     * - Paints crisp electric-blue neon rims (#0088FF -> #66CCFF) along every outer contour.
     */
    private fun drawSculptedPlasmaChromeSymbol(
        canvas: Canvas,
        field: SilhouetteHeightField,
        alphaMask: Bitmap,
        destRect: RectF
    ) {
        val w = field.size

        // Deep drop shadow for 3D floating separation
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(230, 0, 0, 0)
            maskFilter = BlurMaskFilter(5.2f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 2.5f, destRect.top + 4.2f, destRect.right + 2.5f, destRect.bottom + 4.2f),
            shadowPaint
        )

        // Crisp electric-cyan top-left specular bevel rim & bottom-right cobalt bevel
        val topLeftBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(245, 165, 228, 255)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left - 1.5f, destRect.top - 1.5f, destRect.right - 1.5f, destRect.bottom - 1.5f),
            topLeftBevelPaint
        )

        val bottomRightBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(225, 0, 122, 255)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 1.4f, destRect.top + 1.4f, destRect.right + 1.4f, destRect.bottom + 1.4f),
            bottomRightBevelPaint
        )

        val lumaRange = (field.maxLuma - field.minLuma).coerceAtLeast(0.01f)
        val sculptedPixels = IntArray(w * w)
        val cx = w * 0.5f
        val cy = w * 0.5f

        for (y in 0 until w) {
            val row = y * w
            for (x in 0 until w) {
                val idx = row + x
                val c = field.srcPx[idx]
                val a = Color.alpha(c)
                if (a < 8) {
                    sculptedPixels[idx] = Color.TRANSPARENT
                    continue
                }

                val nx = field.nx[idx]
                val ny = field.ny[idx]
                val nz = field.nz[idx]
                val d = field.dist[idx]

                // Radial conic brushed gunmetal chrome sheen + concentric lathe micro-texture
                val dx = x - cx
                val dy = y - cy
                val ang = atan2(dy.toDouble(), dx.toDouble()).toFloat()
                val rad = sqrt(dx * dx + dy * dy)
                val conic = 0.5f + 0.5f * cos(ang * 2f + 0.72f)
                val conic2 = 0.5f + 0.5f * sin(ang * 3f - 0.40f)
                val lathe = 0.5f + 0.5f * sin(rad * 1.15f + sin(ang * 4f) * 1.2f)
                val brushed = conic * 0.60f + conic2 * 0.24f + lathe * 0.16f

                val diffKey = max(0f, nx * -0.58f + ny * -0.62f + nz * 0.52f)
                val specKey = (nx * -0.35f + ny * -0.40f + nz * 0.85f).coerceAtLeast(0f).pow(18f)
                val fresnel = (1f - nz).pow(1.75f)

                var edgeBoost = 0f
                if (x in 1 until w - 1 && y in 1 until w - 1) {
                    val dl = abs(field.luma[idx - 1] - field.luma[idx + 1])
                    val dv = abs(field.luma[idx - w] - field.luma[idx + w])
                    edgeBoost = max(dl, dv).coerceIn(0f, 1f)
                }

                if (d <= 2.6f) {
                    // Electric-blue neon contour bevel rim (#0088FF -> #66CCFF)
                    val rimSweep = (0.38f + 0.42f * diffKey + 0.65f * specKey + 0.22f * fresnel).coerceIn(0f, 1f)
                    val r = (14f + 128f * rimSweep).toInt().coerceIn(0, 255)
                    val g = (132f + 114f * rimSweep).toInt().coerceIn(0, 255)
                    val b = 255
                    sculptedPixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    val detailTone = if (field.isNearlyFlat) {
                        val base = if (field.maxLuma > 0.65f) 0.44f else 0.26f
                        (base + brushed * 0.28f + diffKey * 0.20f + edgeBoost * 0.18f).coerceIn(0.18f, 0.78f)
                    } else {
                        val normL = ((field.luma[idx] - field.minLuma) / lumaRange).coerceIn(0f, 1f)
                        (0.16f + normL * 0.36f + brushed * 0.22f + diffKey * 0.18f + edgeBoost * 0.16f).coerceIn(0.16f, 0.82f)
                    }
                    val r = (detailTone * 172f + 10f + specKey * 125f + fresnel * 14f).toInt().coerceIn(0, 255)
                    val g = (detailTone * 210f + 16f + specKey * 165f + fresnel * 48f).toInt().coerceIn(0, 255)
                    val b = (detailTone * 248f + 28f + specKey * 195f + fresnel * 90f).toInt().coerceIn(0, 255)
                    sculptedPixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }

        for ((px, py) in field.perimeterPoints) {
            val idx = py * w + px
            val a = Color.alpha(field.srcPx[idx])
            if (a >= 96) {
                sculptedPixels[idx] = (a shl 24) or 0x0066CCFF
            }
        }

        val sculpted = Bitmap.createBitmap(sculptedPixels, w, w, Bitmap.Config.ARGB_8888)
        canvas.drawBitmap(sculpted, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        sculpted.recycle()
    }

    private fun diskCacheFileForKey(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }.take(32)
        return File(renderDiskCacheDir, "$hex.png")
    }

    private data class PreparedSymbol(
        val bitmap: Bitmap,
        val isIsolatedSilhouette: Boolean,
        val brandColor: Int? = null
    )

    private fun prepareForegroundSymbol(drawable: Drawable, targetSize: Int): PreparedSymbol {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && drawable is AdaptiveIconDrawable) {
            val fg = drawable.foreground
            if (fg != null) {
                // Draw AdaptiveIcon foreground zoomed slightly around the 72dp safe zone
                val bmp = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                val pad = (targetSize * 0.18f).toInt()
                fg.setBounds(-pad, -pad, targetSize + pad, targetSize + pad)
                fg.draw(c)
                if (countTransparentPixels(bmp) > (bmp.width * bmp.height * 0.985f).toInt()) {
                    bmp.recycle()
                    drawableToBitmap(drawable, targetSize)
                } else {
                    bmp
                }
            } else {
                drawableToBitmap(drawable, targetSize)
            }
        } else {
            drawableToBitmap(drawable, targetSize)
        }

        val transparentCount = countTransparentPixels(raw)
        val total = raw.width * raw.height
        val transparentRatio = transparentCount.toFloat() / total.toFloat()
        if (transparentRatio >= 0.14f) {
            val cropped = trimTransparentToSquare(raw, targetSize)
            if (cropped !== raw) raw.recycle()
            return PreparedSymbol(cropped, true)
        }

        // Legacy square icon with solid background -> strip uniform border color via floodfill
        val stripped = stripUniformCornerBackground(raw)
        val postRatio = countTransparentPixels(stripped).toFloat() / (stripped.width * stripped.height).toFloat()
        if (postRatio >= 0.16f && postRatio <= 0.94f) {
            if (stripped !== raw) raw.recycle()
            val cropped = trimTransparentToSquare(stripped, targetSize)
            if (cropped !== stripped) stripped.recycle()
            return PreparedSymbol(cropped, true)
        }

        if (stripped !== raw) stripped.recycle()
        return PreparedSymbol(raw, false)
    }

    private fun countTransparentPixels(bmp: Bitmap): Int {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        var count = 0
        for (p in pixels) {
            if ((p ushr 24) < 40) count++
        }
        return count
    }

    private fun stripUniformCornerBackground(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val corners = listOf(
            pixels[2 * w + 2],
            pixels[2 * w + (w - 3)],
            pixels[(h - 3) * w + 2],
            pixels[(h - 3) * w + (w - 3)]
        )
        if (corners.any { Color.alpha(it) < 180 }) {
            return src
        }

        val ref = corners[0]
        val uniform = corners.all { colorDistance(ref, it) < 42 }
        if (!uniform) return src

        val out = pixels.clone()
        val visited = BooleanArray(w * h)
        val queue = ArrayDeque<Int>()

        fun tryEnqueue(idx: Int) {
            if (!visited[idx] && colorDistance(ref, pixels[idx]) < 48) {
                visited[idx] = true
                queue.addLast(idx)
            }
        }

        for (x in 0 until w) {
            tryEnqueue(x)
            tryEnqueue((h - 1) * w + x)
        }
        for (y in 0 until h) {
            tryEnqueue(y * w)
            tryEnqueue(y * w + (w - 1))
        }

        while (queue.isNotEmpty()) {
            val idx = queue.removeFirst()
            out[idx] = Color.TRANSPARENT
            val x = idx % w
            val y = idx / w
            if (x > 0) tryEnqueue(idx - 1)
            if (x < w - 1) tryEnqueue(idx + 1)
            if (y > 0) tryEnqueue(idx - w)
            if (y < h - 1) tryEnqueue(idx + w)
        }

        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun colorDistance(c1: Int, c2: Int): Int {
        val dr = abs(Color.red(c1) - Color.red(c2))
        val dg = abs(Color.green(c1) - Color.green(c2))
        val db = abs(Color.blue(c1) - Color.blue(c2))
        return dr + dg + db
    }

    private fun trimTransparentToSquare(src: Bitmap, outSize: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if ((pixels[row + x] ushr 24) > 24) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return src

        val cropW = maxX - minX + 1
        val cropH = maxY - minY + 1
        val span = max(cropW, cropH)
        val dest = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
        val c = Canvas(dest)
        val scale = (outSize * 0.86f) / span.toFloat()
        val drawW = cropW * scale
        val drawH = cropH * scale
        val left = (outSize - drawW) / 2f
        val top = (outSize - drawH) / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(
            src,
            Rect(minX, minY, maxX + 1, maxY + 1),
            RectF(left, top, left + drawW, top + drawH),
            paint
        )
        return dest
    }

    private fun drawSculptedLiquidSilverSymbol(
        canvas: Canvas,
        symbolBmp: Bitmap,
        canvasSize: Int
    ) {
        val drawSize = (canvasSize * 0.62f).toInt()
        val offset = (canvasSize - drawSize) / 2f
        val destRect = RectF(offset, offset, offset + drawSize, offset + drawSize)

        val alphaMask = symbolBmp.extractAlpha()

        // Drop shadow for 3D depth
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(210, 0, 0, 0)
            maskFilter = BlurMaskFilter(6f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 4f, destRect.top + 6f, destRect.right + 4f, destRect.bottom + 6f),
            shadowPaint
        )

        // Electric cyan & violet rim bounce behind the sculpted metal
        val cyanRim = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(155, 34, 211, 238)
            maskFilter = BlurMaskFilter(4f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left - 2f, destRect.top - 1.5f, destRect.right - 2f, destRect.bottom - 1.5f),
            cyanRim
        )

        val violetRim = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(150, 139, 92, 246)
            maskFilter = BlurMaskFilter(4f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 2.5f, destRect.top + 2.5f, destRect.right + 2.5f, destRect.bottom + 2.5f),
            violetRim
        )

        // Sculpted metallic liquid-silver fill preserving internal shading details
        val sculpted = Bitmap.createBitmap(drawSize, drawSize, Bitmap.Config.ARGB_8888)
        val sCanvas = Canvas(sculpted)

        // Convert original foreground to high-contrast silver-gray preserving detail
        // Even pure black or colorful third-party logos map into rich metallic titanium tones
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                0.21f, 0.41f, 0.08f, 0f, 74f,
                0.21f, 0.41f, 0.08f, 0f, 80f,
                0.21f, 0.41f, 0.08f, 0f, 92f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(contrastMatrix)
        }
        sCanvas.drawBitmap(symbolBmp, null, RectF(0f, 0f, drawSize.toFloat(), drawSize.toFloat()), basePaint)

        // Apply diagonal brushed-titanium chrome gradient onto opaque pixels
        val chromeGradientPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            shader = LinearGradient(
                0f,
                0f,
                drawSize.toFloat(),
                drawSize.toFloat(),
                intArrayOf(
                    Color.argb(175, 255, 255, 255),
                    Color.argb(120, 203, 213, 225),
                    Color.argb(145, 71, 85, 105),
                    Color.argb(165, 226, 232, 240),
                    Color.argb(140, 103, 232, 249)
                ),
                floatArrayOf(0f, 0.25f, 0.54f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        sCanvas.drawRect(0f, 0f, drawSize.toFloat(), drawSize.toFloat(), chromeGradientPaint)

        // Top-left crisp specular highlight
        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(165, 255, 255, 255)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left - 1.2f, destRect.top - 1.2f, destRect.right - 1.2f, destRect.bottom - 1.2f),
            highlightPaint
        )
        canvas.drawBitmap(sculpted, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        sculpted.recycle()
        alphaMask.recycle()
    }

    private fun drawMetallicFramedArtwork(
        canvas: Canvas,
        artworkBmp: Bitmap,
        canvasSize: Int
    ) {
        val inset = canvasSize * 0.16f
        val innerRect = RectF(inset, inset, canvasSize - inset, canvasSize - inset)
        val innerRadius = canvasSize * 0.16f
        val clipPath = Path().apply {
            addRoundRect(innerRect, innerRadius, innerRadius, Path.Direction.CW)
        }

        canvas.save()
        canvas.clipPath(clipPath)
        val coolMetalMatrix = ColorMatrix().apply { setSaturation(0.28f) }
        val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(coolMetalMatrix)
        }
        canvas.drawBitmap(artworkBmp, null, innerRect, artPaint)

        val tintOverlay = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                innerRect.left,
                innerRect.top,
                innerRect.right,
                innerRect.bottom,
                Color.argb(55, 34, 211, 238),
                Color.argb(65, 139, 92, 246),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(innerRect, tintOverlay)
        canvas.restore()
    }

    /**
     * Genuine 3D height-field & Blinn-Phong molten gold relief shader:
     * inflates any app symbol into a volumetric carved 3D liquid-gold sculpture with smooth
     * curved normals, deep crevices, brushed metallic reflections, and cast obsidian shadows.
     */
    private fun drawSculptedLiquidGoldSymbol(
        canvas: Canvas,
        symbolBmp: Bitmap,
        canvasSize: Int,
        hashShift: Float
    ) {
        val drawSize = (canvasSize * 0.60f).toInt()
        val offset = (canvasSize - drawSize) / 2f
        val destRect = RectF(offset, offset, offset + drawSize, offset + drawSize)

        val alphaMask = symbolBmp.extractAlpha()

        // 1. Deep cast shadow onto smoked obsidian glass cavity
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(235, 0, 0, 0)
            maskFilter = BlurMaskFilter(7f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 4.2f, destRect.top + 6.5f, destRect.right + 4.2f, destRect.bottom + 6.5f),
            shadowPaint
        )

        // Subtle warm molten-gold ambient bounce halo underneath sculpture
        val goldBouncePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(72, 212, 175, 55)
            maskFilter = BlurMaskFilter(5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(alphaMask, null, destRect, goldBouncePaint)

        // 2. Resample foreground symbol cleanly to drawSize x drawSize
        val srcScaled = Bitmap.createScaledBitmap(symbolBmp, drawSize, drawSize, true)
        val nPixels = drawSize * drawSize
        val srcPx = IntArray(nPixels)
        srcScaled.getPixels(srcPx, 0, drawSize, 0, 0, drawSize, drawSize)
        if (srcScaled !== symbolBmp && !srcScaled.isRecycled) srcScaled.recycle()

        // Distance transform inside opaque alpha (forward + backward Chamfer passes)
        val dist = FloatArray(nPixels)
        val luma = FloatArray(nPixels)
        val maxDist = 18f
        for (i in 0 until nPixels) {
            val px = srcPx[i]
            val a = (px ushr 24) and 0xFF
            if (a > 24) {
                dist[i] = maxDist
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                luma[i] = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            } else {
                dist[i] = 0f
            }
        }
        for (y in 1 until drawSize - 1) {
            val row = y * drawSize
            for (x in 1 until drawSize - 1) {
                val idx = row + x
                if (dist[idx] > 0f) {
                    val dUp = dist[idx - drawSize] + 1f
                    val dLeft = dist[idx - 1] + 1f
                    val dDiag = dist[idx - drawSize - 1] + 1.414f
                    dist[idx] = min(dist[idx], min(dUp, min(dLeft, dDiag)))
                }
            }
        }
        for (y in drawSize - 2 downTo 1) {
            val row = y * drawSize
            for (x in drawSize - 2 downTo 1) {
                val idx = row + x
                if (dist[idx] > 0f) {
                    val dDown = dist[idx + drawSize] + 1f
                    val dRight = dist[idx + 1] + 1f
                    val dDiag = dist[idx + drawSize + 1] + 1.414f
                    dist[idx] = min(dist[idx], min(dDown, min(dRight, dDiag)))
                }
            }
        }

        // Build smooth volumetric 3D height field H = pillow(dist) + internal luminance relief
        val rawH = FloatArray(nPixels)
        for (i in 0 until nPixels) {
            if (dist[i] > 0f) {
                val normD = (dist[i] / 9.5f).coerceIn(0f, 1f)
                val pillow = sqrt(normD * (2f - normD))
                rawH[i] = pillow * 0.78f + luma[i] * 0.28f
            }
        }
        val smoothH = FloatArray(nPixels)
        for (y in 1 until drawSize - 1) {
            val row = y * drawSize
            for (x in 1 until drawSize - 1) {
                val idx = row + x
                smoothH[idx] = (
                    rawH[idx - drawSize - 1] + 2f * rawH[idx - drawSize] + rawH[idx - drawSize + 1] +
                        2f * rawH[idx - 1] + 4f * rawH[idx] + 2f * rawH[idx + 1] +
                        rawH[idx + drawSize - 1] + 2f * rawH[idx + drawSize] + rawH[idx + drawSize + 1]
                    ) / 16f
            }
        }

        // Shade every pixel with 3D surface normals, brushed anisotropic gold reflection & Blinn-Phong highlights
        val outPx = IntArray(nPixels)
        val angleShift = hashShift * 0.55f
        for (y in 0 until drawSize) {
            val row = y * drawSize
            val yUp = max(0, y - 1) * drawSize
            val yDn = min(drawSize - 1, y + 1) * drawSize
            for (x in 0 until drawSize) {
                val idx = row + x
                val a = (srcPx[idx] ushr 24) and 0xFF
                if (a < 8) continue

                val xL = max(0, x - 1)
                val xR = min(drawSize - 1, x + 1)
                val dhdx = (smoothH[row + xR] - smoothH[row + xL]) * 4.4f
                val dhdy = (smoothH[yDn + x] - smoothH[yUp + x]) * 4.4f

                val invLen = 1f / sqrt(dhdx * dhdx + dhdy * dhdy + 1f)
                val nx = -dhdx * invLen
                val ny = -dhdy * invLen
                val nz = invLen

                // Studio key light (top-left) + warm secondary bounce (bottom-right)
                val diffKey = max(0f, nx * -0.58f + ny * -0.64f + nz * 0.50f)
                val diffRim = max(0f, nx * 0.54f + ny * 0.56f + nz * 0.44f)

                // Crisp specular highlight peaks
                val specKey = (nx * -0.34f + ny * -0.38f + nz * 0.86f).coerceAtLeast(0f).pow(24f)
                val specBounce = (nx * 0.34f + ny * 0.36f + nz * 0.86f).coerceAtLeast(0f).pow(20f)

                // Reflected studio reflection band pattern (gives liquid gold liquid-metal flow)
                val rx = nx * 1.4f + (x.toFloat() / drawSize - 0.5f) * 0.45f + angleShift
                val ry = ny * 1.4f + (y.toFloat() / drawSize - 0.5f) * 0.45f
                val studioBand = 0.5f + 0.5f * cos((rx * 1.15f + ry * 1.25f) * 4.2f)

                // Grazing Fresnel catchlight on curved edges
                val fresnel = (1f - nz).pow(2.1f) * 0.45f

                val energy = (
                    0.18f +
                        0.46f * diffKey +
                        0.22f * diffRim +
                        0.18f * studioBand +
                        fresnel +
                        0.72f * specKey +
                        0.38f * specBounce +
                        luma[idx] * 0.14f
                    ).coerceIn(0.08f, 1.0f)

                val rgb = sampleGoldRampRgb(energy)
                outPx[idx] = Color.argb(a, rgb[0], rgb[1], rgb[2])
            }
        }

        val sculpted = Bitmap.createBitmap(drawSize, drawSize, Bitmap.Config.ARGB_8888)
        sculpted.setPixels(outPx, 0, drawSize, 0, 0, drawSize, drawSize)
        canvas.drawBitmap(sculpted, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        sculpted.recycle()
        alphaMask.recycle()
    }

    private fun drawGoldMetallicFramedArtwork(
        canvas: Canvas,
        artworkBmp: Bitmap,
        canvasSize: Int,
        hashShift: Float
    ) {
        val inset = canvasSize * 0.17f
        val innerRect = RectF(inset, inset, canvasSize - inset, canvasSize - inset)
        val innerRadius = canvasSize * 0.16f
        val clipPath = Path().apply {
            addRoundRect(innerRect, innerRadius, innerRadius, Path.Direction.CW)
        }

        canvas.save()
        canvas.clipPath(clipPath)
        val goldContrastMatrix = ColorMatrix().apply {
            setSaturation(0.18f)
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        1.15f, 0f, 0f, 0f, 10f,
                        0f, 0.96f, 0f, 0f, 4f,
                        0f, 0f, 0.52f, 0f, -8f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(goldContrastMatrix)
        }
        canvas.drawBitmap(artworkBmp, null, innerRect, artPaint)

        val moltenGoldTint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                innerRect.left + hashShift * 40f,
                innerRect.top,
                innerRect.right - hashShift * 40f,
                innerRect.bottom,
                intArrayOf(
                    Color.argb(62, 255, 243, 176),
                    Color.argb(85, 212, 175, 55),
                    Color.argb(95, 120, 85, 19)
                ),
                floatArrayOf(0f, 0.46f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(innerRect, moltenGoldTint)
        canvas.restore()

        val innerBevelStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.2f
            shader = LinearGradient(
                innerRect.left,
                innerRect.top,
                innerRect.right,
                innerRect.bottom,
                intArrayOf(
                    Color.argb(235, 255, 243, 176),
                    Color.argb(165, 212, 175, 55),
                    Color.argb(190, 120, 85, 19),
                    Color.argb(210, 255, 243, 176)
                ),
                floatArrayOf(0f, 0.34f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(clipPath, innerBevelStroke)
    }

    private fun buildIconSourcePath(pack: ParsedPack, fileName: String): String {
        val cleanName = fileName.substringAfterLast('/')
        return if (pack.isAsset) {
            "${pack.folderPath}/icons/$cleanName"
        } else {
            File(File(pack.folderPath, "icons"), cleanName).absolutePath
        }
    }

    private fun loadAllManagedPacks(): Map<String, ParsedPack> {
        cachedManagedPacks?.let { return it }
        val discovered = linkedMapOf<String, ParsedPack>()

        val assetFolders = try {
            context.assets.list("icon_packs")?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }

        assetFolders.forEach { folder ->
            val manifestPath = "icon_packs/$folder/manifest.json"
            val raw = try {
                context.assets.open(manifestPath).bufferedReader().use { it.readText() }
            } catch (_: Exception) {
                null
            }
            if (raw != null) {
                parseManifestJson(
                    raw = raw,
                    isAsset = true,
                    folderKey = folder,
                    folderPath = "icon_packs/$folder"
                )?.let { discovered[it.info.id] = it }
            }
        }

        val dirs = importedRootDir.listFiles()?.filter { dir ->
            dir.isDirectory &&
                !dir.name.startsWith(".") &&
                !dir.name.contains(".staging_") &&
                !dir.name.contains(".backup_")
        }.orEmpty()
        dirs.forEach { dir ->
            val manifestFile = File(dir, "manifest.json")
            if (manifestFile.exists()) {
                val raw = try {
                    manifestFile.readText()
                } catch (_: Exception) {
                    null
                }
                if (raw != null) {
                    parseManifestJson(
                        raw = raw,
                        isAsset = false,
                        folderKey = dir.name,
                        folderPath = dir.absolutePath
                    )?.let { discovered[it.info.id] = it }
                }
            }
        }

        cachedManagedPacks = discovered
        return discovered
    }

    private fun parseManifestJson(
        raw: String,
        isAsset: Boolean,
        folderKey: String,
        folderPath: String
    ): ParsedPack? {
        return try {
            val json = JSONObject(raw)
            val rawId = json.optString("id").ifBlank { folderKey }
                .removePrefix(IconPackInfo.ASSET_PACK_PREFIX)
                .removePrefix(IconPackInfo.IMPORTED_PACK_PREFIX)
            val prefix = if (isAsset) IconPackInfo.ASSET_PACK_PREFIX else IconPackInfo.IMPORTED_PACK_PREFIX
            val packId = "$prefix$rawId"

            val title = json.optString("title").ifBlank {
                json.optString("name").ifBlank { rawId }
            }
            val subtitle = json.optString("subtitle")
            val resCtx = localizedCtx()
            val author = json.optString("author").ifBlank {
                if (isAsset) resCtx.getString(R.string.icon_pack_author_studio)
                else resCtx.getString(R.string.icon_pack_author_imported)
            }
            val version = json.optString("version").ifBlank { "1.0.0" }
            val fallbackStyle = json.optString("fallbackStyle").ifBlank { "titanium_liquid" }

            val entries = mutableListOf<PackIconEntry>()
            val pkgMap = mutableMapOf<String, String>()
            val iconsArray = json.optJSONArray("icons")
            if (iconsArray != null) {
                for (i in 0 until iconsArray.length()) {
                    val item = iconsArray.optJSONObject(i) ?: continue
                    val key = item.optString("key")
                    val label = item.optString("label").ifBlank { key }
                    val fileName = item.optString("file").substringAfterLast('/')
                    if (fileName.isBlank()) continue

                    val packages = mutableSetOf<String>()
                    val pkgArr = item.optJSONArray("packages")
                    if (pkgArr != null) {
                        for (p in 0 until pkgArr.length()) {
                            val pkg = pkgArr.optString(p).trim().lowercase()
                            if (pkg.isNotEmpty()) {
                                packages.add(pkg)
                                pkgMap[pkg] = fileName
                            }
                        }
                    }

                    val keywords = mutableListOf<String>()
                    val kwArr = item.optJSONArray("keywords")
                    if (kwArr != null) {
                        for (k in 0 until kwArr.length()) {
                            val kw = kwArr.optString(k).trim().lowercase()
                            if (kw.isNotEmpty()) keywords.add(kw)
                        }
                    }

                    entries.add(
                        PackIconEntry(
                            key = key.ifBlank { fileName.substringBeforeLast('.') },
                            label = label,
                            fileName = fileName,
                            packages = packages,
                            keywords = keywords
                        )
                    )
                }
            }

            val previewItems = mutableListOf<IconPackPreviewItem>()
            val previewArray = json.optJSONArray("previewFiles")
            if (previewArray != null) {
                for (i in 0 until previewArray.length()) {
                    val fileName = previewArray.optString(i).substringAfterLast('/')
                    if (fileName.isNotBlank()) {
                        val matched = entries.firstOrNull { it.fileName == fileName }
                        previewItems.add(
                            IconPackPreviewItem(
                                key = matched?.key ?: fileName.substringBeforeLast('.'),
                                label = matched?.label ?: fileName.substringBeforeLast('.'),
                                sourcePath = if (isAsset) {
                                    "$folderPath/icons/$fileName"
                                } else {
                                    File(File(folderPath, "icons"), fileName).absolutePath
                                },
                                isAsset = isAsset
                            )
                        )
                    }
                }
            }
            if (previewItems.isEmpty()) {
                entries.take(6).forEach { entry ->
                    previewItems.add(
                        IconPackPreviewItem(
                            key = entry.key,
                            label = entry.label,
                            sourcePath = if (isAsset) {
                                "$folderPath/icons/${entry.fileName}"
                            } else {
                                File(File(folderPath, "icons"), entry.fileName).absolutePath
                            },
                            isAsset = isAsset
                        )
                    )
                }
            }

            val info = IconPackInfo(
                id = packId,
                title = title,
                subtitle = subtitle,
                author = author,
                version = version,
                isBuiltIn = isAsset,
                kind = if (isAsset) IconPackKind.ILLUSTRATED_ASSET else IconPackKind.IMPORTED_PACK,
                assetFolder = if (isAsset) folderKey else null,
                storageDirName = if (!isAsset) folderKey else null,
                fallbackStyle = fallbackStyle,
                previewFiles = previewItems,
                iconCount = entries.size
            )
            ParsedPack(info, isAsset, folderPath, entries, pkgMap)
        } catch (_: Exception) {
            null
        }
    }

    private fun buildAutoManifestJson(
        packId: String,
        title: String,
        fileNames: List<String>
    ): JSONObject {
        val iconsArray = JSONArray()
        val previewFiles = JSONArray()

        val resCtx = localizedCtx()
        fileNames.forEachIndexed { idx, fileName ->
            val key = fileName.substringBeforeLast('.').lowercase()
            val mappedPackages = DEFAULT_KEY_PACKAGES[key].orEmpty()
            val mappedKeywords = DEFAULT_KEY_KEYWORDS[key] ?: listOf(key)
            val label = DEFAULT_KEY_LABELS[key]
                ?: DEFAULT_KEY_LABEL_RES[key]?.let { resCtx.getString(it) }
                ?: key.replaceFirstChar { it.uppercase() }

            val obj = JSONObject().apply {
                put("key", key)
                put("label", label)
                put("file", fileName)
                put("packages", JSONArray(mappedPackages))
                put("keywords", JSONArray(mappedKeywords))
            }
            iconsArray.put(obj)
            if (idx < 6) previewFiles.put(fileName)
        }

        return JSONObject().apply {
            put("id", packId)
            put("title", title)
            put("subtitle", resCtx.getString(R.string.icon_pack_imported_subtitle_format, fileNames.size))
            put("author", resCtx.getString(R.string.icon_pack_author_imported_local))
            put("version", "1.0.0")
            put("fallbackStyle", "titanium_liquid")
            put("previewFiles", previewFiles)
            put("icons", iconsArray)
        }
    }

    private fun resolveZipDisplayName(uri: Uri): String {
        var name = localizedCtx().getString(R.string.icon_pack_imported_default_name)
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val raw = cursor.getString(idx)
                        if (!raw.isNullOrBlank()) {
                            name = raw.substringBeforeLast('.')
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // fallback to default name
        }
        return name
    }

    private enum class LunaLightAccentMode {
        AMBER_SPARK,
        COPPER_DETAIL,
        DUAL_MICRO_SPARK,
        COOL_PURE
    }

    private data class LunaLightProfile(
        val mode: LunaLightAccentMode,
        val angleDeg: Float,
        val warmWeight: Float
    )

    private fun resolveLunaLightProfile(packageName: String): LunaLightProfile {
        val pkg = packageName.lowercase()
        val hash = abs(pkg.hashCode())
        val angles = floatArrayOf(-42f, 38f, 138f, -142f)
        val angleDeg = angles[hash % angles.size]

        val warmKeywords = listOf(
            "camera", "cam", "spotify", "music", "audio", "notes", "keep",
            "settings", "calendar", "instagram", "youtube", "mercadopago",
            "mercadolivre", "mercadolibre", "gallery", "photos", "clock",
            "alarm", "rar", "videoconverter"
        )
        val mode = if (warmKeywords.any { pkg.contains(it) }) {
            when (hash % 3) {
                0 -> LunaLightAccentMode.COPPER_DETAIL
                1 -> LunaLightAccentMode.AMBER_SPARK
                else -> LunaLightAccentMode.DUAL_MICRO_SPARK
            }
        } else {
            when (hash % 5) {
                0 -> LunaLightAccentMode.DUAL_MICRO_SPARK
                1, 2 -> LunaLightAccentMode.COPPER_DETAIL
                3 -> LunaLightAccentMode.AMBER_SPARK
                else -> LunaLightAccentMode.COOL_PURE
            }
        }

        val warmWeight = when (mode) {
            LunaLightAccentMode.DUAL_MICRO_SPARK -> 0.92f
            LunaLightAccentMode.COPPER_DETAIL -> 0.82f
            LunaLightAccentMode.AMBER_SPARK -> 0.78f
            LunaLightAccentMode.COOL_PURE -> 0.62f
        }
        return LunaLightProfile(mode = mode, angleDeg = angleDeg, warmWeight = warmWeight)
    }

    /**
     * Tema Luna — Entre Luz e Sombra | HILM:
     * Pure floating holographic light projections drawn with razor-thin luminous cyan (#00E5FF)
     * & electric blue (#398BFF) filaments transitioning diagonally to warm amber (#FFB45C) &
     * copper (#C47A48) over 100% transparency, wrapped by delicate elliptical orbital light wisps
     * and pinpoint starlight sparks.
     * ZERO spheres, ZERO glass lenses, ZERO metallic rings, ZERO thick borders or solid plates.
     */
    private fun renderUnifiedLunaHolographicIcon(
        cacheIdentity: String,
        packageName: String,
        fallback: Drawable
    ): Drawable {
        val size = 208
        val cacheKey = "luna_holo_v6:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly if disk entry is unreadable
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cx = size / 2f
        val cy = size / 2f

        val profile = resolveLunaLightProfile(packageName)

        // Gossamer elliptical orbital light trails behind & around the suspended symbol
        drawLunaOrbitalWisps(canvas, cx, cy, size, profile)

        // Curated minimalist light-drawn symbols for key apps
        if (drawLunaCuratedVectorSymbol(canvas, packageName.lowercase(), cx, cy, size * 0.70f, profile)) {
            drawLunaLightSparks(canvas, cx, cy, size, profile)
            bitmapCache.put(cacheKey, out)
            try {
                renderDiskCacheDir.mkdirs()
                FileOutputStream(diskFile).use { fos ->
                    out.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
            } catch (_: Exception) {
                // Disk cache write is best-effort
            }
            return BitmapDrawable(context.resources, out)
        }

        // Universal Thin-Line Holographic Light Extractor (Sobel + 1px NMS thinning):
        // Strips background plates, 3D spheres, thick borders, and solid surfaces completely,
        // projecting clean floating light filaments directly over transparency.
        val prepared = prepareForegroundSymbol(fallback, 152)
        val drawSize = (size * 0.74f).toInt()
        val offset = (size - drawSize) / 2f
        val destRect = RectF(offset, offset, offset + drawSize, offset + drawSize)

        val scaledSrc = Bitmap.createScaledBitmap(prepared.bitmap, drawSize, drawSize, true)
        val nPixels = drawSize * drawSize
        val srcPx = IntArray(nPixels)
        scaledSrc.getPixels(srcPx, 0, drawSize, 0, 0, drawSize, drawSize)
        if (scaledSrc !== prepared.bitmap && !scaledSrc.isRecycled) scaledSrc.recycle()

        if (!prepared.isIsolatedSilhouette) {
            val half = drawSize * 0.5f
            val cornerR = drawSize * 0.24f
            val innerBox = half - cornerR
            for (y in 0 until drawSize) {
                val dy = abs(y + 0.5f - half) - innerBox
                val row = y * drawSize
                for (x in 0 until drawSize) {
                    val dx = abs(x + 0.5f - half) - innerBox
                    val ox = max(dx, 0f)
                    val oy = max(dy, 0f)
                    val sdf = sqrt(ox * ox + oy * oy) + min(max(dx, dy), 0f) - cornerR
                    if (sdf > 0.8f) {
                        srcPx[row + x] = Color.TRANSPARENT
                    } else if (sdf > -0.8f) {
                        val px = srcPx[row + x]
                        val aa = ((0.8f - sdf) / 1.6f).coerceIn(0f, 1f)
                        val newA = (((px ushr 24) and 0xFF) * aa).toInt().coerceIn(0, 255)
                        srcPx[row + x] = (px and 0x00FFFFFF) or (newA shl 24)
                    }
                }
            }
        }

        val srcA = FloatArray(nPixels)
        val srcR = FloatArray(nPixels)
        val srcG = FloatArray(nPixels)
        val srcB = FloatArray(nPixels)
        var opaqueCount = 0
        var sumLuma = 0f

        for (i in 0 until nPixels) {
            val px = srcPx[i]
            val a = ((px ushr 24) and 0xFF) / 255f
            srcA[i] = a
            if (a > 0.10f) {
                opaqueCount++
                val r = ((px ushr 16) and 0xFF).toFloat()
                val g = ((px ushr 8) and 0xFF).toFloat()
                val b = (px and 0xFF).toFloat()
                srcR[i] = r
                srcG[i] = g
                srcB[i] = b
                sumLuma += (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            }
        }

        if (opaqueCount == 0) {
            if (!prepared.bitmap.isRecycled) prepared.bitmap.recycle()
            bitmapCache.put(cacheKey, out)
            return BitmapDrawable(context.resources, out)
        }

        val avgLuma = sumLuma / opaqueCount.toFloat()
        val opaqueRatio = opaqueCount.toFloat() / nPixels.toFloat()

        // Step 1: Separate outer perimeter (card silhouette) from internal symbol edges
        val isOuterBoundary = BooleanArray(nPixels)
        val internalMag = FloatArray(nPixels)
        val alphaEdgeMag = FloatArray(nPixels)
        val gradAngle = FloatArray(nPixels)
        var internalStrongCount = 0
        var outerBoundaryCount = 0

        val minColorGrad = if (avgLuma < 0.36f) 48f else 72f

        for (y in 1 until drawSize - 1) {
            val row = y * drawSize
            val rowU = (y - 1) * drawSize
            val rowD = (y + 1) * drawSize
            for (x in 1 until drawSize - 1) {
                val idx = row + x
                val aC = srcA[idx]
                if (aC < 0.08f) continue

                val nearTransparent =
                    srcA[idx - 1] < 0.14f || srcA[idx + 1] < 0.14f ||
                        srcA[rowU + x] < 0.14f || srcA[rowD + x] < 0.14f ||
                        x <= 2 || y <= 2 || x >= drawSize - 3 || y >= drawSize - 3

                // Sobel alpha gradient
                val agx = -srcA[rowU + x - 1] + srcA[rowU + x + 1] -
                    2f * srcA[idx - 1] + 2f * srcA[idx + 1] -
                    srcA[rowD + x - 1] + srcA[rowD + x + 1]
                val agy = -srcA[rowU + x - 1] - 2f * srcA[rowU + x] - srcA[rowU + x + 1] +
                    srcA[rowD + x - 1] + 2f * srcA[rowD + x] + srcA[rowD + x + 1]
                val aMag = sqrt(agx * agx + agy * agy) / 4f

                if (nearTransparent) {
                    isOuterBoundary[idx] = true
                    outerBoundaryCount++
                    alphaEdgeMag[idx] = aMag.coerceIn(0f, 1f)
                    gradAngle[idx] = atan2(agy, agx)
                }

                // Only measure interior RGB Sobel when all 3x3 neighbors are reasonably opaque
                val allOpaque = srcA[rowU + x - 1] > 0.35f && srcA[rowU + x] > 0.35f && srcA[rowU + x + 1] > 0.35f &&
                    srcA[idx - 1] > 0.35f && srcA[idx + 1] > 0.35f &&
                    srcA[rowD + x - 1] > 0.35f && srcA[rowD + x] > 0.35f && srcA[rowD + x + 1] > 0.35f

                if (allOpaque) {
                    val rgx = -srcR[rowU + x - 1] + srcR[rowU + x + 1] -
                        2f * srcR[idx - 1] + 2f * srcR[idx + 1] -
                        srcR[rowD + x - 1] + srcR[rowD + x + 1]
                    val rgy = -srcR[rowU + x - 1] - 2f * srcR[rowU + x] - srcR[rowU + x + 1] +
                        srcR[rowD + x - 1] + 2f * srcR[rowD + x] + srcR[rowD + x + 1]

                    val ggx = -srcG[rowU + x - 1] + srcG[rowU + x + 1] -
                        2f * srcG[idx - 1] + 2f * srcG[idx + 1] -
                        srcG[rowD + x - 1] + srcG[rowD + x + 1]
                    val ggy = -srcG[rowU + x - 1] - 2f * srcG[rowU + x] - srcG[rowU + x + 1] +
                        srcG[rowD + x - 1] + 2f * srcG[rowD + x] + srcG[rowD + x + 1]

                    val bgx = -srcB[rowU + x - 1] + srcB[rowU + x + 1] -
                        2f * srcB[idx - 1] + 2f * srcB[idx + 1] -
                        srcB[rowD + x - 1] + srcB[rowD + x + 1]
                    val bgy = -srcB[rowU + x - 1] - 2f * srcB[rowU + x] - srcB[rowU + x + 1] +
                        srcB[rowD + x - 1] + 2f * srcB[rowD + x] + srcB[rowD + x + 1]

                    val mR = sqrt(rgx * rgx + rgy * rgy)
                    val mG = sqrt(ggx * ggx + ggy * ggy)
                    val mB = sqrt(bgx * bgx + bgy * bgy)

                    val maxC = max(mR, max(mG, mB))
                    if (maxC >= minColorGrad) {
                        val norm = ((maxC - minColorGrad) / 320f).coerceIn(0f, 1f)
                        internalMag[idx] = norm
                        // Dominant channel determines clean normal angle for 1px NMS thinning
                        val (dxC, dyC) = when (maxC) {
                            mR -> rgx to rgy
                            mG -> ggx to ggy
                            else -> bgx to bgy
                        }
                        gradAngle[idx] = atan2(dyC, dxC)
                        if (norm > 0.22f) internalStrongCount++
                    }
                }
            }
        }

        // Suppress enclosing card outline whenever the app icon wraps an inner symbol inside a card/circle
        val hasEnclosingPlate = !prepared.isIsolatedSilhouette ||
            (opaqueRatio > 0.44f && internalStrongCount > max(32, (outerBoundaryCount * 0.35f).toInt()))

        val rawEdge = FloatArray(nPixels)
        for (i in 0 until nPixels) {
            rawEdge[i] = if (hasEnclosingPlate) {
                internalMag[i]
            } else {
                max(internalMag[i], alphaEdgeMag[i] * 0.92f)
            }
        }

        // Step 2: 1-pixel Non-Maximum Suppression -> razor-thin crisp light filaments (zero thick borders)
        val nmsEdge = FloatArray(nPixels)
        for (y in 2 until drawSize - 2) {
            val row = y * drawSize
            for (x in 2 until drawSize - 2) {
                val idx = row + x
                val m = rawEdge[idx]
                if (m < 0.14f) continue

                var deg = Math.toDegrees(gradAngle[idx].toDouble()).toFloat()
                if (deg < 0f) deg += 180f

                val (n1, n2) = when {
                    deg < 22.5f || deg >= 157.5f -> rawEdge[idx - 1] to rawEdge[idx + 1]
                    deg < 67.5f -> rawEdge[(y - 1) * drawSize + x - 1] to rawEdge[(y + 1) * drawSize + x + 1]
                    deg < 112.5f -> rawEdge[(y - 1) * drawSize + x] to rawEdge[(y + 1) * drawSize + x]
                    else -> rawEdge[(y - 1) * drawSize + x + 1] to rawEdge[(y + 1) * drawSize + x - 1]
                }

                if (m >= n1 && m >= n2) {
                    nmsEdge[idx] = m
                }
            }
        }

        // Step 3: Anti-aliased 1.5px light filament spread so thin lines remain crisp & recognizable at small sizes
        val lightMap = FloatArray(nPixels)
        for (y in 2 until drawSize - 2) {
            val row = y * drawSize
            for (x in 2 until drawSize - 2) {
                val idx = row + x
                val peak = nmsEdge[idx]
                if (peak <= 0f) continue
                val boostedPeak = (0.58f + 0.42f * peak).coerceIn(0f, 1f)
                if (boostedPeak > lightMap[idx]) lightMap[idx] = boostedPeak
                val wing = boostedPeak * 0.48f
                val neighbors = intArrayOf(idx - 1, idx + 1, idx - drawSize, idx + drawSize)
                for (nb in neighbors) {
                    if (wing > lightMap[nb]) lightMap[nb] = wing
                }
            }
        }

        // Fallback safety for pure flat low-contrast shapes: project outer 1.5px light outline
        var activeLightCount = 0
        for (v in lightMap) if (v > 0.2f) activeLightCount++
        if (activeLightCount < 24) {
            for (i in 0 until nPixels) {
                if (isOuterBoundary[i] && alphaEdgeMag[i] > 0.15f) {
                    lightMap[i] = max(lightMap[i], (0.65f + 0.35f * alphaEdgeMag[i]).coerceIn(0f, 1f))
                }
            }
        }

        val outPx = IntArray(nPixels)
        val glowPx = IntArray(nPixels)
        val warmGlowPx = IntArray(nPixels)

        val angleRad = Math.toRadians(profile.angleDeg.toDouble())
        val ux = cos(angleRad).toFloat()
        val uy = sin(angleRad).toFloat()
        val invHalf = 1f / max(1f, drawSize * 0.5f)

        for (y in 0 until drawSize) {
            val row = y * drawSize
            val ny = (y - drawSize * 0.5f) * invHalf
            for (x in 0 until drawSize) {
                val idx = row + x
                val intensity = lightMap[idx]
                if (intensity <= 0.04f) continue

                val nx = (x - drawSize * 0.5f) * invHalf
                val dir = (((nx * ux + ny * uy) + 0.08f) / 1.08f).coerceIn(0f, 1f)

                val outA = (intensity * 252f).toInt().coerceIn(0, 255)
                // Primary light spectrum: #398BFF electric blue -> #00E5FF cyan -> #E4FAFF luminous core
                val coreMix = ((intensity - 0.58f) / 0.42f).coerceIn(0f, 1f)
                val baseR = (57f * (1f - intensity) + 228f * coreMix).toInt().coerceIn(0, 255)
                val baseG = (145f + 104f * intensity).toInt().coerceIn(0, 255)
                val baseB = 255

                // Smooth diagonal warm light transition (#FFB45C amber -> #C47A48 copper)
                val warmMix = if (dir > 0.14f) {
                    val t = ((dir - 0.14f) / 0.86f)
                    (t * t * profile.warmWeight * 0.94f).coerceIn(0f, 0.94f)
                } else {
                    0f
                }

                if (warmMix > 0.08f) {
                    val copperRatio = ((dir - 0.62f) / 0.38f).coerceIn(0f, 1f)
                    val wR = 255f + (196f - 255f) * copperRatio
                    val wG = 180f + (122f - 180f) * copperRatio
                    val wB = 92f + (72f - 92f) * copperRatio
                    val fR = (baseR * (1f - warmMix) + wR * warmMix).toInt().coerceIn(0, 255)
                    val fG = (baseG * (1f - warmMix) + wG * warmMix).toInt().coerceIn(0, 255)
                    val fB = (baseB * (1f - warmMix) + wB * warmMix).toInt().coerceIn(0, 255)
                    outPx[idx] = Color.argb(outA, fR, fG, fB)
                    warmGlowPx[idx] = Color.argb((outA * warmMix).toInt().coerceIn(0, 255), wR.toInt(), wG.toInt(), wB.toInt())
                } else {
                    outPx[idx] = Color.argb(outA, baseR, baseG, baseB)
                }
                glowPx[idx] = Color.argb((outA * 0.85f).toInt().coerceIn(0, 255), 0, 229, 255)
            }
        }

        // Discreet soft light halo radiating directly from the thin light strokes
        val glowBmp = Bitmap.createBitmap(drawSize, drawSize, Bitmap.Config.ARGB_8888)
        glowBmp.setPixels(glowPx, 0, drawSize, 0, 0, drawSize, drawSize)
        val glowAlpha = glowBmp.extractAlpha()

        val blueAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(72, 57, 139, 255)
            maskFilter = BlurMaskFilter(7.5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(glowAlpha, null, destRect, blueAuraPaint)

        val cyanHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(122, 0, 229, 255)
            maskFilter = BlurMaskFilter(3.2f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(glowAlpha, null, destRect, cyanHaloPaint)

        glowAlpha.recycle()
        glowBmp.recycle()

        if (profile.warmWeight > 0f) {
            val warmGlowBmp = Bitmap.createBitmap(drawSize, drawSize, Bitmap.Config.ARGB_8888)
            warmGlowBmp.setPixels(warmGlowPx, 0, drawSize, 0, 0, drawSize, drawSize)
            val warmGlowAlpha = warmGlowBmp.extractAlpha()
            val warmHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.argb(105, 196, 122, 72)
                maskFilter = BlurMaskFilter(4.0f, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawBitmap(warmGlowAlpha, null, destRect, warmHaloPaint)
            warmGlowAlpha.recycle()
            warmGlowBmp.recycle()
        }

        val holoBmp = Bitmap.createBitmap(drawSize, drawSize, Bitmap.Config.ARGB_8888)
        holoBmp.setPixels(outPx, 0, drawSize, 0, 0, drawSize, drawSize)
        canvas.drawBitmap(holoBmp, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        holoBmp.recycle()

        drawLunaLightSparks(canvas, cx, cy, size, profile)

        if (!prepared.bitmap.isRecycled) {
            prepared.bitmap.recycle()
        }

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Disk cache write is best-effort
        }
        return BitmapDrawable(context.resources, out)
    }

    /**
     * MAYA — Holographic Presence icon language:
     * Solid, sculptural technological ceramic chassis in matte-satin dark graphite (#131720 / #1E2534),
     * machined inner chamfer well, brushed golden-honey (#F5B942) & copper (#C47A48) metallic
     * trim and corner rivets, electric-blue (#2563EB / #38BDF8) fine circuit traces, and a
     * solid sculpted golden-honey/copper ceramic inlay foreground symbol.
     * Deliberately NOT translucent glass or liquid metal.
     */
    private fun renderUnifiedMayaCeramicIcon(
        cacheIdentity: String,
        packageName: String,
        fallback: Drawable
    ): Drawable {
        val size = 192
        val cacheKey = "maya_ceramic_v3:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly if disk entry was corrupted
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val margin = size * 0.06f
        val outerRect = RectF(margin, margin, size - margin, size - margin)
        val outerRadius = size * 0.22f
        val outerPath = Path().apply {
            addRoundRect(outerRect, outerRadius, outerRadius, Path.Direction.CW)
        }

        // 1. Soft elevation shadow underneath solid architectural ceramic block
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(195, 0, 0, 0)
            maskFilter = BlurMaskFilter(5.5f, BlurMaskFilter.Blur.NORMAL)
        }
        val shadowRect = RectF(outerRect).apply { offset(0f, 3.5f) }
        canvas.drawRoundRect(shadowRect, outerRadius, outerRadius, shadowPaint)

        // 2. Solid opaque matte-satin dark graphite ceramic slab
        val ceramicPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                outerRect.left,
                outerRect.top,
                outerRect.right,
                outerRect.bottom,
                intArrayOf(
                    Color.parseColor("#252C3B"),
                    Color.parseColor("#141923"),
                    Color.parseColor("#0B0E14")
                ),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(outerPath, ceramicPaint)

        // Subtle satin ceramic top-left sheen
        val satinSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                outerRect.left + outerRect.width() * 0.24f,
                outerRect.top + outerRect.height() * 0.20f,
                outerRect.width() * 0.72f,
                intArrayOf(Color.argb(42, 255, 228, 158), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.save()
        canvas.clipPath(outerPath)
        canvas.drawRect(outerRect, satinSheenPaint)
        canvas.restore()

        // 3. Machined inner recessed well in deep graphite
        val wellInset = size * 0.132f
        val wellRect = RectF(wellInset, wellInset, size - wellInset, size - wellInset)
        val wellRadius = size * 0.155f
        val wellPath = Path().apply {
            addRoundRect(wellRect, wellRadius, wellRadius, Path.Direction.CW)
        }
        val wellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                wellRect.left,
                wellRect.top,
                wellRect.right,
                wellRect.bottom,
                intArrayOf(
                    Color.parseColor("#0A0E16"),
                    Color.parseColor("#121722"),
                    Color.parseColor("#1B2230")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(wellPath, wellPaint)

        // Inner well golden-copper chamfer edge
        val wellBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.0f
            shader = LinearGradient(
                wellRect.left,
                wellRect.top,
                wellRect.right,
                wellRect.bottom,
                intArrayOf(
                    Color.argb(180, 196, 122, 72),
                    Color.argb(105, 37, 99, 235),
                    Color.argb(205, 245, 185, 66)
                ),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(wellPath, wellBorderPaint)

        // 4. Sculpted metallic golden-honey outer bezel
        val outerTrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4.2f
            shader = LinearGradient(
                outerRect.left,
                outerRect.top,
                outerRect.right,
                outerRect.bottom,
                intArrayOf(
                    Color.parseColor("#FFE49E"),
                    Color.parseColor("#F5B942"),
                    Color.parseColor("#C47A48"),
                    Color.parseColor("#F5B942")
                ),
                floatArrayOf(0f, 0.35f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(outerPath, outerTrimPaint)

        // 5. Fine electric-blue technological circuit traces + copper rivets on top/bottom ceramic rails
        val tracePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
            strokeCap = Paint.Cap.ROUND
            color = Color.parseColor("#38BDF8")
        }
        val topY = margin + (wellInset - margin) * 0.5f
        val botY = size - margin - (wellInset - margin) * 0.5f
        val leftX = margin + outerRadius * 0.62f
        val rightX = size - margin - outerRadius * 0.62f
        canvas.drawLine(leftX + 12f, topY, size * 0.42f, topY, tracePaint)
        canvas.drawLine(size * 0.58f, botY, rightX - 12f, botY, tracePaint)

        val rivetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C47A48")
        }
        val rivetHiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFE49E")
        }
        val rivets = arrayOf(
            leftX to topY,
            rightX to topY,
            leftX to botY,
            rightX to botY
        )
        for ((rx, ry) in rivets) {
            canvas.drawCircle(rx, ry, 2.8f, rivetPaint)
            canvas.drawCircle(rx - 0.6f, ry - 0.6f, 1.1f, rivetHiPaint)
        }

        // 6. Sculpted 3D golden-honey & copper technological ceramic miniature foreground object
        if (!drawMayaCuratedCeramicSymbol(canvas, packageName.lowercase(), size)) {
            val prepared = prepareForegroundSymbol(fallback, 136)
            if (prepared.isIsolatedSilhouette) {
                drawSculptedMayaCeramicSymbol(canvas, prepared.bitmap, size)
            } else {
                drawMayaCeramicFramedArtwork(canvas, prepared.bitmap, size)
            }
            if (!prepared.bitmap.isRecycled) {
                prepared.bitmap.recycle()
            }
        }

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Disk cache write is best-effort
        }
        return BitmapDrawable(context.resources, out)
    }

    /**
     * Bespoke 3D technological ceramic + brushed gold/copper + graphite sculptures for the 20
     * requested apps whose original adaptive/legacy layers lose identity under generic extraction.
     * All other apps remain untouched via the existing universal 3D ceramic relief shader.
     */
    private fun drawMayaCuratedCeramicSymbol(
        canvas: Canvas,
        pkg: String,
        size: Int
    ): Boolean {
        val kind = when {
            pkg.contains("andftp") -> "andftp"
            pkg.contains("calendar") -> "calendar"
            pkg.contains("camera") && !pkg.contains("scanner") -> "camera"
            pkg == "com.android.chrome" || pkg.contains(".chrome") -> "chrome"
            pkg.contains("color.note") || pkg.contains("colornote") || pkg.contains("socialnmobile") -> "colornote"
            pkg == "com.android.settings" || pkg.endsWith(".settings") || pkg.contains("android.settings") -> "settings"
            pkg.contains("videoconverter") || pkg.contains("video.converter") || pkg.contains("video_converter") ||
                pkg.contains("mp4converter") || pkg.contains("media.converter") -> "videoconverter"
            pkg.contains("filemanager") || pkg.contains("file.manager") || pkg.contains("fileexplorer") ||
                pkg.contains("file.explorer") || pkg.contains("estrongs") || pkg.contains("solidexplorer") ||
                pkg.contains("fxfile") -> "filemanager"
            pkg.contains("kodi") || pkg.contains("xbmc") -> "kodi"
            pkg == "com.google.android.apps.maps" || pkg.contains("apps.maps") -> "maps"
            pkg.contains("mercadolibre") || pkg.contains("mercadolivre") -> "mercadolivre"
            pkg.contains("mercadopago") -> "mercadopago"
            pkg.contains("messaging") || pkg == "com.android.mms" || pkg.endsWith(".mms") || pkg.contains(".sms") -> "messages"
            pkg.contains("meuinss") || pkg.contains("inss") -> "inss"
            pkg.contains("myfiles") || pkg.contains("documentsui") || pkg.contains("nbu.files") ||
                pkg.contains("arquivos") -> "myfiles"
            pkg.contains("rarlab") || pkg == "com.rarlab.rar" -> "rar"
            pkg.contains("deskclock") || pkg.contains("clockpackage") || pkg.endsWith(".clock") ||
                pkg.contains("android.clock") -> "clock"
            pkg.contains("snaptube") -> "snaptube"
            pkg.contains("youtube.producer") || pkg.contains("youtube.create") || pkg.contains("ytcreate") -> "ytcreate"
            (pkg == "com.google.android.youtube" || pkg.contains("youtube")) &&
                !pkg.contains("producer") && !pkg.contains("create") && !pkg.contains("music") -> "youtube"
            else -> return false
        }

        val cx = size / 2f
        val cy = size / 2f
        val r = size * 0.295f

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(232, 1, 2, 5)
            maskFilter = BlurMaskFilter(5.0f, BlurMaskFilter.Blur.NORMAL)
        }
        val depthDeepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#3B1E0E")
        }
        val depthMidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6E3A1C")
        }
        val goldSatinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - r, cy - r, cx + r, cy + r,
                intArrayOf(
                    Color.parseColor("#FFE8A6"),
                    Color.parseColor("#F5B942"),
                    Color.parseColor("#CF8A3B"),
                    Color.parseColor("#9A5B2C")
                ),
                floatArrayOf(0f, 0.34f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val goldBrightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - r, cy - r, cx + r, cy + r,
                intArrayOf(
                    Color.parseColor("#FFF5CC"),
                    Color.parseColor("#F8C65B"),
                    Color.parseColor("#C87E43")
                ),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val copperStructPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - r, cy - r, cx + r, cy + r,
                intArrayOf(
                    Color.parseColor("#DFA06E"),
                    Color.parseColor("#C47A48"),
                    Color.parseColor("#854925")
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val graphiteBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - r, cy - r, cx + r, cy + r,
                intArrayOf(
                    Color.parseColor("#232A3A"),
                    Color.parseColor("#121620"),
                    Color.parseColor("#080A0F")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val rimGoldStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.0f
            color = Color.parseColor("#FFEBB3")
        }
        val rimCopperStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.6f
            color = Color.parseColor("#C47A48")
        }
        val seamDarkStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.2f
            color = Color.parseColor("#080B10")
        }

        fun draw3DShape(path: Path, fillPaint: Paint, strokePaint: Paint? = rimGoldStroke) {
            canvas.save()
            canvas.translate(3.0f, 4.4f)
            canvas.drawPath(path, shadowPaint)
            canvas.restore()

            canvas.save()
            canvas.translate(2.4f, 3.4f)
            canvas.drawPath(path, depthDeepPaint)
            canvas.restore()

            canvas.save()
            canvas.translate(1.2f, 1.7f)
            canvas.drawPath(path, depthMidPaint)
            canvas.restore()

            canvas.drawPath(path, fillPaint)
            if (strokePaint != null) {
                canvas.drawPath(path, strokePaint)
            }
        }

        fun drawBlueNode(px: Float, py: Float, radius: Float = 4.6f) {
            val aura = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    px, py, radius * 2.4f,
                    intArrayOf(
                        Color.argb(235, 56, 189, 248),
                        Color.argb(125, 37, 99, 235),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(px, py, radius * 2.4f, aura)
            val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E0F7FF")
            }
            canvas.drawCircle(px, py, radius * 0.72f, core)
        }

        when (kind) {
            "chrome" -> {
                val outerR = r * 0.96f
                val innerR = r * 0.43f
                val backing = Path().apply { addCircle(cx, cy, outerR, Path.Direction.CW) }
                draw3DShape(backing, graphiteBodyPaint, null)

                val tanX = sqrt(outerR * outerR - innerR * innerR)
                val blade = Path().apply {
                    val startX = cx - innerR * 0.866f
                    val startY = cy + innerR * 0.5f
                    val p1x = cx + (-tanX * 0.5f - (-innerR) * (-0.866f))
                    val p1y = cy + (tanX * (-0.866f) + (-innerR) * (-0.5f))
                    moveTo(startX, startY)
                    lineTo(p1x, p1y)
                    val a1 = Math.toDegrees(atan2((p1y - cy).toDouble(), (p1x - cx).toDouble())).toFloat()
                    val a2 = Math.toDegrees(atan2((-innerR).toDouble(), tanX.toDouble())).toFloat()
                    var sweep = a2 - a1
                    if (sweep <= 0f) sweep += 360f
                    arcTo(RectF(cx - outerR, cy - outerR, cx + outerR, cy + outerR), a1, sweep, false)
                    lineTo(cx, cy - innerR)
                    arcTo(RectF(cx - innerR, cy - innerR, cx + innerR, cy + innerR), -90f, -120f, false)
                    close()
                }

                val bladePaints = arrayOf(goldBrightPaint, copperStructPaint, goldSatinPaint)
                for (i in 0 until 3) {
                    canvas.save()
                    canvas.rotate(i * 120f, cx, cy)
                    canvas.drawPath(blade, bladePaints[i])
                    canvas.drawPath(blade, seamDarkStroke)
                    canvas.restore()
                }

                val collar = Path().apply { addCircle(cx, cy, innerR, Path.Direction.CW) }
                canvas.drawPath(collar, graphiteBodyPaint)
                canvas.drawCircle(cx, cy, innerR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 3.8f
                    shader = goldBrightPaint.shader
                })
                canvas.drawCircle(cx, cy, innerR * 0.62f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1D4ED8")
                })
                drawBlueNode(cx - 2f, cy - 2f, 5.2f)
            }

            "youtube" -> {
                val frame = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 1.02f, cy - r * 0.72f, cx + r * 1.02f, cy + r * 0.72f),
                        r * 0.30f, r * 0.30f, Path.Direction.CW
                    )
                }
                draw3DShape(frame, goldSatinPaint)
                val screenRect = RectF(cx - r * 0.85f, cy - r * 0.54f, cx + r * 0.85f, cy + r * 0.54f)
                val screen = Path().apply {
                    addRoundRect(screenRect, r * 0.21f, r * 0.21f, Path.Direction.CW)
                }
                canvas.drawPath(screen, graphiteBodyPaint)
                canvas.drawPath(screen, rimCopperStroke)

                val play = Path().apply {
                    moveTo(cx - r * 0.24f, cy - r * 0.34f)
                    lineTo(cx + r * 0.42f, cy)
                    lineTo(cx - r * 0.24f, cy + r * 0.34f)
                    close()
                }
                draw3DShape(play, goldBrightPaint)
                drawBlueNode(cx + r * 0.68f, cy + r * 0.58f, 3.4f)
            }

            "ytcreate" -> {
                // Overlapping layered hexagonal studio badge distinctive to YouTube Create
                val backHex = Path().apply {
                    for (i in 0 until 6) {
                        val ang = Math.toRadians((i * 60 - 90).toDouble())
                        val hx = cx + r * 0.94f * cos(ang).toFloat()
                        val hy = cy + r * 0.94f * sin(ang).toFloat()
                        if (i == 0) moveTo(hx, hy) else lineTo(hx, hy)
                    }
                    close()
                }
                draw3DShape(backHex, copperStructPaint)

                val frontHex = Path().apply {
                    for (i in 0 until 6) {
                        val ang = Math.toRadians((i * 60 - 75).toDouble())
                        val hx = cx + r * 0.76f * cos(ang).toFloat()
                        val hy = cy + r * 0.76f * sin(ang).toFloat()
                        if (i == 0) moveTo(hx, hy) else lineTo(hx, hy)
                    }
                    close()
                }
                draw3DShape(frontHex, goldSatinPaint)

                val coreHex = Path().apply {
                    for (i in 0 until 6) {
                        val ang = Math.toRadians((i * 60 - 75).toDouble())
                        val hx = cx + r * 0.56f * cos(ang).toFloat()
                        val hy = cy + r * 0.56f * sin(ang).toFloat()
                        if (i == 0) moveTo(hx, hy) else lineTo(hx, hy)
                    }
                    close()
                }
                canvas.drawPath(coreHex, graphiteBodyPaint)

                val play = Path().apply {
                    moveTo(cx - r * 0.16f, cy - r * 0.27f)
                    lineTo(cx + r * 0.32f, cy)
                    lineTo(cx - r * 0.16f, cy + r * 0.27f)
                    close()
                }
                draw3DShape(play, goldBrightPaint)
                drawBlueNode(cx + r * 0.58f, cy - r * 0.54f, 3.8f)
            }

            "maps" -> {
                val pad = Path().apply {
                    addOval(RectF(cx - r * 0.76f, cy + r * 0.56f, cx + r * 0.76f, cy + r * 0.94f), Path.Direction.CW)
                }
                canvas.drawPath(pad, graphiteBodyPaint)
                canvas.drawPath(pad, rimCopperStroke)

                val pin = Path().apply {
                    val pr = r * 0.64f
                    val pcy = cy - r * 0.18f
                    addArc(RectF(cx - pr, pcy - pr, cx + pr, pcy + pr), 148f, 244f)
                    lineTo(cx, cy + r * 0.78f)
                    close()
                }
                draw3DShape(pin, goldSatinPaint)
                canvas.drawCircle(cx, cy - r * 0.18f, r * 0.32f, graphiteBodyPaint)
                canvas.drawCircle(cx, cy - r * 0.18f, r * 0.32f, rimCopperStroke)
                drawBlueNode(cx, cy - r * 0.18f, 5.6f)
            }

            "camera" -> {
                val body = Path().apply {
                    moveTo(cx - r * 0.88f, cy - r * 0.38f)
                    lineTo(cx - r * 0.42f, cy - r * 0.38f)
                    lineTo(cx - r * 0.24f, cy - r * 0.68f)
                    lineTo(cx + r * 0.24f, cy - r * 0.68f)
                    lineTo(cx + r * 0.42f, cy - r * 0.38f)
                    lineTo(cx + r * 0.88f, cy - r * 0.38f)
                    lineTo(cx + r * 0.88f, cy + r * 0.68f)
                    lineTo(cx - r * 0.88f, cy + r * 0.68f)
                    close()
                }
                draw3DShape(body, goldSatinPaint)
                val faceplate = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.74f, cy - r * 0.22f, cx + r * 0.74f, cy + r * 0.54f),
                        r * 0.14f, r * 0.14f, Path.Direction.CW
                    )
                }
                canvas.drawPath(faceplate, graphiteBodyPaint)

                val lensBarrel = Path().apply { addCircle(cx, cy + r * 0.16f, r * 0.42f, Path.Direction.CW) }
                draw3DShape(lensBarrel, graphiteBodyPaint, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 4.5f
                    shader = goldBrightPaint.shader
                })
                canvas.drawCircle(cx, cy + r * 0.16f, r * 0.22f, rimCopperStroke)
                drawBlueNode(cx - r * 0.08f, cy + r * 0.08f, 3.8f)
                drawBlueNode(cx + r * 0.60f, cy - r * 0.10f, 3.4f)
            }

            "calendar" -> {
                val body = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.88f, cy - r * 0.66f, cx + r * 0.88f, cy + r * 0.84f),
                        r * 0.22f, r * 0.22f, Path.Direction.CW
                    )
                }
                draw3DShape(body, goldSatinPaint)
                val header = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.86f, cy - r * 0.64f, cx + r * 0.86f, cy - r * 0.24f),
                        r * 0.18f, r * 0.18f, Path.Direction.CW
                    )
                }
                canvas.drawPath(header, copperStructPaint)

                val page = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.72f, cy - r * 0.18f, cx + r * 0.72f, cy + r * 0.68f),
                        r * 0.12f, r * 0.12f, Path.Direction.CW
                    )
                }
                canvas.drawPath(page, graphiteBodyPaint)

                // Top cylindrical metallic binder rings
                val ringL = Path().apply { addRoundRect(RectF(cx - r * 0.46f, cy - r * 0.88f, cx - r * 0.26f, cy - r * 0.48f), 4f, 4f, Path.Direction.CW) }
                val ringR = Path().apply { addRoundRect(RectF(cx + r * 0.26f, cy - r * 0.88f, cx + r * 0.46f, cy - r * 0.48f), 4f, 4f, Path.Direction.CW) }
                draw3DShape(ringL, goldBrightPaint)
                draw3DShape(ringR, goldBrightPaint)

                val cols = floatArrayOf(-0.46f, 0f, 0.46f)
                val rows = floatArrayOf(0.06f, 0.44f)
                for ((ri, ryCell) in rows.withIndex()) {
                    for ((ci, cxCell) in cols.withIndex()) {
                        val tileRect = RectF(
                            cx + r * (cxCell - 0.15f),
                            cy + r * (ryCell - 0.12f),
                            cx + r * (cxCell + 0.15f),
                            cy + r * (ryCell + 0.12f)
                        )
                        if (ri == 1 && ci == 1) {
                            canvas.drawRoundRect(tileRect, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.parseColor("#2563EB")
                            })
                            drawBlueNode(tileRect.centerX(), tileRect.centerY(), 3.2f)
                        } else {
                            canvas.drawRoundRect(tileRect, 4f, 4f, if ((ri + ci) % 2 == 0) goldBrightPaint else copperStructPaint)
                        }
                    }
                }
            }

            "settings" -> {
                val gear = Path()
                for (i in 0 until 8) {
                    val a0 = Math.toRadians((i * 45 - 12).toDouble())
                    val a1 = Math.toRadians((i * 45 + 12).toDouble())
                    val a2 = Math.toRadians((i * 45 + 21).toDouble())
                    val a3 = Math.toRadians((i * 45 + 24).toDouble())
                    val ro = r * 0.94f
                    val ri = r * 0.69f
                    val x0 = cx + ro * cos(a0).toFloat()
                    val y0 = cy + ro * sin(a0).toFloat()
                    if (i == 0) gear.moveTo(x0, y0) else gear.lineTo(x0, y0)
                    gear.lineTo(cx + ro * cos(a1).toFloat(), cy + ro * sin(a1).toFloat())
                    gear.lineTo(cx + ri * cos(a2).toFloat(), cy + ri * sin(a2).toFloat())
                    gear.lineTo(cx + ri * cos(a3).toFloat(), cy + ri * sin(a3).toFloat())
                }
                gear.close()
                draw3DShape(gear, goldSatinPaint)
                canvas.drawCircle(cx, cy, r * 0.46f, graphiteBodyPaint)
                canvas.drawCircle(cx, cy, r * 0.46f, rimCopperStroke)
                canvas.drawCircle(cx, cy, r * 0.24f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 3.2f
                    shader = goldBrightPaint.shader
                })
                drawBlueNode(cx, cy, 4.4f)
            }

            "messages" -> {
                val bubble = Path().apply {
                    moveTo(cx - r * 0.84f, cy - r * 0.68f)
                    lineTo(cx + r * 0.84f, cy - r * 0.68f)
                    quadTo(cx + r * 0.96f, cy - r * 0.68f, cx + r * 0.96f, cy - r * 0.56f)
                    lineTo(cx + r * 0.96f, cy + r * 0.38f)
                    quadTo(cx + r * 0.96f, cy + r * 0.50f, cx + r * 0.84f, cy + r * 0.50f)
                    lineTo(cx - r * 0.24f, cy + r * 0.50f)
                    lineTo(cx - r * 0.82f, cy + r * 0.88f)
                    lineTo(cx - r * 0.82f, cy + r * 0.50f)
                    quadTo(cx - r * 0.96f, cy + r * 0.50f, cx - r * 0.96f, cy + r * 0.38f)
                    lineTo(cx - r * 0.96f, cy - r * 0.56f)
                    quadTo(cx - r * 0.96f, cy - r * 0.68f, cx - r * 0.84f, cy - r * 0.68f)
                    close()
                }
                draw3DShape(bubble, goldSatinPaint)
                val inner = Path().apply {
                    addRoundRect(RectF(cx - r * 0.74f, cy - r * 0.46f, cx + r * 0.74f, cy + r * 0.30f), 8f, 8f, Path.Direction.CW)
                }
                canvas.drawPath(inner, graphiteBodyPaint)
                canvas.drawRoundRect(RectF(cx - r * 0.52f, cy - r * 0.24f, cx + r * 0.52f, cy - r * 0.08f), 4f, 4f, goldBrightPaint)
                canvas.drawRoundRect(RectF(cx - r * 0.52f, cy + r * 0.02f, cx + r * 0.22f, cy + r * 0.18f), 4f, 4f, copperStructPaint)
                drawBlueNode(cx + r * 0.44f, cy + r * 0.10f, 3.6f)
            }

            "myfiles" -> {
                val backTab = Path().apply {
                    moveTo(cx - r * 0.90f, cy - r * 0.66f)
                    lineTo(cx - r * 0.22f, cy - r * 0.66f)
                    lineTo(cx, cy - r * 0.40f)
                    lineTo(cx + r * 0.90f, cy - r * 0.40f)
                    lineTo(cx + r * 0.90f, cy + r * 0.68f)
                    lineTo(cx - r * 0.90f, cy + r * 0.68f)
                    close()
                }
                draw3DShape(backTab, copperStructPaint)
                canvas.drawRoundRect(
                    RectF(cx - r * 0.74f, cy - r * 0.32f, cx + r * 0.74f, cy - r * 0.06f),
                    4f, 4f, graphiteBodyPaint
                )
                val flap = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.94f, cy - r * 0.16f, cx + r * 0.94f, cy + r * 0.72f),
                        r * 0.20f, r * 0.20f, Path.Direction.CW
                    )
                }
                draw3DShape(flap, goldSatinPaint)
                canvas.drawRoundRect(RectF(cx - r * 0.42f, cy + r * 0.20f, cx + r * 0.42f, cy + r * 0.36f), 5f, 5f, graphiteBodyPaint)
                drawBlueNode(cx + r * 0.68f, cy + r * 0.06f, 3.6f)
            }

            "filemanager" -> {
                val backTab = Path().apply {
                    moveTo(cx - r * 0.92f, cy - r * 0.66f)
                    lineTo(cx - r * 0.24f, cy - r * 0.66f)
                    lineTo(cx - r * 0.02f, cy - r * 0.40f)
                    lineTo(cx + r * 0.88f, cy - r * 0.40f)
                    lineTo(cx + r * 0.88f, cy + r * 0.68f)
                    lineTo(cx - r * 0.92f, cy + r * 0.68f)
                    close()
                }
                draw3DShape(backTab, copperStructPaint)
                val docCard = Path().apply {
                    addRoundRect(RectF(cx - r * 0.68f, cy - r * 0.34f, cx + r * 0.70f, cy - r * 0.04f), 4f, 4f, Path.Direction.CW)
                }
                canvas.drawPath(docCard, goldBrightPaint)

                val flap = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.94f, cy - r * 0.16f, cx + r * 0.94f, cy + r * 0.72f),
                        r * 0.20f, r * 0.20f, Path.Direction.CW
                    )
                }
                draw3DShape(flap, goldSatinPaint)
                // Recessed architectural drawer lens badge to differentiate File Manager
                val lens = Path().apply { addCircle(cx + r * 0.32f, cy + r * 0.28f, r * 0.28f, Path.Direction.CW) }
                canvas.drawPath(lens, graphiteBodyPaint)
                canvas.drawPath(lens, rimGoldStroke)
                canvas.drawLine(
                    cx + r * 0.52f, cy + r * 0.48f, cx + r * 0.72f, cy + r * 0.68f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 5.0f
                        strokeCap = Paint.Cap.ROUND
                        color = Color.parseColor("#121620")
                    }
                )
                drawBlueNode(cx + r * 0.32f, cy + r * 0.28f, 3.6f)
            }

            "colornote" -> {
                val note = Path().apply {
                    moveTo(cx - r * 0.84f, cy - r * 0.84f)
                    lineTo(cx + r * 0.84f, cy - r * 0.84f)
                    lineTo(cx + r * 0.84f, cy + r * 0.40f)
                    lineTo(cx + r * 0.40f, cy + r * 0.84f)
                    lineTo(cx - r * 0.84f, cy + r * 0.84f)
                    close()
                }
                draw3DShape(note, goldSatinPaint)
                // Top copper sticky binder band
                canvas.drawRect(cx - r * 0.82f, cy - r * 0.82f, cx + r * 0.82f, cy - r * 0.44f, copperStructPaint)
                // Recessed dark graphite ruled note lines
                canvas.drawRoundRect(RectF(cx - r * 0.56f, cy - r * 0.22f, cx + r * 0.56f, cy - r * 0.06f), 3f, 3f, graphiteBodyPaint)
                canvas.drawRoundRect(RectF(cx - r * 0.56f, cy + r * 0.08f, cx + r * 0.56f, cy + r * 0.24f), 3f, 3f, graphiteBodyPaint)
                canvas.drawRoundRect(RectF(cx - r * 0.56f, cy + r * 0.38f, cx + r * 0.16f, cy + r * 0.54f), 3f, 3f, graphiteBodyPaint)
                // Dog-ear curled bottom-right corner
                val curl = Path().apply {
                    moveTo(cx + r * 0.40f, cy + r * 0.84f)
                    lineTo(cx + r * 0.40f, cy + r * 0.40f)
                    lineTo(cx + r * 0.84f, cy + r * 0.40f)
                    close()
                }
                canvas.drawPath(curl, copperStructPaint)
                canvas.drawPath(curl, rimGoldStroke)
                drawBlueNode(cx, cy - r * 0.63f, 3.6f)
            }

            "rar" -> {
                // Iconic 3 stacked compressed books + vertical center buckle strap
                val b1 = Path().apply { addRoundRect(RectF(cx - r * 0.84f, cy - r * 0.78f, cx + r * 0.84f, cy - r * 0.32f), 8f, 8f, Path.Direction.CW) }
                val b2 = Path().apply { addRoundRect(RectF(cx - r * 0.84f, cy - r * 0.23f, cx + r * 0.84f, cy + r * 0.23f), 8f, 8f, Path.Direction.CW) }
                val b3 = Path().apply { addRoundRect(RectF(cx - r * 0.84f, cy + r * 0.32f, cx + r * 0.84f, cy + r * 0.78f), 8f, 8f, Path.Direction.CW) }
                draw3DShape(b1, goldBrightPaint)
                draw3DShape(b2, graphiteBodyPaint, rimCopperStroke)
                draw3DShape(b3, copperStructPaint)

                val strap = Path().apply {
                    addRoundRect(RectF(cx - r * 0.24f, cy - r * 0.86f, cx + r * 0.24f, cy + r * 0.86f), 5f, 5f, Path.Direction.CW)
                }
                draw3DShape(strap, goldSatinPaint)
                canvas.drawRoundRect(RectF(cx - r * 0.16f, cy - r * 0.16f, cx + r * 0.16f, cy + r * 0.16f), 4f, 4f, graphiteBodyPaint)
                drawBlueNode(cx, cy, 3.6f)
            }

            "kodi" -> {
                // Iconic 45-degree Kodi diamond split into 4 geometric ceramic facets
                val backDiamond = Path().apply {
                    moveTo(cx, cy - r * 0.96f)
                    lineTo(cx + r * 0.96f, cy)
                    lineTo(cx, cy + r * 0.96f)
                    lineTo(cx - r * 0.96f, cy)
                    close()
                }
                draw3DShape(backDiamond, graphiteBodyPaint, rimGoldStroke)

                val gap = r * 0.08f
                val leftFacet = Path().apply {
                    moveTo(cx - r * 0.88f, cy)
                    lineTo(cx - gap, cy - r * 0.42f)
                    lineTo(cx - gap, cy + r * 0.42f)
                    close()
                }
                val topFacet = Path().apply {
                    moveTo(cx, cy - r * 0.88f)
                    lineTo(cx + r * 0.42f, cy - gap)
                    lineTo(cx - r * 0.42f, cy - gap)
                    close()
                }
                val rightFacet = Path().apply {
                    moveTo(cx + r * 0.88f, cy)
                    lineTo(cx + gap, cy - r * 0.42f)
                    lineTo(cx + gap, cy + r * 0.42f)
                    close()
                }
                val botFacet = Path().apply {
                    moveTo(cx, cy + r * 0.88f)
                    lineTo(cx + r * 0.42f, cy + gap)
                    lineTo(cx - r * 0.42f, cy + gap)
                    close()
                }
                canvas.drawPath(leftFacet, goldBrightPaint)
                canvas.drawPath(topFacet, copperStructPaint)
                canvas.drawPath(rightFacet, goldSatinPaint)
                canvas.drawPath(botFacet, copperStructPaint)
                drawBlueNode(cx, cy, 4.4f)
            }

            "mercadolivre", "mercadopago" -> {
                val isPago = kind == "mercadopago"
                val oval = Path().apply {
                    addOval(RectF(cx - r * 0.98f, cy - r * 0.66f, cx + r * 0.98f, cy + r * 0.66f), Path.Direction.CW)
                }
                draw3DShape(oval, if (isPago) graphiteBodyPaint else goldSatinPaint, if (isPago) Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 4.2f
                    color = Color.parseColor("#38BDF8")
                } else rimGoldStroke)

                val innerOval = Path().apply {
                    addOval(RectF(cx - r * 0.80f, cy - r * 0.48f, cx + r * 0.80f, cy + r * 0.48f), Path.Direction.CW)
                }
                canvas.drawPath(innerOval, graphiteBodyPaint)
                canvas.drawPath(innerOval, if (isPago) rimGoldStroke else rimCopperStroke)

                // Stylized interlocking handshake in high-relief metallic gold & copper
                val leftArm = Path().apply {
                    moveTo(cx - r * 0.70f, cy - r * 0.06f)
                    lineTo(cx - r * 0.24f, cy - r * 0.26f)
                    lineTo(cx + r * 0.14f, cy + r * 0.04f)
                    lineTo(cx - r * 0.10f, cy + r * 0.26f)
                    lineTo(cx - r * 0.64f, cy + r * 0.14f)
                    close()
                }
                val rightArm = Path().apply {
                    moveTo(cx + r * 0.70f, cy - r * 0.06f)
                    lineTo(cx + r * 0.24f, cy - r * 0.26f)
                    lineTo(cx - r * 0.14f, cy + r * 0.04f)
                    lineTo(cx + r * 0.10f, cy + r * 0.26f)
                    lineTo(cx + r * 0.64f, cy + r * 0.14f)
                    close()
                }
                draw3DShape(leftArm, copperStructPaint)
                draw3DShape(rightArm, goldBrightPaint)
                drawBlueNode(cx, cy + r * 0.04f, if (isPago) 4.4f else 3.0f)
            }

            "inss" -> {
                // Rounded rectangular tech plaque spelling crisp geometric "INSS"
                val plaque = Path().apply {
                    addRoundRect(RectF(cx - r * 0.96f, cy - r * 0.66f, cx + r * 0.96f, cy + r * 0.66f), r * 0.24f, r * 0.24f, Path.Direction.CW)
                }
                draw3DShape(plaque, graphiteBodyPaint, rimGoldStroke)
                // Top gov/tech blue bar
                canvas.drawRoundRect(RectF(cx - r * 0.78f, cy - r * 0.50f, cx + r * 0.78f, cy - r * 0.36f), 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#2563EB")
                })

                val strokeW = r * 0.14f
                val letterDepth = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = strokeW
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    color = Color.parseColor("#6E3A1C")
                }
                val letterGold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = strokeW
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    shader = goldBrightPaint.shader
                }
                val yTop = cy - r * 0.18f
                val yMid = cy + r * 0.10f
                val yBot = cy + r * 0.38f
                val letters = Path().apply {
                    // I
                    moveTo(cx - r * 0.66f, yTop); lineTo(cx - r * 0.66f, yBot)
                    // N
                    moveTo(cx - r * 0.42f, yBot); lineTo(cx - r * 0.42f, yTop)
                    lineTo(cx - r * 0.14f, yBot); lineTo(cx - r * 0.14f, yTop)
                    // S 1
                    moveTo(cx + r * 0.28f, yTop); lineTo(cx + r * 0.04f, yTop)
                    lineTo(cx + r * 0.04f, yMid); lineTo(cx + r * 0.28f, yMid)
                    lineTo(cx + r * 0.28f, yBot); lineTo(cx + r * 0.04f, yBot)
                    // S 2
                    moveTo(cx + r * 0.72f, yTop); lineTo(cx + r * 0.48f, yTop)
                    lineTo(cx + r * 0.48f, yMid); lineTo(cx + r * 0.72f, yMid)
                    lineTo(cx + r * 0.72f, yBot); lineTo(cx + r * 0.48f, yBot)
                }
                canvas.save()
                canvas.translate(1.5f, 2.2f)
                canvas.drawPath(letters, letterDepth)
                canvas.restore()
                canvas.drawPath(letters, letterGold)
                drawBlueNode(cx - r * 0.66f, cy - r * 0.43f, 3.2f)
            }

            "clock" -> {
                val dialOuter = Path().apply { addCircle(cx, cy, r * 0.94f, Path.Direction.CW) }
                draw3DShape(dialOuter, goldSatinPaint)
                canvas.drawCircle(cx, cy, r * 0.74f, graphiteBodyPaint)
                canvas.drawCircle(cx, cy, r * 0.74f, rimCopperStroke)

                val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 3.2f
                    strokeCap = Paint.Cap.ROUND
                    color = Color.parseColor("#C47A48")
                }
                canvas.drawLine(cx, cy - r * 0.66f, cx, cy - r * 0.50f, tickPaint)
                canvas.drawLine(cx, cy + r * 0.50f, cx, cy + r * 0.66f, tickPaint)
                canvas.drawLine(cx - r * 0.66f, cy, cx - r * 0.50f, cy, tickPaint)
                canvas.drawLine(cx + r * 0.50f, cy, cx + r * 0.66f, cy, tickPaint)

                val hands = Path().apply {
                    moveTo(cx, cy - r * 0.48f)
                    lineTo(cx, cy)
                    lineTo(cx + r * 0.36f, cy + r * 0.22f)
                }
                val handPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 5.4f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    shader = goldBrightPaint.shader
                }
                canvas.drawPath(hands, handPaint)
                drawBlueNode(cx, cy, 4.4f)
            }

            "snaptube" -> {
                val ring = Path().apply { addCircle(cx, cy, r * 0.92f, Path.Direction.CW) }
                draw3DShape(ring, goldSatinPaint)
                canvas.drawCircle(cx, cy, r * 0.72f, graphiteBodyPaint)

                // Bold Snaptube download arrow with triangular play-arrow head + cradle tray
                val arrow = Path().apply {
                    moveTo(cx - r * 0.16f, cy - r * 0.52f)
                    lineTo(cx + r * 0.16f, cy - r * 0.52f)
                    lineTo(cx + r * 0.16f, cy + r * 0.04f)
                    lineTo(cx + r * 0.44f, cy + r * 0.04f)
                    lineTo(cx, cy + r * 0.46f)
                    lineTo(cx - r * 0.44f, cy + r * 0.04f)
                    lineTo(cx - r * 0.16f, cy + r * 0.04f)
                    close()
                }
                draw3DShape(arrow, goldBrightPaint)
                canvas.drawRoundRect(
                    RectF(cx - r * 0.42f, cy + r * 0.52f, cx + r * 0.42f, cy + r * 0.64f),
                    4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38BDF8") }
                )
                drawBlueNode(cx, cy + r * 0.58f, 3.2f)
            }

            "andftp" -> {
                // Sculpted ceramic server/globe orb + dual bidirectional FTP transfer arrows
                val globe = Path().apply { addCircle(cx - r * 0.12f, cy - r * 0.10f, r * 0.66f, Path.Direction.CW) }
                draw3DShape(globe, graphiteBodyPaint, rimGoldStroke)
                canvas.drawOval(RectF(cx - r * 0.42f, cy - r * 0.74f, cx + r * 0.18f, cy + r * 0.54f), rimCopperStroke)
                canvas.drawLine(cx - r * 0.76f, cy - r * 0.10f, cx + r * 0.52f, cy - r * 0.10f, rimCopperStroke)

                val arrowRight = Path().apply {
                    moveTo(cx - r * 0.24f, cy + r * 0.22f)
                    lineTo(cx + r * 0.44f, cy + r * 0.22f)
                    lineTo(cx + r * 0.44f, cy + r * 0.06f)
                    lineTo(cx + r * 0.86f, cy + r * 0.34f)
                    lineTo(cx + r * 0.44f, cy + r * 0.62f)
                    lineTo(cx + r * 0.44f, cy + r * 0.46f)
                    lineTo(cx - r * 0.24f, cy + r * 0.46f)
                    close()
                }
                draw3DShape(arrowRight, goldBrightPaint)

                val arrowLeft = Path().apply {
                    moveTo(cx + r * 0.82f, cy - r * 0.46f)
                    lineTo(cx + r * 0.26f, cy - r * 0.46f)
                    lineTo(cx + r * 0.26f, cy - r * 0.62f)
                    lineTo(cx - r * 0.14f, cy - r * 0.34f)
                    lineTo(cx + r * 0.26f, cy - r * 0.06f)
                    lineTo(cx + r * 0.26f, cy - r * 0.22f)
                    lineTo(cx + r * 0.82f, cy - r * 0.22f)
                    close()
                }
                draw3DShape(arrowLeft, copperStructPaint)
                drawBlueNode(cx - r * 0.12f, cy - r * 0.10f, 3.8f)
            }

            "videoconverter" -> {
                // Dual curved conversion cycle arrows enclosing a sculptural 3D Play wedge
                val outerDisc = Path().apply { addCircle(cx, cy, r * 0.88f, Path.Direction.CW) }
                draw3DShape(outerDisc, graphiteBodyPaint, null)

                val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 8.5f
                    strokeCap = Paint.Cap.ROUND
                    shader = goldSatinPaint.shader
                }
                val arcCopperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 8.5f
                    strokeCap = Paint.Cap.ROUND
                    shader = copperStructPaint.shader
                }
                val arcRect = RectF(cx - r * 0.78f, cy - r * 0.78f, cx + r * 0.78f, cy + r * 0.78f)
                canvas.drawArc(arcRect, -30f, 134f, false, arcPaint)
                canvas.drawArc(arcRect, 150f, 134f, false, arcCopperPaint)

                // Triangular conversion arrowheads at the ends of each arc
                val headBot = Path().apply {
                    moveTo(cx - r * 0.34f, cy + r * 0.74f)
                    lineTo(cx - r * 0.04f, cy + r * 0.62f)
                    lineTo(cx - r * 0.16f, cy + r * 0.92f)
                    close()
                }
                val headTop = Path().apply {
                    moveTo(cx + r * 0.34f, cy - r * 0.74f)
                    lineTo(cx + r * 0.04f, cy - r * 0.62f)
                    lineTo(cx + r * 0.16f, cy - r * 0.92f)
                    close()
                }
                canvas.drawPath(headBot, goldBrightPaint)
                canvas.drawPath(headTop, copperStructPaint)

                val play = Path().apply {
                    moveTo(cx - r * 0.22f, cy - r * 0.34f)
                    lineTo(cx + r * 0.38f, cy)
                    lineTo(cx - r * 0.22f, cy + r * 0.34f)
                    close()
                }
                draw3DShape(play, goldBrightPaint)
                drawBlueNode(cx + r * 0.54f, cy - r * 0.56f, 3.8f)
            }
        }
        return true
    }

    private fun drawSculptedMayaCeramicSymbol(
        canvas: Canvas,
        symbolBmp: Bitmap,
        canvasSize: Int
    ) {
        val drawSize = (canvasSize * 0.60f).toInt()
        val offset = (canvasSize - drawSize) / 2f
        val destRect = RectF(offset, offset, offset + drawSize, offset + drawSize)

        val scaledSrc = if (symbolBmp.width != drawSize || symbolBmp.height != drawSize) {
            Bitmap.createScaledBitmap(symbolBmp, drawSize, drawSize, true)
        } else {
            symbolBmp
        }
        val alphaMask = scaledSrc.extractAlpha()

        // 1. Deep contact shadow cast onto the dark graphite recessed well
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(235, 1, 2, 5)
            maskFilter = BlurMaskFilter(5.2f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 3.2f, destRect.top + 5.0f, destRect.right + 3.2f, destRect.bottom + 5.0f),
            shadowPaint
        )

        // 2. Physical 3D extruded copper-bronze Z-thickness wall slices behind the sculpture
        val depthSteps = 4
        for (step in depthSteps downTo 1) {
            val frac = step.toFloat() / depthSteps.toFloat()
            val dx = 0.75f * step
            val dy = 1.05f * step
            val wallColor = Color.rgb(
                (148 - 68 * frac).toInt().coerceIn(32, 180),
                (82 - 42 * frac).toInt().coerceIn(18, 110),
                (42 - 22 * frac).toInt().coerceIn(10, 70)
            )
            val wallPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = wallColor
            }
            canvas.drawBitmap(
                alphaMask,
                null,
                RectF(destRect.left + dx, destRect.top + dy, destRect.right + dx, destRect.bottom + dy),
                wallPaint
            )
        }

        // 3. Per-pixel 3D bevel + luminance normal-mapped satin ceramic & metallic gold sculpture
        val w = drawSize
        val h = drawSize
        val srcPixels = IntArray(w * h)
        scaledSrc.getPixels(srcPixels, 0, w, 0, 0, w, h)

        val alphaArr = FloatArray(w * h)
        val lumaArr = FloatArray(w * h)
        for (i in srcPixels.indices) {
            val px = srcPixels[i]
            val a = Color.alpha(px) / 255f
            alphaArr[i] = a
            val lum = (0.299f * Color.red(px) + 0.587f * Color.green(px) + 0.114f * Color.blue(px)) / 255f
            lumaArr[i] = lum
        }

        // Compute smooth 3D chamfered bevel heightfield from alpha boundary & internal luma relief
        val heightField = FloatArray(w * h)
        val bevelRadius = 3
        for (y in 0 until h) {
            val yOff = y * w
            for (x in 0 until w) {
                val idx = yOff + x
                val a = alphaArr[idx]
                if (a <= 0.02f) continue

                var minNeighbor = a
                for (ky in -bevelRadius..bevelRadius) {
                    val sy = y + ky
                    if (sy < 0 || sy >= h) {
                        minNeighbor = 0f
                        break
                    }
                    val syOff = sy * w
                    for (kx in -bevelRadius..bevelRadius) {
                        val sx = x + kx
                        val na = if (sx < 0 || sx >= w) 0f else alphaArr[syOff + sx]
                        if (na < minNeighbor) minNeighbor = na
                    }
                }
                val edgeBevel = minNeighbor.pow(0.48f)
                val internalRelief = 0.72f + 0.28f * lumaArr[idx]
                heightField[idx] = (edgeBevel * 0.65f + internalRelief * 0.35f) * a
            }
        }

        val outPixels = IntArray(w * h)
        // Normalized top-left directional key light + half-vector for satin ceramic specular
        val lx = -0.54f
        val ly = -0.66f
        val lz = 0.52f
        val hx = lx
        val hy = ly
        val hz = lz + 1.0f
        val hLen = sqrt(hx * hx + hy * hy + hz * hz)
        val nhx = hx / hLen
        val nhy = hy / hLen
        val nhz = hz / hLen

        for (y in 0 until h) {
            val yOff = y * w
            val yPrev = max(0, y - 1) * w
            val yNext = min(h - 1, y + 1) * w
            for (x in 0 until w) {
                val idx = yOff + x
                val a = alphaArr[idx]
                if (a <= 0.02f) {
                    outPixels[idx] = Color.TRANSPARENT
                    continue
                }

                val hL = heightField[yOff + max(0, x - 1)]
                val hR = heightField[yOff + min(w - 1, x + 1)]
                val hU = heightField[yPrev + x]
                val hD = heightField[yNext + x]

                val nx = (hL - hR) * 2.4f
                val ny = (hU - hD) * 2.4f
                val nz = 1.0f
                val nLen = sqrt(nx * nx + ny * ny + nz * nz)
                val unx = nx / nLen
                val uny = ny / nLen
                val unz = nz / nLen

                val diffuse = max(0.18f, unx * lx + uny * ly + unz * lz)
                val nDotH = max(0f, unx * nhx + uny * nhy + unz * nhz)
                val satinSpec = nDotH.pow(12f) * 0.36f
                val metalEdgeSpec = nDotH.pow(34f) * 0.44f

                val lum = lumaArr[idx]
                val bevel = heightField[idx]

                // Distinguish deep dark interior details (graphite recess) vs raised golden-honey ceramic
                val isDarkRecess = lum < 0.22f && bevel > 0.45f
                val rBase: Float
                val gBase: Float
                val bBase: Float
                if (isDarkRecess) {
                    // Dark graphite technological ceramic inlay for internal lens/cutout contrast
                    rBase = 24f + diffuse * 22f + metalEdgeSpec * 90f
                    gBase = 30f + diffuse * 24f + metalEdgeSpec * 70f
                    bBase = 44f + diffuse * 32f + metalEdgeSpec * 40f
                } else {
                    // Golden-honey satin ceramic transitioning to warm copper on shadow bevels
                    val shadowWarmth = (1f - diffuse).coerceIn(0f, 1f)
                    val goldR = 245f * (1f - shadowWarmth * 0.25f) + 196f * (shadowWarmth * 0.25f)
                    val goldG = 185f * (1f - shadowWarmth * 0.38f) + 118f * (shadowWarmth * 0.38f)
                    val goldB = 66f * (1f - shadowWarmth * 0.30f) + 68f * (shadowWarmth * 0.30f)

                    val lightScale = 0.56f + diffuse * 0.54f
                    rBase = goldR * lightScale + (satinSpec * 255f + metalEdgeSpec * 255f) * 0.85f
                    gBase = goldG * lightScale + (satinSpec * 228f + metalEdgeSpec * 242f) * 0.80f
                    bBase = goldB * lightScale + (satinSpec * 158f + metalEdgeSpec * 185f) * 0.65f
                }

                outPixels[idx] = Color.argb(
                    (a * 255f).toInt().coerceIn(0, 255),
                    rBase.toInt().coerceIn(0, 255),
                    gBase.toInt().coerceIn(0, 255),
                    bBase.toInt().coerceIn(0, 255)
                )
            }
        }

        val sculpted = Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
        canvas.drawBitmap(sculpted, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        // 4. Tiny focal electric-blue technological pinpoint node on lower-right inner well corner
        val nodeX = canvasSize * 0.745f
        val nodeY = canvasSize * 0.745f
        val nodeGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                nodeX,
                nodeY,
                6.0f,
                intArrayOf(
                    Color.argb(230, 56, 189, 248),
                    Color.argb(120, 37, 99, 235),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(nodeX, nodeY, 6.0f, nodeGlow)
        val nodeCore = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E0F7FF")
        }
        canvas.drawCircle(nodeX, nodeY, 2.0f, nodeCore)

        sculpted.recycle()
        if (scaledSrc !== symbolBmp && !scaledSrc.isRecycled) {
            scaledSrc.recycle()
        }
        alphaMask.recycle()
    }

    private fun drawMayaCeramicFramedArtwork(
        canvas: Canvas,
        artworkBmp: Bitmap,
        canvasSize: Int
    ) {
        val inset = canvasSize * 0.185f
        val innerRect = RectF(inset, inset, canvasSize - inset, canvasSize - inset)
        val innerRadius = canvasSize * 0.14f
        val clipPath = Path().apply {
            addRoundRect(innerRect, innerRadius, innerRadius, Path.Direction.CW)
        }

        // Copper 3D extruded bevel base underneath inlaid tile
        val copperBase = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6E3B1D")
        }
        val baseRect = RectF(innerRect).apply { offset(1.8f, 2.6f) }
        canvas.drawRoundRect(baseRect, innerRadius, innerRadius, copperBase)

        canvas.save()
        canvas.clipPath(clipPath)
        val warmCeramicMatrix = ColorMatrix().apply {
            setSaturation(0.32f)
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        1.18f, 0f, 0f, 0f, 16f,
                        0f, 0.98f, 0f, 0f, 7f,
                        0f, 0f, 0.60f, 0f, -8f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(warmCeramicMatrix)
        }
        canvas.drawBitmap(artworkBmp, null, innerRect, artPaint)

        // Subtle satin ceramic top-left sheen across the inlaid artwork
        val satinOverlay = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                innerRect.left,
                innerRect.top,
                innerRect.right,
                innerRect.bottom,
                intArrayOf(
                    Color.argb(46, 255, 232, 166),
                    Color.argb(0, 255, 232, 166),
                    Color.argb(65, 11, 14, 20)
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(innerRect, satinOverlay)
        canvas.restore()

        val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.0f
            shader = LinearGradient(
                innerRect.left,
                innerRect.top,
                innerRect.right,
                innerRect.bottom,
                intArrayOf(
                    Color.parseColor("#FFE49E"),
                    Color.parseColor("#F5B942"),
                    Color.parseColor("#C47A48")
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(clipPath, innerRimPaint)

        // Tiny focal electric-blue technological node
        val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
        }
        canvas.drawCircle(innerRect.right - 7f, innerRect.bottom - 7f, 2.2f, nodePaint)
    }

    private fun drawLunaOrbitalWisps(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Int,
        profile: LunaLightProfile
    ) {
        val tiltDeg = if (profile.angleDeg > 0f) -24f else 22f
        val rx1 = size * 0.43f
        val ry1 = size * 0.17f
        val rx2 = size * 0.39f
        val ry2 = size * 0.145f

        val wispRect1 = RectF(cx - rx1, cy - ry1, cx + rx1, cy + ry1)
        val wispRect2 = RectF(cx - rx2, cy - ry2, cx + rx2, cy + ry2)

        val wispCoolShader = LinearGradient(
            cx - rx1, cy, cx + rx1, cy,
            intArrayOf(
                Color.argb(0, 57, 139, 255),
                Color.argb(235, 0, 229, 255),
                Color.argb(240, 228, 250, 255),
                Color.argb(225, 255, 180, 92),
                Color.argb(0, 196, 122, 72)
            ),
            floatArrayOf(0f, 0.25f, 0.54f, 0.80f, 1f),
            Shader.TileMode.CLAMP
        )
        val wispWarmShader = LinearGradient(
            cx + rx2, cy, cx - rx2, cy,
            intArrayOf(
                Color.argb(0, 196, 122, 72),
                Color.argb(215, 255, 180, 92),
                Color.argb(145, 0, 229, 255),
                Color.argb(0, 57, 139, 255)
            ),
            floatArrayOf(0f, 0.34f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )

        val wispHalo1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.4f
            strokeCap = Paint.Cap.ROUND
            shader = wispCoolShader
            maskFilter = BlurMaskFilter(3.4f, BlurMaskFilter.Blur.NORMAL)
        }
        val wispCore1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.35f
            strokeCap = Paint.Cap.ROUND
            shader = wispCoolShader
        }
        val wispCore2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.05f
            strokeCap = Paint.Cap.ROUND
            shader = wispWarmShader
        }

        canvas.save()
        canvas.rotate(tiltDeg, cx, cy)
        val arc1 = Path().apply { addArc(wispRect1, -18f, 228f) }
        val arc2 = Path().apply { addArc(wispRect2, 148f, 178f) }
        canvas.drawPath(arc1, wispHalo1)
        canvas.drawPath(arc1, wispCore1)
        canvas.drawPath(arc2, wispCore2)
        canvas.restore()
    }

    private fun drawLunaLightSparks(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Int,
        profile: LunaLightProfile
    ) {
        val tiltDeg = if (profile.angleDeg > 0f) -24f else 22f
        val rx = size * 0.41f
        val ry = size * 0.16f

        fun drawPinpointFlare(px: Float, py: Float, radius: Float, color: Int) {
            val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.argb(145, Color.red(color), Color.green(color), Color.blue(color))
                maskFilter = BlurMaskFilter(4.2f, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawCircle(px, py, radius * 2.5f, halo)
            val core = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
            canvas.drawCircle(px, py, radius, core)
        }

        canvas.save()
        canvas.rotate(tiltDeg, cx, cy)
        drawPinpointFlare(cx + rx * 0.94f, cy - ry * 0.22f, 2.0f, Color.parseColor("#FFE6B8"))
        drawPinpointFlare(cx - rx * 0.92f, cy + ry * 0.26f, 1.9f, Color.parseColor("#E4FAFF"))
        drawPinpointFlare(cx + rx * 0.56f, cy + ry * 0.84f, 1.45f, Color.parseColor("#FFB45C"))
        drawPinpointFlare(cx - rx * 0.52f, cy - ry * 0.82f, 1.4f, Color.parseColor("#00E5FF"))
        canvas.restore()
    }

    private fun drawLunaCuratedVectorSymbol(
        canvas: Canvas,
        pkg: String,
        cx: Float,
        cy: Float,
        span: Float,
        profile: LunaLightProfile
    ): Boolean {
        val kind = when {
            pkg == "com.android.chrome" || pkg.contains(".chrome") -> "chrome"
            pkg == "com.whatsapp" || pkg.contains("whatsapp") -> "whatsapp"
            pkg.contains("youtube") -> "youtube"
            pkg.contains("spotify") -> "spotify"
            pkg.contains("instagram") -> "instagram"
            pkg.contains("discord") -> "discord"
            pkg == "com.nu.production" || pkg.contains("nubank") -> "nubank"
            pkg.contains("android.gm") || pkg.contains("gmail") -> "gmail"
            pkg.contains("googlequicksearchbox") -> "google"
            pkg.contains("android.vending") -> "playstore"
            pkg.contains("apps.maps") -> "maps"
            pkg.contains("mercadopago") -> "mercadopago"
            pkg.contains("mercadolibre") || pkg.contains("mercadolivre") -> "mercadolivre"
            pkg.contains("inss") -> "inss"
            pkg.contains("kodi") -> "kodi"
            pkg.contains("rarlab") -> "rar"
            pkg.contains("snaptube") -> "snaptube"
            pkg.contains("xplayer") -> "xplayer"
            pkg.contains("andftp") -> "andftp"
            pkg.contains("videoconverter") || pkg.contains("video.converter") -> "videoconverter"
            pkg.contains("documentsui") || pkg.contains("filemanager") ||
                pkg.contains("myfiles") || pkg.contains("arquivos") -> "files"
            pkg.contains("dialer") || pkg.contains("telecom") || pkg.contains("phone") -> "phone"
            pkg.contains("messaging") || pkg.contains("mms") || pkg.contains("sms") -> "messages"
            pkg.contains("camera") -> "camera"
            pkg.contains("gallery") || pkg.contains("photos") -> "gallery"
            pkg.contains("settings") -> "settings"
            pkg.contains("clock") || pkg.contains("alarm") || pkg.contains("deskclock") -> "clock"
            pkg.contains("calculator") -> "calculator"
            pkg.contains("calendar") -> "calendar"
            else -> return false
        }

        val r = span * 0.5f
        val strokeBase = (span * 0.025f).coerceIn(2.6f, 3.8f)

        val dualLightShader = LinearGradient(
            cx - r * 0.85f, cy - r * 0.85f,
            cx + r * 0.85f, cy + r * 0.85f,
            intArrayOf(
                Color.parseColor("#398BFF"),
                Color.parseColor("#00E5FF"),
                Color.parseColor("#E4FAFF"),
                Color.parseColor("#FFB45C"),
                Color.parseColor("#C47A48")
            ),
            floatArrayOf(0f, 0.42f, 0.68f, 0.86f, 1f),
            Shader.TileMode.CLAMP
        )

        val dualAuraShader = LinearGradient(
            cx - r * 0.85f, cy - r * 0.85f,
            cx + r * 0.85f, cy + r * 0.85f,
            intArrayOf(
                Color.argb(120, 57, 139, 255),
                Color.argb(150, 0, 229, 255),
                Color.argb(140, 255, 180, 92),
                Color.argb(115, 196, 122, 72)
            ),
            floatArrayOf(0f, 0.48f, 0.82f, 1f),
            Shader.TileMode.CLAMP
        )

        val wideAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeBase * 3.4f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            shader = dualAuraShader
            maskFilter = BlurMaskFilter(8.2f, BlurMaskFilter.Blur.NORMAL)
        }
        val cyanHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeBase * 2.0f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            shader = dualAuraShader
            maskFilter = BlurMaskFilter(4.0f, BlurMaskFilter.Blur.NORMAL)
        }
        val cyanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeBase
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            shader = dualLightShader
        }
        val bluePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeBase * 0.94f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            shader = dualLightShader
        }
        val brightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeBase * 0.96f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.parseColor("#E4FAFF")
        }
        val coreFilamentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeBase * 0.40f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.argb(190, 240, 253, 255)
        }

        val warmLightColor = if (profile.mode == LunaLightAccentMode.COPPER_DETAIL) {
            Color.parseColor("#C47A48")
        } else {
            Color.parseColor("#FFB45C")
        }
        val warmHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeBase * 2.2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.argb(120, Color.red(warmLightColor), Color.green(warmLightColor), Color.blue(warmLightColor))
            maskFilter = BlurMaskFilter(4.4f, BlurMaskFilter.Blur.NORMAL)
        }
        val warmStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeBase * 0.92f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = warmLightColor
        }

        fun drawLightPath(path: Path, primary: Paint = cyanPaint, warmDetail: Boolean = false) {
            if (warmDetail) {
                canvas.drawPath(path, warmHaloPaint)
                canvas.drawPath(path, warmStrokePaint)
                return
            }
            canvas.drawPath(path, wideAuraPaint)
            canvas.drawPath(path, cyanHaloPaint)
            canvas.drawPath(path, primary)
            canvas.drawPath(path, coreFilamentPaint)
        }

        fun drawLightPoint(px: Float, py: Float, radius: Float = strokeBase * 0.65f, warm: Boolean = true) {
            val c = if (warm) warmLightColor else Color.parseColor("#E4FAFF")
            val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(140, Color.red(c), Color.green(c), Color.blue(c))
                maskFilter = BlurMaskFilter(4.2f, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawCircle(px, py, radius * 2.2f, halo)
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c }
            canvas.drawCircle(px, py, radius, dot)
        }

        when (kind) {
            "chrome" -> {
                val outer = Path().apply { addCircle(cx, cy, r * 0.88f, Path.Direction.CW) }
                val innerR = r * 0.34f
                val inner = Path().apply { addCircle(cx, cy, innerR, Path.Direction.CW) }
                val spokes = Path().apply {
                    moveTo(cx, cy - innerR)
                    lineTo(cx + r * 0.80f, cy - innerR)
                    moveTo(cx - innerR * 0.86f, cy + innerR * 0.50f)
                    lineTo(cx - r * 0.69f, cy - r * 0.40f)
                    moveTo(cx + innerR * 0.86f, cy + innerR * 0.50f)
                    lineTo(cx + r * 0.02f, cy + r * 0.87f)
                }
                drawLightPath(outer, cyanPaint)
                drawLightPath(spokes, bluePaint)
                drawLightPath(inner, brightPaint)
            }
            "whatsapp" -> {
                val bubble = Path().apply {
                    val rr = r * 0.86f
                    addArc(RectF(cx - rr, cy - rr, cx + rr, cy + rr), 146f, 304f)
                    lineTo(cx - rr * 0.94f, cy + rr * 0.94f)
                    close()
                }
                val phone = Path().apply {
                    moveTo(cx - r * 0.30f, cy - r * 0.34f)
                    quadTo(cx - r * 0.42f, cy + r * 0.02f, cx - r * 0.08f, cy + r * 0.28f)
                    quadTo(cx + r * 0.16f, cy + r * 0.44f, cx + r * 0.36f, cy + r * 0.26f)
                    lineTo(cx + r * 0.26f, cy + r * 0.12f)
                    lineTo(cx + r * 0.12f, cy + r * 0.18f)
                    quadTo(cx - r * 0.06f, cy + r * 0.08f, cx - r * 0.16f, cy - r * 0.12f)
                    lineTo(cx - r * 0.12f, cy - r * 0.24f)
                    close()
                }
                drawLightPath(bubble, cyanPaint)
                drawLightPath(phone, brightPaint)
            }
            "youtube" -> {
                val screen = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.90f, cy - r * 0.60f, cx + r * 0.90f, cy + r * 0.60f),
                        r * 0.28f,
                        r * 0.28f,
                        Path.Direction.CW
                    )
                }
                val play = Path().apply {
                    moveTo(cx - r * 0.18f, cy - r * 0.27f)
                    lineTo(cx + r * 0.34f, cy)
                    lineTo(cx - r * 0.18f, cy + r * 0.27f)
                    close()
                }
                drawLightPath(screen, bluePaint)
                drawLightPath(play, brightPaint)
            }
            "spotify" -> {
                val ring = Path().apply { addCircle(cx, cy, r * 0.88f, Path.Direction.CW) }
                val w1 = Path().apply {
                    moveTo(cx - r * 0.45f, cy - r * 0.22f)
                    quadTo(cx + r * 0.02f, cy - r * 0.40f, cx + r * 0.48f, cy - r * 0.14f)
                }
                val w2 = Path().apply {
                    moveTo(cx - r * 0.39f, cy + r * 0.05f)
                    quadTo(cx + r * 0.02f, cy - r * 0.11f, cx + r * 0.41f, cy + r * 0.12f)
                }
                val w3 = Path().apply {
                    moveTo(cx - r * 0.31f, cy + r * 0.31f)
                    quadTo(cx + r * 0.02f, cy + r * 0.18f, cx + r * 0.33f, cy + r * 0.35f)
                }
                drawLightPath(ring, cyanPaint)
                drawLightPath(w1, brightPaint)
                drawLightPath(w2, cyanPaint)
                drawLightPath(w3, bluePaint, warmDetail = profile.mode == LunaLightAccentMode.COPPER_DETAIL)
            }
            "instagram" -> {
                val frame = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.82f, cy - r * 0.82f, cx + r * 0.82f, cy + r * 0.82f),
                        r * 0.36f,
                        r * 0.36f,
                        Path.Direction.CW
                    )
                }
                val lens = Path().apply { addCircle(cx, cy, r * 0.36f, Path.Direction.CW) }
                drawLightPath(frame, cyanPaint)
                drawLightPath(lens, brightPaint)
                drawLightPoint(cx + r * 0.45f, cy - r * 0.45f, strokeBase * 0.72f, warm = true)
            }
            "discord" -> {
                val visor = Path().apply {
                    moveTo(cx - r * 0.66f, cy - r * 0.46f)
                    quadTo(cx, cy - r * 0.70f, cx + r * 0.66f, cy - r * 0.46f)
                    quadTo(cx + r * 0.88f, cy + r * 0.06f, cx + r * 0.72f, cy + r * 0.54f)
                    lineTo(cx + r * 0.32f, cy + r * 0.40f)
                    quadTo(cx, cy + r * 0.52f, cx - r * 0.32f, cy + r * 0.40f)
                    lineTo(cx - r * 0.72f, cy + r * 0.54f)
                    quadTo(cx - r * 0.88f, cy + r * 0.06f, cx - r * 0.66f, cy - r * 0.46f)
                    close()
                }
                val eyes = Path().apply {
                    addCircle(cx - r * 0.29f, cy + r * 0.04f, r * 0.14f, Path.Direction.CW)
                    addCircle(cx + r * 0.29f, cy + r * 0.04f, r * 0.14f, Path.Direction.CW)
                }
                drawLightPath(visor, cyanPaint)
                drawLightPath(eyes, brightPaint)
            }
            "nubank" -> {
                val nStroke = Path().apply {
                    moveTo(cx - r * 0.64f, cy + r * 0.54f)
                    lineTo(cx - r * 0.64f, cy - r * 0.42f)
                    quadTo(cx - r * 0.64f, cy - r * 0.62f, cx - r * 0.44f, cy - r * 0.46f)
                    lineTo(cx + r * 0.12f, cy + r * 0.20f)
                    lineTo(cx + r * 0.12f, cy - r * 0.52f)
                }
                val uStroke = Path().apply {
                    moveTo(cx + r * 0.64f, cy - r * 0.52f)
                    lineTo(cx + r * 0.64f, cy + r * 0.42f)
                    quadTo(cx + r * 0.64f, cy + r * 0.62f, cx + r * 0.44f, cy + r * 0.46f)
                    lineTo(cx - r * 0.12f, cy - r * 0.20f)
                    lineTo(cx - r * 0.12f, cy + r * 0.52f)
                }
                drawLightPath(nStroke, cyanPaint)
                drawLightPath(uStroke, brightPaint)
            }
            "gmail" -> {
                val outer = Path().apply {
                    moveTo(cx - r * 0.84f, cy + r * 0.54f)
                    lineTo(cx - r * 0.84f, cy - r * 0.38f)
                    quadTo(cx - r * 0.84f, cy - r * 0.60f, cx - r * 0.62f, cy - r * 0.46f)
                    lineTo(cx, cy + r * 0.04f)
                    lineTo(cx + r * 0.62f, cy - r * 0.46f)
                    quadTo(cx + r * 0.84f, cy - r * 0.60f, cx + r * 0.84f, cy - r * 0.38f)
                    lineTo(cx + r * 0.84f, cy + r * 0.54f)
                }
                val base = Path().apply {
                    moveTo(cx - r * 0.52f, cy - r * 0.06f)
                    lineTo(cx - r * 0.52f, cy + r * 0.54f)
                    moveTo(cx + r * 0.52f, cy - r * 0.06f)
                    lineTo(cx + r * 0.52f, cy + r * 0.54f)
                }
                drawLightPath(outer, cyanPaint)
                drawLightPath(base, brightPaint)
            }
            "google" -> {
                val gArc = Path().apply {
                    addArc(RectF(cx - r * 0.82f, cy - r * 0.82f, cx + r * 0.82f, cy + r * 0.82f), -40f, -275f)
                }
                val bar = Path().apply {
                    moveTo(cx + r * 0.04f, cy)
                    lineTo(cx + r * 0.80f, cy)
                    lineTo(cx + r * 0.80f, cy + r * 0.32f)
                }
                drawLightPath(gArc, cyanPaint)
                drawLightPath(bar, brightPaint)
            }
            "playstore" -> {
                val tri = Path().apply {
                    moveTo(cx - r * 0.64f, cy - r * 0.80f)
                    lineTo(cx + r * 0.80f, cy)
                    lineTo(cx - r * 0.64f, cy + r * 0.80f)
                    close()
                }
                val prism = Path().apply {
                    moveTo(cx - r * 0.64f, cy - r * 0.80f)
                    lineTo(cx + r * 0.34f, cy + r * 0.25f)
                    moveTo(cx - r * 0.64f, cy + r * 0.80f)
                    lineTo(cx + r * 0.34f, cy - r * 0.25f)
                }
                drawLightPath(tri, cyanPaint)
                drawLightPath(prism, brightPaint)
            }
            "maps" -> {
                val pin = Path().apply {
                    addArc(RectF(cx - r * 0.62f, cy - r * 0.86f, cx + r * 0.62f, cy + r * 0.38f), 155f, 230f)
                    lineTo(cx, cy + r * 0.88f)
                    close()
                }
                val hole = Path().apply { addCircle(cx, cy - r * 0.24f, r * 0.22f, Path.Direction.CW) }
                drawLightPath(pin, cyanPaint)
                drawLightPath(hole, brightPaint, warmDetail = profile.mode == LunaLightAccentMode.AMBER_SPARK)
            }
            "mercadopago", "mercadolivre" -> {
                val oval = Path().apply {
                    addOval(RectF(cx - r * 0.88f, cy - r * 0.58f, cx + r * 0.88f, cy + r * 0.58f), Path.Direction.CW)
                }
                val clasp = Path().apply {
                    moveTo(cx - r * 0.58f, cy + r * 0.04f)
                    quadTo(cx - r * 0.18f, cy - r * 0.28f, cx + r * 0.14f, cy + r * 0.02f)
                    moveTo(cx + r * 0.58f, cy - r * 0.04f)
                    quadTo(cx + r * 0.18f, cy + r * 0.28f, cx - r * 0.14f, cy - r * 0.02f)
                }
                val accentTick = Path().apply {
                    moveTo(cx - r * 0.18f, cy + r * 0.18f)
                    lineTo(cx + r * 0.18f, cy + r * 0.18f)
                }
                drawLightPath(oval, if (kind == "mercadopago") bluePaint else cyanPaint)
                drawLightPath(clasp, brightPaint)
                drawLightPath(accentTick, cyanPaint, warmDetail = true)
            }
            "inss" -> {
                val shield = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.80f, cy - r * 0.62f, cx + r * 0.80f, cy + r * 0.62f),
                        r * 0.22f,
                        r * 0.22f,
                        Path.Direction.CW
                    )
                }
                val glyph = Path().apply {
                    moveTo(cx - r * 0.50f, cy + r * 0.26f)
                    lineTo(cx - r * 0.50f, cy - r * 0.26f)
                    moveTo(cx - r * 0.22f, cy + r * 0.26f)
                    lineTo(cx - r * 0.22f, cy - r * 0.26f)
                    lineTo(cx + r * 0.06f, cy + r * 0.26f)
                    lineTo(cx + r * 0.06f, cy - r * 0.26f)
                    moveTo(cx + r * 0.52f, cy - r * 0.26f)
                    lineTo(cx + r * 0.26f, cy - r * 0.26f)
                    lineTo(cx + r * 0.26f, cy)
                    lineTo(cx + r * 0.52f, cy)
                    lineTo(cx + r * 0.52f, cy + r * 0.26f)
                    lineTo(cx + r * 0.26f, cy + r * 0.26f)
                }
                drawLightPath(shield, bluePaint)
                drawLightPath(glyph, brightPaint)
            }
            "kodi" -> {
                val diamond = Path().apply {
                    moveTo(cx, cy - r * 0.86f)
                    lineTo(cx + r * 0.86f, cy)
                    lineTo(cx, cy + r * 0.86f)
                    lineTo(cx - r * 0.86f, cy)
                    close()
                }
                val facets = Path().apply {
                    moveTo(cx - r * 0.42f, cy - r * 0.42f)
                    lineTo(cx + r * 0.42f, cy + r * 0.42f)
                    moveTo(cx - r * 0.42f, cy + r * 0.42f)
                    lineTo(cx + r * 0.42f, cy - r * 0.42f)
                    moveTo(cx - r * 0.08f, cy - r * 0.20f)
                    lineTo(cx + r * 0.20f, cy)
                    lineTo(cx - r * 0.08f, cy + r * 0.20f)
                }
                drawLightPath(diamond, cyanPaint)
                drawLightPath(facets, brightPaint)
            }
            "rar" -> {
                val books = Path().apply {
                    addRoundRect(RectF(cx - r * 0.76f, cy - r * 0.74f, cx + r * 0.76f, cy - r * 0.32f), r * 0.10f, r * 0.10f, Path.Direction.CW)
                    addRoundRect(RectF(cx - r * 0.76f, cy - r * 0.21f, cx + r * 0.76f, cy + r * 0.21f), r * 0.10f, r * 0.10f, Path.Direction.CW)
                    addRoundRect(RectF(cx - r * 0.76f, cy + r * 0.32f, cx + r * 0.76f, cy + r * 0.74f), r * 0.10f, r * 0.10f, Path.Direction.CW)
                }
                val belt = Path().apply {
                    addRect(RectF(cx - r * 0.16f, cy - r * 0.80f, cx + r * 0.16f, cy + r * 0.80f), Path.Direction.CW)
                }
                drawLightPath(books, cyanPaint)
                drawLightPath(belt, brightPaint, warmDetail = profile.mode == LunaLightAccentMode.COPPER_DETAIL)
            }
            "snaptube" -> {
                val ring = Path().apply {
                    addArc(RectF(cx - r * 0.82f, cy - r * 0.82f, cx + r * 0.82f, cy + r * 0.82f), 25f, 310f)
                }
                val arrow = Path().apply {
                    moveTo(cx, cy - r * 0.50f)
                    lineTo(cx, cy + r * 0.42f)
                    moveTo(cx - r * 0.36f, cy + r * 0.08f)
                    lineTo(cx, cy + r * 0.46f)
                    lineTo(cx + r * 0.36f, cy + r * 0.08f)
                }
                drawLightPath(ring, bluePaint)
                drawLightPath(arrow, brightPaint)
            }
            "xplayer" -> {
                val frame = Path().apply {
                    addRoundRect(RectF(cx - r * 0.82f, cy - r * 0.68f, cx + r * 0.82f, cy + r * 0.68f), r * 0.22f, r * 0.22f, Path.Direction.CW)
                }
                val xPlay = Path().apply {
                    moveTo(cx - r * 0.36f, cy - r * 0.30f)
                    lineTo(cx + r * 0.34f, cy + r * 0.30f)
                    moveTo(cx + r * 0.34f, cy - r * 0.30f)
                    lineTo(cx - r * 0.36f, cy + r * 0.30f)
                }
                drawLightPath(frame, cyanPaint)
                drawLightPath(xPlay, brightPaint)
            }
            "andftp" -> {
                val globe = Path().apply {
                    addCircle(cx - r * 0.16f, cy - r * 0.12f, r * 0.52f, Path.Direction.CW)
                }
                val arrows = Path().apply {
                    moveTo(cx - r * 0.18f, cy + r * 0.56f)
                    lineTo(cx + r * 0.74f, cy + r * 0.56f)
                    lineTo(cx + r * 0.52f, cy + r * 0.36f)
                    moveTo(cx + r * 0.74f, cy + r * 0.20f)
                    lineTo(cx - r * 0.04f, cy + r * 0.20f)
                    lineTo(cx + r * 0.18f, cy)
                }
                drawLightPath(globe, cyanPaint)
                drawLightPath(arrows, brightPaint)
            }
            "videoconverter" -> {
                val loop = Path().apply {
                    addArc(RectF(cx - r * 0.80f, cy - r * 0.80f, cx + r * 0.80f, cy + r * 0.80f), -20f, 155f)
                    addArc(RectF(cx - r * 0.80f, cy - r * 0.80f, cx + r * 0.80f, cy + r * 0.80f), 160f, 155f)
                }
                val play = Path().apply {
                    moveTo(cx - r * 0.20f, cy - r * 0.28f)
                    lineTo(cx + r * 0.30f, cy)
                    lineTo(cx - r * 0.20f, cy + r * 0.28f)
                    close()
                }
                drawLightPath(loop, cyanPaint)
                drawLightPath(play, brightPaint)
            }
            "files" -> {
                val folder = Path().apply {
                    moveTo(cx - r * 0.82f, cy - r * 0.52f)
                    lineTo(cx - r * 0.18f, cy - r * 0.52f)
                    lineTo(cx, cy - r * 0.30f)
                    lineTo(cx + r * 0.82f, cy - r * 0.30f)
                    lineTo(cx + r * 0.82f, cy + r * 0.60f)
                    lineTo(cx - r * 0.82f, cy + r * 0.60f)
                    close()
                }
                val sheet = Path().apply {
                    moveTo(cx - r * 0.44f, cy + r * 0.06f)
                    lineTo(cx + r * 0.44f, cy + r * 0.06f)
                    moveTo(cx - r * 0.44f, cy + r * 0.30f)
                    lineTo(cx + r * 0.22f, cy + r * 0.30f)
                }
                drawLightPath(folder, cyanPaint)
                drawLightPath(sheet, brightPaint, warmDetail = profile.mode == LunaLightAccentMode.COPPER_DETAIL)
            }
            "phone" -> {
                val handset = Path().apply {
                    moveTo(cx - r * 0.56f, cy - r * 0.58f)
                    lineTo(cx - r * 0.26f, cy - r * 0.66f)
                    lineTo(cx - r * 0.14f, cy - r * 0.30f)
                    lineTo(cx - r * 0.30f, cy - r * 0.14f)
                    quadTo(cx - r * 0.10f, cy + r * 0.16f, cx + r * 0.18f, cy + r * 0.30f)
                    lineTo(cx + r * 0.34f, cy + r * 0.14f)
                    lineTo(cx + r * 0.68f, cy + r * 0.28f)
                    lineTo(cx + r * 0.60f, cy + r * 0.58f)
                    quadTo(cx + r * 0.08f, cy + r * 0.72f, cx - r * 0.44f, cy + r * 0.20f)
                    quadTo(cx - r * 0.72f, cy - r * 0.16f, cx - r * 0.56f, cy - r * 0.58f)
                    close()
                }
                val wave = Path().apply {
                    addArc(RectF(cx - r * 0.04f, cy - r * 0.66f, cx + r * 0.68f, cy + r * 0.06f), -85f, 80f)
                }
                drawLightPath(handset, cyanPaint)
                drawLightPath(wave, brightPaint, warmDetail = true)
            }
            "messages" -> {
                val bubble = Path().apply {
                    moveTo(cx - r * 0.78f, cy - r * 0.58f)
                    lineTo(cx + r * 0.78f, cy - r * 0.58f)
                    lineTo(cx + r * 0.78f, cy + r * 0.34f)
                    lineTo(cx - r * 0.26f, cy + r * 0.34f)
                    lineTo(cx - r * 0.78f, cy + r * 0.70f)
                    close()
                }
                val lines = Path().apply {
                    moveTo(cx - r * 0.42f, cy - r * 0.22f)
                    lineTo(cx + r * 0.42f, cy - r * 0.22f)
                    moveTo(cx - r * 0.42f, cy + r * 0.02f)
                    lineTo(cx + r * 0.20f, cy + r * 0.02f)
                }
                drawLightPath(bubble, cyanPaint)
                drawLightPath(lines, brightPaint)
            }
            "camera" -> {
                val body = Path().apply {
                    moveTo(cx - r * 0.84f, cy - r * 0.40f)
                    lineTo(cx - r * 0.38f, cy - r * 0.40f)
                    lineTo(cx - r * 0.22f, cy - r * 0.62f)
                    lineTo(cx + r * 0.22f, cy - r * 0.62f)
                    lineTo(cx + r * 0.38f, cy - r * 0.40f)
                    lineTo(cx + r * 0.84f, cy - r * 0.40f)
                    lineTo(cx + r * 0.84f, cy + r * 0.60f)
                    lineTo(cx - r * 0.84f, cy + r * 0.60f)
                    close()
                }
                val aperture = Path().apply {
                    addCircle(cx, cy + r * 0.10f, r * 0.30f, Path.Direction.CW)
                }
                drawLightPath(body, cyanPaint)
                drawLightPath(aperture, brightPaint)
                drawLightPoint(cx + r * 0.56f, cy - r * 0.16f, strokeBase * 0.72f, warm = true)
            }
            "gallery" -> {
                val frame = Path().apply {
                    addRoundRect(RectF(cx - r * 0.80f, cy - r * 0.66f, cx + r * 0.80f, cy + r * 0.66f), r * 0.18f, r * 0.18f, Path.Direction.CW)
                }
                val horizon = Path().apply {
                    moveTo(cx - r * 0.62f, cy + r * 0.40f)
                    lineTo(cx - r * 0.16f, cy - r * 0.04f)
                    lineTo(cx + r * 0.16f, cy + r * 0.24f)
                    lineTo(cx + r * 0.40f, cy + r * 0.02f)
                    lineTo(cx + r * 0.66f, cy + r * 0.40f)
                }
                drawLightPath(frame, cyanPaint)
                drawLightPath(horizon, brightPaint)
                drawLightPoint(cx + r * 0.40f, cy - r * 0.32f, strokeBase * 0.75f, warm = true)
            }
            "settings" -> {
                val teeth = Path().apply {
                    for (i in 0 until 8) {
                        val a0 = Math.toRadians((i * 45 - 11).toDouble())
                        val a1 = Math.toRadians((i * 45 + 11).toDouble())
                        val a2 = Math.toRadians((i * 45 + 19).toDouble())
                        val a3 = Math.toRadians((i * 45 + 34).toDouble())
                        val ro = r * 0.86f
                        val ri = r * 0.64f
                        val x0 = cx + (ro * cos(a0)).toFloat()
                        val y0 = cy + (ro * sin(a0)).toFloat()
                        if (i == 0) moveTo(x0, y0) else lineTo(x0, y0)
                        lineTo(cx + (ro * cos(a1)).toFloat(), cy + (ro * sin(a1)).toFloat())
                        lineTo(cx + (ri * cos(a2)).toFloat(), cy + (ri * sin(a2)).toFloat())
                        lineTo(cx + (ri * cos(a3)).toFloat(), cy + (ri * sin(a3)).toFloat())
                    }
                    close()
                }
                val outerHub = Path().apply { addCircle(cx, cy, r * 0.42f, Path.Direction.CW) }
                val hub = Path().apply { addCircle(cx, cy, r * 0.24f, Path.Direction.CW) }
                drawLightPath(teeth, cyanPaint)
                drawLightPath(outerHub, bluePaint)
                drawLightPath(hub, brightPaint)
            }
            "clock" -> {
                val dial = Path().apply { addCircle(cx, cy, r * 0.82f, Path.Direction.CW) }
                val hands = Path().apply {
                    moveTo(cx, cy - r * 0.50f)
                    lineTo(cx, cy)
                    lineTo(cx + r * 0.36f, cy + r * 0.20f)
                }
                val ticks = Path().apply {
                    moveTo(cx, cy - r * 0.80f); lineTo(cx, cy - r * 0.66f)
                    moveTo(cx, cy + r * 0.66f); lineTo(cx, cy + r * 0.80f)
                    moveTo(cx - r * 0.80f, cy); lineTo(cx - r * 0.66f, cy)
                    moveTo(cx + r * 0.66f, cy); lineTo(cx + r * 0.80f, cy)
                }
                drawLightPath(dial, cyanPaint)
                drawLightPath(ticks, bluePaint)
                drawLightPath(hands, brightPaint)
                drawLightPoint(cx, cy, strokeBase * 0.72f, warm = true)
            }
            "calculator" -> {
                val frame = Path().apply {
                    addRoundRect(RectF(cx - r * 0.78f, cy - r * 0.78f, cx + r * 0.78f, cy + r * 0.78f), r * 0.24f, r * 0.24f, Path.Direction.CW)
                }
                val plus = Path().apply {
                    moveTo(cx - r * 0.48f, cy - r * 0.30f); lineTo(cx - r * 0.14f, cy - r * 0.30f)
                    moveTo(cx - r * 0.31f, cy - r * 0.47f); lineTo(cx - r * 0.31f, cy - r * 0.13f)
                }
                val minus = Path().apply {
                    moveTo(cx + r * 0.14f, cy - r * 0.30f); lineTo(cx + r * 0.48f, cy - r * 0.30f)
                }
                val times = Path().apply {
                    moveTo(cx - r * 0.44f, cy + r * 0.16f); lineTo(cx - r * 0.18f, cy + r * 0.42f)
                    moveTo(cx - r * 0.18f, cy + r * 0.16f); lineTo(cx - r * 0.44f, cy + r * 0.42f)
                }
                val eq = Path().apply {
                    moveTo(cx + r * 0.14f, cy + r * 0.22f); lineTo(cx + r * 0.48f, cy + r * 0.22f)
                    moveTo(cx + r * 0.14f, cy + r * 0.40f); lineTo(cx + r * 0.48f, cy + r * 0.40f)
                }
                drawLightPath(frame, cyanPaint)
                drawLightPath(plus, brightPaint)
                drawLightPath(minus, brightPaint)
                drawLightPath(times, cyanPaint)
                drawLightPath(eq, cyanPaint, warmDetail = true)
            }
            "calendar" -> {
                val box = Path().apply {
                    addRoundRect(RectF(cx - r * 0.80f, cy - r * 0.62f, cx + r * 0.80f, cy + r * 0.76f), r * 0.22f, r * 0.22f, Path.Direction.CW)
                }
                val header = Path().apply {
                    moveTo(cx - r * 0.80f, cy - r * 0.22f)
                    lineTo(cx + r * 0.80f, cy - r * 0.22f)
                    moveTo(cx - r * 0.38f, cy - r * 0.82f)
                    lineTo(cx - r * 0.38f, cy - r * 0.46f)
                    moveTo(cx + r * 0.38f, cy - r * 0.82f)
                    lineTo(cx + r * 0.38f, cy - r * 0.46f)
                }
                val cells = Path().apply {
                    val cols = floatArrayOf(-0.42f, 0f, 0.42f)
                    val rows = floatArrayOf(0.08f, 0.42f)
                    for (ryCell in rows) {
                        for (cxCell in cols) {
                            addRoundRect(
                                RectF(cx + r * (cxCell - 0.09f), cy + r * (ryCell - 0.07f), cx + r * (cxCell + 0.09f), cy + r * (ryCell + 0.07f)),
                                r * 0.03f, r * 0.03f, Path.Direction.CW
                            )
                        }
                    }
                }
                drawLightPath(box, cyanPaint)
                drawLightPath(header, brightPaint)
                drawLightPath(cells, bluePaint)
            }
        }
        return true
    }

    /**
     * Renders unified icons for the official ÍRIS LUMEN theme:
     * dark graphite & deep midnight-blue translucent glass chassis, luminous cyan-to-violet rim,
     * metallic copper micro-accents, and immediately recognizable app symbols.
     */
    private fun renderUnifiedIrisLumenIcon(
        cacheIdentity: String,
        packageName: String,
        activityName: String,
        fallback: Drawable
    ): Drawable {
        val size = 192
        val cacheKey = "iris_lumen_glass_v2:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly if disk entry was corrupted
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val margin = size * 0.08f
        val rect = RectF(margin, margin, size - margin, size - margin)
        val radius = size * 0.22f
        val squirclePath = Path().apply {
            addRoundRect(rect, radius, radius, Path.Direction.CW)
        }

        // 1. Controlled outer cyan-to-violet atmospheric glow
        val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4.0f
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                Color.argb(115, 34, 211, 238),
                Color.argb(110, 139, 92, 246),
                Shader.TileMode.CLAMP
            )
            maskFilter = BlurMaskFilter(5.0f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawPath(squirclePath, auraPaint)

        // 2. Dark graphite & midnight-blue translucent glass chassis
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                intArrayOf(
                    Color.argb(232, 14, 22, 42),
                    Color.argb(238, 8, 14, 29),
                    Color.argb(234, 15, 19, 44)
                ),
                floatArrayOf(0f, 0.54f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(squirclePath, bgPaint)

        // 3. Recessed spatial glass well & subtle cyan perimeter trace
        canvas.save()
        canvas.clipPath(squirclePath)
        val inset = size * 0.145f
        val innerBox = RectF(
            rect.left + inset,
            rect.top + inset,
            rect.right - inset,
            rect.bottom - inset
        )
        val wellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                size / 2f,
                size * 0.44f,
                size * 0.42f,
                Color.argb(145, 19, 32, 60),
                Color.argb(175, 5, 10, 22),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(innerBox, radius * 0.62f, radius * 0.62f, wellPaint)

        val reticlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = Color.argb(58, 34, 211, 238)
        }
        canvas.drawRoundRect(innerBox, radius * 0.62f, radius * 0.62f, reticlePaint)
        canvas.restore()

        // 4. Bespoke recognizable symbol for curated apps, or fidelity-preserving fallback
        val drewCurated = drawIrisLumenCuratedSymbol(
            canvas = canvas,
            pkg = packageName.lowercase(),
            act = activityName.lowercase(),
            size = size
        )
        if (!drewCurated) {
            val prepared = prepareForegroundSymbol(fallback, 128)
            if (prepared.isIsolatedSilhouette) {
                if (hasColorfulForeground(prepared.bitmap)) {
                    drawIrisLumenIsolatedColorArtwork(canvas, prepared.bitmap, size)
                } else {
                    drawIrisLumenHolographicSymbol(canvas, prepared.bitmap, size)
                }
            } else {
                drawIrisLumenGlassArtwork(canvas, prepared.bitmap, size)
            }
            if (!prepared.bitmap.isRecycled) {
                prepared.bitmap.recycle()
            }
        }

        // 5. Controlled top-left refractive glass sheen (kept subtle to preserve symbol legibility)
        canvas.save()
        canvas.clipPath(squirclePath)
        val sheenPath = Path().apply {
            addOval(
                RectF(
                    rect.left - size * 0.14f,
                    rect.top - size * 0.36f,
                    rect.right + size * 0.12f,
                    rect.top + rect.height() * 0.38f
                ),
                Path.Direction.CW
            )
        }
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.top + rect.height() * 0.38f,
                Color.argb(30, 236, 254, 255),
                Color.argb(0, 34, 211, 238),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(sheenPath, sheenPaint)
        canvas.restore()

        // 6. Luminous cyan-to-violet border + warm copper corner micro-accents
        val outerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.0f
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                intArrayOf(
                    Color.argb(232, 34, 211, 238),
                    Color.argb(205, 139, 92, 246),
                    Color.argb(224, 34, 211, 238)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(squirclePath, outerBorderPaint)

        val innerRimRect = RectF(rect.left + 3.0f, rect.top + 3.0f, rect.right - 3.0f, rect.bottom - 3.0f)
        val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.1f
            color = Color.argb(95, 236, 254, 255)
        }
        canvas.drawRoundRect(innerRimRect, max(4f, radius - 3.0f), max(4f, radius - 3.0f), innerRimPaint)

        val copperTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(228, 251, 146, 60)
        }
        val tickOffset = size * 0.145f
        val tickRadius = 2.3f
        canvas.drawCircle(rect.left + tickOffset, rect.top + tickOffset, tickRadius, copperTickPaint)
        canvas.drawCircle(rect.right - tickOffset, rect.top + tickOffset, tickRadius, copperTickPaint)
        canvas.drawCircle(rect.left + tickOffset, rect.bottom - tickOffset, tickRadius, copperTickPaint)
        canvas.drawCircle(rect.right - tickOffset, rect.bottom - tickOffset, tickRadius, copperTickPaint)

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Disk cache write is best-effort
        }
        return BitmapDrawable(context.resources, out)
    }

    private fun loadThemeArtifactBaseBitmap(fileName: String, targetSize: Int): Bitmap? {
        val assetPath = "icon_packs/theme_bases/$fileName"
        val cacheKey = "theme_cgi_base_v2:$assetPath#$targetSize"
        bitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        return try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return null
            val scaled = if (decoded.width != targetSize || decoded.height != targetSize) {
                Bitmap.createScaledBitmap(decoded, targetSize, targetSize, true).also {
                    if (it !== decoded && !decoded.isRecycled) decoded.recycle()
                }
            } else {
                decoded
            }
            bitmapCache.put(cacheKey, scaled)
            scaled
        } catch (_: Exception) {
            null
        }
    }

    private fun drawThemeBaseGroundedShadowAndReflection(
        canvas: Canvas,
        size: Int,
        baseBitmap: Bitmap?,
        baseRect: RectF,
        contactShadowColor: Int,
        floorReflectionColor: Int? = null,
        floorHorizonColor: Int? = null
    ) {
        val cx = baseRect.centerX()
        val floorY = min(size * 0.965f, baseRect.bottom + size * 0.008f)
        if (baseBitmap != null && !baseBitmap.isRecycled) {
            val baseMask = baseBitmap.extractAlpha()
            // Grounded 3D ambient occlusion contact shadow
            canvas.save()
            canvas.translate(0f, size * 0.018f)
            canvas.drawBitmap(
                baseMask,
                null,
                baseRect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    color = contactShadowColor
                    maskFilter = BlurMaskFilter(size * 0.032f, BlurMaskFilter.Blur.NORMAL)
                }
            )
            canvas.restore()

            // Optional subtle reflective floor bounce directly below base bottom edge
            if (floorReflectionColor != null) {
                val mirrorBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val mc = Canvas(mirrorBmp)
                mc.save()
                mc.scale(1f, -0.26f, cx, floorY)
                mc.drawBitmap(
                    baseMask,
                    null,
                    baseRect,
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        color = floorReflectionColor
                        maskFilter = BlurMaskFilter(3.8f, BlurMaskFilter.Blur.NORMAL)
                    }
                )
                mc.restore()
                val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                    shader = LinearGradient(
                        0f,
                        floorY - size * 0.02f,
                        0f,
                        size.toFloat(),
                        intArrayOf(
                            Color.argb(175, 255, 255, 255),
                            Color.argb(65, 255, 255, 255),
                            Color.TRANSPARENT
                        ),
                        floatArrayOf(0f, 0.45f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                mc.drawRect(0f, 0f, size.toFloat(), size.toFloat(), fadePaint)
                canvas.drawBitmap(mirrorBmp, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                mirrorBmp.recycle()
            }
            baseMask.recycle()
        } else {
            canvas.drawOval(
                RectF(cx - size * 0.34f, floorY - size * 0.04f, cx + size * 0.34f, floorY + size * 0.03f),
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = contactShadowColor
                    maskFilter = BlurMaskFilter(size * 0.03f, BlurMaskFilter.Blur.NORMAL)
                }
            )
        }

        if (floorHorizonColor != null) {
            val span = size * 0.32f
            canvas.drawLine(
                cx - span,
                floorY,
                cx + span,
                floorY,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    strokeWidth = 1.4f
                    shader = LinearGradient(
                        cx - span,
                        floorY,
                        cx + span,
                        floorY,
                        intArrayOf(Color.TRANSPARENT, floorHorizonColor, Color.TRANSPARENT),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
            )
        }
    }

    private fun buildThemeOctagonPath(cx: Float, cy: Float, radius: Float, chamferRatio: Float = 0.414f): Path {
        val k = radius * chamferRatio
        return Path().apply {
            moveTo(cx - k, cy - radius)
            lineTo(cx + k, cy - radius)
            lineTo(cx + radius, cy - k)
            lineTo(cx + radius, cy + k)
            lineTo(cx + k, cy + radius)
            lineTo(cx - k, cy + radius)
            lineTo(cx - radius, cy + k)
            lineTo(cx - radius, cy - k)
            close()
        }
    }

    private fun buildThemeSquirclePath(rect: RectF, cornerRatio: Float = 0.28f): Path {
        val rx = rect.width() * cornerRatio
        val ry = rect.height() * cornerRatio
        return Path().apply {
            addRoundRect(rect, rx, ry, Path.Direction.CW)
        }
    }

    /**
     * Adds deep internal cavity ambient occlusion along the inner bezel wall + subtle volumetric
     * luminescence radiating from inside the artifact cavity behind the extruded 3D symbol.
     * Replaces flat opaque center circles so textured bases (quartz, porcelain fissures, watch gears)
     * remain visible beneath the 3D symbol.
     */
    private fun drawThemeCavityDepthAndVolumetricGlow(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        cavityClipPath: Path,
        cavityRadius: Float,
        innerWallAoColor: Int,
        innerWallAoMidColor: Int,
        volumetricCoreColor: Int,
        volumetricMidColor: Int,
        volumetricRadius: Float = cavityRadius * 0.86f
    ) {
        canvas.save()
        canvas.clipPath(cavityClipPath)

        // Subtle recessed inner-wall ambient occlusion vignette (completely clear center, deep perimeter wall shadow)
        canvas.drawCircle(
            cx,
            cy,
            cavityRadius * 1.06f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx,
                    cy,
                    cavityRadius * 1.06f,
                    intArrayOf(
                        Color.TRANSPARENT,
                        Color.TRANSPARENT,
                        innerWallAoMidColor,
                        innerWallAoColor
                    ),
                    floatArrayOf(0f, 0.52f, 0.80f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )

        // Volumetric core luminescence emerging from deep inside the chamber behind the sculpted emblem
        canvas.drawCircle(
            cx - cavityRadius * 0.06f,
            cy - cavityRadius * 0.08f,
            volumetricRadius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx - cavityRadius * 0.06f,
                    cy - cavityRadius * 0.08f,
                    volumetricRadius,
                    intArrayOf(volumetricCoreColor, volumetricMidColor, Color.TRANSPARENT),
                    floatArrayOf(0f, 0.44f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )

        canvas.restore()
    }

    /**
     * Renders a unified curved convex glass / sapphire / crystal dome lens covering BOTH the
     * cavity interior and the sculpted 3D symbol so the entire icon reads as one solid encapsulated artifact.
     */
    private fun drawThemeConvexGlassDomeOverlay(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        domeClipPath: Path,
        domeRadius: Float,
        upperSpecularRgb: IntArray,
        lowerBounceRgb: IntArray,
        upperCrescentAlpha: Int = 54,
        lowerBounceAlpha: Int = 34,
        rimHighlightAlpha: Int = 72
    ) {
        canvas.save()
        canvas.clipPath(domeClipPath)

        // 1. Broad convex dome Fresnel glass sheen curving across upper-left quadrant
        val sheenCenterX = cx - domeRadius * 0.30f
        val sheenCenterY = cy - domeRadius * 0.44f
        val sheenRect = RectF(
            sheenCenterX - domeRadius * 0.92f,
            sheenCenterY - domeRadius * 0.62f,
            sheenCenterX + domeRadius * 0.92f,
            sheenCenterY + domeRadius * 0.58f
        )
        canvas.save()
        canvas.rotate(-22f, cx, cy)
        canvas.drawOval(
            sheenRect,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    cx,
                    sheenRect.top,
                    cx,
                    sheenRect.bottom,
                    intArrayOf(
                        Color.argb(upperCrescentAlpha, upperSpecularRgb[0], upperSpecularRgb[1], upperSpecularRgb[2]),
                        Color.argb((upperCrescentAlpha * 0.34f).toInt(), upperSpecularRgb[0], upperSpecularRgb[1], upperSpecularRgb[2]),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        canvas.restore()

        // 2. Subtle internal caustic rim bounce along lower-right glass dome curvature
        val rimBounceR = domeRadius * 0.92f
        val bounceRect = RectF(cx - rimBounceR, cy - rimBounceR, cx + rimBounceR, cy + rimBounceR)
        canvas.drawArc(
            bounceRect,
            18f,
            96f,
            false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = max(2.2f, domeRadius * 0.085f)
                strokeCap = Paint.Cap.ROUND
                maskFilter = BlurMaskFilter(2.6f, BlurMaskFilter.Blur.NORMAL)
                shader = LinearGradient(
                    cx + domeRadius * 0.25f,
                    cy + domeRadius * 0.85f,
                    cx + domeRadius * 0.85f,
                    cy + domeRadius * 0.20f,
                    intArrayOf(
                        Color.TRANSPARENT,
                        Color.argb(lowerBounceAlpha, lowerBounceRgb[0], lowerBounceRgb[1], lowerBounceRgb[2]),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )

        // 3. Razor-clean convex sapphire/crystal specular meniscus highlight along upper-left edge
        val meniscusR = domeRadius * 0.945f
        val meniscusRect = RectF(cx - meniscusR, cy - meniscusR, cx + meniscusR, cy + meniscusR)
        canvas.drawArc(
            meniscusRect,
            196f,
            94f,
            false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.45f
                strokeCap = Paint.Cap.ROUND
                shader = LinearGradient(
                    cx - meniscusR,
                    cy - meniscusR * 0.25f,
                    cx + meniscusR * 0.15f,
                    cy - meniscusR,
                    intArrayOf(
                        Color.TRANSPARENT,
                        Color.argb(rimHighlightAlpha, 255, 255, 255),
                        Color.argb((rimHighlightAlpha * 0.55f).toInt(), upperSpecularRgb[0], upperSpecularRgb[1], upperSpecularRgb[2]),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.38f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )

        canvas.restore()
    }

    /**
     * Recomputes full-span 3D chamfer + spherical dome normals across the ENTIRE symbol stroke width
     * (never capping early into flat 2D plateaus inside solid shapes) while carving crisp internal glyph detail.
     */
    private fun computeFullSpanTheme3DNormals(
        field: SilhouetteHeightField,
        bevelSpanRatio: Float = 0.22f,
        domeWeight: Float = 0.24f,
        slopeGain: Float = 4.9f
    ): Triple<FloatArray, FloatArray, FloatArray> {
        val w = field.size
        val nPixels = w * w
        val fullDist = FloatArray(nPixels)
        val capDist = max(16f, w * bevelSpanRatio)
        for (i in 0 until nPixels) {
            if (((field.srcPx[i] ushr 24) and 0xFF) >= 32) {
                fullDist[i] = capDist
            }
        }
        for (y in 1 until w - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                if (fullDist[idx] > 0f) {
                    val dUp = fullDist[idx - w] + 1f
                    val dLeft = fullDist[idx - 1] + 1f
                    val dDiag = fullDist[idx - w - 1] + 1.414f
                    fullDist[idx] = min(fullDist[idx], min(dUp, min(dLeft, dDiag)))
                }
            }
        }
        for (y in w - 2 downTo 1) {
            val row = y * w
            for (x in w - 2 downTo 1) {
                val idx = row + x
                if (fullDist[idx] > 0f) {
                    val dDown = fullDist[idx + w] + 1f
                    val dRight = fullDist[idx + 1] + 1f
                    val dDiag = fullDist[idx + w + 1] + 1.414f
                    fullDist[idx] = min(fullDist[idx], min(dDown, min(dRight, dDiag)))
                }
            }
        }

        var localMaxDist = 10f
        for (i in 0 until nPixels) {
            if (fullDist[i] > localMaxDist) localMaxDist = fullDist[i]
        }
        val normScale = localMaxDist.coerceIn(11f, capDist)
        val lumaRange = (field.maxLuma - field.minLuma).coerceAtLeast(0.01f)
        val cx = w * 0.5f
        val cy = w * 0.5f
        val invHalf = 1f / max(1f, w * 0.52f)

        val rawH = FloatArray(nPixels)
        for (y in 0 until w) {
            val row = y * w
            val dy = (y - cy) * invHalf
            for (x in 0 until w) {
                val idx = row + x
                if (fullDist[idx] > 0f) {
                    val nd = (fullDist[idx] / normScale).coerceIn(0f, 1f)
                    val bevelDome = sqrt(nd * (2f - nd))
                    val dx = (x - cx) * invHalf
                    val r2 = (dx * dx + dy * dy).coerceIn(0f, 1f)
                    val globalSpherical = 1f - r2
                    val normL = if (field.isNearlyFlat) 0.5f else ((field.luma[idx] - field.minLuma) / lumaRange).coerceIn(0f, 1f)
                    rawH[idx] = bevelDome * (0.74f - domeWeight * 0.35f) + globalSpherical * domeWeight + normL * 0.18f
                }
            }
        }

        // Two-pass 3x3 Gaussian height smoothing so 3D metallic curvature stays glassy without stair-steps
        val pass1 = FloatArray(nPixels)
        for (y in 1 until w - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                pass1[idx] = (
                    rawH[idx - w - 1] + 2f * rawH[idx - w] + rawH[idx - w + 1] +
                        2f * rawH[idx - 1] + 4f * rawH[idx] + 2f * rawH[idx + 1] +
                        rawH[idx + w - 1] + 2f * rawH[idx + w] + rawH[idx + w + 1]
                    ) / 16f
            }
        }
        val smoothH = FloatArray(nPixels)
        for (y in 1 until w - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                smoothH[idx] = (
                    pass1[idx - w - 1] + 2f * pass1[idx - w] + pass1[idx - w + 1] +
                        2f * pass1[idx - 1] + 4f * pass1[idx] + 2f * pass1[idx + 1] +
                        pass1[idx + w - 1] + 2f * pass1[idx + w] + pass1[idx + w + 1]
                    ) / 16f
            }
        }

        val nxArr = FloatArray(nPixels)
        val nyArr = FloatArray(nPixels)
        val nzArr = FloatArray(nPixels)
        for (y in 0 until w) {
            val row = y * w
            val yUp = max(0, y - 1) * w
            val yDn = min(w - 1, y + 1) * w
            for (x in 0 until w) {
                val idx = row + x
                val xL = max(0, x - 1)
                val xR = min(w - 1, x + 1)
                val dhdx = (smoothH[row + xR] - smoothH[row + xL]) * slopeGain
                val dhdy = (smoothH[yDn + x] - smoothH[yUp + x]) * slopeGain
                val invLen = 1f / sqrt(dhdx * dhdx + dhdy * dhdy + 1f)
                nxArr[idx] = -dhdx * invLen
                nyArr[idx] = -dhdy * invLen
                nzArr[idx] = invLen
            }
        }
        return Triple(nxArr, nyArr, nzArr)
    }

    /**
     * Sculpts an icon silhouette into true Plasma Chrome-grade solid 3D noble material with:
     * - Full-span dome + chamfer normals (zero flat interior plateau)
     * - Radial conic + lathe anisotropic brushed HDRI studio reflections
     * - Carved internal detail preservation (`edgeScore`, `signedDetail`)
     * - Sharp metallic/crystal rim bevel contours.
     */
    private fun sculptNobleMaterial3DPixels(
        field: SilhouetteHeightField,
        nxArr: FloatArray,
        nyArr: FloatArray,
        nzArr: FloatArray,
        surfaceStopsT: FloatArray,
        surfaceStopsRgb: Array<IntArray>,
        rimWidthPx: Float,
        rimDarkColor: Int,
        rimMidColor: Int,
        rimBrightColor: Int,
        rimDualAccentColor: Int?,
        perimeterAccentColor: Int?,
        specularBoost: Float,
        specularPower: Float,
        fresnelBoost: Float,
        specularTintRgb: IntArray,
        anisotropyStrength: Float,
        internalSubsurfaceBoost: Float = 0f,
        subsurfaceTintRgb: IntArray = intArrayOf(255, 255, 255)
    ): Bitmap {
        val w = field.size
        val outPx = IntArray(w * w)
        val cx = w * 0.5f
        val cy = w * 0.5f
        val lumaRange = (field.maxLuma - field.minLuma).coerceAtLeast(0.01f)

        val darkR = Color.red(rimDarkColor).toFloat()
        val darkG = Color.green(rimDarkColor).toFloat()
        val darkB = Color.blue(rimDarkColor).toFloat()
        val midR = Color.red(rimMidColor).toFloat()
        val midG = Color.green(rimMidColor).toFloat()
        val midB = Color.blue(rimMidColor).toFloat()
        val hiR = Color.red(rimBrightColor).toFloat()
        val hiG = Color.green(rimBrightColor).toFloat()
        val hiB = Color.blue(rimBrightColor).toFloat()
        val accR = if (rimDualAccentColor != null) Color.red(rimDualAccentColor).toFloat() else midR
        val accG = if (rimDualAccentColor != null) Color.green(rimDualAccentColor).toFloat() else midG
        val accB = if (rimDualAccentColor != null) Color.blue(rimDualAccentColor).toFloat() else midB

        val solidEdgeLimit = (rimWidthPx * 0.45f).coerceAtLeast(1.1f)
        val fadeSpan = (rimWidthPx - solidEdgeLimit).coerceAtLeast(0.6f)

        for (y in 0 until w) {
            val row = y * w
            val yUp = max(0, y - 1) * w
            val yDn = min(w - 1, y + 1) * w
            for (x in 0 until w) {
                val idx = row + x
                val px = field.srcPx[idx]
                val a = (px ushr 24) and 0xFF
                if (a < 8) continue

                val nx = nxArr[idx]
                val ny = nyArr[idx]
                val nz = nzArr[idx]
                val d = field.dist[idx]

                // Radial conic + lathe anisotropic brushed reflection (matching Plasma Chrome studio reflection)
                val dx = x - cx
                val dy = y - cy
                val ang = atan2(dy.toDouble(), dx.toDouble()).toFloat()
                val rad = sqrt(dx * dx + dy * dy)
                val conicPrimary = 0.5f + 0.5f * cos(ang * 2f + 0.72f)
                val conicSecondary = 0.5f + 0.5f * sin(ang * 3f - 0.42f)
                val latheMicro = 0.5f + 0.5f * sin(rad * 1.12f + sin(ang * 4f) * 1.15f)
                val brushed = conicPrimary * 0.58f + conicSecondary * 0.26f + latheMicro * 0.16f

                // Key + opposing rim + studio HDRI band reflections across full 3D normal field
                val diffKey = max(0f, nx * -0.58f + ny * -0.62f + nz * 0.53f)
                val diffRim = max(0f, nx * 0.56f + ny * 0.50f + nz * 0.34f)
                val specPrimary = (nx * -0.35f + ny * -0.40f + nz * 0.85f).coerceAtLeast(0f).pow(specularPower)
                val specGlint = (nx * -0.32f + ny * -0.36f + nz * 0.88f).coerceAtLeast(0f).pow(specularPower * 1.85f)
                val fresnel = (1f - nz).pow(1.75f)
                // Studio horizon reflection band (creates real liquid-metal / cut-gemstone S-curve contrast)
                val hdriBand = sin((nx * 1.9f + ny * 2.4f + brushed * 1.1f) * 2.2f) * 0.5f + 0.5f

                // Preserve internal glyph features via multi-channel edge carving
                var edgeScore = 0f
                var signedDetail = 0f
                if (x in 1 until w - 1 && y in 1 until w - 1) {
                    val idxL = row + (x - 1)
                    val idxR = row + (x + 1)
                    val idxU = yUp + x
                    val idxD = yDn + x
                    val aL = (field.srcPx[idxL] ushr 24) and 0xFF
                    val aR = (field.srcPx[idxR] ushr 24) and 0xFF
                    val aU = (field.srcPx[idxU] ushr 24) and 0xFF
                    val aD = (field.srcPx[idxD] ushr 24) and 0xFF
                    if (aL >= 24 && aR >= 24 && aU >= 24 && aD >= 24) {
                        val gradLuma = max(
                            abs(field.luma[idxL] - field.luma[idxR]),
                            abs(field.luma[idxU] - field.luma[idxD])
                        )
                        val gradRgb = max(
                            SilhouetteExtractionEngine.colorDistanceRgb(field.srcPx[idxL], field.srcPx[idxR]),
                            SilhouetteExtractionEngine.colorDistanceRgb(field.srcPx[idxU], field.srcPx[idxD])
                        ) / 360f
                        edgeScore = max(gradLuma, gradRgb).coerceIn(0f, 1f)
                        val neighborAvgLuma = (field.luma[idxL] + field.luma[idxR] + field.luma[idxU] + field.luma[idxD]) * 0.25f
                        signedDetail = (field.luma[idx] - neighborAvgLuma).coerceIn(-0.45f, 0.45f)
                    }
                }

                val normL = if (field.isNearlyFlat) {
                    if (field.maxLuma > 0.65f) 0.52f else 0.34f
                } else {
                    ((field.luma[idx] - field.minLuma) / lumaRange).coerceIn(0f, 1f)
                }

                // True dramatic high-contrast PBR ramp index: deep shadow troughs + glowing HDRI crests
                val carvedGroove = when {
                    signedDetail < -0.03f -> signedDetail * 0.88f
                    signedDetail > 0.03f -> signedDetail * 0.52f
                    else -> -edgeScore * 0.18f
                }
                val centerDepth = ((d - 2f) / (w * 0.18f)).coerceIn(0f, 1f)
                val hdriTone = (
                    0.10f +
                        normL * 0.26f +
                        diffKey * 0.28f +
                        diffRim * 0.08f +
                        hdriBand * 0.20f +
                        brushed * anisotropyStrength +
                        centerDepth * 0.06f +
                        carvedGroove
                    ).coerceIn(0f, 1f)

                val sampled = interpolateRgbRamp(surfaceStopsT, surfaceStopsRgb, hdriTone)
                var surfR = sampled[0].toFloat()
                var surfG = sampled[1].toFloat()
                var surfB = sampled[2].toFloat()

                // Optional internal crystal/bioluminescence subsurface core scattering inside thicker center spans
                if (internalSubsurfaceBoost > 0.01f) {
                    val sss = (centerDepth * internalSubsurfaceBoost * (0.45f + 0.55f * nz)).coerceIn(0f, 0.55f)
                    surfR = surfR * (1f - sss) + subsurfaceTintRgb[0] * sss
                    surfG = surfG * (1f - sss) + subsurfaceTintRgb[1] * sss
                    surfB = surfB * (1f - sss) + subsurfaceTintRgb[2] * sss
                }

                // Dual-lobe crisp specular reflection + grazing Fresnel edge brilliance
                val specMix = (specPrimary * specularBoost * 0.65f + fresnel * fresnelBoost).coerceIn(0f, 0.82f)
                if (specMix > 0.01f) {
                    surfR = surfR * (1f - specMix) + specularTintRgb[0] * specMix
                    surfG = surfG * (1f - specMix) + specularTintRgb[1] * specMix
                    surfB = surfB * (1f - specMix) + specularTintRgb[2] * specMix
                }
                if (specGlint > 0.02f) {
                    val whiteHot = (specGlint * specularBoost * 0.90f).coerceIn(0f, 0.85f)
                    surfR = surfR * (1f - whiteHot) + 255f * whiteHot
                    surfG = surfG * (1f - whiteHot) + 255f * whiteHot
                    surfB = surfB * (1f - whiteHot) + 255f * whiteHot
                }

                // Sculpted chamfered metallic/crystal rim bevel contour
                if (d <= rimWidthPx) {
                    val rimSweep = (0.24f + 0.44f * diffKey + 0.18f * diffRim + 0.58f * specPrimary + 0.24f * fresnel)
                        .coerceIn(0f, 1f)
                    val baseRimR: Float
                    val baseRimG: Float
                    val baseRimB: Float
                    if (rimSweep < 0.50f) {
                        val t = rimSweep / 0.50f
                        baseRimR = darkR + (midR - darkR) * t
                        baseRimG = darkG + (midG - darkG) * t
                        baseRimB = darkB + (midB - darkB) * t
                    } else {
                        val t = (rimSweep - 0.50f) / 0.50f
                        baseRimR = midR + (hiR - midR) * t
                        baseRimG = midG + (hiG - midG) * t
                        baseRimB = midB + (hiB - midB) * t
                    }

                    val finalRimR: Float
                    val finalRimG: Float
                    val finalRimB: Float
                    if (rimDualAccentColor != null) {
                        val angBlend = (0.5f + 0.5f * cos(ang - 0.68f)).coerceIn(0f, 1f)
                        val boost = (0.86f + 0.22f * specPrimary + 0.14f * fresnel).coerceIn(0.80f, 1.15f)
                        finalRimR = ((baseRimR * (1f - angBlend) + accR * angBlend) * boost).coerceIn(0f, 255f)
                        finalRimG = ((baseRimG * (1f - angBlend) + accG * angBlend) * boost).coerceIn(0f, 255f)
                        finalRimB = ((baseRimB * (1f - angBlend) + accB * angBlend) * boost).coerceIn(0f, 255f)
                    } else {
                        finalRimR = baseRimR
                        finalRimG = baseRimG
                        finalRimB = baseRimB
                    }

                    val bevelMask = if (d <= solidEdgeLimit) {
                        0.96f
                    } else {
                        (1f - ((d - solidEdgeLimit) / fadeSpan)).coerceIn(0f, 1f) * 0.82f
                    }
                    surfR = surfR * (1f - bevelMask) + finalRimR * bevelMask
                    surfG = surfG * (1f - bevelMask) + finalRimG * bevelMask
                    surfB = surfB * (1f - bevelMask) + finalRimB * bevelMask
                }

                outPx[idx] = Color.argb(
                    a,
                    surfR.toInt().coerceIn(0, 255),
                    surfG.toInt().coerceIn(0, 255),
                    surfB.toInt().coerceIn(0, 255)
                )
            }
        }

        if (perimeterAccentColor != null) {
            val pRgb = perimeterAccentColor and 0x00FFFFFF
            for ((px, py) in field.perimeterPoints) {
                val idx = py * w + px
                val a = (field.srcPx[idx] ushr 24) and 0xFF
                if (a >= 96) {
                    outPx[idx] = (a shl 24) or pRgb
                }
            }
        }

        return Bitmap.createBitmap(outPx, w, w, Bitmap.Config.ARGB_8888)
    }

    /**
     * Draws a solid 3D physically extruded symbol with stepped metallic/crystal Z-depth sidewalls,
     * deep ambient occlusion floor contact shadow, full-span normal-mapped HDRI shader body,
     * and crisp specular catchlight glint.
     */
    private fun drawThemeExtruded3DSymbol(
        canvas: Canvas,
        size: Int,
        fallback: Drawable,
        glyphSizeRatio: Float,
        centerOffsetY: Float,
        surfaceStopsT: FloatArray,
        surfaceStopsRgb: Array<IntArray>,
        rimWidthPx: Float,
        rimDarkColor: Int,
        rimMidColor: Int,
        rimBrightColor: Int,
        rimDualAccentColor: Int?,
        perimeterAccentColor: Int?,
        specularBoost: Float,
        specularPower: Float,
        fresnelBoost: Float,
        specularTintRgb: IntArray,
        anisotropyStrength: Float,
        extrusionWallColors: IntArray,
        extrusionStepX: Float,
        extrusionStepY: Float,
        aoShadowColor: Int,
        aoBlurPx: Float,
        topLeftBevelColor: Int,
        bottomRightBevelColor: Int,
        innerGlowColor: Int? = null,
        innerGlowBlurPx: Float = 6.2f,
        internalSubsurfaceBoost: Float = 0f,
        subsurfaceTintRgb: IntArray = intArrayOf(255, 255, 255),
        catchlightCoreColor: Int? = null,
        catchlightRayColor: Int? = null,
        catchlightRadiusRatio: Float = 0.064f
    ): SilhouetteHeightField {
        val rawSilhouette = extractPlasmaChromeSilhouette(fallback, 160)
        val glyphSize = (size * glyphSizeRatio).toInt().coerceAtLeast(36)
        val scaledGlyph = Bitmap.createScaledBitmap(rawSilhouette, glyphSize, glyphSize, true)
        if (rawSilhouette !== scaledGlyph && !rawSilhouette.isRecycled) {
            rawSilhouette.recycle()
        }

        val alphaMask = scaledGlyph.extractAlpha()
        val field = buildSilhouetteHeightField(scaledGlyph)
        val (nxFull, nyFull, nzFull) = computeFullSpanTheme3DNormals(field)
        val glyphLeft = (size - glyphSize) / 2f
        val glyphTop = (size - glyphSize) / 2f + centerOffsetY
        val destRect = RectF(glyphLeft, glyphTop, glyphLeft + glyphSize, glyphTop + glyphSize)

        // 1. Deep soft cast ambient occlusion drop shadow beneath the extruded 3D symbol
        val wallCount = extrusionWallColors.size.coerceAtLeast(1)
        val shadowOx = extrusionStepX * wallCount + 2.4f
        val shadowOy = extrusionStepY * wallCount + 3.8f
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(
                destRect.left + shadowOx,
                destRect.top + shadowOy,
                destRect.right + shadowOx,
                destRect.bottom + shadowOy
            ),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = aoShadowColor
                maskFilter = BlurMaskFilter(aoBlurPx, BlurMaskFilter.Blur.NORMAL)
            }
        )

        // 2. Optional volumetric inner glow behind crystal/bioluminescent emblems
        if (innerGlowColor != null) {
            canvas.drawBitmap(
                alphaMask,
                null,
                destRect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    color = innerGlowColor
                    maskFilter = BlurMaskFilter(innerGlowBlurPx, BlurMaskFilter.Blur.NORMAL)
                }
            )
        }

        // 3. Stepped Z-extruded 3D sidewalls from base cavity upward to sculpted front face
        val wallPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (layerIdx in (wallCount - 1) downTo 0) {
            val step = (layerIdx + 1).toFloat()
            val ox = extrusionStepX * step
            val oy = extrusionStepY * step
            wallPaint.color = extrusionWallColors[layerIdx]
            canvas.drawBitmap(
                alphaMask,
                null,
                RectF(destRect.left + ox, destRect.top + oy, destRect.right + ox, destRect.bottom + oy),
                wallPaint
            )
        }

        // 4. Precision upper-left & lower-right machined bevel shoulders around top face
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left - 1.25f, destRect.top - 1.25f, destRect.right - 1.25f, destRect.bottom - 1.25f),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = topLeftBevelColor
            }
        )
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 1.05f, destRect.top + 1.05f, destRect.right + 1.05f, destRect.bottom + 1.05f),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = bottomRightBevelColor
            }
        )

        // 5. Full-span normal-mapped HDRI anisotropic 3D sculpted face
        val sculpted = sculptNobleMaterial3DPixels(
            field = field,
            nxArr = nxFull,
            nyArr = nyFull,
            nzArr = nzFull,
            surfaceStopsT = surfaceStopsT,
            surfaceStopsRgb = surfaceStopsRgb,
            rimWidthPx = rimWidthPx,
            rimDarkColor = rimDarkColor,
            rimMidColor = rimMidColor,
            rimBrightColor = rimBrightColor,
            rimDualAccentColor = rimDualAccentColor,
            perimeterAccentColor = perimeterAccentColor,
            specularBoost = specularBoost,
            specularPower = specularPower,
            fresnelBoost = fresnelBoost,
            specularTintRgb = specularTintRgb,
            anisotropyStrength = anisotropyStrength,
            internalSubsurfaceBoost = internalSubsurfaceBoost,
            subsurfaceTintRgb = subsurfaceTintRgb
        )
        canvas.drawBitmap(
            sculpted,
            null,
            destRect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )

        // 6. Signature 4-point specular catchlight anchored on upper-left 3D edge
        if (catchlightCoreColor != null && catchlightRayColor != null) {
            val flareX = (glyphLeft + field.anchorFlareLocalX)
                .coerceIn(glyphLeft + glyphSize * 0.08f, glyphLeft + glyphSize * 0.46f)
            val flareY = (glyphTop + field.anchorFlareLocalY)
                .coerceIn(glyphTop + glyphSize * 0.08f, glyphTop + glyphSize * 0.46f)
            val rayLong = size * catchlightRadiusRatio
            val rayThick = size * 0.0085f
            canvas.drawCircle(
                flareX,
                flareY,
                rayLong * 0.72f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        flareX,
                        flareY,
                        rayLong * 0.72f,
                        intArrayOf(catchlightCoreColor, catchlightRayColor, Color.TRANSPARENT),
                        floatArrayOf(0f, 0.42f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
            )
            val glintPath = Path().apply {
                moveTo(flareX - rayLong, flareY)
                lineTo(flareX - rayThick, flareY - rayThick)
                lineTo(flareX, flareY - rayLong)
                lineTo(flareX + rayThick, flareY - rayThick)
                lineTo(flareX + rayLong, flareY)
                lineTo(flareX + rayThick, flareY + rayThick)
                lineTo(flareX, flareY + rayLong)
                lineTo(flareX - rayThick, flareY + rayThick)
                close()
            }
            canvas.drawPath(
                glintPath,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        flareX,
                        flareY,
                        rayLong,
                        intArrayOf(Color.WHITE, catchlightRayColor, Color.TRANSPARENT),
                        floatArrayOf(0f, 0.45f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
            )
        }

        if (!sculpted.isRecycled) sculpted.recycle()
        alphaMask.recycle()
        if (!scaledGlyph.isRecycled) scaledGlyph.recycle()
        return field
    }

    private fun evalHagalelBallisticPlateSdf(
        px: Float,
        py: Float,
        cx: Float,
        cy: Float,
        halfExtent: Float,
        chamferCut: Float,
        filletK: Float
    ): Float {
        val dx = abs(px - cx)
        val dy = abs(py - cy)
        val dBox = max(dx, dy) - halfExtent
        val dChamfer = (dx + dy) * 0.70710678f - chamferCut
        val h = (1f - abs(dBox - dChamfer) / filletK).coerceIn(0f, 1f)
        return max(dBox, dChamfer) + 0.25f * filletK * h * h
    }

    private fun buildHagalelArmorVisorPath(
        cx: Float,
        cy: Float,
        innerHalf: Float,
        innerFlatHalfSpan: Float,
        cornerRadius: Float
    ): Path {
        val flat = innerFlatHalfSpan.coerceIn(4f, innerHalf - cornerRadius)
        val r = cornerRadius.coerceIn(1f, (innerHalf - flat) * 0.45f)
        val d = r * 0.70710678f
        return Path().apply {
            moveTo(cx - flat + r, cy - innerHalf)
            lineTo(cx + flat - r, cy - innerHalf)
            quadTo(cx + flat, cy - innerHalf, cx + flat + d, cy - innerHalf + d)
            lineTo(cx + innerHalf - d, cy - flat - d)
            quadTo(cx + innerHalf, cy - flat, cx + innerHalf, cy - flat + r)
            lineTo(cx + innerHalf, cy + flat - r)
            quadTo(cx + innerHalf, cy + flat, cx + innerHalf - d, cy + flat + d)
            lineTo(cx + flat + d, cy + innerHalf - d)
            quadTo(cx + flat, cy + innerHalf, cx + flat - r, cy + innerHalf)
            lineTo(cx - flat + r, cy + innerHalf)
            quadTo(cx - flat, cy + innerHalf, cx - flat - d, cy + innerHalf - d)
            lineTo(cx - innerHalf + d, cy + flat + d)
            quadTo(cx - innerHalf, cy + flat, cx - innerHalf, cy + flat - r)
            lineTo(cx - innerHalf, cy - flat + r)
            quadTo(cx - innerHalf, cy - flat, cx - innerHalf + d, cy - flat - d)
            lineTo(cx - flat - d, cy - innerHalf + d)
            quadTo(cx - flat, cy - innerHalf, cx - flat + r, cy - innerHalf)
            close()
        }
    }

    private fun hagalelSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Renders exclusive 3D CGI "Hagalel — Tactical Protocol" ("Blindagem Tática & Brasa") icons
     * using the Plasma Chrome high-depth 3D rendering pipeline:
     * 1. Heavy chamfered ballistic armor capsule in machined dark titanium & forged carbon-fiber (#0D0E12)
     * 2. Recessed internal Ember Orange (#FF6B00) energy slits carved into the 4 diagonal armor shoulders
     *    and a 3D luminous Tactical Red (#FF2E2E) micro-sensor embedded in the lower bezel edge
     * 3. Deep stealth obsidian-titanium optical chamber with heavy internal ambient occlusion
     * 4. Embedded 3D Z-extruded dark brushed-titanium app emblem sculpted with Plasma Chrome height-field normals
     * 5. Unified mirrored convex armored glass visor lens + 4-point optical catchlights + floor reflection horizon
     */
    private fun renderUnifiedHagalelCarbonStencilIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 224
        val cacheKey = "hagalel_carbon_stencil_v4:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        val cx = size * 0.5f
        val cy = size * 0.478f
        val halfExtent = size * 0.422f
        val chamferCut = halfExtent * 1.188f
        val filletK = size * 0.032f
        val rimWidth = size * 0.132f

        val sensorX = cx
        val sensorY = cy + halfExtent - rimWidth * 0.45f
        val sensorRadius = size * 0.023f
        val collarRadius = size * 0.036f
        val sensorGlowRadius = size * 0.078f
        val floorHorizonY = cy + halfExtent + size * 0.024f

        for (y in 0 until size) {
            val fy = y + 0.5f
            val rowOff = y * size
            for (x in 0 until size) {
                val fx = x + 0.5f
                val d = evalHagalelBallisticPlateSdf(fx, fy, cx, cy, halfExtent, chamferCut, filletK)

                if (d > 10.5f) {
                    // Grounded subtle Ember-Orange & Titanium reflective floor horizon beneath lower edge
                    val dyFloor = abs(fy - floorHorizonY)
                    val dxFloor = abs(fx - cx)
                    val spanLimit = halfExtent * 0.72f
                    if (dyFloor < size * 0.020f && dxFloor < spanLimit) {
                        val spanMask = 1f - hagalelSmoothstep(0f, spanLimit, dxFloor)
                        val vertMask = 1f - hagalelSmoothstep(0f, size * 0.020f, dyFloor)
                        val energy = spanMask * vertMask
                        val ha = (energy * 128f).toInt().coerceIn(0, 140)
                        val hr = (255f * (0.65f + 0.35f * energy)).toInt().coerceIn(0, 255)
                        val hg = (118f * energy + 24f).toInt().coerceIn(0, 255)
                        val hb = (22f * energy).toInt().coerceIn(0, 255)
                        pixels[rowOff + x] = Color.argb(ha, hr, hg, hb)
                    }
                    continue
                }

                if (d > 0.7f) {
                    // Grounded 3D ballistic slab contact AO shadow + subtle ember perimeter warmth
                    val shadowD = evalHagalelBallisticPlateSdf(
                        fx - size * 0.0045f,
                        fy - size * 0.017f,
                        cx,
                        cy,
                        halfExtent,
                        chamferCut,
                        filletK
                    )
                    val shadowAlpha = if (shadowD > 0f) {
                        0.72f * kotlin.math.exp(-shadowD * 0.36f)
                    } else {
                        0.66f
                    }
                    val emberRimHalo = 0.14f * kotlin.math.exp(-d * 0.48f)
                    val a = ((shadowAlpha + emberRimHalo) * 255f).toInt().coerceIn(0, 232)
                    val hr = (emberRimHalo * 255f).toInt().coerceIn(0, 255)
                    val hg = (emberRimHalo * 107f).toInt().coerceIn(0, 255)
                    pixels[rowOff + x] = Color.argb(a, hr, hg, 0)
                    continue
                }

                // Exact SDF normal via finite differences
                val gx = evalHagalelBallisticPlateSdf(fx + 0.75f, fy, cx, cy, halfExtent, chamferCut, filletK) -
                    evalHagalelBallisticPlateSdf(fx - 0.75f, fy, cx, cy, halfExtent, chamferCut, filletK)
                val gy = evalHagalelBallisticPlateSdf(fx, fy + 0.75f, cx, cy, halfExtent, chamferCut, filletK) -
                    evalHagalelBallisticPlateSdf(fx, fy - 0.75f, cx, cy, halfExtent, chamferCut, filletK)
                val glen = max(1e-4f, sqrt(gx * gx + gy * gy))
                val enx = gx / glen
                val eny = gy / glen
                val edgeAA = ((0.7f - d) / 1.4f).coerceIn(0f, 1f)
                val ang = atan2(fy - cy, fx - cx)

                // Proximity to the 4 recessed diagonal corner Ember Orange (#FF6B00) energy vents
                val ux = abs(fx - cx)
                val uy = abs(fy - cy)
                val diagOffset = abs(ux - uy) * 0.70710678f
                val t = (-d / rimWidth).coerceIn(0f, 1f)

                val slitRadNorm = abs(t - 0.855f) / 0.042f
                val slitLenExcess = max(0f, diagOffset - size * 0.056f) / (size * 0.015f)
                val slitDist = sqrt(slitRadNorm * slitRadNorm + slitLenExcess * slitLenExcess)
                val inCornerSector = ux > size * 0.145f && uy > size * 0.145f
                val emberSpill = if (inCornerSector && d < -rimWidth * 0.48f) {
                    kotlin.math.exp(-slitDist * slitDist * 0.58f)
                } else {
                    0f
                }

                if (d >= -rimWidth) {
                    var r: Float
                    var g: Float
                    var b: Float

                    if (t < 0.30f) {
                        // Outer machined dark titanium armor guard rail with dark outer contact lip
                        val u = (t / 0.30f) * 2f - 1f
                        val nz = sqrt((1f - u * u * 0.84f).coerceIn(0.08f, 1f))
                        val nx = enx * (-u * 0.86f)
                        val ny = eny * (-u * 0.86f)
                        val diffKey = max(0f, nx * -0.58f + ny * -0.64f + nz * 0.50f)
                        val spec = (nx * -0.35f + ny * -0.40f + nz * 0.85f).coerceAtLeast(0f).pow(21f)
                        val outerLipShade = 0.28f + 0.72f * hagalelSmoothstep(0.0f, 0.07f, t)
                        val grooveAo = 0.48f + 0.52f * hagalelSmoothstep(0.30f, 0.23f, t)
                        val tone = (0.11f + 0.46f * diffKey + 0.82f * spec).coerceIn(0f, 1f) * outerLipShade * grooveAo
                        r = 11f + tone * 142f + spec * 114f
                        g = 13f + tone * 156f + spec * 122f
                        b = 18f + tone * 174f + spec * 128f
                    } else if (t < 0.74f) {
                        // Forged carbon-fiber composite channel (#0D0E12) with 45-degree weave + marbled carbon shards
                        val uc = ((t - 0.30f) / 0.44f) * 2f - 1f
                        val nz = sqrt((1f - uc * uc * 0.44f).coerceIn(0.40f, 1f))
                        val nx = enx * (-uc * 0.46f)
                        val ny = eny * (-uc * 0.46f)
                        val w1 = 0.5f + 0.5f * sin((fx * 0.707f + fy * 0.707f) * 1.18f)
                        val w2 = 0.5f + 0.5f * sin((fx * 0.707f - fy * 0.707f) * 1.18f + 1.4f)
                        val c1 = sin(fx * 0.31f + cos(fy * 0.25f) * 1.95f)
                        val c2 = cos(fy * 0.33f - sin(fx * 0.29f) * 1.75f)
                        val flake = (0.5f + 0.35f * c1 * c2 + 0.15f * (w1 - w2)).coerceIn(0f, 1f)
                        val weave = (w1 + w2) * 0.5f
                        val diffKey = max(0f, nx * -0.55f + ny * -0.60f + nz * 0.58f)
                        val spec = (nx * -0.32f + ny * -0.38f + nz * 0.87f).coerceAtLeast(0f).pow(15f)
                        val seamAo = hagalelSmoothstep(0.30f, 0.35f, t) * hagalelSmoothstep(0.74f, 0.69f, t)
                        val ao = 0.42f + 0.58f * seamAo
                        val flakeReflect = flake.pow(2.2f) * (0.35f + 0.65f * diffKey)
                        r = (11f + flakeReflect * 28f + weave * 8f + spec * 34f) * ao
                        g = (12f + flakeReflect * 31f + weave * 9f + spec * 38f) * ao
                        b = (16f + flakeReflect * 38f + weave * 11f + spec * 46f) * ao
                    } else {
                        // Inner angled titanium visor bezel dropping cleanly into the dark chamber
                        val ui = (t - 0.74f) / 0.26f
                        val u = ui * 2f - 1f
                        val nz = sqrt((1f - u * u * 0.86f).coerceIn(0.06f, 1f))
                        val nx = enx * (-u * 0.88f)
                        val ny = eny * (-u * 0.88f)
                        val diffKey = max(0f, nx * -0.58f + ny * -0.64f + nz * 0.50f)
                        val spec = (nx * -0.35f + ny * -0.40f + nz * 0.85f).coerceAtLeast(0f).pow(24f)
                        val wallAo = 1f - 0.68f * hagalelSmoothstep(0.86f, 1.0f, t)
                        val tone = (0.14f + 0.50f * diffKey + 0.90f * spec).coerceIn(0f, 1f) * wallAo
                        r = 13f + tone * 152f + spec * 116f
                        g = 15f + tone * 164f + spec * 122f
                        b = 20f + tone * 182f + spec * 128f
                    }

                    // Apply recessed Ember Orange (#FF6B00) energy slit emission & bevel spill
                    if (emberSpill > 0.008f) {
                        if (slitDist < 1.0f) {
                            val core = (1f - slitDist).coerceIn(0f, 1f)
                            r = 170f + core * 85f
                            g = 52f + core * 145f
                            b = 6f + core * 84f
                        } else if (slitDist < 1.38f) {
                            val lip = hagalelSmoothstep(1.0f, 1.38f, slitDist)
                            val shade = 0.24f + 0.76f * lip
                            r = r * shade + (1f - lip) * 65f
                            g = g * shade + (1f - lip) * 20f
                            b = b * shade
                        } else {
                            r += emberSpill * 135f
                            g += emberSpill * 48f
                            b += emberSpill * 4f
                        }
                    }

                    // Bottom Tactical Red (#FF2E2E) micro-sensor embedded in the lower armor bezel edge
                    val sdx = fx - sensorX
                    val sdy = fy - sensorY
                    val sdPt = sqrt(sdx * sdx + sdy * sdy)
                    if (sdPt < sensorGlowRadius) {
                        val glowFactor = kotlin.math.exp(-(sdPt / (size * 0.036f)).pow(2f)) * 0.52f
                        r += glowFactor * 255f
                        g += glowFactor * 28f
                        b += glowFactor * 28f
                        if (sdPt < collarRadius) {
                            if (sdPt > sensorRadius) {
                                // Dark machined circular titanium socket collar around the micro-sensor
                                val nyCollar = (fy - sensorY) / max(1e-4f, sdPt)
                                val rimSpec = (0.36f + 0.52f * nyCollar).coerceIn(0.16f, 0.94f)
                                r = 18f * rimSpec + glowFactor * 145f
                                g = 22f * rimSpec + glowFactor * 18f
                                b = 28f * rimSpec + glowFactor * 18f
                            } else {
                                // Convex 3D ruby-red Tactical Red (#FF2E2E) optical micro-lens
                                val uS = sdPt / sensorRadius
                                val dxG = fx - (sensorX - sensorRadius * 0.28f)
                                val dyG = fy - (sensorY - sensorRadius * 0.28f)
                                val glint = kotlin.math.exp(-(dxG * dxG + dyG * dyG) / ((sensorRadius * 0.34f).let { it * it }))
                                val body = 1f - uS * uS * 0.58f
                                r = 255f * body + glint * 255f
                                g = 46f * body + glint * 190f
                                b = 46f * body + glint * 190f
                            }
                        }
                    }

                    pixels[rowOff + x] = Color.argb(
                        (edgeAA * 255f).toInt().coerceIn(0, 255),
                        r.toInt().coerceIn(0, 255),
                        g.toInt().coerceIn(0, 255),
                        b.toInt().coerceIn(0, 255)
                    )
                } else {
                    // Deep stealth dark optical armored chamber with heavy inner-wall AO + Plasma Chrome brushed lathe
                    val wellDepth = ((-d - rimWidth) / (halfExtent * 0.45f)).coerceIn(0f, 1f)
                    val ao = 0.20f + 0.80f * hagalelSmoothstep(0f, 0.24f, wellDepth)
                    val rad = sqrt((fx - cx) * (fx - cx) + (fy - cy) * (fy - cy))
                    val conic = 0.5f + 0.5f * cos(ang * 2f + 0.72f)
                    val lathe = 0.5f + 0.5f * sin(rad * 1.15f + sin(ang * 4f) * 1.1f)
                    val stealthSteel = (5.5f + conic * 9.5f + lathe * 4.5f) * ao

                    // Keep interior deep obsidian-titanium (#05070B) with localized corner ember edge bounce only
                    val cornerBounce = emberSpill * hagalelSmoothstep(0.32f, 0f, wellDepth)
                    val subtleCenterWarmth = (1f - (rad / (size * 0.26f)).coerceIn(0f, 1f)).pow(2f)
                    val r = stealthSteel * 0.92f + cornerBounce * 135f + subtleCenterWarmth * 18f
                    val g = stealthSteel * 1.00f + cornerBounce * 44f + subtleCenterWarmth * 6f
                    val b = stealthSteel * 1.24f + cornerBounce * 4f + subtleCenterWarmth * 2f

                    pixels[rowOff + x] = Color.argb(
                        255,
                        r.toInt().coerceIn(0, 255),
                        g.toInt().coerceIn(0, 255),
                        b.toInt().coerceIn(0, 255)
                    )
                }
            }
        }
        out.setPixels(pixels, 0, size, 0, 0, size, size)

        val canvas = Canvas(out)
        val innerHalf = halfExtent - rimWidth * 0.90f
        val innerChamferCut = chamferCut - rimWidth * 0.90f
        val innerFlatHalfSpan = (innerChamferCut * 1.41421356f - innerHalf).coerceIn(6f, innerHalf)
        val visorClipPath = buildHagalelArmorVisorPath(
            cx = cx,
            cy = cy,
            innerHalf = innerHalf,
            innerFlatHalfSpan = innerFlatHalfSpan,
            cornerRadius = size * 0.028f
        )

        // 2. Deep internal perimeter wall ambient occlusion + controlled volumetric ember depth behind emblem
        drawThemeCavityDepthAndVolumetricGlow(
            canvas = canvas,
            cx = cx,
            cy = cy,
            cavityClipPath = visorClipPath,
            cavityRadius = innerHalf * 1.06f,
            innerWallAoColor = Color.argb(215, 2, 3, 5),
            innerWallAoMidColor = Color.argb(110, 4, 5, 9),
            volumetricCoreColor = Color.argb(46, 255, 107, 0),
            volumetricMidColor = Color.argb(14, 255, 46, 46),
            volumetricRadius = innerHalf * 0.72f
        )

        // 3. Embedded 3D Z-extruded Plasma Chrome dark brushed-titanium emblem inside armored lens
        canvas.save()
        canvas.clipPath(visorClipPath)
        drawThemeExtruded3DSymbol(
            canvas = canvas,
            size = size,
            fallback = fallback,
            glyphSizeRatio = 0.535f,
            centerOffsetY = cy - size / 2f,
            surfaceStopsT = floatArrayOf(0f, 0.22f, 0.50f, 0.78f, 1f),
            surfaceStopsRgb = arrayOf(
                intArrayOf(8, 10, 14),
                intArrayOf(24, 30, 40),
                intArrayOf(74, 86, 104),
                intArrayOf(156, 172, 194),
                intArrayOf(238, 245, 255)
            ),
            rimWidthPx = 2.95f,
            rimDarkColor = Color.parseColor("#12161E"),
            rimMidColor = Color.parseColor("#8E9EB3"),
            rimBrightColor = Color.parseColor("#F8FAFC"),
            rimDualAccentColor = Color.parseColor("#FF6B00"),
            perimeterAccentColor = Color.argb(232, 214, 226, 242),
            specularBoost = 1.02f,
            specularPower = 22f,
            fresnelBoost = 0.42f,
            specularTintRgb = intArrayOf(238, 244, 255),
            anisotropyStrength = 0.24f,
            extrusionWallColors = intArrayOf(
                Color.argb(255, 71, 85, 105),
                Color.argb(255, 40, 49, 63),
                Color.argb(255, 21, 26, 34),
                Color.argb(255, 6, 8, 11)
            ),
            extrusionStepX = 0.76f,
            extrusionStepY = 0.96f,
            aoShadowColor = Color.argb(242, 2, 3, 5),
            aoBlurPx = 6.4f,
            topLeftBevelColor = Color.argb(242, 242, 247, 255),
            bottomRightBevelColor = Color.argb(210, 255, 107, 0),
            innerGlowColor = Color.argb(56, 255, 107, 0),
            innerGlowBlurPx = 5.2f,
            catchlightCoreColor = Color.argb(245, 255, 248, 238),
            catchlightRayColor = Color.argb(205, 255, 118, 36),
            catchlightRadiusRatio = 0.064f
        )
        canvas.restore()

        // 4. Unified mirrored convex armored glass visor lens covering chamber + 3D titanium emblem
        drawThemeConvexGlassDomeOverlay(
            canvas = canvas,
            cx = cx,
            cy = cy,
            domeClipPath = visorClipPath,
            domeRadius = innerHalf * 1.06f,
            upperSpecularRgb = intArrayOf(228, 238, 252),
            lowerBounceRgb = intArrayOf(255, 107, 0),
            upperCrescentAlpha = 58,
            lowerBounceAlpha = 28,
            rimHighlightAlpha = 88
        )

        // Subtle crisp mirrored diagonal visor reflection stripe & top-left armor corner star glint
        canvas.save()
        canvas.clipPath(visorClipPath)
        val diagSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - innerHalf,
                cy - innerHalf,
                cx + innerHalf * 0.45f,
                cy + innerHalf * 0.45f,
                intArrayOf(
                    Color.argb(34, 240, 246, 255),
                    Color.argb(12, 200, 218, 242),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.42f, 0.68f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(
            cx - innerHalf,
            cy - innerHalf,
            cx + innerHalf,
            cy + innerHalf,
            diagSheenPaint
        )
        canvas.restore()

        // Top-left ballistic armor chamfer catchlight star glint (Plasma Chrome signature polish)
        val armorFlareX = cx - halfExtent * 0.69f
        val armorFlareY = cy - halfExtent * 0.69f
        val armorRayLong = size * 0.056f
        val armorRayThick = size * 0.0075f
        canvas.drawCircle(
            armorFlareX,
            armorFlareY,
            armorRayLong * 0.85f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    armorFlareX,
                    armorFlareY,
                    armorRayLong * 0.85f,
                    intArrayOf(
                        Color.argb(235, 255, 255, 255),
                        Color.argb(125, 203, 213, 225),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.38f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        val armorGlintPath = Path().apply {
            moveTo(armorFlareX - armorRayLong, armorFlareY)
            lineTo(armorFlareX - armorRayThick, armorFlareY - armorRayThick)
            lineTo(armorFlareX, armorFlareY - armorRayLong)
            lineTo(armorFlareX + armorRayThick, armorFlareY - armorRayThick)
            lineTo(armorFlareX + armorRayLong, armorFlareY)
            lineTo(armorFlareX + armorRayThick, armorFlareY + armorRayThick)
            lineTo(armorFlareX, armorFlareY + armorRayLong)
            lineTo(armorFlareX - armorRayThick, armorFlareY + armorRayThick)
            close()
        }
        canvas.drawPath(
            armorGlintPath,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    armorFlareX,
                    armorFlareY,
                    armorRayLong,
                    intArrayOf(Color.WHITE, Color.argb(180, 226, 232, 240), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Best-effort disk cache
        }
        return BitmapDrawable(context.resources, out)
    }

    private fun evalAuraQuartzCapsuleSdf(
        px: Float,
        py: Float,
        cx: Float,
        cy: Float,
        halfExtent: Float,
        chamfer: Float,
        smoothK: Float
    ): Float {
        val dx = abs(px - cx)
        val dy = abs(py - cy)
        val qx = dx - halfExtent
        val qy = dy - halfExtent
        val mx = max(qx, 0f)
        val my = max(qy, 0f)
        val boxD = sqrt(mx * mx + my * my) + min(max(qx, qy), 0f)
        val diagLimit = (2f * halfExtent - chamfer) * 0.70710678f
        val diagD = (dx + dy) * 0.70710678f - diagLimit
        val h = (smoothK - abs(boxD - diagD)).coerceAtLeast(0f) / smoothK
        return max(boxD, diagD) + h * h * smoothK * 0.25f
    }

    private fun buildAuraQuartzVisorPath(
        cx: Float,
        cy: Float,
        halfExtent: Float,
        chamfer: Float,
        smoothK: Float,
        targetSdf: Float
    ): Path {
        val steps = 96
        val path = Path()
        for (i in 0 until steps) {
            val theta = (i.toFloat() / steps.toFloat()) * (Math.PI.toFloat() * 2f)
            val ux = cos(theta)
            val uy = sin(theta)
            var r = halfExtent * 0.78f
            for (iter in 0 until 4) {
                val cur = evalAuraQuartzCapsuleSdf(
                    cx + ux * r,
                    cy + uy * r,
                    cx,
                    cy,
                    halfExtent,
                    chamfer,
                    smoothK
                )
                r -= (cur - targetSdf)
            }
            val x = cx + ux * r
            val y = cy + uy * r
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    private fun auraSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val denom = edge1 - edge0
        val t = if (abs(denom) < 1e-6f) {
            if (x >= edge1) 1f else 0f
        } else {
            ((x - edge0) / denom).coerceIn(0f, 1f)
        }
        return t * t * (3f - 2f * t)
    }

    /**
     * Renders exclusive 3D CGI "Aura Crystal & Rose Gold" ("Aura Quartz — Ouro Rosé & Cristal") icons
     * using the Plasma Chrome high-depth 3D rendering pipeline:
     * 1. Massive chamfered octagonal dark translucent quartz gem (#160D18) cradled in a heavy sculpted
     *    mirror-polished Rose Gold (#F4A2B8) bezel with 4 corner jewelry prongs, grounded contact AO,
     *    and Rose Gold / Lavender floor horizon reflection
     * 2. Stepped emerald-cut octagonal crown facets with luminous Lavender (#E0AAFF) internal refraction
     *    surrounding a deep dark smoked-plum quartz table (#0B0510)
     * 3. Embedded 3D Z-extruded polished Rose Gold & luminous Pearl app emblem (zero flat sticker look)
     * 4. Unified mirrored convex crystal dome lens + diagonal pavilion sheen + top-left 4-point star glint
     */
    private fun renderUnifiedAuraQuartzCrystalIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 224
        val cacheKey = "aura_quartz_crystal_v4:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        val cx = size * 0.5f
        val cy = size * 0.478f
        val halfExtent = size * 0.432f
        val chamfer = halfExtent * 0.50f
        val smoothK = size * 0.032f
        val bezelWidth = size * 0.142f
        val floorHorizonY = cy + halfExtent + size * 0.022f

        val cornerDiagOuter = (2f * halfExtent - chamfer) * 0.70710678f
        val prongRootDiag = cornerDiagOuter - bezelWidth * 0.12f
        val prongTipDiag = cornerDiagOuter - bezelWidth * 1.18f
        val crownDepth = size * 0.105f

        for (y in 0 until size) {
            val fy = y + 0.5f
            val rowOff = y * size
            for (x in 0 until size) {
                val fx = x + 0.5f
                val d = evalAuraQuartzCapsuleSdf(fx, fy, cx, cy, halfExtent, chamfer, smoothK)

                var shR = 0f
                var shG = 0f
                var shB = 0f
                var shA = 0f
                if (d > -0.7f) {
                    if (d > 11.5f) {
                        val dyFloor = abs(fy - floorHorizonY)
                        val dxFloor = abs(fx - cx)
                        val spanLimit = halfExtent * 0.70f
                        if (dyFloor < size * 0.024f && dxFloor < spanLimit) {
                            val en = (1f - auraSmoothstep(0f, spanLimit, dxFloor)) *
                                (1f - auraSmoothstep(0f, size * 0.024f, dyFloor))
                            val lat = abs(fx - cx) / spanLimit
                            shR = 244f * (1f - lat * 0.18f) + 224f * (lat * 0.18f)
                            shG = 162f * (1f - lat * 0.12f) + 170f * (lat * 0.12f)
                            shB = 184f * (1f - lat * 0.35f) + 255f * (lat * 0.35f)
                            shA = (en * 0.44f).coerceAtMost(0.46f)
                        } else {
                            continue
                        }
                    } else {
                        val shadowD = evalAuraQuartzCapsuleSdf(
                            fx - size * 0.004f,
                            fy - size * 0.017f,
                            cx,
                            cy,
                            halfExtent,
                            chamfer,
                            smoothK
                        )
                        val sa = if (shadowD > 0f) {
                            0.78f * kotlin.math.exp(-shadowD * 0.38f)
                        } else {
                            0.72f
                        }
                        val halo = 0.08f * kotlin.math.exp(-max(0f, d) * 0.46f)
                        shR = 8f + halo * 238f
                        shG = 3f + halo * 155f
                        shB = 12f + halo * 215f
                        shA = sa.coerceAtMost(0.92f)
                    }
                }

                if (d >= 0.7f) {
                    pixels[rowOff + x] = Color.argb(
                        (shA * 255f).toInt().coerceIn(0, 255),
                        shR.toInt().coerceIn(0, 255),
                        shG.toInt().coerceIn(0, 255),
                        shB.toInt().coerceIn(0, 255)
                    )
                    continue
                }

                val gx = evalAuraQuartzCapsuleSdf(fx + 0.75f, fy, cx, cy, halfExtent, chamfer, smoothK) -
                    evalAuraQuartzCapsuleSdf(fx - 0.75f, fy, cx, cy, halfExtent, chamfer, smoothK)
                val gy = evalAuraQuartzCapsuleSdf(fx, fy + 0.75f, cx, cy, halfExtent, chamfer, smoothK) -
                    evalAuraQuartzCapsuleSdf(fx, fy - 0.75f, cx, cy, halfExtent, chamfer, smoothK)
                val glen = max(1e-4f, sqrt(gx * gx + gy * gy))
                val enx = gx / glen
                val eny = gy / glen
                val edgeAA = ((0.7f - d) / 1.4f).coerceIn(0f, 1f)

                val dxAbs = abs(fx - cx)
                val dyAbs = abs(fy - cy)
                val diagAlong = (dxAbs + dyAbs) * 0.70710678f
                val diagPerp = abs(dxAbs - dyAbs) * 0.70710678f

                // Compute sculpted 4-corner Rose Gold jewelry prongs (spanning across bezel & hugging crystal corner)
                val alongT = ((diagAlong - prongTipDiag) / (prongRootDiag - prongTipDiag)).coerceIn(0f, 1f)
                val prongHalfW = size * 0.036f * (0.46f + 0.54f * auraSmoothstep(0f, 0.45f, alongT))
                val tipCapCenter = prongTipDiag + prongHalfW * 0.38f
                val prongDist = if (diagAlong < tipCapCenter) {
                    val dtTip = tipCapCenter - diagAlong
                    sqrt(diagPerp * diagPerp + dtTip * dtTip) / prongHalfW
                } else {
                    diagPerp / prongHalfW
                }
                val inProngRange = diagAlong <= prongRootDiag && prongDist < 1f

                if (d >= -bezelWidth) {
                    val t = (-d / bezelWidth).coerceIn(0f, 1f)
                    // Stepped double-bevel jewelry gallery: outer polished rail (0..0.56), groove (0.56), inner collar (0.56..1.0)
                    val groove = kotlin.math.exp(-((t - 0.56f) / 0.055f).pow(2f))
                    val uRail = if (t < 0.56f) {
                        (t / 0.56f) * 2f - 1f
                    } else {
                        ((t - 0.56f) / 0.44f) * 2f - 1f
                    }
                    val domeSlope = -uRail * 0.86f + (t - 0.56f) * groove * 4.2f
                    val baseNz = sqrt((1f - (uRail * 0.82f) * (uRail * 0.82f)).coerceIn(0.10f, 1f))
                    val baseNx = enx * domeSlope
                    val baseNy = eny * domeSlope
                    val nLen = max(1e-4f, sqrt(baseNx * baseNx + baseNy * baseNy + baseNz * baseNz))
                    val nx = baseNx / nLen
                    val ny = baseNy / nLen
                    val nz = baseNz / nLen

                    val diffKey = max(0f, nx * -0.58f + ny * -0.64f + nz * 0.50f)
                    val diffRim = max(0f, nx * 0.54f + ny * 0.48f + nz * 0.34f)
                    val spec = (nx * -0.34f + ny * -0.40f + nz * 0.85f).coerceAtLeast(0f).pow(26f)
                    val specTight = (nx * -0.34f + ny * -0.40f + nz * 0.85f).coerceAtLeast(0f).pow(72f)
                    val fresnel = (1f - nz).pow(2.1f)

                    val lipAo = 0.34f + 0.66f * auraSmoothstep(0f, 0.09f, t)
                    val wallAo = 1f - 0.70f * auraSmoothstep(0.84f, 1f, t)
                    val grooveAo = 1f - 0.56f * groove
                    val ao = lipAo * wallAo * grooveAo

                    // Anisotropic Rose Gold (#F4A2B8) HDRI studio reflection curve
                    val hdri = 0.5f + 0.5f * sin((nx * 2.1f + ny * 2.6f) * 2.3f)
                    val hdriWarm = 0.5f + 0.5f * cos((nx * 3.0f - ny * 1.9f) * 1.8f)
                    val lum = (0.14f + 0.46f * diffKey + 0.22f * diffRim + 0.22f * hdri + 0.08f * hdriWarm).coerceIn(0f, 1.15f) * ao

                    // Dark plum-rose recessed crevice -> warm copper-rose midtone -> luminous Rose Gold #F4A2B8 -> pearl-rose specular
                    var r = 34f + lum * 172f + spec * 155f + specTight * 95f + fresnel * 44f
                    var g = 14f + lum * 102f + spec * 124f + specTight * 112f + fresnel * 26f
                    var b = 26f + lum * 124f + spec * 138f + specTight * 116f + fresnel * 38f

                    // Subtle Lavender (#E0AAFF) rim bounce along the inner beveled gallery lip
                    val innerBounce = auraSmoothstep(0.66f, 0.96f, t) * (0.35f + 0.65f * diffRim)
                    r += innerBounce * 36f
                    g += innerBounce * 18f
                    b += innerBounce * 58f

                    if (inProngRange) {
                        val hProng = sqrt((1f - prongDist * prongDist).coerceAtLeast(0f))
                        val sgnX = if (fx >= cx) 1f else -1f
                        val sgnY = if (fy >= cy) 1f else -1f
                        // Smooth cylindrical normal perpendicular to corner diagonal
                        val perpSigned = (dxAbs - dyAbs) * 0.70710678f
                        val pSlope = (perpSigned / max(1e-4f, prongHalfW * max(0.25f, hProng))) * 0.78f
                        val pnx = nx * 0.35f + sgnX * 0.70710678f * pSlope
                        val pny = ny * 0.35f - sgnY * 0.70710678f * pSlope
                        val pnz = hProng * 0.92f + nz * 0.25f
                        val pLen = max(1e-4f, sqrt(pnx * pnx + pny * pny + pnz * pnz))
                        val qnx = pnx / pLen
                        val qny = pny / pLen
                        val qnz = pnz / pLen

                        val pKey = max(0f, qnx * -0.58f + qny * -0.64f + qnz * 0.50f)
                        val pRim = max(0f, qnx * 0.52f + qny * 0.46f + qnz * 0.36f)
                        val pSpec = (qnx * -0.32f + qny * -0.38f + qnz * 0.87f).coerceAtLeast(0f).pow(24f)
                        val pTone = (0.28f + 0.52f * pKey + 0.22f * pRim).coerceIn(0f, 1.15f)
                        val pr = 52f + pTone * 195f + pSpec * 165f
                        val pg = 22f + pTone * 130f + pSpec * 150f
                        val pb = 38f + pTone * 150f + pSpec * 160f

                        // Smooth blend into outer Rose Gold rail with zero root crease
                        val rootBlend = auraSmoothstep(1.0f, 0.74f, alongT)
                        val edgeBlend = auraSmoothstep(1.0f, 0.72f, prongDist)
                        val blend = rootBlend * edgeBlend
                        r = r * (1f - blend) + pr * blend
                        g = g * (1f - blend) + pg * blend
                        b = b * (1f - blend) + pb * blend
                    }

                    val finalA: Float
                    if (edgeAA < 0.999f && shA > 0.001f) {
                        val outA = edgeAA + shA * (1f - edgeAA)
                        if (outA > 1e-4f) {
                            r = (r * edgeAA + shR * shA * (1f - edgeAA)) / outA
                            g = (g * edgeAA + shG * shA * (1f - edgeAA)) / outA
                            b = (b * edgeAA + shB * shA * (1f - edgeAA)) / outA
                        }
                        finalA = outA
                    } else {
                        finalA = edgeAA
                    }

                    pixels[rowOff + x] = Color.argb(
                        (finalA * 255f).toInt().coerceIn(0, 255),
                        r.toInt().coerceIn(0, 255),
                        g.toInt().coerceIn(0, 255),
                        b.toInt().coerceIn(0, 255)
                    )
                } else {
                    // Deep dark translucent quartz (#160D18 -> #0B0510 center table) with Lavender (#E0AAFF) crown facets
                    val well = -d - bezelWidth
                    val wallAo = 0.22f + 0.78f * auraSmoothstep(0f, size * 0.042f, well)

                    // Octagonal step-cut facet ridges strictly in the outer crown belt (zero lines crossing center)
                    val crownMask = 1f - auraSmoothstep(crownDepth * 0.55f, crownDepth * 1.18f, well)
                    val rMax = max(dxAbs, dyAbs).coerceAtLeast(1e-4f)
                    val rMin = min(dxAbs, dyAbs)
                    val ratio = rMin / rMax
                    val cornerRidge = kotlin.math.exp(-((ratio - 0.50f) / 0.055f).pow(2f))
                    val diagRidge = kotlin.math.exp(-((1f - ratio) / 0.075f).pow(2f))
                    val tableRim = kotlin.math.exp(-((well - crownDepth) / (size * 0.011f)).pow(2f))

                    // Directional studio crystal bounce (top-left warm rose-pearl, bottom-right lavender refraction)
                    val rad = max(1e-4f, sqrt((fx - cx) * (fx - cx) + (fy - cy) * (fy - cy)))
                    val dirX = (fx - cx) / rad
                    val dirY = (fy - cy) / rad
                    val topLeftLight = (0.5f + 0.5f * (-dirX * 0.72f - dirY * 0.69f)).pow(1.4f)
                    val bottomRightBounce = (0.5f + 0.5f * (dirX * 0.70f + dirY * 0.71f)).pow(1.6f)

                    // Deep #160D18 outer quartz transitioning smoothly to #0B0510 deep smoked table
                    var r = (18f * crownMask + 8f) * wallAo
                    var g = (9f * crownMask + 4f) * wallAo
                    var b = (22f * crownMask + 12f) * wallAo

                    val crownGlow = crownMask * (0.28f + 0.42f * bottomRightBounce + 0.30f * topLeftLight)
                    r += crownGlow * 68f + (cornerRidge * 54f + diagRidge * 44f) * crownMask
                    g += crownGlow * 42f + (cornerRidge * 38f + diagRidge * 32f) * crownMask
                    b += crownGlow * 96f + (cornerRidge * 82f + diagRidge * 68f) * crownMask

                    // Crisp diamond-cut octagonal table facet edge + Lavender/Rose refraction glints
                    r += tableRim * (42f + topLeftLight * 46f)
                    g += tableRim * (28f + topLeftLight * 34f)
                    b += tableRim * (64f + bottomRightBounce * 54f)

                    if (inProngRange) {
                        val hProng = sqrt((1f - prongDist * prongDist).coerceAtLeast(0f))
                        val sgnX = if (fx >= cx) 1f else -1f
                        val sgnY = if (fy >= cy) 1f else -1f
                        val perpSigned = (dxAbs - dyAbs) * 0.70710678f
                        val pSlope = (perpSigned / max(1e-4f, prongHalfW * max(0.25f, hProng))) * 0.78f
                        val pnx = sgnX * 0.70710678f * pSlope
                        val pny = -sgnY * 0.70710678f * pSlope
                        val pnz = hProng * 0.96f
                        val pLen = max(1e-4f, sqrt(pnx * pnx + pny * pny + pnz * pnz))
                        val qnx = pnx / pLen
                        val qny = pny / pLen
                        val qnz = pnz / pLen

                        val pKey = max(0f, qnx * -0.58f + qny * -0.64f + qnz * 0.50f)
                        val pRim = max(0f, qnx * 0.52f + qny * 0.46f + qnz * 0.36f)
                        val pSpec = (qnx * -0.32f + qny * -0.38f + qnz * 0.87f).coerceAtLeast(0f).pow(24f)
                        val pTone = (0.30f + 0.52f * pKey + 0.22f * pRim).coerceIn(0f, 1.15f)
                        val pr = 56f + pTone * 195f + pSpec * 165f
                        val pg = 24f + pTone * 132f + pSpec * 150f
                        val pb = 42f + pTone * 152f + pSpec * 160f

                        val blend = auraSmoothstep(1.0f, 0.70f, prongDist)
                        // Subtle drop shadow around prong tip seating into crystal
                        val prongAo = 1f - 0.52f * (1f - blend) * auraSmoothstep(1.22f, 0.85f, prongDist)
                        r = r * prongAo * (1f - blend) + pr * blend
                        g = g * prongAo * (1f - blend) + pg * blend
                        b = b * prongAo * (1f - blend) + pb * blend
                    }

                    pixels[rowOff + x] = Color.argb(
                        255,
                        r.toInt().coerceIn(0, 255),
                        g.toInt().coerceIn(0, 255),
                        b.toInt().coerceIn(0, 255)
                    )
                }
            }
        }
        out.setPixels(pixels, 0, size, 0, 0, size, size)

        val canvas = Canvas(out)
        val innerClipRadius = halfExtent - bezelWidth * 0.90f
        val visorClipPath = buildAuraQuartzVisorPath(
            cx = cx,
            cy = cy,
            halfExtent = halfExtent,
            chamfer = chamfer,
            smoothK = smoothK,
            targetSdf = -bezelWidth * 0.90f
        )

        // 2. Deep dark quartz optical chamber inner-wall AO + volumetric Lavender (#E0AAFF) crystal glow
        drawThemeCavityDepthAndVolumetricGlow(
            canvas = canvas,
            cx = cx,
            cy = cy,
            cavityClipPath = visorClipPath,
            cavityRadius = innerClipRadius * 1.05f,
            innerWallAoColor = Color.argb(220, 10, 3, 15),
            innerWallAoMidColor = Color.argb(115, 22, 13, 24),
            volumetricCoreColor = Color.argb(54, 224, 170, 255),
            volumetricMidColor = Color.argb(24, 244, 162, 184),
            volumetricRadius = innerClipRadius * 0.72f
        )

        // 3. Embedded 3D Z-extruded mirror-polished Rose Gold (#F4A2B8) & luminous Pearl emblem (Plasma Chrome contrast)
        canvas.save()
        canvas.clipPath(visorClipPath)
        drawThemeExtruded3DSymbol(
            canvas = canvas,
            size = size,
            fallback = fallback,
            glyphSizeRatio = 0.525f,
            centerOffsetY = cy - size / 2f,
            surfaceStopsT = floatArrayOf(0f, 0.22f, 0.50f, 0.78f, 1f),
            surfaceStopsRgb = arrayOf(
                intArrayOf(28, 12, 22),
                intArrayOf(132, 64, 88),
                intArrayOf(244, 162, 184),
                intArrayOf(255, 232, 240),
                intArrayOf(255, 250, 253)
            ),
            rimWidthPx = 2.95f,
            rimDarkColor = Color.parseColor("#6E2D45"),
            rimMidColor = Color.parseColor("#F4A2B8"),
            rimBrightColor = Color.parseColor("#FFF0F5"),
            rimDualAccentColor = Color.parseColor("#E0AAFF"),
            perimeterAccentColor = Color.argb(242, 244, 162, 184),
            specularBoost = 1.08f,
            specularPower = 24f,
            fresnelBoost = 0.46f,
            specularTintRgb = intArrayOf(255, 238, 248),
            anisotropyStrength = 0.24f,
            extrusionWallColors = intArrayOf(
                Color.argb(255, 214, 128, 154),
                Color.argb(255, 154, 78, 108),
                Color.argb(255, 92, 42, 68),
                Color.argb(255, 28, 9, 24)
            ),
            extrusionStepX = 0.76f,
            extrusionStepY = 0.96f,
            aoShadowColor = Color.argb(242, 10, 3, 16),
            aoBlurPx = 6.4f,
            topLeftBevelColor = Color.argb(245, 255, 244, 248),
            bottomRightBevelColor = Color.argb(222, 224, 170, 255),
            innerGlowColor = Color.argb(92, 224, 170, 255),
            innerGlowBlurPx = 5.8f,
            internalSubsurfaceBoost = 0.24f,
            subsurfaceTintRgb = intArrayOf(224, 170, 255),
            catchlightCoreColor = Color.argb(248, 255, 246, 252),
            catchlightRayColor = Color.argb(215, 244, 162, 184),
            catchlightRadiusRatio = 0.068f
        )

        // Subtle stardust glints nestled along outer faceted crown perimeter
        val rng = java.util.Random((cacheIdentity.hashCode() and 0x7FFFFFFF).toLong() + 1701L)
        val stardustPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 5) {
            val ang = (i * (Math.PI * 2.0 / 5.0)) + (rng.nextDouble() - 0.5) * 0.40
            val rad = innerClipRadius * (0.78f + rng.nextFloat() * 0.14f)
            val sx = (cx + cos(ang) * rad).toFloat()
            val sy = (cy + sin(ang) * rad).toFloat()
            val sr = size * (0.007f + rng.nextFloat() * 0.005f)
            val tint = if (i % 2 == 0) Color.argb(230, 255, 240, 245) else Color.argb(220, 224, 170, 255)
            stardustPaint.shader = RadialGradient(
                sx,
                sy,
                sr * 2.2f,
                intArrayOf(Color.argb(245, 255, 252, 255), tint, Color.TRANSPARENT),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(sx, sy, sr * 2.2f, stardustPaint)
        }
        canvas.restore()

        // 4. Unified mirrored convex crystal dome lens covering gem + 3D emblem
        drawThemeConvexGlassDomeOverlay(
            canvas = canvas,
            cx = cx,
            cy = cy,
            domeClipPath = visorClipPath,
            domeRadius = innerClipRadius * 1.05f,
            upperSpecularRgb = intArrayOf(255, 240, 248),
            lowerBounceRgb = intArrayOf(224, 170, 255),
            upperCrescentAlpha = 64,
            lowerBounceAlpha = 38,
            rimHighlightAlpha = 94
        )

        // Crisp mirrored diagonal crystal pavilion reflection stripe across upper-left lens
        canvas.save()
        canvas.clipPath(visorClipPath)
        val diagSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - innerClipRadius,
                cy - innerClipRadius,
                cx + innerClipRadius * 0.45f,
                cy + innerClipRadius * 0.45f,
                intArrayOf(
                    Color.argb(42, 255, 242, 249),
                    Color.argb(16, 224, 170, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.42f, 0.68f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(
            cx - innerClipRadius,
            cy - innerClipRadius,
            cx + innerClipRadius,
            cy + innerClipRadius,
            diagSheenPaint
        )
        canvas.restore()

        // Signature top-left 4-point jewelry star glint on sculpted Rose Gold bezel shoulder
        val shoulderFlareX = cx - halfExtent * 0.67f
        val shoulderFlareY = cy - halfExtent * 0.67f
        val flareRayLong = size * 0.056f
        val flareRayShort = size * 0.011f
        val starPath = Path().apply {
            moveTo(shoulderFlareX, shoulderFlareY - flareRayLong)
            lineTo(shoulderFlareX + flareRayShort, shoulderFlareY - flareRayShort)
            lineTo(shoulderFlareX + flareRayLong, shoulderFlareY)
            lineTo(shoulderFlareX + flareRayShort, shoulderFlareY + flareRayShort)
            lineTo(shoulderFlareX, shoulderFlareY + flareRayLong)
            lineTo(shoulderFlareX - flareRayShort, shoulderFlareY + flareRayShort)
            lineTo(shoulderFlareX - flareRayLong, shoulderFlareY)
            lineTo(shoulderFlareX - flareRayShort, shoulderFlareY - flareRayShort)
            close()
        }
        val starCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                shoulderFlareX,
                shoulderFlareY,
                flareRayLong * 0.92f,
                intArrayOf(
                    Color.argb(245, 255, 250, 254),
                    Color.argb(175, 244, 162, 184),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.36f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(starPath, starCorePaint)

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Best-effort disk cache
        }
        return BitmapDrawable(context.resources, out)
    }

    private fun evalFloraBotanicalOrbSdf(
        px: Float,
        py: Float,
        cx: Float,
        cy: Float,
        radius: Float,
        exponent: Float
    ): Float {
        val dx = abs(px - cx)
        val dy = abs(py - cy)
        if (dx < 1e-4f && dy < 1e-4f) return -radius
        val rp = (dx.pow(exponent) + dy.pow(exponent)).pow(1f / exponent)
        return rp - radius
    }

    private fun buildFloraBotanicalVisorPath(
        cx: Float,
        cy: Float,
        innerRadius: Float,
        exponent: Float
    ): Path {
        val steps = 72
        val path = Path()
        for (i in 0 until steps) {
            val theta = (i.toFloat() / steps.toFloat()) * (Math.PI.toFloat() * 2f)
            val ct = abs(cos(theta))
            val st = abs(sin(theta))
            val denom = (ct.pow(exponent) + st.pow(exponent)).coerceAtLeast(1e-5f).pow(1f / exponent)
            val r = innerRadius / denom
            val x = cx + cos(theta) * r
            val y = cy + sin(theta) * r
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    private fun floraSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Renders exclusive 3D CGI "Flora Bioluminescent" ("Flora Etérea — Botânica Bioluminescente") icons
     * using the Plasma Chrome high-depth 3D rendering pipeline:
     * 1. Massive smoked obsidian-emerald botanical glass capsule/orb (#050E0B) with grounded contact AO
     *    and subtle emerald floor horizon reflection
     * 2. 3D-sculpted intertwining botanical roots & glowing capillary veins along the thick beveled rim
     *    glowing in Emerald Green (#00F59B) and Coral (#FF8A7A) with cylindrical normal perturbation & crevice AO
     * 3. Deep dark nocturnal moss-glass optical chamber with heavy internal ambient occlusion
     * 4. Embedded 3D Z-extruded dark emerald-crystalline & brushed-metallic app emblem (zero flat sticker look)
     * 5. Unified mirrored convex botanical glass dome lens + diagonal glass sheen + top-left 4-point star glint
     */
    private fun renderUnifiedFloraBioluminescentIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 224
        val cacheKey = "flora_bioluminescent_v4:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        val cx = size * 0.5f
        val cy = size * 0.478f
        val radius = size * 0.436f
        val rimWidth = size * 0.146f
        val shapeExponent = 2.68f
        val floorHorizonY = cy + radius + size * 0.022f

        for (y in 0 until size) {
            val fy = y + 0.5f
            val rowOff = y * size
            for (x in 0 until size) {
                val fx = x + 0.5f
                val d = evalFloraBotanicalOrbSdf(fx, fy, cx, cy, radius, shapeExponent)

                var shR = 0f
                var shG = 0f
                var shB = 0f
                var shA = 0f
                if (d > -0.7f) {
                    if (d > 11.0f) {
                        val dyFloor = abs(fy - floorHorizonY)
                        val dxFloor = abs(fx - cx)
                        val spanLimit = radius * 0.68f
                        if (dyFloor < size * 0.022f && dxFloor < spanLimit) {
                            val en = (1f - floraSmoothstep(0f, spanLimit, dxFloor)) *
                                (1f - floraSmoothstep(0f, size * 0.022f, dyFloor))
                            shR = 22f
                            shG = 245f
                            shB = 155f
                            shA = (en * 0.44f).coerceAtMost(0.46f)
                        } else {
                            continue
                        }
                    } else {
                        val shadowD = evalFloraBotanicalOrbSdf(
                            fx - size * 0.004f,
                            fy - size * 0.017f,
                            cx,
                            cy,
                            radius,
                            shapeExponent
                        )
                        val sa = if (shadowD > 0f) {
                            0.78f * kotlin.math.exp(-shadowD * 0.38f)
                        } else {
                            0.72f
                        }
                        val halo = 0.07f * kotlin.math.exp(-max(0f, d) * 0.45f)
                        shR = 1f
                        shG = halo * 252f
                        shB = halo * 154f
                        shA = sa.coerceAtMost(0.92f)
                    }
                }

                if (d >= 0.7f) {
                    pixels[rowOff + x] = Color.argb(
                        (shA * 255f).toInt().coerceIn(0, 255),
                        shR.toInt().coerceIn(0, 255),
                        shG.toInt().coerceIn(0, 255),
                        shB.toInt().coerceIn(0, 255)
                    )
                    continue
                }

                // Exact SDF normal via finite differences
                val gx = evalFloraBotanicalOrbSdf(fx + 0.75f, fy, cx, cy, radius, shapeExponent) -
                    evalFloraBotanicalOrbSdf(fx - 0.75f, fy, cx, cy, radius, shapeExponent)
                val gy = evalFloraBotanicalOrbSdf(fx, fy + 0.75f, cx, cy, radius, shapeExponent) -
                    evalFloraBotanicalOrbSdf(fx, fy - 0.75f, cx, cy, radius, shapeExponent)
                val glen = max(1e-4f, sqrt(gx * gx + gy * gy))
                val enx = gx / glen
                val eny = gy / glen
                val edgeAA = ((0.7f - d) / 1.4f).coerceIn(0f, 1f)
                val ang = atan2(fy - cy, fx - cx)

                if (d >= -rimWidth) {
                    val t = (-d / rimWidth).coerceIn(0f, 1f)
                    val uDome = t * 2f - 1f
                    val baseNz = sqrt((1f - uDome * uDome * 0.84f).coerceIn(0.08f, 1f))
                    val baseNx = enx * (-uDome * 0.84f)
                    val baseNy = eny * (-uDome * 0.84f)

                    // 4 intertwining 3D-sculpted botanical root & capillary veins nestled inside the thick rim
                    val v1Center = 0.50f + 0.19f * sin(ang * 3f + 0.35f) + 0.06f * cos(ang * 7f - 0.6f)
                    val v2Center = 0.51f + 0.18f * sin(ang * 3f + 2.45f) - 0.055f * sin(ang * 6f + 1.1f)
                    val v3Center = 0.56f + 0.21f * cos(ang * 5f - 0.85f) + 0.045f * sin(ang * 11f)
                    val v4Center = 0.45f + 0.17f * cos(ang * 4f + 1.35f) - 0.04f * cos(ang * 9f)
                    val rootTaper = floraSmoothstep(0.18f, 0.31f, t) * (1f - 0.52f * floraSmoothstep(0.84f, 1.0f, t))

                    var h1 = 0f
                    var s1 = 0f
                    var g1 = 0f
                    run {
                        val dt = t - v1Center
                        val w = 0.068f * rootTaper * (0.66f + 0.44f * (0.5f + 0.5f * sin(ang * 7f + 0.2f)))
                        if (w > 1e-4f) {
                            val u = abs(dt) / w
                            if (u < 1.5f) {
                                g1 = kotlin.math.exp(-u * u * 1.45f) * rootTaper
                                if (u < 1f) {
                                    h1 = sqrt((1f - u * u).coerceAtLeast(0f)) * rootTaper
                                    s1 = -(dt / (w * max(0.24f, h1))) * rootTaper
                                }
                            }
                        }
                    }

                    var h2 = 0f
                    var s2 = 0f
                    var g2 = 0f
                    run {
                        val dt = t - v2Center
                        val w = 0.062f * rootTaper * (0.66f + 0.44f * (0.5f + 0.5f * sin(ang * 6f + 2.1f)))
                        if (w > 1e-4f) {
                            val u = abs(dt) / w
                            if (u < 1.5f) {
                                g2 = kotlin.math.exp(-u * u * 1.45f) * rootTaper
                                if (u < 1f) {
                                    h2 = sqrt((1f - u * u).coerceAtLeast(0f)) * rootTaper
                                    s2 = -(dt / (w * max(0.24f, h2))) * rootTaper
                                }
                            }
                        }
                    }

                    var h3 = 0f
                    var s3 = 0f
                    var g3 = 0f
                    run {
                        val dt = t - v3Center
                        val w = 0.045f * rootTaper * (0.66f + 0.44f * (0.5f + 0.5f * sin(ang * 10f + 1.3f)))
                        if (w > 1e-4f) {
                            val u = abs(dt) / w
                            if (u < 1.5f) {
                                g3 = kotlin.math.exp(-u * u * 1.45f) * rootTaper * 0.85f
                                if (u < 1f) {
                                    h3 = sqrt((1f - u * u).coerceAtLeast(0f)) * rootTaper
                                    s3 = -(dt / (w * max(0.24f, h3))) * rootTaper
                                }
                            }
                        }
                    }

                    var h4 = 0f
                    var s4 = 0f
                    var g4 = 0f
                    run {
                        val dt = t - v4Center
                        val w = 0.042f * rootTaper * (0.66f + 0.44f * (0.5f + 0.5f * sin(ang * 8f + 3.7f)))
                        if (w > 1e-4f) {
                            val u = abs(dt) / w
                            if (u < 1.5f) {
                                g4 = kotlin.math.exp(-u * u * 1.45f) * rootTaper * 0.85f
                                if (u < 1f) {
                                    h4 = sqrt((1f - u * u).coerceAtLeast(0f)) * rootTaper
                                    s4 = -(dt / (w * max(0.24f, h4))) * rootTaper
                                }
                            }
                        }
                    }

                    val weave = sin(ang * 3f + 1.40f)
                    val emH: Float
                    val emS: Float
                    val coH: Float
                    val coS: Float
                    if (weave >= 0f) {
                        emH = max(h1, h3 * 0.92f)
                        emS = if (h1 >= h3 * 0.92f) s1 else s3
                        val coMain = h2 * (if (h1 > 0.35f) 0.52f else 1f)
                        coH = max(coMain, h4 * 0.88f)
                        coS = if (coMain >= h4 * 0.88f) s2 else s4
                    } else {
                        coH = max(h2, h4 * 0.92f)
                        coS = if (h2 >= h4 * 0.92f) s2 else s4
                        val emMain = h1 * (if (h2 > 0.35f) 0.52f else 1f)
                        emH = max(emMain, h3 * 0.88f)
                        emS = if (emMain >= h3 * 0.88f) s1 else s3
                    }

                    val emGlow = max(g1, g3)
                    val coGlow = max(g2, g4)
                    val topIsCoral = coH > emH
                    val totH = max(emH, coH)
                    val totS = if (topIsCoral) coS else emS

                    // Perturb 3D capsule normal with cylindrical root ridge
                    val rnx = baseNx + enx * (totS * 0.56f)
                    val rny = baseNy + eny * (totS * 0.56f)
                    val nLen = max(1e-4f, sqrt(rnx * rnx + rny * rny + baseNz * baseNz))
                    val nx = rnx / nLen
                    val ny = rny / nLen
                    val nz = baseNz / nLen

                    val diffKey = max(0f, nx * -0.58f + ny * -0.64f + nz * 0.50f)
                    val diffRim = max(0f, nx * 0.52f + ny * 0.48f + nz * 0.36f)
                    val spec = (nx * -0.35f + ny * -0.40f + nz * 0.85f).coerceAtLeast(0f).pow(24f)
                    val fresnel = (1f - nz).pow(2f)

                    val lipAo = 0.26f + 0.74f * floraSmoothstep(0f, 0.08f, t)
                    val wallAo = 1f - 0.74f * floraSmoothstep(0.84f, 1f, t)
                    val creviceAo = 1f - 0.44f * max(0f, max(emGlow, coGlow) - totH)
                    val ao = lipAo * wallAo * creviceAo

                    val hdri = 0.5f + 0.5f * sin((nx * 1.8f + ny * 2.3f) * 2.1f)
                    val tone = (0.08f + 0.42f * diffKey + 0.14f * diffRim + 0.16f * hdri).coerceIn(0f, 1f) * ao
                    var r = 4f + tone * 24f + spec * 155f + fresnel * 18f
                    var g = 11f + tone * 66f + spec * 205f + fresnel * 48f
                    var b = 8f + tone * 44f + spec * 175f + fresnel * 34f

                    if (totH > 0.01f) {
                        val rootCore = totH.pow(1.85f) * (0.70f + 0.30f * sin(ang * 5f + t * 6f))
                        val mix = totH * 0.68f
                        if (topIsCoral) {
                            // Coral (#FF8A7A) bioluminescent core inside dark sculpted botanical root
                            val barkR = 24f + 54f * diffKey + 120f * spec
                            val barkG = 16f + 32f * diffKey + 90f * spec
                            val barkB = 18f + 28f * diffKey + 85f * spec
                            r = r * (1f - mix) + (barkR + rootCore * 218f) * mix
                            g = g * (1f - mix) + (barkG + rootCore * 116f) * mix
                            b = b * (1f - mix) + (barkB + rootCore * 100f) * mix
                        } else {
                            // Emerald (#00F59B) bioluminescent core inside dark sculpted botanical root
                            val barkR = 6f + 18f * diffKey + 100f * spec
                            val barkG = 22f + 58f * diffKey + 145f * spec
                            val barkB = 16f + 40f * diffKey + 120f * spec
                            r = r * (1f - mix) + (barkR + rootCore * 18f) * mix
                            g = g * (1f - mix) + (barkG + rootCore * 228f) * mix
                            b = b * (1f - mix) + (barkB + rootCore * 145f) * mix
                        }
                    }

                    val scatter = floraSmoothstep(0.06f, 0.92f, t) * (1f - floraSmoothstep(0.86f, 1f, t))
                    r += (coGlow * 52f + emGlow * 2f) * scatter
                    g += (coGlow * 24f + emGlow * 58f) * scatter
                    b += (coGlow * 20f + emGlow * 36f) * scatter

                    val finalA: Float
                    if (edgeAA < 0.999f && shA > 0.001f) {
                        val outA = edgeAA + shA * (1f - edgeAA)
                        if (outA > 1e-4f) {
                            r = (r * edgeAA + shR * shA * (1f - edgeAA)) / outA
                            g = (g * edgeAA + shG * shA * (1f - edgeAA)) / outA
                            b = (b * edgeAA + shB * shA * (1f - edgeAA)) / outA
                        }
                        finalA = outA
                    } else {
                        finalA = edgeAA
                    }

                    pixels[rowOff + x] = Color.argb(
                        (finalA * 255f).toInt().coerceIn(0, 255),
                        r.toInt().coerceIn(0, 255),
                        g.toInt().coerceIn(0, 255),
                        b.toInt().coerceIn(0, 255)
                    )
                } else {
                    // Deep dark nocturnal moss-glass optical chamber with inner-wall AO & subtle emerald conic sheen
                    val wellDepth = ((-d - rimWidth) / (radius * 0.45f)).coerceIn(0f, 1f)
                    val ao = 0.14f + 0.86f * floraSmoothstep(0f, 0.28f, wellDepth)
                    val rad = sqrt((fx - cx) * (fx - cx) + (fy - cy) * (fy - cy))
                    val conic = 0.5f + 0.5f * cos(ang * 2f + 0.72f)
                    val glassBase = (3.5f + conic * 5.0f) * ao
                    val rimBounce = floraSmoothstep(0.24f, 0f, wellDepth)
                    val centerGlow = (1f - (rad / (size * 0.28f)).coerceIn(0f, 1f)).pow(2.2f)
                    val coralSec = max(0f, sin(ang * 4f + 2.55f))
                    val r = glassBase * 0.45f + rimBounce * (22f * coralSec) + centerGlow * 4f
                    val g = glassBase * 1.25f + rimBounce * 30f + centerGlow * 28f
                    val b = glassBase * 0.95f + rimBounce * 18f + centerGlow * 18f

                    pixels[rowOff + x] = Color.argb(
                        255,
                        r.toInt().coerceIn(0, 255),
                        g.toInt().coerceIn(0, 255),
                        b.toInt().coerceIn(0, 255)
                    )
                }
            }
        }
        out.setPixels(pixels, 0, size, 0, 0, size, size)

        val canvas = Canvas(out)
        val innerRadius = radius - rimWidth * 0.90f
        val visorClipPath = buildFloraBotanicalVisorPath(
            cx = cx,
            cy = cy,
            innerRadius = innerRadius,
            exponent = shapeExponent
        )

        // 2. Deep dark botanical crystal chamber inner-wall AO + Emerald/Coral volumetric bioluminescence
        drawThemeCavityDepthAndVolumetricGlow(
            canvas = canvas,
            cx = cx,
            cy = cy,
            cavityClipPath = visorClipPath,
            cavityRadius = innerRadius * 1.04f,
            innerWallAoColor = Color.argb(225, 1, 8, 5),
            innerWallAoMidColor = Color.argb(120, 3, 14, 10),
            volumetricCoreColor = Color.argb(56, 0, 245, 155),
            volumetricMidColor = Color.argb(20, 255, 138, 122),
            volumetricRadius = innerRadius * 0.74f
        )

        // 3. Embedded 3D Z-extruded dark emerald-crystalline & brushed-metallic emblem inside glass capsule
        canvas.save()
        canvas.clipPath(visorClipPath)
        drawThemeExtruded3DSymbol(
            canvas = canvas,
            size = size,
            fallback = fallback,
            glyphSizeRatio = 0.53f,
            centerOffsetY = cy - size / 2f,
            surfaceStopsT = floatArrayOf(0f, 0.22f, 0.50f, 0.78f, 1f),
            surfaceStopsRgb = arrayOf(
                intArrayOf(4, 15, 11),
                intArrayOf(12, 52, 38),
                intArrayOf(16, 138, 96),
                intArrayOf(122, 245, 192),
                intArrayOf(244, 255, 250)
            ),
            rimWidthPx = 2.9f,
            rimDarkColor = Color.parseColor("#063B28"),
            rimMidColor = Color.parseColor("#00F59B"),
            rimBrightColor = Color.parseColor("#ECFFF7"),
            rimDualAccentColor = Color.parseColor("#FF8A7A"),
            perimeterAccentColor = Color.argb(238, 0, 245, 155),
            specularBoost = 1.04f,
            specularPower = 22f,
            fresnelBoost = 0.45f,
            specularTintRgb = intArrayOf(228, 255, 244),
            anisotropyStrength = 0.24f,
            extrusionWallColors = intArrayOf(
                Color.argb(255, 14, 168, 112),
                Color.argb(255, 10, 112, 76),
                Color.argb(255, 5, 62, 43),
                Color.argb(255, 2, 22, 16)
            ),
            extrusionStepX = 0.76f,
            extrusionStepY = 0.96f,
            aoShadowColor = Color.argb(242, 1, 7, 5),
            aoBlurPx = 6.4f,
            topLeftBevelColor = Color.argb(242, 236, 255, 246),
            bottomRightBevelColor = Color.argb(215, 255, 138, 122),
            innerGlowColor = Color.argb(88, 0, 245, 155),
            innerGlowBlurPx = 5.6f,
            internalSubsurfaceBoost = 0.24f,
            subsurfaceTintRgb = intArrayOf(255, 148, 128),
            catchlightCoreColor = Color.argb(245, 242, 255, 250),
            catchlightRayColor = Color.argb(210, 0, 245, 155),
            catchlightRadiusRatio = 0.064f
        )

        // Subtle floating bioluminescent spores nestled near inner rim perimeter
        val rng = java.util.Random((cacheIdentity.hashCode() and 0x7FFFFFFF).toLong() + 3109L)
        val sporePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 5) {
            val ang = (i * (Math.PI * 2.0 / 5.0)) + (rng.nextDouble() - 0.5) * 0.45
            val rad = innerRadius * (0.76f + rng.nextFloat() * 0.14f)
            val px = (cx + cos(ang) * rad).toFloat()
            val py = (cy + sin(ang) * rad).toFloat()
            val pr = size * (0.007f + rng.nextFloat() * 0.005f)
            val core = if (i % 2 == 0) Color.argb(235, 0, 245, 155) else Color.argb(225, 255, 138, 122)
            sporePaint.shader = RadialGradient(
                px,
                py,
                pr * 2.2f,
                intArrayOf(Color.argb(245, 255, 252, 244), core, Color.TRANSPARENT),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(px, py, pr * 2.2f, sporePaint)
        }
        canvas.restore()

        // 4. Unified mirrored convex botanical glass visor dome covering chamber + 3D emblem
        drawThemeConvexGlassDomeOverlay(
            canvas = canvas,
            cx = cx,
            cy = cy,
            domeClipPath = visorClipPath,
            domeRadius = innerRadius * 1.04f,
            upperSpecularRgb = intArrayOf(226, 255, 244),
            lowerBounceRgb = intArrayOf(255, 138, 122),
            upperCrescentAlpha = 62,
            lowerBounceAlpha = 36,
            rimHighlightAlpha = 92
        )

        // Crisp mirrored diagonal glass reflection stripe across upper-left botanical lens
        canvas.save()
        canvas.clipPath(visorClipPath)
        val diagSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - innerRadius,
                cy - innerRadius,
                cx + innerRadius * 0.45f,
                cy + innerRadius * 0.45f,
                intArrayOf(
                    Color.argb(38, 232, 255, 246),
                    Color.argb(14, 0, 245, 155),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.42f, 0.68f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(
            cx - innerRadius,
            cy - innerRadius,
            cx + innerRadius,
            cy + innerRadius,
            diagSheenPaint
        )
        canvas.restore()

        // Signature top-left 4-point optical catchlight star glint on curved dark botanical glass shoulder
        val shoulderFlareX = cx - radius * 0.64f
        val shoulderFlareY = cy - radius * 0.64f
        val flareRayLong = size * 0.058f
        val flareRayThick = size * 0.0078f
        canvas.drawCircle(
            shoulderFlareX,
            shoulderFlareY,
            flareRayLong * 0.85f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    shoulderFlareX,
                    shoulderFlareY,
                    flareRayLong * 0.85f,
                    intArrayOf(
                        Color.argb(235, 244, 255, 250),
                        Color.argb(135, 0, 245, 155),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.38f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        val shoulderGlintPath = Path().apply {
            moveTo(shoulderFlareX - flareRayLong, shoulderFlareY)
            lineTo(shoulderFlareX - flareRayThick, shoulderFlareY - flareRayThick)
            lineTo(shoulderFlareX, shoulderFlareY - flareRayLong)
            lineTo(shoulderFlareX + flareRayThick, shoulderFlareY - flareRayThick)
            lineTo(shoulderFlareX + flareRayLong, shoulderFlareY)
            lineTo(shoulderFlareX + flareRayThick, shoulderFlareY + flareRayThick)
            lineTo(shoulderFlareX, shoulderFlareY + flareRayLong)
            lineTo(shoulderFlareX - flareRayThick, shoulderFlareY + flareRayThick)
            close()
        }
        canvas.drawPath(
            shoulderGlintPath,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    shoulderFlareX,
                    shoulderFlareY,
                    flareRayLong,
                    intArrayOf(Color.WHITE, Color.argb(190, 160, 255, 222), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Best-effort disk cache
        }
        return BitmapDrawable(context.resources, out)
    }

    private fun evalKintsugiMedallionSdf(
        px: Float,
        py: Float,
        cx: Float,
        cy: Float,
        radius: Float,
        exponent: Float
    ): Float {
        val dx = abs(px - cx)
        val dy = abs(py - cy)
        if (dx < 1e-4f && dy < 1e-4f) return -radius
        val rp = (dx.pow(exponent) + dy.pow(exponent)).pow(1f / exponent)
        return rp - radius
    }

    private fun buildKintsugiVisorPath(
        cx: Float,
        cy: Float,
        innerRadius: Float,
        exponent: Float
    ): Path {
        val steps = 72
        val path = Path()
        for (i in 0 until steps) {
            val theta = (i.toFloat() / steps.toFloat()) * (Math.PI.toFloat() * 2f)
            val ct = abs(cos(theta))
            val st = abs(sin(theta))
            val denom = (ct.pow(exponent) + st.pow(exponent)).coerceAtLeast(1e-5f).pow(1f / exponent)
            val r = innerRadius / denom
            val x = cx + cos(theta) * r
            val y = cy + sin(theta) * r
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    private fun kintsugiSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Evaluates distance & normal direction to the organic 3D-chiseled Kintsugi fracture network.
     * Returns packed Triple(u = dist/width, dirX, dirY).
     */
    private fun evalKintsugiFissures(
        fx: Float,
        fy: Float,
        cx: Float,
        cy: Float,
        radius: Float,
        outVec: FloatArray
    ) {
        val nxp = (fx - cx) / radius
        val nyp = (fy - cy) / radius
        val wx = nxp + 0.018f * sin(nyp * 12f + nxp * 5f) + 0.008f * cos(nyp * 23f)
        val wy = nyp + 0.018f * cos(nxp * 12f - nyp * 5f) + 0.008f * sin(nxp * 21f)

        var bestU = 999f
        var bestDx = 0f
        var bestDy = 0f

        for (polyIdx in KINTSUGI_CRACK_POLYLINES.indices) {
            val pts = KINTSUGI_CRACK_POLYLINES[polyIdx]
            val widthPx = KINTSUGI_CRACK_WIDTHS[polyIdx]
            val segCount = (pts.size / 2) - 1
            for (s in 0 until segCount) {
                val x1 = pts[s * 2]
                val y1 = pts[s * 2 + 1]
                val x2 = pts[(s + 1) * 2]
                val y2 = pts[(s + 1) * 2 + 1]
                val vx = x2 - x1
                val vy = y2 - y1
                val len2 = vx * vx + vy * vy
                val tSeg = if (len2 > 1e-6f) {
                    (((wx - x1) * vx + (wy - y1) * vy) / len2).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val qx = x1 + tSeg * vx
                val qy = y1 + tSeg * vy
                val dx = wx - qx
                val dy = wy - qy
                val dNorm = sqrt(dx * dx + dy * dy)
                val dPx = dNorm * radius

                val globalU = (s + tSeg) / segCount.toFloat()
                val endTaper = 1f - 0.55f * (abs(globalU - 0.45f) / 0.55f).pow(2.2f)
                val wMod = widthPx * max(0.28f, endTaper) *
                    (0.76f + 0.36f * (0.5f + 0.5f * sin((wx + wy) * 19f + s)))
                val u = dPx / wMod
                if (u < bestU) {
                    bestU = u
                    if (dNorm > 1e-4f) {
                        bestDx = dx / dNorm
                        bestDy = dy / dNorm
                    } else if (len2 > 1e-6f) {
                        val invLen = 1f / sqrt(len2)
                        bestDx = -vy * invLen
                        bestDy = vx * invLen
                    }
                }
            }
        }

        outVec[0] = bestU
        outVec[1] = bestDx
        outVec[2] = bestDy
    }

    /**
     * Renders exclusive 3D CGI "Kintsugi Obsidian & Gold" ("Kintsugi Lunar — Porcelana & Ouro") icons
     * using the Plasma Chrome high-depth 3D rendering pipeline:
     * 1. Thick, heavy textured black obsidian-porcelain medallion (#111114) bound by a brushed
     *    bronze-gold metallic rim, grounded by contact AO shadow & warm gold floor horizon
     * 2. Deep 3D-chiseled porcelain fractures filled with incandescent molten 24k Liquid Gold (#E6B85C),
     *    complete with meniscus bevels, crevice ambient occlusion & metallic rim highlights
     * 3. Deep sunken obsidian porcelain optical chamber with crisp inner-wall shadow depth
     * 4. Embedded 3D Z-extruded sculpted Lunar Ivory (#F5F2EB) & Molten Gold (#E6B85C) app emblem
     * 5. Unified mirrored convex lacquer/glass visor dome + diagonal sheen + top-left 4-point star glint
     */
    private fun renderUnifiedKintsugiLunarIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 224
        val cacheKey = "kintsugi_obsidian_gold_v4:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        val cx = size * 0.5f
        val cy = size * 0.478f
        val radius = size * 0.436f
        val rimWidth = size * 0.146f
        val shapeExponent = 2.40f
        val floorHorizonY = cy + radius + size * 0.022f
        val fissureOut = FloatArray(3)

        for (y in 0 until size) {
            val fy = y + 0.5f
            val rowOff = y * size
            for (x in 0 until size) {
                val fx = x + 0.5f
                val d = evalKintsugiMedallionSdf(fx, fy, cx, cy, radius, shapeExponent)

                var shR = 0f
                var shG = 0f
                var shB = 0f
                var shA = 0f
                if (d > -0.7f) {
                    if (d > 11.0f) {
                        val dyFloor = abs(fy - floorHorizonY)
                        val dxFloor = abs(fx - cx)
                        val spanLimit = radius * 0.68f
                        if (dyFloor < size * 0.022f && dxFloor < spanLimit) {
                            val en = (1f - kintsugiSmoothstep(0f, spanLimit, dxFloor)) *
                                (1f - kintsugiSmoothstep(0f, size * 0.022f, dyFloor))
                            shR = 230f
                            shG = 184f
                            shB = 92f
                            shA = (en * 0.38f).coerceAtMost(0.42f)
                        } else {
                            continue
                        }
                    } else {
                        val shadowD = evalKintsugiMedallionSdf(
                            fx - size * 0.004f,
                            fy - size * 0.017f,
                            cx,
                            cy,
                            radius,
                            shapeExponent
                        )
                        val sa = if (shadowD > 0f) {
                            0.80f * kotlin.math.exp(-shadowD * 0.38f)
                        } else {
                            0.74f
                        }
                        val halo = 0.05f * kotlin.math.exp(-max(0f, d) * 0.45f)
                        shR = 2f + halo * 230f
                        shG = 2f + halo * 184f
                        shB = 4f + halo * 92f
                        shA = sa.coerceAtMost(0.92f)
                    }
                }

                if (d >= 0.7f) {
                    pixels[rowOff + x] = Color.argb(
                        (shA * 255f).toInt().coerceIn(0, 255),
                        shR.toInt().coerceIn(0, 255),
                        shG.toInt().coerceIn(0, 255),
                        shB.toInt().coerceIn(0, 255)
                    )
                    continue
                }

                // Exact SDF normal via finite differences
                val gx = evalKintsugiMedallionSdf(fx + 0.75f, fy, cx, cy, radius, shapeExponent) -
                    evalKintsugiMedallionSdf(fx - 0.75f, fy, cx, cy, radius, shapeExponent)
                val gy = evalKintsugiMedallionSdf(fx, fy + 0.75f, cx, cy, radius, shapeExponent) -
                    evalKintsugiMedallionSdf(fx, fy - 0.75f, cx, cy, radius, shapeExponent)
                val glen = max(1e-4f, sqrt(gx * gx + gy * gy))
                val enx = gx / glen
                val eny = gy / glen
                val edgeAA = ((0.7f - d) / 1.4f).coerceIn(0f, 1f)
                val ang = atan2(fy - cy, fx - cx)

                // Stoneware black obsidian porcelain micro-grain (#111114)
                val grain = 0.5f * sin(fx * 0.88f + cos(fy * 0.72f) * 1.9f) +
                    0.35f * cos(fy * 0.94f - sin(fx * 0.81f) * 1.7f) +
                    0.15f * sin((fx + fy) * 1.65f)
                val porcTex = (0.5f + 0.5f * grain).coerceIn(0f, 1f)

                evalKintsugiFissures(fx, fy, cx, cy, radius, fissureOut)
                val uCrk = fissureOut[0]
                val cdx = fissureOut[1]
                val cdy = fissureOut[2]

                if (d >= -rimWidth) {
                    val t = (-d / rimWidth).coerceIn(0f, 1f)
                    var r: Float
                    var g: Float
                    var b: Float

                    if (t < 0.20f) {
                        // Intact brushed metallic 24k gold & dark obsidian-bronze collar binding the porcelain
                        val u = (t / 0.20f) * 2f - 1f
                        val nz = sqrt((1f - u * u * 0.85f).coerceIn(0.08f, 1f))
                        val nx = enx * (-u * 0.86f)
                        val ny = eny * (-u * 0.86f)
                        val diffKey = max(0f, nx * -0.58f + ny * -0.64f + nz * 0.50f)
                        val spec = (nx * -0.35f + ny * -0.40f + nz * 0.85f).coerceAtLeast(0f).pow(24f)
                        val lipAo = 0.24f + 0.76f * kintsugiSmoothstep(0f, 0.08f, t)
                        val grooveAo = 0.44f + 0.56f * kintsugiSmoothstep(0.20f, 0.14f, t)
                        val tone = (0.10f + 0.48f * diffKey + 0.88f * spec).coerceIn(0f, 1f) * lipAo * grooveAo
                        r = 18f + tone * 204f + spec * 140f
                        g = 14f + tone * 154f + spec * 124f
                        b = 10f + tone * 76f + spec * 90f
                    } else {
                        if (t < 0.80f) {
                            // Heavy textured black obsidian porcelain (#111114) shoulder
                            val tc = (t - 0.20f) / 0.60f
                            val uc = tc * 2f - 1f
                            val baseNz = sqrt((1f - uc * uc * 0.48f).coerceIn(0.14f, 1f))
                            val rnx = enx * (-uc * 0.52f + grain * 0.03f)
                            val rny = eny * (-uc * 0.52f + grain * 0.03f)
                            val nl = max(1e-4f, sqrt(rnx * rnx + rny * rny + baseNz * baseNz))
                            val nx = rnx / nl
                            val ny = rny / nl
                            val nz = baseNz / nl
                            val diffKey = max(0f, nx * -0.56f + ny * -0.62f + nz * 0.55f)
                            val spec = (nx * -0.34f + ny * -0.38f + nz * 0.86f).coerceAtLeast(0f).pow(20f)
                            val fresnel = (1f - nz).pow(2f)
                            val seamAo = kintsugiSmoothstep(0f, 0.08f, tc) * kintsugiSmoothstep(1f, 0.92f, tc)
                            val ao = 0.40f + 0.60f * seamAo
                            val hdri = 0.5f + 0.5f * sin((nx * 1.9f + ny * 2.2f) * 2.1f)
                            val tone = (0.05f + 0.28f * diffKey + 0.14f * hdri + porcTex * 0.08f).coerceIn(0f, 1f) * ao
                            r = 10f + tone * 26f + spec * 108f + fresnel * 18f
                            g = 10f + tone * 26f + spec * 106f + fresnel * 17f
                            b = 13f + tone * 31f + spec * 116f + fresnel * 21f
                        } else {
                            // Inner angled gold-edged obsidian-porcelain bezel dropping cleanly into chamber
                            val ui = (t - 0.80f) / 0.20f
                            val u = ui * 2f - 1f
                            val nz = sqrt((1f - u * u * 0.86f).coerceIn(0.06f, 1f))
                            val nx = enx * (-u * 0.88f)
                            val ny = eny * (-u * 0.88f)
                            val diffKey = max(0f, nx * -0.58f + ny * -0.64f + nz * 0.50f)
                            val spec = (nx * -0.35f + ny * -0.40f + nz * 0.85f).coerceAtLeast(0f).pow(24f)
                            val wallAo = 1f - 0.76f * kintsugiSmoothstep(0.88f, 1f, t)
                            val goldLip = 1f - kintsugiSmoothstep(0.80f, 0.90f, t)
                            val tone = (0.10f + 0.46f * diffKey + 0.90f * spec).coerceIn(0f, 1f) * wallAo
                            r = 13f + tone * (82f + goldLip * 124f) + spec * 135f
                            g = 12f + tone * (72f + goldLip * 86f) + spec * 120f
                            b = 14f + tone * (68f + goldLip * 16f) + spec * 90f
                        }

                        // Carve deep 3D chiseled fissures filled with incandescent molten 24k gold (#E6B85C)
                        if (uCrk < 2.2f) {
                            if (uCrk < 1.0f) {
                                val hG = sqrt((1f - uCrk * uCrk).coerceAtLeast(0f))
                                val gnx0 = cdx * uCrk * 0.80f
                                val gny0 = cdy * uCrk * 0.80f
                                val gnz0 = max(0.20f, hG)
                                val gnl = max(1e-4f, sqrt(gnx0 * gnx0 + gny0 * gny0 + gnz0 * gnz0))
                                val gnx = gnx0 / gnl
                                val gny = gny0 / gnl
                                val gnz = gnz0 / gnl
                                val gdiff = max(0f, gnx * -0.56f + gny * -0.62f + gnz * 0.55f)
                                val gspec = (gnx * -0.32f + gny * -0.36f + gnz * 0.88f).coerceAtLeast(0f).pow(20f)
                                val core = hG.pow(1.25f)
                                val gr = 74f + core * 168f + gdiff * 32f + gspec * 130f
                                val gg = 50f + core * 142f + gdiff * 24f + gspec * 118f
                                val gb = 14f + core * 78f + gdiff * 10f + gspec * 96f
                                val blend = kintsugiSmoothstep(1.0f, 0.68f, uCrk)
                                r = r * (1f - blend) + gr * blend
                                g = g * (1f - blend) + gg * blend
                                b = b * (1f - blend) + gb * blend
                            } else {
                                val lipU = (uCrk - 1.0f) / 1.2f
                                val slopeDot = (cdx * -0.6f + cdy * -0.6f).coerceIn(-1f, 1f)
                                val chiselHi = max(0f, slopeDot) * (1f - lipU) * 0.65f
                                val crevice = 0.28f + 0.72f * kintsugiSmoothstep(1.0f, 1.55f, uCrk)
                                val goldBounce = (1f - lipU).pow(2.2f) * 0.22f
                                r = r * crevice + chiselHi * 72f + goldBounce * 230f
                                g = g * crevice + chiselHi * 66f + goldBounce * 184f
                                b = b * crevice + chiselHi * 70f + goldBounce * 92f
                            }
                        }
                    }

                    val finalA: Float
                    if (edgeAA < 0.999f && shA > 0.001f) {
                        val outA = edgeAA + shA * (1f - edgeAA)
                        if (outA > 1e-4f) {
                            r = (r * edgeAA + shR * shA * (1f - edgeAA)) / outA
                            g = (g * edgeAA + shG * shA * (1f - edgeAA)) / outA
                            b = (b * edgeAA + shB * shA * (1f - edgeAA)) / outA
                        }
                        finalA = outA
                    } else {
                        finalA = edgeAA
                    }

                    pixels[rowOff + x] = Color.argb(
                        (finalA * 255f).toInt().coerceIn(0, 255),
                        r.toInt().coerceIn(0, 255),
                        g.toInt().coerceIn(0, 255),
                        b.toInt().coerceIn(0, 255)
                    )
                } else {
                    // Deep dark obsidian-porcelain optical chamber (#060609) with crisp fracture tips on outer wall
                    val wellDepth = ((-d - rimWidth) / (radius * 0.45f)).coerceIn(0f, 1f)
                    val ao = 0.14f + 0.86f * kintsugiSmoothstep(0f, 0.28f, wellDepth)
                    val rad = sqrt((fx - cx) * (fx - cx) + (fy - cy) * (fy - cy))
                    val conic = 0.5f + 0.5f * cos(ang * 2f + 0.72f)
                    val baseObs = (4.5f + conic * 4.5f + porcTex * 3.0f) * ao
                    val centerGlow = (1f - (rad / (size * 0.28f)).coerceIn(0f, 1f)).pow(2.2f)
                    var r = baseObs * 1.0f + centerGlow * 16f
                    var g = baseObs * 0.98f + centerGlow * 12f
                    var b = baseObs * 1.15f + centerGlow * 5f

                    if (uCrk < 2.2f) {
                        if (uCrk < 1.0f) {
                            val hG = sqrt((1f - uCrk * uCrk).coerceAtLeast(0f))
                            val gnx0 = cdx * uCrk * 0.80f
                            val gny0 = cdy * uCrk * 0.80f
                            val gnz0 = max(0.20f, hG)
                            val gnl = max(1e-4f, sqrt(gnx0 * gnx0 + gny0 * gny0 + gnz0 * gnz0))
                            val gspec = ((gnx0 / gnl) * -0.32f + (gny0 / gnl) * -0.36f + (gnz0 / gnl) * 0.88f)
                                .coerceAtLeast(0f).pow(20f)
                            val core = hG.pow(1.3f)
                            val gr = 74f + core * 168f + gspec * 125f
                            val gg = 50f + core * 140f + gspec * 115f
                            val gb = 14f + core * 76f + gspec * 90f
                            val blend = kintsugiSmoothstep(1.0f, 0.68f, uCrk) * ao
                            r = r * (1f - blend) + gr * blend
                            g = g * (1f - blend) + gg * blend
                            b = b * (1f - blend) + gb * blend
                        } else {
                            val lipU = (uCrk - 1.0f) / 1.2f
                            val goldBounce = (1f - lipU).pow(2.2f) * 0.18f * ao
                            r += goldBounce * 230f
                            g += goldBounce * 184f
                            b += goldBounce * 92f
                        }
                    }

                    pixels[rowOff + x] = Color.argb(
                        255,
                        r.toInt().coerceIn(0, 255),
                        g.toInt().coerceIn(0, 255),
                        b.toInt().coerceIn(0, 255)
                    )
                }
            }
        }
        out.setPixels(pixels, 0, size, 0, 0, size, size)

        val canvas = Canvas(out)
        val innerRadius = radius - rimWidth * 0.90f
        val visorClipPath = buildKintsugiVisorPath(
            cx = cx,
            cy = cy,
            innerRadius = innerRadius,
            exponent = shapeExponent
        )

        // 2. Deep internal obsidian-porcelain chamber AO + subtle warm molten gold depth glow
        drawThemeCavityDepthAndVolumetricGlow(
            canvas = canvas,
            cx = cx,
            cy = cy,
            cavityClipPath = visorClipPath,
            cavityRadius = innerRadius * 1.04f,
            innerWallAoColor = Color.argb(225, 2, 2, 4),
            innerWallAoMidColor = Color.argb(118, 6, 6, 9),
            volumetricCoreColor = Color.argb(48, 230, 184, 92),
            volumetricMidColor = Color.argb(16, 245, 242, 235),
            volumetricRadius = innerRadius * 0.72f
        )

        // 3. Embedded 3D Z-extruded sculpted Lunar Ivory (#F5F2EB) & Molten 24k Gold (#E6B85C) emblem
        canvas.save()
        canvas.clipPath(visorClipPath)
        drawThemeExtruded3DSymbol(
            canvas = canvas,
            size = size,
            fallback = fallback,
            glyphSizeRatio = 0.53f,
            centerOffsetY = cy - size / 2f,
            surfaceStopsT = floatArrayOf(0f, 0.22f, 0.50f, 0.78f, 1f),
            surfaceStopsRgb = arrayOf(
                intArrayOf(28, 20, 9),
                intArrayOf(128, 92, 28),
                intArrayOf(230, 184, 92),
                intArrayOf(245, 242, 235),
                intArrayOf(255, 253, 246)
            ),
            rimWidthPx = 2.9f,
            rimDarkColor = Color.parseColor("#543A0E"),
            rimMidColor = Color.parseColor("#E6B85C"),
            rimBrightColor = Color.parseColor("#FFF8E8"),
            rimDualAccentColor = Color.parseColor("#F5F2EB"),
            perimeterAccentColor = Color.argb(240, 230, 184, 92),
            specularBoost = 1.04f,
            specularPower = 22f,
            fresnelBoost = 0.40f,
            specularTintRgb = intArrayOf(255, 248, 226),
            anisotropyStrength = 0.24f,
            extrusionWallColors = intArrayOf(
                Color.argb(255, 214, 166, 74),
                Color.argb(255, 152, 110, 38),
                Color.argb(255, 92, 64, 20),
                Color.argb(255, 34, 22, 8)
            ),
            extrusionStepX = 0.76f,
            extrusionStepY = 0.96f,
            aoShadowColor = Color.argb(242, 2, 2, 4),
            aoBlurPx = 6.4f,
            topLeftBevelColor = Color.argb(245, 245, 242, 235),
            bottomRightBevelColor = Color.argb(228, 230, 184, 92),
            innerGlowColor = Color.argb(64, 230, 184, 92),
            innerGlowBlurPx = 5.2f,
            catchlightCoreColor = Color.argb(245, 255, 252, 240),
            catchlightRayColor = Color.argb(208, 230, 184, 92),
            catchlightRadiusRatio = 0.064f
        )
        canvas.restore()

        // 4. Unified mirrored convex urushi lacquer & crystal glass dome lens covering medallion + 3D emblem
        drawThemeConvexGlassDomeOverlay(
            canvas = canvas,
            cx = cx,
            cy = cy,
            domeClipPath = visorClipPath,
            domeRadius = innerRadius * 1.04f,
            upperSpecularRgb = intArrayOf(255, 248, 230),
            lowerBounceRgb = intArrayOf(230, 184, 92),
            upperCrescentAlpha = 60,
            lowerBounceAlpha = 34,
            rimHighlightAlpha = 88
        )

        // Crisp mirrored diagonal glass reflection stripe across upper-left curved lens
        canvas.save()
        canvas.clipPath(visorClipPath)
        val diagSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - innerRadius,
                cy - innerRadius,
                cx + innerRadius * 0.45f,
                cy + innerRadius * 0.45f,
                intArrayOf(
                    Color.argb(38, 255, 248, 230),
                    Color.argb(14, 230, 184, 92),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.42f, 0.68f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(
            cx - innerRadius,
            cy - innerRadius,
            cx + innerRadius,
            cy + innerRadius,
            diagSheenPaint
        )
        canvas.restore()

        // Signature top-left 4-point optical catchlight star glint on curved gold-trimmed obsidian shoulder
        val shoulderFlareX = cx - radius * 0.65f
        val shoulderFlareY = cy - radius * 0.65f
        val flareRayLong = size * 0.056f
        val flareRayThick = size * 0.0076f
        canvas.drawCircle(
            shoulderFlareX,
            shoulderFlareY,
            flareRayLong * 0.85f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    shoulderFlareX,
                    shoulderFlareY,
                    flareRayLong * 0.85f,
                    intArrayOf(
                        Color.argb(238, 255, 252, 240),
                        Color.argb(135, 230, 184, 92),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.38f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        val shoulderGlintPath = Path().apply {
            moveTo(shoulderFlareX - flareRayLong, shoulderFlareY)
            lineTo(shoulderFlareX - flareRayThick, shoulderFlareY - flareRayThick)
            lineTo(shoulderFlareX, shoulderFlareY - flareRayLong)
            lineTo(shoulderFlareX + flareRayThick, shoulderFlareY - flareRayThick)
            lineTo(shoulderFlareX + flareRayLong, shoulderFlareY)
            lineTo(shoulderFlareX + flareRayThick, shoulderFlareY + flareRayThick)
            lineTo(shoulderFlareX, shoulderFlareY + flareRayLong)
            lineTo(shoulderFlareX - flareRayThick, shoulderFlareY + flareRayThick)
            close()
        }
        canvas.drawPath(
            shoulderGlintPath,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    shoulderFlareX,
                    shoulderFlareY,
                    flareRayLong,
                    intArrayOf(Color.WHITE, Color.argb(195, 255, 230, 168), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Best-effort disk cache
        }
        return BitmapDrawable(context.resources, out)
    }

    /**
     * Renders exclusive 3D CGI "Astral Horology" ("Relojoaria Astral") icons:
     * Slim Champagne Gold (#F2D0A9) & brushed Lunar Silver (#D8E2DC) skeleton watch bezel showing
     * layered 3D gears around a sunken Midnight Blue (#0B132B) dial well, true 3D extruded Geneva-brushed
     * silver & champagne-chamfered timepiece emblem, and a unified domed sapphire watch crystal.
     */
    private fun astralSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Evaluates a 3D antialised mechanical skeleton gear & ruby pivot jewel into [outColor]:
     * outColor[0] = mode (0f = miss, 1f = shadow, 2f = solid metal/ruby),
     * outColor[1] = R, outColor[2] = G, outColor[3] = B, outColor[4] = coverage/shadowStrength.
     */
    private fun evalAstralSkeletonGear(
        px: Float,
        py: Float,
        gx: Float,
        gy: Float,
        gr: Float,
        teeth: Float,
        spokeCount: Float,
        isGold: Boolean,
        rotOffset: Float,
        outResult: FloatArray
    ) {
        val dx = px - gx
        val dy = py - gy
        val r = sqrt(dx * dx + dy * dy)
        if (r > gr * 1.15f) {
            outResult[0] = 0f
            return
        }
        val ang = atan2(dy, dx) + rotOffset
        val toothWave = sin(ang * teeth)
        val toothTip = astralSmoothstep(-0.20f, 0.28f, toothWave)
        val outerR = gr * (0.87f + 0.13f * toothTip)
        if (r > outerR + 2.2f) {
            outResult[0] = 0f
            return
        }

        val outerCov = astralSmoothstep(0.9f, -0.7f, r - outerR)
        val hubCov = astralSmoothstep(0.9f, -0.7f, r - gr * 0.25f)
        val rimCov = astralSmoothstep(-0.7f, 0.9f, r - gr * 0.65f)
        val safeR = max(4f, r)
        val spokeHalfArc = 0.22f * gr / safeR
        val spokeDist = (abs(sin(ang * spokeCount * 0.5f)) - spokeHalfArc) * r
        val spokeCov = astralSmoothstep(0.9f, -0.7f, spokeDist)

        val solidCov = outerCov * max(hubCov, max(rimCov, spokeCov))
        val shadowCov = astralSmoothstep(2.4f, -0.4f, r - outerR) * 0.55f

        if (solidCov < 0.02f) {
            outResult[0] = 1f
            outResult[4] = shadowCov
            return
        }

        val invR = 1f / max(1e-4f, r)
        val nx = dx * invR * 0.48f
        val ny = dy * invR * 0.48f
        val nz = sqrt((1f - nx * nx - ny * ny).coerceAtLeast(0.25f))
        val diff = max(0f, nx * -0.56f + ny * -0.62f + nz * 0.55f)
        val spec = (nx * -0.34f + ny * -0.38f + nz * 0.86f).coerceAtLeast(0f).pow(18f)
        val conic = 0.5f + 0.5f * cos(ang * 2f + 0.7f)
        val shade = 0.30f + 0.38f * diff + 0.22f * conic + 0.55f * spec

        outResult[0] = 2f
        outResult[4] = solidCov
        if (r < gr * 0.115f) {
            val ju = r / (gr * 0.115f)
            outResult[1] = 210f - ju * 85f
            outResult[2] = 28f + spec * 120f
            outResult[3] = 74f + spec * 110f
        } else if (isGold) {
            outResult[1] = 118f + shade * 114f + spec * 90f
            outResult[2] = 96f + shade * 100f + spec * 85f
            outResult[3] = 70f + shade * 86f + spec * 80f
        } else {
            outResult[1] = 102f + shade * 106f + spec * 90f
            outResult[2] = 110f + shade * 110f + spec * 95f
            outResult[3] = 108f + shade * 108f + spec * 92f
        }
    }

    /**
     * Renders exclusive 3D CGI "Astral Horology" ("Relojoaria Astral — Astrolábio & Seda Noturna") icons
     * using the Plasma Chrome high-depth 3D rendering pipeline:
     * 1. Thick circular haute-horlogerie skeleton watch case in brushed Champagne Gold (#F2D0A9) &
     *    engraved Lunar Silver (#D8E2DC) degree bezel, grounded with deep Midnight Blue contact AO & floor horizon
     * 2. Recessed deep Midnight Blue (#0B132B) mechanical skeleton chamber with 6 AA-smooth 3D metallic
     *    gears & ruby pivot jewels tucked cleanly around the outer perimeter
     * 3. Deep inner-wall dial ambient occlusion preserving high contrast in the central optical well
     * 4. Embedded 3D Z-extruded sculpted Lunar Silver (#D8E2DC) & Champagne Gold (#F2D0A9) app emblem
     * 5. Unified domed mirrored sapphire watch crystal + curved lens sheen + top-left 4-point star glint
     */
    private fun renderUnifiedAstralHorologyIcon(
        cacheIdentity: String,
        fallback: Drawable
    ): Drawable {
        val size = 224
        val cacheKey = "astral_horology_v4:$cacheIdentity#$size"
        bitmapCache.get(cacheKey)?.let { cached ->
            return BitmapDrawable(context.resources, cached)
        }

        val diskFile = diskCacheFileForKey(cacheKey)
        if (diskFile.exists()) {
            try {
                FileInputStream(diskFile).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { decoded ->
                        bitmapCache.put(cacheKey, decoded)
                        return BitmapDrawable(context.resources, decoded)
                    }
                }
            } catch (_: Exception) {
                // Re-render cleanly
            }
        }

        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        val cx = size * 0.5f
        val cy = size * 0.478f
        val radius = size * 0.438f
        val rimWidth = size * 0.126f
        val innerRadius = radius - rimWidth
        val floorHorizonY = cy + radius + size * 0.022f
        val gearRes = FloatArray(5)

        for (y in 0 until size) {
            val fy = y + 0.5f
            val rowOff = y * size
            for (x in 0 until size) {
                val fx = x + 0.5f
                val dx = fx - cx
                val dy = fy - cy
                val rad = sqrt(dx * dx + dy * dy)
                val d = rad - radius

                var shR = 0f
                var shG = 0f
                var shB = 0f
                var shA = 0f
                if (d > -0.7f) {
                    if (d > 11.0f) {
                        val dyFloor = abs(fy - floorHorizonY)
                        val dxFloor = abs(fx - cx)
                        val spanLimit = radius * 0.66f
                        if (dyFloor < size * 0.022f && dxFloor < spanLimit) {
                            val en = (1f - astralSmoothstep(0f, spanLimit, dxFloor)) *
                                (1f - astralSmoothstep(0f, size * 0.022f, dyFloor))
                            shR = 242f
                            shG = 208f
                            shB = 169f
                            shA = (en * 0.34f).coerceAtMost(0.36f)
                        } else {
                            continue
                        }
                    } else {
                        val sdx = fx - (cx + size * 0.004f)
                        val sdy = fy - (cy + size * 0.017f)
                        val sd = sqrt(sdx * sdx + sdy * sdy) - radius
                        val sa = if (sd > 0f) {
                            0.80f * kotlin.math.exp(-sd * 0.38f)
                        } else {
                            0.74f
                        }
                        shR = 3f
                        shG = 6f
                        shB = 18f
                        shA = sa.coerceAtMost(0.92f)
                    }
                }

                if (d >= 0.7f) {
                    pixels[rowOff + x] = Color.argb(
                        (shA * 255f).toInt().coerceIn(0, 255),
                        shR.toInt().coerceIn(0, 255),
                        shG.toInt().coerceIn(0, 255),
                        shB.toInt().coerceIn(0, 255)
                    )
                    continue
                }

                val invRad = 1f / max(1e-4f, rad)
                val enx = dx * invRad
                val eny = dy * invRad
                val edgeAA = ((0.7f - d) / 1.4f).coerceIn(0f, 1f)
                val ang = atan2(dy, dx)

                if (d >= -rimWidth) {
                    val t = (-d / rimWidth).coerceIn(0f, 1f)
                    val conic = 0.5f + 0.5f * cos(ang * 2f + 0.72f)
                    val conic2 = 0.5f + 0.5f * sin(ang * 3f - 0.42f)
                    val brushed = conic * 0.65f + conic2 * 0.35f

                    var r: Float
                    var g: Float
                    var b: Float
                    if (t < 0.26f) {
                        // Outer Champagne Gold (#F2D0A9) heavy machined watch bezel crown
                        val u = (t / 0.26f) * 2f - 1f
                        val nz = sqrt((1f - u * u * 0.85f).coerceIn(0.08f, 1f))
                        val nx = enx * (-u * 0.86f)
                        val ny = eny * (-u * 0.86f)
                        val diffKey = max(0f, nx * -0.58f + ny * -0.64f + nz * 0.50f)
                        val spec = (nx * -0.35f + ny * -0.40f + nz * 0.85f).coerceAtLeast(0f).pow(24f)
                        val lipAo = 0.24f + 0.76f * astralSmoothstep(0f, 0.08f, t)
                        val grooveAo = 0.44f + 0.56f * astralSmoothstep(0.26f, 0.18f, t)
                        val tone = (0.12f + 0.44f * diffKey + 0.20f * brushed + 0.84f * spec)
                            .coerceIn(0f, 1f) * lipAo * grooveAo
                        r = 26f + tone * 214f + spec * 115f
                        g = 22f + tone * 184f + spec * 110f
                        b = 18f + tone * 148f + spec * 105f
                    } else if (t < 0.76f) {
                        // Brushed Lunar Silver (#D8E2DC) astrolabe bezel ring with engraved degree ticks
                        val tc = (t - 0.26f) / 0.50f
                        val uc = tc * 2f - 1f
                        val nz = sqrt((1f - uc * uc * 0.48f).coerceIn(0.14f, 1f))
                        val nx = enx * (-uc * 0.52f)
                        val ny = eny * (-uc * 0.52f)
                        val diffKey = max(0f, nx * -0.56f + ny * -0.62f + nz * 0.55f)
                        val spec = (nx * -0.34f + ny * -0.38f + nz * 0.86f).coerceAtLeast(0f).pow(20f)
                        val fresnel = (1f - nz).pow(2f)
                        val seamAo = astralSmoothstep(0f, 0.08f, tc) * astralSmoothstep(1f, 0.92f, tc)
                        val tick24 = max(0f, cos(ang * 24f)).pow(32f)
                        val tickMask = tick24 * astralSmoothstep(0.20f, 0.36f, tc) *
                            (1f - astralSmoothstep(0.64f, 0.80f, tc))
                        val ao = (0.42f + 0.58f * seamAo) * (1f - 0.62f * tickMask)
                        val tone = (0.12f + 0.38f * diffKey + 0.22f * brushed + 0.65f * spec).coerceIn(0f, 1f) * ao
                        r = 22f + tone * 184f + spec * 115f + fresnel * 18f
                        g = 26f + tone * 194f + spec * 120f + fresnel * 22f
                        b = 30f + tone * 192f + spec * 120f + fresnel * 24f
                    } else {
                        // Inner angled Champagne Gold rehaut chapter ring plunging into Midnight Blue well
                        val ui = (t - 0.76f) / 0.24f
                        val u = ui * 2f - 1f
                        val nz = sqrt((1f - u * u * 0.86f).coerceIn(0.06f, 1f))
                        val nx = enx * (-u * 0.88f)
                        val ny = eny * (-u * 0.88f)
                        val diffKey = max(0f, nx * -0.58f + ny * -0.64f + nz * 0.50f)
                        val spec = (nx * -0.35f + ny * -0.40f + nz * 0.85f).coerceAtLeast(0f).pow(24f)
                        val wallAo = 1f - 0.74f * astralSmoothstep(0.88f, 1f, t)
                        val rehautTicks = max(0f, cos(ang * 36f)).pow(24f) * (1f - ui) * 0.45f
                        val tone = (0.14f + 0.46f * diffKey + 0.20f * brushed + 0.88f * spec)
                            .coerceIn(0f, 1f) * wallAo * (1f - rehautTicks)
                        r = 24f + tone * 214f + spec * 115f
                        g = 20f + tone * 184f + spec * 110f
                        b = 18f + tone * 148f + spec * 105f
                    }

                    val finalA: Float
                    if (edgeAA < 0.999f && shA > 0.001f) {
                        val outA = edgeAA + shA * (1f - edgeAA)
                        if (outA > 1e-4f) {
                            r = (r * edgeAA + shR * shA * (1f - edgeAA)) / outA
                            g = (g * edgeAA + shG * shA * (1f - edgeAA)) / outA
                            b = (b * edgeAA + shB * shA * (1f - edgeAA)) / outA
                        }
                        finalA = outA
                    } else {
                        finalA = edgeAA
                    }

                    pixels[rowOff + x] = Color.argb(
                        (finalA * 255f).toInt().coerceIn(0, 255),
                        r.toInt().coerceIn(0, 255),
                        g.toInt().coerceIn(0, 255),
                        b.toInt().coerceIn(0, 255)
                    )
                } else {
                    // Deep Midnight Blue (#0B132B -> #050918) dial well + recessed 3D skeleton mechanical gears
                    val wellDepth = ((-d - rimWidth) / (radius * 0.48f)).coerceIn(0f, 1f)
                    val ao = 0.16f + 0.84f * astralSmoothstep(0f, 0.28f, wellDepth)
                    val conic = 0.5f + 0.5f * cos(ang * 2f + 0.72f)
                    val silk = (6.5f + conic * 5.5f) * ao
                    var r = silk * 0.50f + 2f
                    var g = silk * 0.82f + 4f
                    var b = silk * 1.85f + 12f

                    val gearDepthDim = 0.42f + 0.44f * astralSmoothstep(0.32f, 0.88f, rad / innerRadius)
                    for (gIdx in ASTRAL_SKELETON_GEARS.indices) {
                        val cfg = ASTRAL_SKELETON_GEARS[gIdx]
                        evalAstralSkeletonGear(
                            px = fx,
                            py = fy,
                            gx = cx + innerRadius * cfg[0],
                            gy = cy + innerRadius * cfg[1],
                            gr = innerRadius * cfg[2],
                            teeth = cfg[3],
                            spokeCount = cfg[4],
                            isGold = cfg[5] > 0.5f,
                            rotOffset = cfg[6],
                            outResult = gearRes
                        )
                        if (gearRes[0] == 1f) {
                            val sh = 1f - gearRes[4]
                            r *= sh
                            g *= sh
                            b *= sh
                        } else if (gearRes[0] == 2f) {
                            val cov = gearRes[4]
                            r = r * (1f - cov) + (gearRes[1] * ao * gearDepthDim) * cov
                            g = g * (1f - cov) + (gearRes[2] * ao * gearDepthDim) * cov
                            b = b * (1f - cov) + (gearRes[3] * ao * gearDepthDim) * cov
                        }
                    }

                    // Fine precision Champagne Gold astrolabe orbital hairline ring
                    val ringD = abs(rad - innerRadius * 0.68f)
                    if (ringD < 1.25f) {
                        val rt = (1f - ringD / 1.25f) * 0.62f * ao
                        r = r * (1f - rt) + 215f * rt
                        g = g * (1f - rt) + 186f * rt
                        b = b * (1f - rt) + 150f * rt
                    }

                    pixels[rowOff + x] = Color.argb(
                        255,
                        r.toInt().coerceIn(0, 255),
                        g.toInt().coerceIn(0, 255),
                        b.toInt().coerceIn(0, 255)
                    )
                }
            }
        }
        out.setPixels(pixels, 0, size, 0, 0, size, size)

        val canvas = Canvas(out)
        val dialClipRadius = innerRadius * 1.01f
        val dialClip = Path().apply { addCircle(cx, cy, dialClipRadius, Path.Direction.CW) }

        // 2. Deep internal Midnight Blue chamber inner-wall AO + astronomical sapphire depth behind emblem
        drawThemeCavityDepthAndVolumetricGlow(
            canvas = canvas,
            cx = cx,
            cy = cy,
            cavityClipPath = dialClip,
            cavityRadius = dialClipRadius,
            innerWallAoColor = Color.argb(218, 2, 5, 16),
            innerWallAoMidColor = Color.argb(110, 6, 12, 32),
            volumetricCoreColor = Color.argb(48, 36, 98, 188),
            volumetricMidColor = Color.argb(18, 242, 208, 169),
            volumetricRadius = dialClipRadius * 0.74f
        )

        // 3. Embedded 3D Z-extruded Lunar Silver (#D8E2DC) & Champagne Gold (#F2D0A9) emblem
        canvas.save()
        canvas.clipPath(dialClip)
        drawThemeExtruded3DSymbol(
            canvas = canvas,
            size = size,
            fallback = fallback,
            glyphSizeRatio = 0.515f,
            centerOffsetY = cy - size / 2f,
            surfaceStopsT = floatArrayOf(0f, 0.22f, 0.50f, 0.78f, 1f),
            surfaceStopsRgb = arrayOf(
                intArrayOf(12, 20, 42),
                intArrayOf(58, 74, 102),
                intArrayOf(154, 170, 180),
                intArrayOf(216, 226, 220),
                intArrayOf(255, 250, 240)
            ),
            rimWidthPx = 2.85f,
            rimDarkColor = Color.parseColor("#5C462E"),
            rimMidColor = Color.parseColor("#F2D0A9"),
            rimBrightColor = Color.parseColor("#FFF8EE"),
            rimDualAccentColor = Color.parseColor("#D8E2DC"),
            perimeterAccentColor = Color.argb(240, 242, 208, 169),
            specularBoost = 1.04f,
            specularPower = 24f,
            fresnelBoost = 0.42f,
            specularTintRgb = intArrayOf(244, 248, 252),
            anisotropyStrength = 0.24f,
            extrusionWallColors = intArrayOf(
                Color.argb(255, 212, 180, 142),
                Color.argb(255, 146, 122, 96),
                Color.argb(255, 72, 70, 82),
                Color.argb(255, 10, 17, 40)
            ),
            extrusionStepX = 0.76f,
            extrusionStepY = 0.96f,
            aoShadowColor = Color.argb(245, 2, 5, 16),
            aoBlurPx = 6.4f,
            topLeftBevelColor = Color.argb(245, 216, 226, 220),
            bottomRightBevelColor = Color.argb(230, 242, 208, 169),
            innerGlowColor = Color.argb(56, 216, 226, 220),
            innerGlowBlurPx = 5.0f,
            catchlightCoreColor = Color.argb(245, 255, 252, 244),
            catchlightRayColor = Color.argb(205, 242, 208, 169),
            catchlightRadiusRatio = 0.062f
        )
        canvas.restore()

        // 4. Unified domed mirrored sapphire watch crystal spanning skeleton dial + 3D emblem
        drawThemeConvexGlassDomeOverlay(
            canvas = canvas,
            cx = cx,
            cy = cy,
            domeClipPath = dialClip,
            domeRadius = dialClipRadius,
            upperSpecularRgb = intArrayOf(228, 240, 250),
            lowerBounceRgb = intArrayOf(242, 208, 169),
            upperCrescentAlpha = 68,
            lowerBounceAlpha = 38,
            rimHighlightAlpha = 94
        )

        // Crisp mirrored diagonal sapphire lens reflection stripe across upper-left watch crystal
        canvas.save()
        canvas.clipPath(dialClip)
        val diagSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - dialClipRadius,
                cy - dialClipRadius,
                cx + dialClipRadius * 0.45f,
                cy + dialClipRadius * 0.45f,
                intArrayOf(
                    Color.argb(42, 236, 246, 255),
                    Color.argb(14, 216, 226, 220),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.42f, 0.68f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(
            cx - dialClipRadius,
            cy - dialClipRadius,
            cx + dialClipRadius,
            cy + dialClipRadius,
            diagSheenPaint
        )
        canvas.restore()

        // Signature top-left 4-point optical catchlight star glint on curved Champagne Gold / Silver bezel
        val shoulderFlareX = cx - radius * 0.67f
        val shoulderFlareY = cy - radius * 0.67f
        val flareRayLong = size * 0.056f
        val flareRayThick = size * 0.0076f
        canvas.drawCircle(
            shoulderFlareX,
            shoulderFlareY,
            flareRayLong * 0.85f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    shoulderFlareX,
                    shoulderFlareY,
                    flareRayLong * 0.85f,
                    intArrayOf(
                        Color.argb(240, 255, 252, 246),
                        Color.argb(135, 242, 208, 169),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.38f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        val shoulderGlintPath = Path().apply {
            moveTo(shoulderFlareX - flareRayLong, shoulderFlareY)
            lineTo(shoulderFlareX - flareRayThick, shoulderFlareY - flareRayThick)
            lineTo(shoulderFlareX, shoulderFlareY - flareRayLong)
            lineTo(shoulderFlareX + flareRayThick, shoulderFlareY - flareRayThick)
            lineTo(shoulderFlareX + flareRayLong, shoulderFlareY)
            lineTo(shoulderFlareX + flareRayThick, shoulderFlareY + flareRayThick)
            lineTo(shoulderFlareX, shoulderFlareY + flareRayLong)
            lineTo(shoulderFlareX - flareRayThick, shoulderFlareY + flareRayThick)
            close()
        }
        canvas.drawPath(
            shoulderGlintPath,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    shoulderFlareX,
                    shoulderFlareY,
                    flareRayLong,
                    intArrayOf(Color.WHITE, Color.argb(195, 242, 208, 169), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )

        bitmapCache.put(cacheKey, out)
        try {
            renderDiskCacheDir.mkdirs()
            FileOutputStream(diskFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } catch (_: Exception) {
            // Best-effort disk cache
        }
        return BitmapDrawable(context.resources, out)
    }

    /**
     * Renders immediately recognizable, color-faithful + Íris Lumen futuristic icons for the 22
     * curated apps inside the dark graphite / cyan / copper holographic glass frame.
     */
    private fun drawIrisLumenCuratedSymbol(
        canvas: Canvas,
        pkg: String,
        act: String,
        size: Int
    ): Boolean {
        val kind = when {
            pkg.contains("andftp") || act.contains("andftp") -> "andftp"
            pkg.contains("calendar") || pkg.contains("calendario") || act.contains("calendar") -> "calendar"
            pkg == "com.android.chrome" || pkg.contains(".chrome") ||
                (pkg.contains("chrome") && !pkg.contains("chromecast") && !pkg.contains("remote")) -> "chrome"
            pkg.contains("color.note") || pkg.contains("colornote") || pkg.contains("socialnmobile") -> "colornote"
            pkg == "com.android.settings" || pkg.endsWith(".settings") || pkg.contains("android.settings") ||
                act.endsWith(".settings") -> "settings"
            pkg.contains("videoconverter") || pkg.contains("video.converter") || pkg.contains("video_converter") ||
                pkg.contains("mp4converter") || pkg.contains("media.converter") || pkg.contains("audioconverter") ||
                pkg.contains("unitconverter") || pkg.contains("converter") || pkg.contains("conversor") -> "videoconverter"
            (pkg.contains("camera") || act.contains("camera")) &&
                !pkg.contains("scanner") && !pkg.contains("camscanner") -> "camera"
            pkg.contains("myfiles") || pkg.contains("documentsui") || pkg.contains("nbu.files") ||
                pkg.contains("arquivos") -> "myfiles"
            pkg.contains("filemanager") || pkg.contains("file.manager") || pkg.contains("file_manager") ||
                pkg.contains("fileexplorer") || pkg.contains("file.explorer") || pkg.contains("estrongs") ||
                pkg.contains("solidexplorer") || pkg.contains("fxfile") || pkg.contains("cx.file") ||
                pkg.contains("alphainventor") || pkg.contains("rhmsoft.fm") ||
                pkg.contains("globalfileexplorer") -> "filemanager"
            pkg.contains("kodi") || pkg.contains("xbmc") -> "kodi"
            pkg == "com.google.android.apps.maps" || pkg.contains("apps.maps") || pkg.endsWith(".maps") -> "maps"
            pkg.contains("mercadopago") -> "mercadopago"
            pkg.contains("mercadolibre") || pkg.contains("mercadolivre") -> "mercadolivre"
            pkg.contains("meuinss") || pkg.contains("inss") -> "inss"
            pkg == "com.android.vending" || pkg.contains("vending") || pkg.contains("playstore") ||
                pkg.contains("finsky") -> "playstore"
            pkg.contains("rarlab") || pkg == "com.rarlab.rar" || pkg.endsWith(".rar") -> "rar"
            pkg.contains("deskclock") || pkg.contains("clockpackage") || pkg.endsWith(".clock") ||
                pkg.contains("android.clock") || (pkg.contains("clock") && !pkg.contains("lock")) -> "clock"
            pkg.contains("fmradio") || pkg.contains("nextradio") || pkg.contains("tunein") ||
                pkg.contains("radioline") || pkg.contains("spirit") || pkg == "com.sec.android.app.fm" ||
                pkg.endsWith(".fm") || pkg.contains(".fm.") || pkg.contains("radio") -> "radio"
            pkg.contains("snaptube") || act.contains("snaptube") -> "snaptube"
            pkg.contains("xplayer") || pkg.contains("inshot.videoplayer") || pkg.contains("video.player") ||
                pkg.contains("videoplayer") -> "xplayer"
            pkg.contains("youtube.producer") || pkg.contains("youtube.create") || pkg.contains("ytcreate") -> "ytcreate"
            (pkg == "com.google.android.youtube" || pkg.contains("youtube")) &&
                !pkg.contains("producer") && !pkg.contains("create") && !pkg.contains("music") -> "youtube"
            else -> return false
        }

        val cx = size / 2f
        val cy = size / 2f
        val r = size * 0.285f

        val dropShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(185, 2, 6, 16)
            maskFilter = BlurMaskFilter(4.8f, BlurMaskFilter.Blur.NORMAL)
        }
        val darkSeam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.6f
            color = Color.parseColor("#0A1020")
        }
        val cyanRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            color = Color.argb(190, 34, 211, 238)
        }
        val copperRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            color = Color.argb(215, 251, 146, 60)
        }
        val graphiteFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - r, cy - r, cx + r, cy + r,
                intArrayOf(
                    Color.parseColor("#1E293B"),
                    Color.parseColor("#0F172A")
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        fun drawWithShadow(path: Path, fill: Paint, rim: Paint? = null) {
            canvas.save()
            canvas.translate(1.5f, 3.0f)
            canvas.drawPath(path, dropShadow)
            canvas.restore()
            canvas.drawPath(path, fill)
            if (rim != null) {
                canvas.drawPath(path, rim)
            }
        }

        when (kind) {
            "andftp" -> {
                val globe = Path().apply { addCircle(cx - r * 0.14f, cy - r * 0.12f, r * 0.64f, Path.Direction.CW) }
                val globeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        cx - r * 0.28f, cy - r * 0.28f, r * 0.85f,
                        intArrayOf(
                            Color.parseColor("#38BDF8"),
                            Color.parseColor("#0284C7"),
                            Color.parseColor("#0C4A6E")
                        ),
                        floatArrayOf(0f, 0.58f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(globe, globeFill, cyanRim)
                val gridStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.0f
                    color = Color.argb(210, 224, 247, 255)
                }
                canvas.drawOval(RectF(cx - r * 0.42f, cy - r * 0.74f, cx + r * 0.14f, cy + r * 0.50f), gridStroke)
                canvas.drawLine(cx - r * 0.76f, cy - r * 0.12f, cx + r * 0.48f, cy - r * 0.12f, gridStroke)
                canvas.drawLine(cx - r * 0.64f, cy - r * 0.40f, cx + r * 0.36f, cy - r * 0.40f, gridStroke)

                val uploadArrow = Path().apply {
                    moveTo(cx + r * 0.84f, cy - r * 0.50f)
                    lineTo(cx + r * 0.24f, cy - r * 0.50f)
                    lineTo(cx + r * 0.24f, cy - r * 0.68f)
                    lineTo(cx - r * 0.14f, cy - r * 0.38f)
                    lineTo(cx + r * 0.24f, cy - r * 0.08f)
                    lineTo(cx + r * 0.24f, cy - r * 0.26f)
                    lineTo(cx + r * 0.84f, cy - r * 0.26f)
                    close()
                }
                val copperFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx, cy - r * 0.7f, cx + r, cy,
                        Color.parseColor("#FDBA74"),
                        Color.parseColor("#EA580C"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(uploadArrow, copperFill, darkSeam)

                val downloadArrow = Path().apply {
                    moveTo(cx - r * 0.24f, cy + r * 0.22f)
                    lineTo(cx + r * 0.42f, cy + r * 0.22f)
                    lineTo(cx + r * 0.42f, cy + r * 0.04f)
                    lineTo(cx + r * 0.84f, cy + r * 0.36f)
                    lineTo(cx + r * 0.42f, cy + r * 0.68f)
                    lineTo(cx + r * 0.42f, cy + r * 0.50f)
                    lineTo(cx - r * 0.24f, cy + r * 0.50f)
                    close()
                }
                val emeraldFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r * 0.2f, cy + r * 0.1f, cx + r * 0.8f, cy + r * 0.7f,
                        Color.parseColor("#4ADE80"),
                        Color.parseColor("#16A34A"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(downloadArrow, emeraldFill, darkSeam)
            }

            "calendar" -> {
                val card = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.88f, cy - r * 0.64f, cx + r * 0.88f, cy + r * 0.86f),
                        r * 0.22f, r * 0.22f, Path.Direction.CW
                    )
                }
                val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx, cy - r * 0.6f, cx, cy + r * 0.86f,
                        Color.parseColor("#FFFFFF"),
                        Color.parseColor("#E2E8F0"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(card, paperPaint, cyanRim)

                canvas.save()
                canvas.clipPath(card)
                val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r * 0.64f, cx + r, cy - r * 0.22f,
                        Color.parseColor("#EF4444"),
                        Color.parseColor("#EA580C"),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(cx - r, cy - r * 0.70f, cx + r, cy - r * 0.20f, headerPaint)
                canvas.restore()

                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx, cy - r * 0.90f, cx, cy - r * 0.44f,
                        Color.parseColor("#E0F2FE"),
                        Color.parseColor("#64748B"),
                        Shader.TileMode.CLAMP
                    )
                }
                val ringL = Path().apply {
                    addRoundRect(RectF(cx - r * 0.48f, cy - r * 0.86f, cx - r * 0.28f, cy - r * 0.44f), 4f, 4f, Path.Direction.CW)
                }
                val ringR = Path().apply {
                    addRoundRect(RectF(cx + r * 0.28f, cy - r * 0.86f, cx + r * 0.48f, cy - r * 0.44f), 4f, 4f, Path.Direction.CW)
                }
                drawWithShadow(ringL, ringPaint, darkSeam)
                drawWithShadow(ringR, ringPaint, darkSeam)

                // Bold crisp "31" date numerals
                val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = r * 0.16f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    color = Color.parseColor("#0F172A")
                }
                val numPath = Path().apply {
                    // Digit '3'
                    moveTo(cx - r * 0.48f, cy + r * 0.04f)
                    lineTo(cx - r * 0.10f, cy + r * 0.04f)
                    lineTo(cx - r * 0.30f, cy + r * 0.28f)
                    lineTo(cx - r * 0.10f, cy + r * 0.28f)
                    lineTo(cx - r * 0.10f, cy + r * 0.58f)
                    lineTo(cx - r * 0.50f, cy + r * 0.58f)
                    // Digit '1'
                    moveTo(cx + r * 0.20f, cy + r * 0.16f)
                    lineTo(cx + r * 0.34f, cy + r * 0.04f)
                    lineTo(cx + r * 0.34f, cy + r * 0.58f)
                }
                canvas.drawPath(numPath, numPaint)
            }

            "chrome" -> {
                val outerR = r * 0.96f
                val innerR = r * 0.43f
                val disc = Path().apply { addCircle(cx, cy, outerR, Path.Direction.CW) }
                drawWithShadow(disc, graphiteFill, null)

                val tanX = sqrt(outerR * outerR - innerR * innerR)
                val blade = Path().apply {
                    val startX = cx - innerR * 0.866f
                    val startY = cy + innerR * 0.5f
                    val p1x = cx + (-tanX * 0.5f - (-innerR) * (-0.866f))
                    val p1y = cy + (tanX * (-0.866f) + (-innerR) * (-0.5f))
                    moveTo(startX, startY)
                    lineTo(p1x, p1y)
                    val a1 = Math.toDegrees(atan2((p1y - cy).toDouble(), (p1x - cx).toDouble())).toFloat()
                    val a2 = Math.toDegrees(atan2((-innerR).toDouble(), tanX.toDouble())).toFloat()
                    var sweep = a2 - a1
                    if (sweep <= 0f) sweep += 360f
                    arcTo(RectF(cx - outerR, cy - outerR, cx + outerR, cy + outerR), a1, sweep, false)
                    lineTo(cx, cy - innerR)
                    arcTo(RectF(cx - innerR, cy - innerR, cx + innerR, cy + innerR), -90f, -120f, false)
                    close()
                }
                val chromeColors = intArrayOf(
                    Color.parseColor("#EA4335"), // Red (top)
                    Color.parseColor("#FBBC05"), // Yellow (right)
                    Color.parseColor("#34A853")  // Green (left)
                )
                for (i in 0 until 3) {
                    canvas.save()
                    canvas.rotate(i * 120f, cx, cy)
                    canvas.drawPath(blade, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = chromeColors[i] })
                    canvas.drawPath(blade, darkSeam)
                    canvas.restore()
                }
                canvas.drawCircle(cx, cy, outerR, cyanRim)
                canvas.drawCircle(cx, cy, innerR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
                canvas.drawCircle(cx, cy, innerR * 0.76f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        cx - innerR * 0.2f, cy - innerR * 0.2f, innerR * 0.9f,
                        Color.parseColor("#38BDF8"),
                        Color.parseColor("#1A73E8"),
                        Shader.TileMode.CLAMP
                    )
                })
            }

            "colornote" -> {
                val note = Path().apply {
                    moveTo(cx - r * 0.86f, cy - r * 0.86f)
                    lineTo(cx + r * 0.86f, cy - r * 0.86f)
                    lineTo(cx + r * 0.86f, cy + r * 0.40f)
                    lineTo(cx + r * 0.40f, cy + r * 0.86f)
                    lineTo(cx - r * 0.86f, cy + r * 0.86f)
                    close()
                }
                val yellowPad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r, cx + r, cy + r,
                        Color.parseColor("#FDE047"),
                        Color.parseColor("#EAB308"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(note, yellowPad, cyanRim)

                canvas.save()
                canvas.clipPath(note)
                val headerBar = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r * 0.86f, cx + r, cy - r * 0.44f,
                        Color.parseColor("#EA580C"),
                        Color.parseColor("#C2410C"),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(cx - r * 0.90f, cy - r * 0.90f, cx + r * 0.90f, cy - r * 0.44f, headerBar)
                canvas.restore()

                val ruledPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(175, 113, 63, 18)
                }
                canvas.drawRoundRect(RectF(cx - r * 0.56f, cy - r * 0.22f, cx + r * 0.56f, cy - r * 0.08f), 3f, 3f, ruledPaint)
                canvas.drawRoundRect(RectF(cx - r * 0.56f, cy + r * 0.08f, cx + r * 0.56f, cy + r * 0.22f), 3f, 3f, ruledPaint)
                canvas.drawRoundRect(RectF(cx - r * 0.56f, cy + r * 0.38f, cx + r * 0.14f, cy + r * 0.52f), 3f, 3f, ruledPaint)

                val curl = Path().apply {
                    moveTo(cx + r * 0.40f, cy + r * 0.86f)
                    lineTo(cx + r * 0.40f, cy + r * 0.40f)
                    lineTo(cx + r * 0.86f, cy + r * 0.40f)
                    close()
                }
                canvas.drawPath(curl, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#B45309") })
                canvas.drawPath(curl, darkSeam)
            }

            "settings" -> {
                val gear = Path()
                for (i in 0 until 8) {
                    val a0 = Math.toRadians((i * 45 - 12).toDouble())
                    val a1 = Math.toRadians((i * 45 + 12).toDouble())
                    val a2 = Math.toRadians((i * 45 + 21).toDouble())
                    val a3 = Math.toRadians((i * 45 + 24).toDouble())
                    val ro = r * 0.95f
                    val ri = r * 0.69f
                    val x0 = cx + ro * cos(a0).toFloat()
                    val y0 = cy + ro * sin(a0).toFloat()
                    if (i == 0) gear.moveTo(x0, y0) else gear.lineTo(x0, y0)
                    gear.lineTo(cx + ro * cos(a1).toFloat(), cy + ro * sin(a1).toFloat())
                    gear.lineTo(cx + ri * cos(a2).toFloat(), cy + ri * sin(a2).toFloat())
                    gear.lineTo(cx + ri * cos(a3).toFloat(), cy + ri * sin(a3).toFloat())
                }
                gear.close()
                val steelGearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r, cx + r, cy + r,
                        intArrayOf(
                            Color.parseColor("#E2E8F0"),
                            Color.parseColor("#94A3B8"),
                            Color.parseColor("#475569")
                        ),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(gear, steelGearPaint, cyanRim)
                canvas.drawCircle(cx, cy, r * 0.46f, graphiteFill)
                canvas.drawCircle(cx, cy, r * 0.46f, copperRim)
                canvas.drawCircle(cx, cy, r * 0.25f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        cx, cy, r * 0.28f,
                        Color.parseColor("#67E8F9"),
                        Color.parseColor("#0284C7"),
                        Shader.TileMode.CLAMP
                    )
                })
            }

            "videoconverter" -> {
                val disc = Path().apply { addCircle(cx, cy, r * 0.90f, Path.Direction.CW) }
                drawWithShadow(disc, graphiteFill, cyanRim)

                val arcCyan = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 9.0f
                    strokeCap = Paint.Cap.ROUND
                    shader = LinearGradient(
                        cx - r, cy, cx + r, cy,
                        Color.parseColor("#67E8F9"),
                        Color.parseColor("#0EA5E9"),
                        Shader.TileMode.CLAMP
                    )
                }
                val arcCopper = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 9.0f
                    strokeCap = Paint.Cap.ROUND
                    shader = LinearGradient(
                        cx - r, cy, cx + r, cy,
                        Color.parseColor("#FDBA74"),
                        Color.parseColor("#F97316"),
                        Shader.TileMode.CLAMP
                    )
                }
                val arcRect = RectF(cx - r * 0.74f, cy - r * 0.74f, cx + r * 0.74f, cy + r * 0.74f)
                canvas.drawArc(arcRect, -28f, 132f, false, arcCyan)
                canvas.drawArc(arcRect, 152f, 132f, false, arcCopper)

                val headBot = Path().apply {
                    moveTo(cx - r * 0.34f, cy + r * 0.70f)
                    lineTo(cx - r * 0.02f, cy + r * 0.56f)
                    lineTo(cx - r * 0.14f, cy + r * 0.88f)
                    close()
                }
                val headTop = Path().apply {
                    moveTo(cx + r * 0.34f, cy - r * 0.70f)
                    lineTo(cx + r * 0.02f, cy - r * 0.56f)
                    lineTo(cx + r * 0.14f, cy - r * 0.88f)
                    close()
                }
                canvas.drawPath(headBot, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#22D3EE") })
                canvas.drawPath(headTop, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FB923C") })

                val play = Path().apply {
                    moveTo(cx - r * 0.22f, cy - r * 0.34f)
                    lineTo(cx + r * 0.38f, cy)
                    lineTo(cx - r * 0.22f, cy + r * 0.34f)
                    close()
                }
                drawWithShadow(play, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }, null)
            }

            "camera" -> {
                val body = Path().apply {
                    moveTo(cx - r * 0.90f, cy - r * 0.38f)
                    lineTo(cx - r * 0.42f, cy - r * 0.38f)
                    lineTo(cx - r * 0.24f, cy - r * 0.68f)
                    lineTo(cx + r * 0.24f, cy - r * 0.68f)
                    lineTo(cx + r * 0.42f, cy - r * 0.38f)
                    lineTo(cx + r * 0.90f, cy - r * 0.38f)
                    lineTo(cx + r * 0.90f, cy + r * 0.68f)
                    lineTo(cx - r * 0.90f, cy + r * 0.68f)
                    close()
                }
                val camChassis = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r, cx + r, cy + r,
                        Color.parseColor("#475569"),
                        Color.parseColor("#1E293B"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(body, camChassis, cyanRim)

                val lensRing = Path().apply { addCircle(cx, cy + r * 0.14f, r * 0.44f, Path.Direction.CW) }
                drawWithShadow(lensRing, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#CBD5E1") }, darkSeam)
                canvas.drawCircle(cx, cy + r * 0.14f, r * 0.34f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        cx - r * 0.08f, cy + r * 0.06f, r * 0.36f,
                        intArrayOf(
                            Color.parseColor("#38BDF8"),
                            Color.parseColor("#1D4ED8"),
                            Color.parseColor("#0F172A")
                        ),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP
                    )
                })
                canvas.drawCircle(cx - r * 0.10f, cy + r * 0.04f, r * 0.09f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(215, 224, 247, 255)
                })
                // Warm copper shutter / flash indicator
                canvas.drawCircle(cx + r * 0.62f, cy - r * 0.14f, r * 0.09f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#FB923C")
                })
            }

            "myfiles" -> {
                val backTab = Path().apply {
                    moveTo(cx - r * 0.90f, cy - r * 0.66f)
                    lineTo(cx - r * 0.22f, cy - r * 0.66f)
                    lineTo(cx, cy - r * 0.40f)
                    lineTo(cx + r * 0.90f, cy - r * 0.40f)
                    lineTo(cx + r * 0.90f, cy + r * 0.68f)
                    lineTo(cx - r * 0.90f, cy + r * 0.68f)
                    close()
                }
                val amberDark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r, cx + r, cy,
                        Color.parseColor("#EA580C"),
                        Color.parseColor("#C2410C"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(backTab, amberDark, darkSeam)

                // Crisp white peeking document strip
                canvas.drawRoundRect(
                    RectF(cx - r * 0.72f, cy - r * 0.30f, cx + r * 0.72f, cy - r * 0.04f),
                    4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F8FAFC") }
                )

                val flap = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.94f, cy - r * 0.14f, cx + r * 0.94f, cy + r * 0.74f),
                        r * 0.20f, r * 0.20f, Path.Direction.CW
                    )
                }
                val amberBright = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r * 0.14f, cx + r, cy + r * 0.74f,
                        Color.parseColor("#FBBF24"),
                        Color.parseColor("#F97316"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(flap, amberBright, cyanRim)
                // Clean Samsung/Files horizontal pocket line
                canvas.drawRoundRect(
                    RectF(cx - r * 0.42f, cy + r * 0.22f, cx + r * 0.42f, cy + r * 0.36f),
                    5f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFF7ED") }
                )
            }

            "filemanager" -> {
                val backTab = Path().apply {
                    moveTo(cx - r * 0.90f, cy - r * 0.66f)
                    lineTo(cx - r * 0.22f, cy - r * 0.66f)
                    lineTo(cx, cy - r * 0.40f)
                    lineTo(cx + r * 0.90f, cy - r * 0.40f)
                    lineTo(cx + r * 0.90f, cy + r * 0.68f)
                    lineTo(cx - r * 0.90f, cy + r * 0.68f)
                    close()
                }
                drawWithShadow(backTab, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0369A1") }, darkSeam)

                canvas.drawRoundRect(
                    RectF(cx - r * 0.68f, cy - r * 0.30f, cx + r * 0.68f, cy - r * 0.04f),
                    4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E0F2FE") }
                )

                val flap = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.94f, cy - r * 0.14f, cx + r * 0.94f, cy + r * 0.74f),
                        r * 0.20f, r * 0.20f, Path.Direction.CW
                    )
                }
                val cyanFolder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r * 0.14f, cx + r, cy + r * 0.74f,
                        Color.parseColor("#38BDF8"),
                        Color.parseColor("#0284C7"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(flap, cyanFolder, cyanRim)

                // Distinct File Manager explorer magnifying glass + warm copper clasp bar
                canvas.drawRoundRect(
                    RectF(cx - r * 0.68f, cy + r * 0.16f, cx - r * 0.10f, cy + r * 0.32f),
                    4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FB923C") }
                )
                val lens = Path().apply { addCircle(cx + r * 0.34f, cy + r * 0.24f, r * 0.27f, Path.Direction.CW) }
                canvas.drawPath(lens, graphiteFill)
                canvas.drawPath(lens, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 3.2f
                    color = Color.WHITE
                })
                canvas.drawLine(
                    cx + r * 0.53f, cy + r * 0.43f, cx + r * 0.74f, cy + r * 0.64f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 5.2f
                        strokeCap = Paint.Cap.ROUND
                        color = Color.WHITE
                    }
                )
            }

            "kodi" -> {
                val backDiamond = Path().apply {
                    moveTo(cx, cy - r * 0.96f)
                    lineTo(cx + r * 0.96f, cy)
                    lineTo(cx, cy + r * 0.96f)
                    lineTo(cx - r * 0.96f, cy)
                    close()
                }
                drawWithShadow(backDiamond, graphiteFill, cyanRim)

                val gap = r * 0.08f
                val kodiCyan = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r, cx + r, cy + r,
                        Color.parseColor("#38BDF8"),
                        Color.parseColor("#0284C7"),
                        Shader.TileMode.CLAMP
                    )
                }
                val kodiLight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#67E8F9")
                }
                val leftFacet = Path().apply {
                    moveTo(cx - r * 0.88f, cy)
                    lineTo(cx - gap, cy - r * 0.44f)
                    lineTo(cx - gap, cy + r * 0.44f)
                    close()
                }
                val topFacet = Path().apply {
                    moveTo(cx, cy - r * 0.88f)
                    lineTo(cx + r * 0.44f, cy - gap)
                    lineTo(cx - r * 0.44f, cy - gap)
                    close()
                }
                val rightFacet = Path().apply {
                    moveTo(cx + r * 0.88f, cy)
                    lineTo(cx + gap, cy - r * 0.44f)
                    lineTo(cx + gap, cy + r * 0.44f)
                    close()
                }
                val botFacet = Path().apply {
                    moveTo(cx, cy + r * 0.88f)
                    lineTo(cx + r * 0.44f, cy + gap)
                    lineTo(cx - r * 0.44f, cy + gap)
                    close()
                }
                canvas.drawPath(leftFacet, kodiLight)
                canvas.drawPath(topFacet, kodiCyan)
                canvas.drawPath(rightFacet, kodiLight)
                canvas.drawPath(botFacet, kodiCyan)
            }

            "maps" -> {
                val pcy = cy - r * 0.16f
                val pr = r * 0.68f
                val pin = Path().apply {
                    addArc(RectF(cx - pr, pcy - pr, cx + pr, pcy + pr), 148f, 244f)
                    lineTo(cx, cy + r * 0.86f)
                    close()
                }
                drawWithShadow(pin, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#34A853") }, null)

                // Clip Google Maps' 4 iconic pin color zones inside the teardrop silhouette
                canvas.save()
                canvas.clipPath(pin)
                // Top-left Red
                canvas.drawRect(cx - pr - 6f, pcy - pr - 6f, cx, pcy + pr * 0.12f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#EA4335")
                })
                // Top-right Blue
                canvas.drawRect(cx, pcy - pr - 6f, cx + pr + 6f, pcy + pr * 0.12f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#4285F4")
                })
                // Mid-left Yellow band
                canvas.drawRect(cx - pr - 6f, pcy - pr * 0.02f, cx + pr * 0.12f, pcy + pr * 0.56f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#FBBC05")
                })
                // Lower tip Green
                canvas.drawRect(cx - pr - 6f, pcy + pr * 0.34f, cx + pr + 6f, cy + r * 0.94f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#34A853")
                })
                // Diagonal Google Blue sash accent across upper right
                val sash = Path().apply {
                    moveTo(cx - pr * 0.18f, pcy - pr)
                    lineTo(cx + pr, pcy - pr)
                    lineTo(cx + pr, pcy + pr * 0.38f)
                    lineTo(cx - pr * 0.46f, pcy + pr * 0.38f)
                    close()
                }
                canvas.drawPath(sash, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4285F4") })
                // Re-apply Red top-left cap for crisp diagonal seam
                val redCap = Path().apply {
                    moveTo(cx - pr, pcy - pr)
                    lineTo(cx + pr * 0.25f, pcy - pr)
                    lineTo(cx - pr * 0.45f, pcy + pr * 0.12f)
                    lineTo(cx - pr, pcy + pr * 0.12f)
                    close()
                }
                canvas.drawPath(redCap, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EA4335") })
                canvas.restore()

                canvas.drawPath(pin, cyanRim)
                canvas.drawCircle(cx, pcy, pr * 0.44f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
                canvas.drawCircle(cx, pcy, pr * 0.44f, darkSeam)
            }

            "mercadolivre", "mercadopago" -> {
                val isPago = kind == "mercadopago"
                val oval = Path().apply {
                    addOval(RectF(cx - r * 1.00f, cy - r * 0.66f, cx + r * 1.00f, cy + r * 0.66f), Path.Direction.CW)
                }
                val ovalFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = if (isPago) {
                        LinearGradient(
                            cx - r, cy - r * 0.66f, cx + r, cy + r * 0.66f,
                            Color.parseColor("#22D3EE"),
                            Color.parseColor("#009EE3"),
                            Shader.TileMode.CLAMP
                        )
                    } else {
                        LinearGradient(
                            cx - r, cy - r * 0.66f, cx + r, cy + r * 0.66f,
                            Color.parseColor("#FFE600"),
                            Color.parseColor("#F59E0B"),
                            Shader.TileMode.CLAMP
                        )
                    }
                }
                drawWithShadow(oval, ovalFill, if (isPago) cyanRim else copperRim)

                val handStrokeColor = if (isPago) Color.WHITE else Color.parseColor("#1E3A8A")
                val handFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = handStrokeColor }
                val leftArm = Path().apply {
                    moveTo(cx - r * 0.72f, cy - r * 0.08f)
                    lineTo(cx - r * 0.24f, cy - r * 0.28f)
                    lineTo(cx + r * 0.14f, cy + r * 0.04f)
                    lineTo(cx - r * 0.10f, cy + r * 0.28f)
                    lineTo(cx - r * 0.66f, cy + r * 0.14f)
                    close()
                }
                val rightArm = Path().apply {
                    moveTo(cx + r * 0.72f, cy - r * 0.08f)
                    lineTo(cx + r * 0.24f, cy - r * 0.28f)
                    lineTo(cx - r * 0.14f, cy + r * 0.04f)
                    lineTo(cx + r * 0.10f, cy + r * 0.28f)
                    lineTo(cx + r * 0.66f, cy + r * 0.14f)
                    close()
                }
                canvas.drawPath(leftArm, handFillPaint)
                canvas.drawPath(rightArm, handFillPaint)

                // Interlocking finger clasp lines so the handshake reads immediately
                val claspLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.6f
                    strokeCap = Paint.Cap.ROUND
                    color = if (isPago) Color.parseColor("#0284C7") else Color.parseColor("#FFE600")
                }
                canvas.drawLine(cx - r * 0.14f, cy - r * 0.10f, cx + r * 0.14f, cy + r * 0.14f, claspLine)
                canvas.drawLine(cx - r * 0.22f, cy + r * 0.04f, cx + r * 0.06f, cy + r * 0.24f, claspLine)
            }

            "inss" -> {
                val badge = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.96f, cy - r * 0.68f, cx + r * 0.96f, cy + r * 0.68f),
                        r * 0.24f, r * 0.24f, Path.Direction.CW
                    )
                }
                val govBlue = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r * 0.68f, cx + r, cy + r * 0.68f,
                        Color.parseColor("#2563EB"),
                        Color.parseColor("#1E3A8A"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(badge, govBlue, cyanRim)

                canvas.save()
                canvas.clipPath(badge)
                // Signature Brazilian green + golden-yellow stripes
                canvas.drawRect(
                    cx - r, cy + r * 0.36f, cx + r, cy + r * 0.52f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FACC15") }
                )
                canvas.drawRect(
                    cx - r, cy + r * 0.52f, cx + r, cy + r * 0.72f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#16A34A") }
                )
                canvas.restore()

                val strokeW = r * 0.145f
                val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = strokeW
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    color = Color.WHITE
                }
                val yTop = cy - r * 0.32f
                val yMid = cy - r * 0.04f
                val yBot = cy + r * 0.22f
                val letters = Path().apply {
                    // I
                    moveTo(cx - r * 0.68f, yTop); lineTo(cx - r * 0.68f, yBot)
                    // N
                    moveTo(cx - r * 0.44f, yBot); lineTo(cx - r * 0.44f, yTop)
                    lineTo(cx - r * 0.14f, yBot); lineTo(cx - r * 0.14f, yTop)
                    // S 1
                    moveTo(cx + r * 0.30f, yTop); lineTo(cx + r * 0.06f, yTop)
                    lineTo(cx + r * 0.06f, yMid); lineTo(cx + r * 0.30f, yMid)
                    lineTo(cx + r * 0.30f, yBot); lineTo(cx + r * 0.06f, yBot)
                    // S 2
                    moveTo(cx + r * 0.72f, yTop); lineTo(cx + r * 0.48f, yTop)
                    lineTo(cx + r * 0.48f, yMid); lineTo(cx + r * 0.72f, yMid)
                    lineTo(cx + r * 0.72f, yBot); lineTo(cx + r * 0.48f, yBot)
                }
                canvas.drawPath(letters, letterPaint)
            }

            "playstore" -> {
                val tri = Path().apply {
                    moveTo(cx - r * 0.70f, cy - r * 0.86f)
                    lineTo(cx + r * 0.86f, cy)
                    lineTo(cx - r * 0.70f, cy + r * 0.86f)
                    close()
                }
                drawWithShadow(tri, graphiteFill, null)

                val lx = cx - r * 0.70f
                val tx = cx + r * 0.86f
                val topY = cy - r * 0.86f
                val botY = cy + r * 0.86f
                val midX = cx + r * 0.16f
                val midTopY = cy - r * 0.39f
                val midBotY = cy + r * 0.39f

                // Left Blue wedge
                val blueFacet = Path().apply {
                    moveTo(lx, topY)
                    lineTo(cx + r * 0.06f, cy)
                    lineTo(lx, botY)
                    close()
                }
                // Top Green facet
                val greenFacet = Path().apply {
                    moveTo(lx, topY)
                    lineTo(midX, midTopY)
                    lineTo(cx + r * 0.06f, cy)
                    close()
                }
                // Right Yellow tip
                val yellowFacet = Path().apply {
                    moveTo(midX, midTopY)
                    lineTo(tx, cy)
                    lineTo(midX, midBotY)
                    lineTo(cx + r * 0.06f, cy)
                    close()
                }
                // Bottom Red facet
                val redFacet = Path().apply {
                    moveTo(lx, botY)
                    lineTo(cx + r * 0.06f, cy)
                    lineTo(midX, midBotY)
                    close()
                }
                canvas.drawPath(blueFacet, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#00A0FF") })
                canvas.drawPath(greenFacet, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#00E676") })
                canvas.drawPath(yellowFacet, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFC400") })
                canvas.drawPath(redFacet, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF3D00") })
                canvas.drawPath(tri, cyanRim)
            }

            "rar" -> {
                val b1 = Path().apply { addRoundRect(RectF(cx - r * 0.86f, cy - r * 0.80f, cx + r * 0.86f, cy - r * 0.32f), 8f, 8f, Path.Direction.CW) }
                val b2 = Path().apply { addRoundRect(RectF(cx - r * 0.86f, cy - r * 0.24f, cx + r * 0.86f, cy + r * 0.24f), 8f, 8f, Path.Direction.CW) }
                val b3 = Path().apply { addRoundRect(RectF(cx - r * 0.86f, cy + r * 0.32f, cx + r * 0.86f, cy + r * 0.80f), 8f, 8f, Path.Direction.CW) }

                drawWithShadow(b1, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DC2626") }, darkSeam)
                drawWithShadow(b2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2563EB") }, darkSeam)
                drawWithShadow(b3, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#16A34A") }, darkSeam)

                val strap = Path().apply {
                    addRoundRect(RectF(cx - r * 0.22f, cy - r * 0.86f, cx + r * 0.22f, cy + r * 0.86f), 5f, 5f, Path.Direction.CW)
                }
                val buckleMetal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r * 0.22f, cy - r, cx + r * 0.22f, cy + r,
                        Color.parseColor("#E2E8F0"),
                        Color.parseColor("#94A3B8"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(strap, buckleMetal, darkSeam)
                canvas.drawRoundRect(
                    RectF(cx - r * 0.14f, cy - r * 0.14f, cx + r * 0.14f, cy + r * 0.14f),
                    4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FB923C") }
                )
            }

            "clock" -> {
                val dial = Path().apply { addCircle(cx, cy, r * 0.92f, Path.Direction.CW) }
                val clockBlue = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        cx, cy - r * 0.2f, r,
                        Color.parseColor("#3B82F6"),
                        Color.parseColor("#1E3A8A"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(dial, clockBlue, cyanRim)

                val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.8f
                    strokeCap = Paint.Cap.ROUND
                    color = Color.argb(210, 224, 242, 254)
                }
                canvas.drawLine(cx, cy - r * 0.78f, cx, cy - r * 0.62f, tickPaint)
                canvas.drawLine(cx, cy + r * 0.62f, cx, cy + r * 0.78f, tickPaint)
                canvas.drawLine(cx - r * 0.78f, cy, cx - r * 0.62f, cy, tickPaint)
                canvas.drawLine(cx + r * 0.62f, cy, cx + r * 0.78f, cy, tickPaint)

                // Classic 10:10 clock hands
                val hands = Path().apply {
                    moveTo(cx - r * 0.38f, cy - r * 0.24f)
                    lineTo(cx, cy)
                    lineTo(cx + r * 0.44f, cy - r * 0.40f)
                }
                val handPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 5.6f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    color = Color.WHITE
                }
                canvas.drawPath(hands, handPaint)
                canvas.drawCircle(cx, cy, r * 0.11f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#FB923C")
                })
            }

            "radio" -> {
                // Telescopic diagonal antenna
                canvas.drawLine(
                    cx - r * 0.66f, cy - r * 0.36f, cx + r * 0.48f, cy - r * 0.86f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 4.5f
                        strokeCap = Paint.Cap.ROUND
                        color = Color.parseColor("#CBD5E1")
                    }
                )
                canvas.drawCircle(cx + r * 0.48f, cy - r * 0.86f, r * 0.08f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#22D3EE")
                })

                val radioBody = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.90f, cy - r * 0.38f, cx + r * 0.90f, cy + r * 0.72f),
                        r * 0.18f, r * 0.18f, Path.Direction.CW
                    )
                }
                val radioShell = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r * 0.38f, cx + r, cy + r * 0.72f,
                        Color.parseColor("#334155"),
                        Color.parseColor("#0F172A"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(radioBody, radioShell, copperRim)

                // Illuminated cyan frequency dial window (left) + copper tuner needle
                val dialRect = RectF(cx - r * 0.72f, cy - r * 0.18f, cx + r * 0.08f, cy + r * 0.22f)
                canvas.drawRoundRect(dialRect, 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#082F49")
                })
                canvas.drawRoundRect(dialRect, 6f, 6f, cyanRim)
                canvas.drawLine(
                    cx - r * 0.34f, cy - r * 0.14f, cx - r * 0.34f, cy + r * 0.18f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        strokeWidth = 3.0f
                        color = Color.parseColor("#FB923C")
                    }
                )
                // Speaker grille (right) + tuning knob (bottom left)
                canvas.drawCircle(cx + r * 0.46f, cy + r * 0.16f, r * 0.30f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#0F172A")
                })
                canvas.drawCircle(cx + r * 0.46f, cy + r * 0.16f, r * 0.30f, copperRim)
                canvas.drawCircle(cx + r * 0.46f, cy + r * 0.16f, r * 0.11f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#22D3EE")
                })
                canvas.drawCircle(cx - r * 0.48f, cy + r * 0.46f, r * 0.14f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#FB923C")
                })
            }

            "snaptube" -> {
                val badge = Path().apply { addCircle(cx, cy, r * 0.92f, Path.Direction.CW) }
                val snapGrad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r, cx + r, cy + r,
                        Color.parseColor("#FF2E4C"),
                        Color.parseColor("#F97316"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(badge, snapGrad, copperRim)

                // Bold white Snaptube downward arrow + play-wedge point + download tray
                val arrow = Path().apply {
                    moveTo(cx - r * 0.18f, cy - r * 0.50f)
                    lineTo(cx + r * 0.18f, cy - r * 0.50f)
                    lineTo(cx + r * 0.18f, cy + r * 0.04f)
                    lineTo(cx + r * 0.46f, cy + r * 0.04f)
                    lineTo(cx, cy + r * 0.48f)
                    lineTo(cx - r * 0.46f, cy + r * 0.04f)
                    lineTo(cx - r * 0.18f, cy + r * 0.04f)
                    close()
                }
                canvas.drawPath(arrow, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
                canvas.drawRoundRect(
                    RectF(cx - r * 0.42f, cy + r * 0.54f, cx + r * 0.42f, cy + r * 0.66f),
                    4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                )
            }

            "xplayer" -> {
                val frame = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 0.88f, cy - r * 0.88f, cx + r * 0.88f, cy + r * 0.88f),
                        r * 0.28f, r * 0.28f, Path.Direction.CW
                    )
                }
                val deepIndigo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r, cx + r, cy + r,
                        Color.parseColor("#1E1B4B"),
                        Color.parseColor("#0F172A"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(frame, deepIndigo, cyanRim)

                // Signature XPlayer cyan-to-violet X diagonal + warm coral-orange play arrow
                val leftStroke = Path().apply {
                    moveTo(cx - r * 0.52f, cy - r * 0.50f)
                    lineTo(cx - r * 0.26f, cy - r * 0.50f)
                    lineTo(cx + r * 0.52f, cy + r * 0.50f)
                    lineTo(cx + r * 0.26f, cy + r * 0.50f)
                    close()
                }
                val rightStroke = Path().apply {
                    moveTo(cx + r * 0.26f, cy - r * 0.50f)
                    lineTo(cx + r * 0.52f, cy - r * 0.50f)
                    lineTo(cx - r * 0.26f, cy + r * 0.50f)
                    lineTo(cx - r * 0.52f, cy + r * 0.50f)
                    close()
                }
                canvas.drawPath(leftStroke, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r * 0.5f, cy - r * 0.5f, cx + r * 0.5f, cy + r * 0.5f,
                        Color.parseColor("#22D3EE"),
                        Color.parseColor("#8B5CF6"),
                        Shader.TileMode.CLAMP
                    )
                })
                canvas.drawPath(rightStroke, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx + r * 0.5f, cy - r * 0.5f, cx - r * 0.5f, cy + r * 0.5f,
                        Color.parseColor("#FB923C"),
                        Color.parseColor("#F43F5E"),
                        Shader.TileMode.CLAMP
                    )
                })
                // Centered crisp white Play triangle badge inside the X intersection
                val playTri = Path().apply {
                    moveTo(cx - r * 0.16f, cy - r * 0.24f)
                    lineTo(cx + r * 0.28f, cy)
                    lineTo(cx - r * 0.16f, cy + r * 0.24f)
                    close()
                }
                drawWithShadow(playTri, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }, darkSeam)
            }

            "youtube" -> {
                val screen = Path().apply {
                    addRoundRect(
                        RectF(cx - r * 1.00f, cy - r * 0.70f, cx + r * 1.00f, cy + r * 0.70f),
                        r * 0.28f, r * 0.28f, Path.Direction.CW
                    )
                }
                val ytRed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r * 0.70f, cx + r, cy + r * 0.70f,
                        Color.parseColor("#FF1E1E"),
                        Color.parseColor("#DC2626"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(screen, ytRed, copperRim)

                val play = Path().apply {
                    moveTo(cx - r * 0.22f, cy - r * 0.34f)
                    lineTo(cx + r * 0.42f, cy)
                    lineTo(cx - r * 0.22f, cy + r * 0.34f)
                    close()
                }
                canvas.drawPath(play, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            }

            "ytcreate" -> {
                // Iconic multi-lobe hexagon / star studio badge of YouTube Create
                val backHex = Path().apply {
                    for (i in 0 until 6) {
                        val ang = Math.toRadians((i * 60 - 90).toDouble())
                        val hx = cx + r * 0.96f * cos(ang).toFloat()
                        val hy = cy + r * 0.96f * sin(ang).toFloat()
                        if (i == 0) moveTo(hx, hy) else lineTo(hx, hy)
                    }
                    close()
                }
                val frontHex = Path().apply {
                    for (i in 0 until 6) {
                        val ang = Math.toRadians((i * 60 - 60).toDouble())
                        val hx = cx + r * 0.88f * cos(ang).toFloat()
                        val hy = cy + r * 0.88f * sin(ang).toFloat()
                        if (i == 0) moveTo(hx, hy) else lineTo(hx, hy)
                    }
                    close()
                }
                val ytBack = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#991B1B") }
                val ytCreateRed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - r, cy - r, cx + r, cy + r,
                        Color.parseColor("#FF2A4B"),
                        Color.parseColor("#DC2626"),
                        Shader.TileMode.CLAMP
                    )
                }
                drawWithShadow(backHex, ytBack, cyanRim)
                drawWithShadow(frontHex, ytCreateRed, copperRim)

                val play = Path().apply {
                    moveTo(cx - r * 0.20f, cy - r * 0.32f)
                    lineTo(cx + r * 0.38f, cy)
                    lineTo(cx - r * 0.20f, cy + r * 0.32f)
                    close()
                }
                canvas.drawPath(play, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            }
        }
        return true
    }

    private fun hasColorfulForeground(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        var opaque = 0
        var colorful = 0
        for (px in pixels) {
            if ((px ushr 24) < 64) continue
            opaque++
            val r = Color.red(px)
            val g = Color.green(px)
            val b = Color.blue(px)
            val chroma = max(r, max(g, b)) - min(r, min(g, b))
            if (chroma >= 28) {
                colorful++
            }
        }
        if (opaque == 0) return false
        return colorful.toFloat() / opaque.toFloat() >= 0.18f
    }

    private fun drawIrisLumenIsolatedColorArtwork(
        canvas: Canvas,
        symbolBmp: Bitmap,
        canvasSize: Int
    ) {
        val drawSize = (canvasSize * 0.58f).toInt()
        val offset = (canvasSize - drawSize) / 2f
        val destRect = RectF(offset, offset, offset + drawSize, offset + drawSize)

        val alphaMask = symbolBmp.extractAlpha()
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(190, 2, 6, 16)
            maskFilter = BlurMaskFilter(4.5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 1.5f, destRect.top + 3.0f, destRect.right + 1.5f, destRect.bottom + 3.0f),
            shadowPaint
        )
        alphaMask.recycle()

        val colorPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(symbolBmp, null, destRect, colorPaint)
    }

    private fun drawIrisLumenHolographicSymbol(
        canvas: Canvas,
        symbolBmp: Bitmap,
        canvasSize: Int
    ) {
        val drawSize = (canvasSize * 0.55f).toInt()
        val offset = (canvasSize - drawSize) / 2f
        val destRect = RectF(offset, offset, offset + drawSize, offset + drawSize)

        val alphaMask = symbolBmp.extractAlpha()

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(190, 4, 8, 20)
            maskFilter = BlurMaskFilter(4.5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(
            alphaMask,
            null,
            RectF(destRect.left + 2f, destRect.top + 3f, destRect.right + 2f, destRect.bottom + 3f),
            shadowPaint
        )

        val cyanHalo = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.argb(135, 34, 211, 238)
            maskFilter = BlurMaskFilter(4.5f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawBitmap(alphaMask, null, destRect, cyanHalo)

        val sculpted = Bitmap.createBitmap(drawSize, drawSize, Bitmap.Config.ARGB_8888)
        val sCanvas = Canvas(sculpted)
        val lumaMatrix = ColorMatrix(
            floatArrayOf(
                0.24f, 0.44f, 0.18f, 0f, 130f,
                0.24f, 0.48f, 0.18f, 0f, 138f,
                0.26f, 0.48f, 0.20f, 0f, 145f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(lumaMatrix)
        }
        sCanvas.drawBitmap(symbolBmp, null, RectF(0f, 0f, drawSize.toFloat(), drawSize.toFloat()), basePaint)

        val holoTint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            shader = LinearGradient(
                0f,
                0f,
                drawSize.toFloat(),
                drawSize.toFloat(),
                intArrayOf(
                    Color.argb(215, 236, 254, 255),
                    Color.argb(200, 34, 211, 238),
                    Color.argb(185, 139, 92, 246)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        sCanvas.drawRect(0f, 0f, drawSize.toFloat(), drawSize.toFloat(), holoTint)
        canvas.drawBitmap(sculpted, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        sculpted.recycle()
        alphaMask.recycle()
    }

    private fun drawIrisLumenGlassArtwork(
        canvas: Canvas,
        artworkBmp: Bitmap,
        canvasSize: Int
    ) {
        val inset = canvasSize * 0.185f
        val innerRect = RectF(inset, inset, canvasSize - inset, canvasSize - inset)
        val innerRadius = canvasSize * 0.15f
        val clipPath = Path().apply {
            addRoundRect(innerRect, innerRadius, innerRadius, Path.Direction.CW)
        }

        canvas.save()
        canvas.clipPath(clipPath)
        val refinedSat = ColorMatrix().apply { setSaturation(0.96f) }
        val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(refinedSat)
        }
        canvas.drawBitmap(artworkBmp, null, innerRect, artPaint)
        canvas.restore()

        val innerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            shader = LinearGradient(
                innerRect.left,
                innerRect.top,
                innerRect.right,
                innerRect.bottom,
                Color.argb(165, 34, 211, 238),
                Color.argb(150, 251, 146, 60),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(innerRect, innerRadius, innerRadius, innerBorderPaint)
    }

    private fun applyHudCyanTint(source: Drawable): Drawable {
        val bmp = drawableToBitmap(source, 96)
        val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val satMatrix = ColorMatrix().apply { setSaturation(0.35f) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(satMatrix)
        }
        canvas.drawBitmap(bmp, 0f, 0f, paint)

        val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = PorterDuffColorFilter(0x3322D3EE, PorterDuff.Mode.SRC_ATOP)
        }
        canvas.drawBitmap(out.copy(Bitmap.Config.ARGB_8888, false), 0f, 0f, tintPaint)
        return BitmapDrawable(context.resources, out)
    }

    private fun applyMonochromeSilver(source: Drawable): Drawable {
        val bmp = drawableToBitmap(source, 96)
        val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val matrix = ColorMatrix().apply { setSaturation(0f) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(bmp, 0f, 0f, paint)
        return BitmapDrawable(context.resources, out)
    }

    private fun loadFromExternalPack(
        packPackage: String,
        appPackage: String,
        activityName: String
    ): Drawable? {
        ensurePackLoaded(packPackage)
        val res = cachedResources ?: return null
        val key = "ComponentInfo{$appPackage/$activityName}"
        val drawableName = componentToDrawable[key] ?: return null
        val resId = res.getIdentifier(drawableName, "drawable", packPackage)
        if (resId == 0) return null
        return try {
            res.getDrawable(resId, null)
        } catch (_: Exception) {
            null
        }
    }

    private fun ensurePackLoaded(packPackage: String) {
        if (cachedPackPackage == packPackage && cachedResources != null) return
        cachedPackPackage = packPackage
        componentToDrawable.clear()
        try {
            val res = packageManager.getResourcesForApplication(packPackage)
            cachedResources = res
            val xmlId = res.getIdentifier("appfilter", "xml", packPackage)
            if (xmlId != 0) {
                val parser = res.getXml(xmlId)
                while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                    if (parser.eventType == XmlPullParser.START_TAG && parser.name == "item") {
                        val comp = parser.getAttributeValue(null, "component")
                        val draw = parser.getAttributeValue(null, "drawable")
                        if (!comp.isNullOrBlank() && !draw.isNullOrBlank()) {
                            componentToDrawable[comp] = draw
                        }
                    }
                    parser.next()
                }
            }
        } catch (_: Exception) {
            cachedResources = null
        }
    }

    private fun drawableToBitmap(drawable: Drawable, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        return bitmap
    }

    companion object {
        private val DEFAULT_KEY_LABEL_RES = mapOf(
            "phone" to R.string.icon_pack_key_phone,
            "telefone" to R.string.icon_pack_key_phone,
            "messages" to R.string.icon_pack_key_messages,
            "mensagens" to R.string.icon_pack_key_messages,
            "camera" to R.string.icon_pack_key_camera,
            "browser" to R.string.icon_pack_key_browser,
            "navegador" to R.string.icon_pack_key_browser,
            "chrome" to R.string.icon_pack_key_browser,
            "gallery" to R.string.icon_pack_key_gallery,
            "galeria" to R.string.icon_pack_key_gallery,
            "maps" to R.string.icon_pack_key_maps,
            "mapas" to R.string.icon_pack_key_maps,
            "calendar" to R.string.icon_pack_key_calendar,
            "calendario" to R.string.icon_pack_key_calendar,
            "notes" to R.string.icon_pack_key_notes,
            "notas" to R.string.icon_pack_key_notes,
            "files" to R.string.icon_pack_key_files,
            "arquivos" to R.string.icon_pack_key_files,
            "settings" to R.string.icon_pack_key_settings,
            "configuracoes" to R.string.icon_pack_key_settings,
            "contacts" to R.string.icon_pack_key_contacts,
            "contatos" to R.string.icon_pack_key_contacts,
            "calculator" to R.string.icon_pack_key_calculator,
            "calculadora" to R.string.icon_pack_key_calculator
        )

        private val DEFAULT_KEY_LABELS = mapOf(
            "whatsapp" to "WhatsApp",
            "instagram" to "Instagram",
            "youtube" to "YouTube",
            "spotify" to "Spotify",
            "github" to "GitHub",
            "androidide" to "AndroidIDE",
            "gmail" to "Gmail",
            "playstore" to "Play Store"
        )

        private val DEFAULT_KEY_PACKAGES = mapOf(
            "phone" to listOf("com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer"),
            "telefone" to listOf("com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer"),
            "messages" to listOf("com.android.messaging", "com.google.android.apps.messaging", "com.samsung.android.messaging"),
            "mensagens" to listOf("com.android.messaging", "com.google.android.apps.messaging", "com.samsung.android.messaging"),
            "camera" to listOf("com.android.camera", "com.android.camera2", "com.google.android.GoogleCamera", "com.sec.android.app.camera"),
            "browser" to listOf("com.android.chrome", "com.sec.android.app.sbrowser", "org.mozilla.firefox", "com.brave.browser"),
            "navegador" to listOf("com.android.chrome", "com.sec.android.app.sbrowser", "org.mozilla.firefox", "com.brave.browser"),
            "chrome" to listOf("com.android.chrome"),
            "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
            "instagram" to listOf("com.instagram.android"),
            "youtube" to listOf("com.google.android.youtube"),
            "spotify" to listOf("com.spotify.music"),
            "gallery" to listOf("com.android.gallery3d", "com.google.android.apps.photos", "com.sec.android.gallery3d"),
            "galeria" to listOf("com.android.gallery3d", "com.google.android.apps.photos", "com.sec.android.gallery3d"),
            "maps" to listOf("com.google.android.apps.maps", "com.waze"),
            "calendar" to listOf("com.android.calendar", "com.google.android.calendar", "com.samsung.android.calendar"),
            "notes" to listOf("com.nossouniverso.notes", "com.google.android.keep", "com.samsung.android.app.notes"),
            "files" to listOf("com.android.documentsui", "com.google.android.apps.nbu.files", "com.sec.android.app.myfiles"),
            "github" to listOf("com.github.android"),
            "androidide" to listOf("com.itsaky.androidide"),
            "settings" to listOf("com.android.settings"),
            "contacts" to listOf("com.android.contacts", "com.google.android.contacts", "com.samsung.android.app.contacts"),
            "gmail" to listOf("com.google.android.gm"),
            "playstore" to listOf("com.android.vending"),
            "calculator" to listOf("com.android.calculator2", "com.google.android.calculator", "com.sec.android.app.popupcalculator")
        )

        private val DEFAULT_KEY_KEYWORDS = mapOf(
            "phone" to listOf("dialer", "phone", "telefone"),
            "telefone" to listOf("dialer", "phone", "telefone"),
            "messages" to listOf("messaging", "sms", "mms"),
            "mensagens" to listOf("messaging", "sms", "mms"),
            "camera" to listOf("camera"),
            "browser" to listOf("chrome", "browser", "firefox", "brave", "opera"),
            "navegador" to listOf("chrome", "browser", "firefox", "brave", "opera"),
            "gallery" to listOf("gallery", "photos", "galeria"),
            "galeria" to listOf("gallery", "photos", "galeria"),
            "files" to listOf("files", "documentsui", "myfiles"),
            "arquivos" to listOf("files", "documentsui", "myfiles"),
            "settings" to listOf("settings"),
            "configuracoes" to listOf("settings"),
            "calculator" to listOf("calculator"),
            "calculadora" to listOf("calculator")
        )

        private val RECOMMENDED_HUD_PALETTES: Map<String, HudAccentPalette> = mapOf(
            IconPackInfo.STYLE_PLASMA_CHROME to HudAccentPalette("#0088FF", "#66CCFF"),
            IconPackInfo.STYLE_LIQUID_GOLD_OBSIDIAN to HudAccentPalette("#D4AF37", "#FDE68A"),
            IconPackInfo.LEGACY_STYLE_LIQUID_GOLD_OBSIDIAN to HudAccentPalette("#D4AF37", "#FDE68A"),
            IconPackInfo.STYLE_OBSIDIAN_CORE to HudAccentPalette("#FFB020", "#EA580C"),
            IconPackInfo.STYLE_CYBERPUNK_HOLO to HudAccentPalette("#F472B6", "#22D3EE"),
            IconPackInfo.STYLE_TITANIUM_LIQUID to HudAccentPalette("#22D3EE", "#8B5CF6"),
            IconPackInfo.STYLE_TRON_NEON to HudAccentPalette("#22D3EE", "#F59E0B"),
            IconPackInfo.STYLE_AURA_ROSE to HudAccentPalette("#E5989B", "#FFB5A7"),
            IconPackInfo.STYLE_CYBER_SAKURA to HudAccentPalette("#FF66C4", "#B388FF"),
            IconPackInfo.STYLE_PEARL_IVORY to HudAccentPalette("#DFC29D", "#FFF8F0"),
            IconPackInfo.STYLE_HEARTBEAT_PULSE to HudAccentPalette("#FF2A5F", "#FF6B8B"),
            IconPackInfo.STYLE_HAGALEL_CARBON_STENCIL to HudAccentPalette("#FF6B00", "#FF2E2E"),
            IconPackInfo.STYLE_AURA_QUARTZ to HudAccentPalette("#F4A2B8", "#E0AAFF"),
            IconPackInfo.STYLE_FLORA_BIOLUMINESCENT to HudAccentPalette("#00F59B", "#FF8A7A"),
            IconPackInfo.STYLE_KINTSUGI_LUNAR to HudAccentPalette("#E6B85C", "#F5F2EB"),
            IconPackInfo.STYLE_ASTRAL_HOROLOGY to HudAccentPalette("#F2D0A9", "#D8E2DC")
        )

        private val KINTSUGI_CRACK_WIDTHS = floatArrayOf(
            1.75f, 1.15f, 1.70f, 1.20f, 1.70f, 1.10f, 1.65f, 1.15f, 1.25f
        )

        private val KINTSUGI_CRACK_POLYLINES = arrayOf(
            floatArrayOf(-0.92f, -0.22f, -0.72f, -0.32f, -0.58f, -0.52f, -0.42f, -0.78f),
            floatArrayOf(-0.58f, -0.52f, -0.48f, -0.34f, -0.56f, -0.18f),
            floatArrayOf(0.44f, -0.84f, 0.56f, -0.58f, 0.48f, -0.36f, 0.72f, -0.20f, 0.94f, -0.12f),
            floatArrayOf(0.56f, -0.58f, 0.78f, -0.60f, 0.92f, -0.66f),
            floatArrayOf(-0.94f, 0.24f, -0.68f, 0.34f, -0.52f, 0.56f, -0.42f, 0.86f),
            floatArrayOf(-0.52f, 0.56f, -0.28f, 0.68f, -0.08f, 0.62f),
            floatArrayOf(0.94f, 0.26f, 0.68f, 0.38f, 0.48f, 0.58f, 0.36f, 0.88f),
            floatArrayOf(0.48f, 0.58f, 0.68f, 0.66f, 0.86f, 0.72f),
            floatArrayOf(-0.18f, -0.94f, -0.06f, -0.74f, 0.16f, -0.68f)
        )

        private val ASTRAL_SKELETON_GEARS = arrayOf(
            floatArrayOf(-0.66f, -0.62f, 0.44f, 24f, 5f, 1f, 0.25f),
            floatArrayOf(0.64f, -0.64f, 0.40f, 22f, 4f, 0f, 0.55f),
            floatArrayOf(-0.68f, 0.58f, 0.38f, 20f, 4f, 0f, 0.90f),
            floatArrayOf(0.62f, 0.62f, 0.44f, 24f, 5f, 1f, 0.12f),
            floatArrayOf(0.84f, 0.00f, 0.30f, 18f, 4f, 1f, 0.80f),
            floatArrayOf(-0.84f, 0.02f, 0.28f, 16f, 4f, 0f, 0.40f)
        )

        fun getRecommendedHudAccentPalette(packId: String?): HudAccentPalette? {
            val id = packId?.trim() ?: return null
            return RECOMMENDED_HUD_PALETTES[id]
        }
    }
}
