package com.nossouniverso.launcher.data

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.LruCache
import com.nossouniverso.launcher.i18n.HilmLanguageId
import com.nossouniverso.launcher.i18n.HilmLocaleManager
import com.nossouniverso.launcher.model.CoreSizeMode
import com.nossouniverso.launcher.model.CoreSkinCatalogEntry
import com.nossouniverso.launcher.model.CoreSkinCommerceInfo
import com.nossouniverso.launcher.model.CoreSkinCompatibility
import com.nossouniverso.launcher.model.CoreSkinHudColorMode
import com.nossouniverso.launcher.model.CoreSkinInstallSource
import com.nossouniverso.launcher.model.CoreSkinPackageManifest
import com.nossouniverso.launcher.model.CoreSkinSpec
import com.nossouniverso.launcher.model.CoreSkinTier
import com.nossouniverso.launcher.model.SkinDimensionSpec
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.max

data class PreparedCoreSkinPreview(
    val entry: CoreSkinCatalogEntry,
    val spec: CoreSkinSpec
)

class SkinNotAcquiredException(val skinId: String) : IllegalStateException("Skin '$skinId' must be acquired before installation.")

class CoreSkinManager(
    context: Context,
    private val shortcutStorage: ShortcutStorage,
    private val entitlementProvider: CoreSkinEntitlementProvider = LocalCoreSkinEntitlementProvider(context)
) {

    private val appContext = context.applicationContext
    private val installedRoot = File(appContext.filesDir, INSTALLED_DIR_NAME)
    private val previewCacheRoot = File(appContext.cacheDir, PREVIEW_CACHE_DIR_NAME)

    private data class CatalogFeedItem(
        val skinId: String,
        val defaultName: String,
        val defaultDescription: String,
        val localizedNames: Map<String, String>,
        val localizedDescriptions: Map<String, String>,
        val author: String,
        val version: String,
        val versionCode: Int,
        val compatibility: CoreSkinCompatibility,
        val commerce: CoreSkinCommerceInfo,
        val packageAssetPath: String,
        val previewCoverAssetPath: String,
        val recommendedWallpaperId: String? = null
    )

    private val specCache = LruCache<String, CoreSkinSpec>(4)
    private val skinAppearanceListeners = CopyOnWriteArraySet<() -> Unit>()
    @Volatile
    private var catalogUpgradesChecked = false

    fun addSkinAppearanceListener(listener: () -> Unit) {
        skinAppearanceListeners.add(listener)
    }

    fun removeSkinAppearanceListener(listener: () -> Unit) {
        skinAppearanceListeners.remove(listener)
    }

    private fun notifySkinAppearanceChanged() {
        skinAppearanceListeners.forEach { listener ->
            try {
                listener.invoke()
            } catch (_: Throwable) {
            }
        }
    }

    fun getAppVersionCode(): Int {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.getPackageInfo(
                    appContext.packageName,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode.toInt().coerceAtLeast(1)
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.coerceAtLeast(1)
            }
        } catch (_: Exception) {
            1
        }
    }

    private fun activeLanguageKey(): String {
        return when (HilmLocaleManager.resolveEffectiveLanguage(shortcutStorage)) {
            HilmLanguageId.PT_BR -> "pt"
            HilmLanguageId.ES -> "es"
            HilmLanguageId.EN_US, HilmLanguageId.SYSTEM -> "en"
        }
    }

    private fun resolveLocalizedText(
        defaultText: String,
        localizedMap: Map<String, String>
    ): String {
        val key = activeLanguageKey()
        return localizedMap[key]?.takeIf { it.isNotBlank() }
            ?: localizedMap["pt"]?.takeIf { it.isNotBlank() && key == "pt" }
            ?: defaultText
    }

    private fun readCatalogFeed(): List<CatalogFeedItem> {
        return try {
            val raw = appContext.assets.open(CATALOG_INDEX_ASSET).bufferedReader(Charsets.UTF_8).use {
                it.readText()
            }
            val root = JSONObject(raw)
            val arr = root.optJSONArray("skins") ?: JSONArray()
            val out = ArrayList<CatalogFeedItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val skinId = obj.optString("skinId").trim()
                val pkgAsset = obj.optString("packageAssetPath").trim()
                if (skinId.isEmpty() || pkgAsset.isEmpty()) continue
                val compatObj = obj.optJSONObject("compatibility")
                val compat = CoreSkinCompatibility(
                    minHilmVersionCode = compatObj?.optInt("minHilmVersionCode", 1)?.coerceAtLeast(1) ?: 1,
                    maxHilmVersionCode = if (compatObj != null && compatObj.has("maxHilmVersionCode") && !compatObj.isNull("maxHilmVersionCode")) {
                        compatObj.optInt("maxHilmVersionCode", -1).takeIf { it > 0 }
                    } else {
                        null
                    },
                    minApiLevel = compatObj?.optInt("minApiLevel", 23) ?: 23,
                    geometryType = compatObj?.optString("geometryType", CoreSkinCompatibility.GEOMETRY_SPHERE_V1)
                        ?.ifBlank { CoreSkinCompatibility.GEOMETRY_SPHERE_V1 }
                        ?: CoreSkinCompatibility.GEOMETRY_SPHERE_V1
                )
                val commerceObj = obj.optJSONObject("commerce")
                val commerce = CoreSkinCommerceInfo(
                    tier = CoreSkinTier.fromId(commerceObj?.optString("tier")),
                    sku = commerceObj?.optString("sku")?.trim().orEmpty(),
                    priceLabel = commerceObj?.optString("priceLabel")?.trim().orEmpty(),
                    distributionChannel = commerceObj?.optString("distributionChannel")?.trim()
                        .orEmpty().ifEmpty { "catalog" }
                )
                out.add(
                    CatalogFeedItem(
                        skinId = skinId,
                        defaultName = obj.optString("name", skinId).trim(),
                        defaultDescription = obj.optString("description", "").trim(),
                        localizedNames = parseLocalizedMap(obj.optJSONObject("localizedNames")),
                        localizedDescriptions = parseLocalizedMap(obj.optJSONObject("localizedDescriptions")),
                        author = obj.optString("author", "IRIUNAYA").trim(),
                        version = obj.optString("version", "1.0.0").trim(),
                        versionCode = obj.optInt("versionCode", 1).coerceAtLeast(1),
                        compatibility = compat,
                        commerce = commerce,
                        packageAssetPath = pkgAsset,
                        previewCoverAssetPath = obj.optString("previewCoverAssetPath", "").trim(),
                        recommendedWallpaperId = obj.optString("recommendedWallpaperId", "")
                            .trim()
                            .takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                            ?: recommendedWallpaperIdForSkin(skinId)
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseLocalizedMap(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next().trim().lowercase(Locale.US)
            val v = obj.optString(k, "").trim()
            if (k.isNotEmpty() && v.isNotEmpty()) out[k] = v
        }
        return out
    }

    private fun scanInstalledManifests(): Map<String, Pair<File, CoreSkinPackageManifest>> {
        if (!installedRoot.exists() || !installedRoot.isDirectory) return emptyMap()
        val appVer = getAppVersionCode()
        val out = LinkedHashMap<String, Pair<File, CoreSkinPackageManifest>>()
        installedRoot.listFiles()?.forEach { dir ->
            if (!dir.isDirectory ||
                dir.name.startsWith(".") ||
                dir.name.contains(".staging_") ||
                dir.name.contains(".backup_")
            ) return@forEach
            if (isRetiredSkinId(dir.name)) {
                dir.deleteRecursively()
                File(previewCacheRoot, dir.name).deleteRecursively()
                return@forEach
            }
            val manifestFile = File(dir, "manifest.json")
            if (!manifestFile.exists() || !manifestFile.isFile) return@forEach
            val raw = try {
                manifestFile.readText(Charsets.UTF_8)
            } catch (_: Exception) {
                return@forEach
            }
            val parsed = CoreSkinPackageValidator.validateAndParseManifest(
                rawJson = raw,
                appVersionCode = appVer,
                sdkInt = Build.VERSION.SDK_INT,
                enforceCompatibility = false
            ).getOrNull() ?: return@forEach
            if (isRetiredSkinId(parsed.skinId)) {
                dir.deleteRecursively()
                File(previewCacheRoot, parsed.skinId).deleteRecursively()
                return@forEach
            }
            if (parsed.skinId == dir.name) {
                out[parsed.skinId] = dir to parsed
            }
        }
        return out
    }

    private fun ensureInstalledCatalogSkinsUpToDate(
        feedItems: List<CatalogFeedItem>,
        installedMap: MutableMap<String, Pair<File, CoreSkinPackageManifest>>
    ) {
        if (catalogUpgradesChecked) return
        val appVer = getAppVersionCode()
        var upgradedAny = false
        feedItems.forEach { item ->
            val current = installedMap[item.skinId] ?: return@forEach
            val (dir, manifest) = current
            if (manifest.versionCode >= item.versionCode) return@forEach
            if (!CoreSkinPackageValidator.checkCompatibility(item.compatibility, appVer, Build.VERSION.SDK_INT)) {
                return@forEach
            }
            val upgraded = CoreSkinPackageValidator.extractAndVerifyPackage(
                streamProvider = { appContext.assets.open(item.packageAssetPath) },
                destinationDir = dir,
                appVersionCode = appVer,
                sdkInt = Build.VERSION.SDK_INT,
                enforceCompatibility = true
            ).getOrNull()
            if (upgraded != null) {
                installedMap[item.skinId] = dir to upgraded
                File(previewCacheRoot, item.skinId).deleteRecursively()
                upgradedAny = true
            }
        }
        if (upgradedAny) {
            clearSpecCache()
        }
        catalogUpgradesChecked = true
    }

    fun getCatalogEntries(): List<CoreSkinCatalogEntry> {
        val appVer = getAppVersionCode()
        val appliedSkinId = shortcutStorage.getSelectedCoreSkinId()
        val feedItems = readCatalogFeed()
        val installedMap = scanInstalledManifests().toMutableMap()
        ensureInstalledCatalogSkinsUpToDate(feedItems, installedMap)
        val seenIds = HashSet<String>()
        val result = ArrayList<CoreSkinCatalogEntry>(feedItems.size + installedMap.size)

        feedItems.forEach { item ->
            seenIds.add(item.skinId)
            val installedPair = installedMap[item.skinId]
            val installedManifest = installedPair?.second
            val installedDir = installedPair?.first
            val compat = installedManifest?.compatibility ?: item.compatibility
            val isCompat = CoreSkinPackageValidator.checkCompatibility(compat, appVer, Build.VERSION.SDK_INT)
            val isOwned = entitlementProvider.isOwned(item.skinId, item.commerce)
            val isInstalled = installedPair != null
            val isApplied = isInstalled && isCompat && appliedSkinId == item.skinId
            val coverFile = installedPair?.let { File(it.first, it.second.coverImagePath) }
                ?.takeIf { it.exists() }
                ?.absolutePath
                ?: item.previewCoverAssetPath.takeIf { it.isNotEmpty() }?.let { "$ASSET_URI_PREFIX$it" }

            result.add(
                CoreSkinCatalogEntry(
                    skinId = item.skinId,
                    name = resolveLocalizedText(
                        installedManifest?.name ?: item.defaultName,
                        installedManifest?.localizedNames ?: item.localizedNames
                    ),
                    description = resolveLocalizedText(
                        installedManifest?.description ?: item.defaultDescription,
                        installedManifest?.localizedDescriptions ?: item.localizedDescriptions
                    ),
                    author = installedManifest?.author ?: item.author,
                    version = installedManifest?.version ?: item.version,
                    versionCode = installedManifest?.versionCode ?: item.versionCode,
                    source = CoreSkinInstallSource.CATALOG_PACKAGE,
                    commerce = installedManifest?.commerce ?: item.commerce,
                    compatibility = compat,
                    isCompatible = isCompat,
                    isOwned = isOwned,
                    isInstalled = isInstalled,
                    isApplied = isApplied,
                    coverImageFilePath = coverFile,
                    catalogPackageAssetPath = item.packageAssetPath,
                    installedDirPath = installedDir?.absolutePath,
                    recommendedWallpaperId = item.recommendedWallpaperId
                )
            )
        }

        // Also include manually imported third-party `.hskin` packages not in catalog.json
        installedMap.values
            .sortedBy { it.second.name.lowercase(Locale.US) }
            .forEach { (dir, manifest) ->
                if (!seenIds.add(manifest.skinId)) return@forEach
                val isCompat = CoreSkinPackageValidator.checkCompatibility(
                    manifest.compatibility,
                    appVer,
                    Build.VERSION.SDK_INT
                )
                val coverFile = File(dir, manifest.coverImagePath).takeIf { it.exists() }?.absolutePath
                result.add(
                    CoreSkinCatalogEntry(
                        skinId = manifest.skinId,
                        name = resolveLocalizedText(manifest.name, manifest.localizedNames),
                        description = resolveLocalizedText(manifest.description, manifest.localizedDescriptions),
                        author = manifest.author,
                        version = manifest.version,
                        versionCode = manifest.versionCode,
                        source = CoreSkinInstallSource.IMPORTED_EXTERNAL,
                        commerce = manifest.commerce,
                        compatibility = manifest.compatibility,
                        isCompatible = isCompat,
                        isOwned = true,
                        isInstalled = true,
                        isApplied = isCompat && appliedSkinId == manifest.skinId,
                        coverImageFilePath = coverFile,
                        catalogPackageAssetPath = null,
                        installedDirPath = dir.absolutePath
                    )
                )
            }

        return result
    }

    fun findEntry(skinId: String): CoreSkinCatalogEntry? {
        return getCatalogEntries().firstOrNull { it.skinId == skinId }
    }

    fun getSelectedSkinDisplayName(): String? {
        val selectedId = shortcutStorage.getSelectedCoreSkinId()
        if (selectedId == ShortcutStorage.CORE_SKIN_AUTO) return null
        return findEntry(selectedId)?.name ?: selectedId
    }

    /**
     * Operation 1: VISUALIZAR (Interactive Preview)
     * Uses installed package if available, or extracts catalog package temporarily into cacheDir
     * without marking it owned, installed, or applied.
     */
    fun preparePreview(skinId: String): Result<PreparedCoreSkinPreview> {
        val entry = findEntry(skinId)
            ?: return Result.failure(IllegalArgumentException("Skin '$skinId' not found in catalog."))
        if (!entry.isCompatible) {
            return Result.failure(IllegalStateException("Skin '${entry.name}' is incompatible with this IRIUNAYA version."))
        }
        val appVer = getAppVersionCode()

        // Prefer installed directory if already installed locally
        val installedDirPath = entry.installedDirPath
        if (installedDirPath != null) {
            val dir = File(installedDirPath)
            val manifestFile = File(dir, "manifest.json")
            if (manifestFile.exists()) {
                val manifest = CoreSkinPackageValidator.validateAndParseManifest(
                    rawJson = manifestFile.readText(Charsets.UTF_8),
                    appVersionCode = appVer,
                    sdkInt = Build.VERSION.SDK_INT,
                    enforceCompatibility = true
                ).getOrElse { return Result.failure(it) }
                val spec = CoreSkinSpecLoader.loadFromDirectory(
                    packageDir = dir,
                    manifest = manifest,
                    localizedTitle = resolveLocalizedText(manifest.name, manifest.localizedNames),
                    decodeBitmaps = true
                ).getOrElse { return Result.failure(it) }
                val effectiveSpec = if (spec.recommendedWallpaperId == null && entry.recommendedWallpaperId != null) {
                    spec.copy(recommendedWallpaperId = entry.recommendedWallpaperId)
                } else {
                    spec
                }
                return Result.success(PreparedCoreSkinPreview(entry = entry, spec = effectiveSpec))
            }
        }

        // Otherwise extract transient preview from catalog .hskin into cacheDir (never installedDir!)
        val assetPath = entry.catalogPackageAssetPath
            ?: return Result.failure(IllegalStateException("Catalog package path unavailable for '$skinId'."))
        if (!previewCacheRoot.exists()) previewCacheRoot.mkdirs()
        val previewDir = File(previewCacheRoot, skinId)
        val manifest = CoreSkinPackageValidator.extractAndVerifyPackage(
            streamProvider = { appContext.assets.open(assetPath) },
            destinationDir = previewDir,
            appVersionCode = appVer,
            sdkInt = Build.VERSION.SDK_INT,
            enforceCompatibility = true
        ).getOrElse { return Result.failure(it) }

        val spec = CoreSkinSpecLoader.loadFromDirectory(
            packageDir = previewDir,
            manifest = manifest,
            localizedTitle = resolveLocalizedText(manifest.name, manifest.localizedNames),
            decodeBitmaps = true
        ).getOrElse { return Result.failure(it) }
        val effectiveSpec = if (spec.recommendedWallpaperId == null && entry.recommendedWallpaperId != null) {
            spec.copy(recommendedWallpaperId = entry.recommendedWallpaperId)
        } else {
            spec
        }

        return Result.success(PreparedCoreSkinPreview(entry = entry, spec = effectiveSpec))
    }

    /**
     * Operation 2: ADQUIRIR (Commercial entitlement)
     */
    fun acquireSkin(skinId: String): Result<CoreSkinCatalogEntry> {
        val entry = findEntry(skinId)
            ?: return Result.failure(IllegalArgumentException("Skin '$skinId' not found."))
        if (!entry.isCompatible) {
            return Result.failure(IllegalStateException("Skin '${entry.name}' is incompatible."))
        }
        entitlementProvider.acquire(skinId, entry.commerce).getOrElse { return Result.failure(it) }
        val refreshed = findEntry(skinId) ?: entry.copy(isOwned = true)
        return Result.success(refreshed)
    }

    /**
     * Operation 3A: INSTALAR do catálogo local/remoto
     */
    fun installCatalogSkin(skinId: String): Result<CoreSkinCatalogEntry> {
        val entry = findEntry(skinId)
            ?: return Result.failure(IllegalArgumentException("Skin '$skinId' not found."))
        if (!entry.isCompatible) {
            return Result.failure(IllegalStateException("Skin '${entry.name}' is incompatible."))
        }
        if (!entry.isOwned) {
            return Result.failure(SkinNotAcquiredException(skinId))
        }
        val assetPath = entry.catalogPackageAssetPath
            ?: return Result.failure(IllegalStateException("Missing catalog package asset path for '$skinId'."))
        if (!installedRoot.exists()) installedRoot.mkdirs()

        val destDir = File(installedRoot, skinId)
        val appVer = getAppVersionCode()
        CoreSkinPackageValidator.extractAndVerifyPackage(
            streamProvider = { appContext.assets.open(assetPath) },
            destinationDir = destDir,
            appVersionCode = appVer,
            sdkInt = Build.VERSION.SDK_INT,
            enforceCompatibility = true
        ).getOrElse { return Result.failure(it) }

        clearSpecCache()
        return Result.success(findEntry(skinId) ?: entry.copy(isInstalled = true))
    }

    /**
     * Operation 3B: INSTALAR pacote externo `.hskin` / `.zip` fora do APK HILM
     */
    fun importExternalPackage(uri: Uri): Result<CoreSkinCatalogEntry> {
        if (!installedRoot.exists() && !installedRoot.mkdirs()) {
            return Result.failure(IllegalStateException("Could not initialize skin storage directory."))
        }

        val tempStage = File(installedRoot, ".staging_import_${System.nanoTime()}")
        return try {
            val appVer = getAppVersionCode()
            val manifest = CoreSkinPackageValidator.extractAndVerifyPackage(
                streamProvider = { appContext.contentResolver.openInputStream(uri) },
                destinationDir = tempStage,
                appVersionCode = appVer,
                sdkInt = Build.VERSION.SDK_INT,
                enforceCompatibility = true
            ).getOrElse {
                tempStage.deleteRecursively()
                return Result.failure(it)
            }

            if (isRetiredSkinId(manifest.skinId)) {
                tempStage.deleteRecursively()
                return Result.failure(IllegalArgumentException("Skin '${manifest.skinId}' has been retired."))
            }

            val destDir = File(installedRoot, manifest.skinId)
            CoreSkinPackageValidator.replaceDirectoryAtomically(
                stagingDir = tempStage,
                destinationDir = destDir,
                verifyDestination = { installedDir ->
                    val manifestFile = File(installedDir, "manifest.json")
                    if (!manifestFile.exists() || !manifestFile.isFile) {
                        return@replaceDirectoryAtomically Result.failure(
                            IllegalStateException("Installed skin manifest.json missing.")
                        )
                    }
                    val verifiedManifest = CoreSkinPackageValidator.validateAndParseManifest(
                        rawJson = manifestFile.readText(Charsets.UTF_8),
                        appVersionCode = appVer,
                        sdkInt = Build.VERSION.SDK_INT,
                        enforceCompatibility = true
                    ).getOrElse { return@replaceDirectoryAtomically Result.failure(it) }
                    CoreSkinSpecLoader.loadFromDirectory(
                        packageDir = installedDir,
                        manifest = verifiedManifest,
                        decodeBitmaps = false
                    ).map { }
                }
            ).getOrElse { err ->
                tempStage.deleteRecursively()
                return Result.failure(err)
            }

            clearSpecCache()
            val installedEntry = findEntry(manifest.skinId)
                ?: return Result.failure(IllegalStateException("Failed to register imported skin '${manifest.skinId}'."))
            Result.success(installedEntry)
        } catch (e: Exception) {
            tempStage.deleteRecursively()
            Result.failure(e)
        }
    }

    /**
     * Operation 4: APLICAR skin instalada (ou retornar para Automática)
     */
    fun applySkin(skinId: String): Boolean {
        if (skinId == ShortcutStorage.CORE_SKIN_AUTO || isRetiredSkinId(skinId)) {
            shortcutStorage.setSelectedCoreSkinId(ShortcutStorage.CORE_SKIN_AUTO)
            notifySkinAppearanceChanged()
            return true
        }
        val entry = findEntry(skinId) ?: return false
        if (!entry.isInstalled || !entry.isCompatible) return false
        shortcutStorage.setSelectedCoreSkinId(skinId)
        notifySkinAppearanceChanged()
        return true
    }

    /**
     * Operation 5: REMOVER skin instalada (sem prejudicar o launcher; reverte para Automática se ativa)
     */
    fun uninstallSkin(skinId: String): Boolean {
        if (skinId == ShortcutStorage.CORE_SKIN_AUTO) return false
        val targetDir = File(installedRoot, skinId)
        val previewDir = File(previewCacheRoot, skinId)
        val existed = targetDir.exists()
        if (targetDir.exists()) {
            targetDir.deleteRecursively()
        }
        if (previewDir.exists()) {
            previewDir.deleteRecursively()
        }
        if (shortcutStorage.getSelectedCoreSkinId() == skinId) {
            shortcutStorage.setSelectedCoreSkinId(ShortcutStorage.CORE_SKIN_AUTO)
        }
        shortcutStorage.clearCoreSizeModeForSkin(skinId)
        clearSpecCache()
        if (existed) {
            notifySkinAppearanceChanged()
        }
        return existed
    }

    fun getSizeModeForSkin(
        skinId: String?,
        dimensionSpec: SkinDimensionSpec? = null
    ): CoreSizeMode {
        val stored = shortcutStorage.getCoreSizeModeForSkin(skinId)
        return dimensionSpec?.resolveMode(stored) ?: stored
    }

    fun setSizeModeForSkin(
        skinId: String?,
        mode: CoreSizeMode,
        dimensionSpec: SkinDimensionSpec? = null
    ): CoreSizeMode {
        val resolved = dimensionSpec?.resolveMode(mode) ?: mode
        shortcutStorage.setCoreSizeModeForSkin(skinId, resolved)
        if (skinId.isNullOrBlank() || shortcutStorage.getSelectedCoreSkinId() == skinId) {
            notifySkinAppearanceChanged()
        }
        return resolved
    }

    fun getActiveSizeMode(spec: CoreSkinSpec? = null): CoreSizeMode {
        val activeSkinId = spec?.skinId ?: shortcutStorage.getSelectedCoreSkinId()
        return getSizeModeForSkin(activeSkinId, spec?.dimensionSpec)
    }

    /**
     * Resolves the effective runtime CoreSkinSpec for HomeActivity.
     *
     * Rules:
     * - THEME_LUNA NEVER applies commercial core skins (keeps its 42dp orbital core intact).
     * - CORE_SKIN_AUTO returns null so HilmCoreView renders native Classic / Íris / Maya appearance.
     * - If selected commercial skin is missing/invalid/incompatible, safely falls back to null.
     * - Applies HUD Builder harmonization only when CoreSkinHudColorMode == HARMONIZE_HUD
     *   and HUD custom accent is enabled.
     */
    fun resolveActiveCoreSkinSpec(
        launcherTheme: String,
        primaryAccentColor: Int,
        secondaryAccentColor: Int,
        glowIntensityPercent: Int,
        customAccentEnabled: Boolean
    ): CoreSkinSpec? {
        if (launcherTheme == ShortcutStorage.THEME_LUNA || launcherTheme == ShortcutStorage.THEME_HAGALEL) {
            return null
        }
        val selectedId = shortcutStorage.getSelectedCoreSkinId()
        if (selectedId == ShortcutStorage.CORE_SKIN_AUTO || selectedId.isBlank() || isRetiredSkinId(selectedId)) {
            if (isRetiredSkinId(selectedId)) {
                shortcutStorage.setSelectedCoreSkinId(ShortcutStorage.CORE_SKIN_AUTO)
            }
            return null
        }

        if (!catalogUpgradesChecked) {
            val installedMap = scanInstalledManifests().toMutableMap()
            ensureInstalledCatalogSkinsUpToDate(readCatalogFeed(), installedMap)
        }

        val dir = File(installedRoot, selectedId)
        val manifestFile = File(dir, "manifest.json")
        if (!dir.exists() || !manifestFile.exists()) {
            shortcutStorage.setSelectedCoreSkinId(ShortcutStorage.CORE_SKIN_AUTO)
            return null
        }

        val cacheKey = "${selectedId}_${manifestFile.lastModified()}_${activeLanguageKey()}"
        val baseSpec = specCache.get(cacheKey) ?: run {
            val appVer = getAppVersionCode()
            val manifest = CoreSkinPackageValidator.validateAndParseManifest(
                rawJson = try {
                    manifestFile.readText(Charsets.UTF_8)
                } catch (_: Exception) {
                    return null
                },
                appVersionCode = appVer,
                sdkInt = Build.VERSION.SDK_INT,
                enforceCompatibility = true
            ).getOrNull() ?: return null

            val loaded = CoreSkinSpecLoader.loadFromDirectory(
                packageDir = dir,
                manifest = manifest,
                localizedTitle = resolveLocalizedText(manifest.name, manifest.localizedNames),
                decodeBitmaps = true
            ).getOrNull() ?: return null

            specCache.put(cacheKey, loaded)
            loaded
        }

        return applyHudColorModeIfNeeded(
            spec = baseSpec,
            primaryAccentColor = primaryAccentColor,
            secondaryAccentColor = secondaryAccentColor,
            glowIntensityPercent = glowIntensityPercent,
            customAccentEnabled = customAccentEnabled
        )
    }

    fun applyHudColorModeIfNeeded(
        spec: CoreSkinSpec,
        primaryAccentColor: Int,
        secondaryAccentColor: Int,
        glowIntensityPercent: Int,
        customAccentEnabled: Boolean,
        overrideHudMode: CoreSkinHudColorMode? = null
    ): CoreSkinSpec {
        val hudMode = overrideHudMode ?: shortcutStorage.getCoreSkinHudColorMode()
        if (hudMode != CoreSkinHudColorMode.HARMONIZE_HUD || !customAccentEnabled) {
            return spec
        }
        return CoreSkinColorHarmonizer.harmonizeWithHud(
            spec = spec,
            hudPrimaryColor = primaryAccentColor,
            hudSecondaryColor = secondaryAccentColor,
            glowIntensityPercent = glowIntensityPercent
        )
    }

    fun loadCoverBitmap(entry: CoreSkinCatalogEntry, maxEdgePx: Int = 360): Bitmap? {
        val path = entry.coverImageFilePath ?: return null
        return if (path.startsWith(ASSET_URI_PREFIX)) {
            val relAsset = path.removePrefix(ASSET_URI_PREFIX)
            decodeAssetBitmap(relAsset, maxEdgePx)
        } else {
            CoreSkinSpecLoader.decodeBoundedBitmap(File(path), maxEdgePx)
        }
    }

    private fun decodeAssetBitmap(assetPath: String, maxEdgePx: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            appContext.assets.open(assetPath).use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            val srcMax = max(bounds.outWidth, bounds.outHeight)
            if (srcMax <= 0) return null
            var sample = 1
            while (srcMax / sample > maxEdgePx * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = appContext.assets.open(assetPath).use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null
            if (max(decoded.width, decoded.height) > maxEdgePx) {
                val scale = maxEdgePx.toFloat() / max(decoded.width, decoded.height).toFloat()
                val tw = max(1, (decoded.width * scale).toInt())
                val th = max(1, (decoded.height * scale).toInt())
                val scaled = Bitmap.createScaledBitmap(decoded, tw, th, true)
                if (scaled !== decoded) decoded.recycle()
                scaled
            } else {
                decoded
            }
        } catch (_: Exception) {
            null
        }
    }

    fun clearSpecCache() {
        specCache.evictAll()
    }

    fun clearTransientPreviewCache() {
        if (previewCacheRoot.exists()) {
            previewCacheRoot.deleteRecursively()
        }
    }

    companion object {
        private const val INSTALLED_DIR_NAME = "installed_core_skins"
        private const val PREVIEW_CACHE_DIR_NAME = "core_skin_previews"
        private const val CATALOG_INDEX_ASSET = "core_skin_catalog/catalog.json"
        private const val ASSET_URI_PREFIX = "asset://"

        private val RETIRED_CORE_SKIN_IDS = setOf("batimento_cardiaco")

        fun isRetiredSkinId(skinId: String?): Boolean {
            val clean = skinId?.trim()?.lowercase(Locale.US).orEmpty()
            return clean in RETIRED_CORE_SKIN_IDS
        }

        private val RECOMMENDED_WALLPAPER_BY_SKIN_ID: Map<String, String> = mapOf(
            "singularidade_abissal" to WallpaperCatalog.ID_HORIZONTE_NEBULOSA,
            "vortice_nebulosa" to WallpaperCatalog.ID_PLANETA_VIOLETA,
            "reator_solar" to WallpaperCatalog.ID_SUPERFICIE_SOLAR,
            "fenda_dimensional" to WallpaperCatalog.ID_PORTAL_DIMENSIONAL,
            "cidadela_orbital" to WallpaperCatalog.ID_ESTACAO_ORBITAL,
            "kitsune_astral" to WallpaperCatalog.ID_KITSUNE_ASTRAL,
            "dragao_plasma" to WallpaperCatalog.ID_DRAGAO_PLASMA,
            "lumen_solar" to WallpaperCatalog.ID_LUMEN_SOLAR,
            "maya_holografica" to WallpaperCatalog.ID_HORIZONTE_NEBULOSA,
            "luna_holografica" to WallpaperCatalog.ID_PLANETA_VIOLETA,
            "amore_holografica" to WallpaperCatalog.ID_AMORE_NEBULA
        )

        fun recommendedWallpaperIdForSkin(skinId: String?): String? {
            val clean = skinId?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() } ?: return null
            return RECOMMENDED_WALLPAPER_BY_SKIN_ID[clean]
        }
    }
}
