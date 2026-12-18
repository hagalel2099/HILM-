package com.nossouniverso.launcher.data

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import com.nossouniverso.launcher.R
import com.nossouniverso.launcher.i18n.HilmLanguageId
import com.nossouniverso.launcher.i18n.withHilmLocale
import com.nossouniverso.launcher.ime.HilmUnicodeFont
import com.nossouniverso.launcher.model.CoreSizeMode
import com.nossouniverso.launcher.model.CoreSkinHudColorMode
import com.nossouniverso.launcher.model.HilmTransitionConfig
import com.nossouniverso.launcher.model.HilmTransitionEffect
import com.nossouniverso.launcher.model.IconPackInfo
import com.nossouniverso.launcher.model.ShortcutSlot
import com.nossouniverso.launcher.model.SlotFolderApp
import com.nossouniverso.launcher.model.SlotPosition
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID

data class HilmKeyboardSnippet(
    val id: String,
    val trigger: String,
    val text: String
)

class ShortcutStorage internal constructor(
    private val prefs: SharedPreferences,
    private val appContext: Context? = null
) {

    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        context.applicationContext
    )

    fun loadSlots(): Map<SlotPosition, ShortcutSlot> {
        val raw = prefs.getString(KEY_SLOTS, null)
        val result = SlotPosition.values().associateWith { ShortcutSlot(position = it) }.toMutableMap()
        if (raw.isNullOrBlank()) return result

        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val pos = SlotPosition.fromId(obj.optString("position")) ?: continue
                val folderArr = obj.optJSONArray("folderItems")
                val folderList = parseFolderItems(folderArr)
                result[pos] = ShortcutSlot(
                    position = pos,
                    packageName = obj.optString("packageName").takeIf { it.isNotBlank() && it != "null" },
                    activityName = obj.optString("activityName").takeIf { it.isNotBlank() },
                    customLabel = obj.optString("customLabel").takeIf { it.isNotBlank() },
                    customIconUri = obj.optString("customIconUri").takeIf { it.isNotBlank() },
                    folderItems = folderList
                )
            }
        } catch (_: Exception) {
            // Keep clean empty slots if persisted JSON is malformed
        }
        return result
    }

    private fun parseFolderItems(arr: JSONArray?): List<SlotFolderApp> {
        if (arr == null || arr.length() == 0) return emptyList()
        val list = ArrayList<SlotFolderApp>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val pkg = item.optString("packageName").trim()
            if (pkg.isNotEmpty() && pkg != "null") {
                list.add(
                    SlotFolderApp(
                        packageName = pkg,
                        activityName = item.optString("activityName").takeIf { it.isNotBlank() }
                    )
                )
            }
        }
        return list
    }

    private fun folderItemsToJson(items: List<SlotFolderApp>): JSONArray {
        val arr = JSONArray()
        items.forEach { app ->
            arr.put(
                JSONObject().apply {
                    put("packageName", app.packageName)
                    if (!app.activityName.isNullOrBlank()) put("activityName", app.activityName)
                }
            )
        }
        return arr
    }

    fun saveSlots(slots: Map<SlotPosition, ShortcutSlot>) {
        val array = JSONArray()
        SlotPosition.values().forEach { position ->
            val slot = slots[position] ?: ShortcutSlot(position)
            val obj = JSONObject().apply {
                put("position", position.id)
                put("packageName", slot.packageName ?: "")
                put("activityName", slot.activityName ?: "")
                put("customLabel", slot.customLabel ?: "")
                put("customIconUri", slot.customIconUri ?: "")
                if (slot.folderItems.isNotEmpty()) {
                    put("folderItems", folderItemsToJson(slot.folderItems))
                }
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_SLOTS, array.toString()).apply()
    }

    fun swapSlots(first: SlotPosition, second: SlotPosition): Map<SlotPosition, ShortcutSlot> {
        val current = loadSlots().toMutableMap()
        val a = current[first] ?: ShortcutSlot(first)
        val b = current[second] ?: ShortcutSlot(second)
        current[first] = b.copy(position = first)
        current[second] = a.copy(position = second)
        saveSlots(current)
        return current
    }

    fun assignSlot(
        position: SlotPosition,
        packageName: String,
        activityName: String,
        customLabel: String? = null,
        customIconUri: String? = null
    ): Map<SlotPosition, ShortcutSlot> {
        val current = loadSlots().toMutableMap()
        current[position] = ShortcutSlot(
            position = position,
            packageName = packageName,
            activityName = activityName,
            customLabel = customLabel,
            customIconUri = customIconUri
        )
        saveSlots(current)
        return current
    }

    fun clearSlot(position: SlotPosition): Map<SlotPosition, ShortcutSlot> {
        val current = loadSlots().toMutableMap()
        current[position] = ShortcutSlot(position)
        saveSlots(current)
        return current
    }

    fun renameSlot(position: SlotPosition, customLabel: String?): Map<SlotPosition, ShortcutSlot> {
        val current = loadSlots().toMutableMap()
        val existing = current[position] ?: return current
        val clean = customLabel?.trim()?.takeIf { it.isNotEmpty() }
        current[position] = existing.copy(customLabel = clean)
        saveSlots(current)
        return current
    }

    fun clearAllSlots() {
        prefs.edit().remove(KEY_SLOTS).apply()
    }

    fun createFolder(
        position: SlotPosition,
        initialApps: List<SlotFolderApp>,
        label: String? = null
    ): Map<SlotPosition, ShortcutSlot> {
        val current = loadSlots().toMutableMap()
        val deduped = initialApps.distinctBy { "${it.packageName}/${it.activityName.orEmpty()}" }.take(12)
        current[position] = ShortcutSlot(
            position = position,
            customLabel = label?.trim()?.takeIf { it.isNotEmpty() },
            folderItems = deduped
        )
        saveSlots(current)
        return current
    }

    fun addAppToFolder(
        position: SlotPosition,
        packageName: String,
        activityName: String?
    ): Map<SlotPosition, ShortcutSlot> {
        val current = loadSlots().toMutableMap()
        val existing = current[position] ?: ShortcutSlot(position)
        val baseItems = when {
            existing.isFolder -> existing.folderItems.toMutableList()
            !existing.packageName.isNullOrBlank() -> mutableListOf(
                SlotFolderApp(existing.packageName, existing.activityName)
            )
            else -> mutableListOf()
        }
        val alreadyExists = baseItems.any {
            it.packageName == packageName &&
                (it.activityName.isNullOrBlank() || activityName.isNullOrBlank() || it.activityName == activityName)
        }
        if (!alreadyExists && baseItems.size < 16) {
            baseItems.add(SlotFolderApp(packageName, activityName))
        }
        current[position] = existing.copy(
            packageName = null,
            activityName = null,
            customLabel = existing.customLabel?.takeIf { it.isNotBlank() && it != "Pasta HUD" },
            folderItems = baseItems
        )
        saveSlots(current)
        return current
    }

    fun removeAppFromFolder(
        position: SlotPosition,
        packageName: String,
        activityName: String?
    ): Map<SlotPosition, ShortcutSlot> {
        val current = loadSlots().toMutableMap()
        val existing = current[position] ?: return current
        if (!existing.isFolder) return current
        val updated = existing.folderItems.filterNot {
            it.packageName == packageName &&
                (activityName.isNullOrBlank() || it.activityName.isNullOrBlank() || it.activityName == activityName)
        }
        current[position] = when {
            updated.isEmpty() -> ShortcutSlot(position)
            updated.size == 1 -> ShortcutSlot(
                position = position,
                packageName = updated[0].packageName,
                activityName = updated[0].activityName
            )
            else -> existing.copy(folderItems = updated)
        }
        saveSlots(current)
        return current
    }

    fun dissolveFolder(position: SlotPosition): Map<SlotPosition, ShortcutSlot> {
        val current = loadSlots().toMutableMap()
        val existing = current[position] ?: return current
        if (!existing.isFolder) return current
        val first = existing.folderItems.firstOrNull()
        current[position] = if (first != null) {
            ShortcutSlot(
                position = position,
                packageName = first.packageName,
                activityName = first.activityName
            )
        } else {
            ShortcutSlot(position)
        }
        saveSlots(current)
        return current
    }

    fun getHiddenPackages(): Set<String> {
        val raw = prefs.getString(KEY_HIDDEN_PACKAGES, null) ?: return emptySet()
        return try {
            val arr = JSONArray(raw)
            val set = LinkedHashSet<String>(arr.length())
            for (i in 0 until arr.length()) {
                val pkg = arr.optString(i).trim()
                if (pkg.isNotEmpty()) set.add(pkg)
            }
            set
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun setHiddenPackages(packages: Collection<String>) {
        val clean = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        prefs.edit().putString(KEY_HIDDEN_PACKAGES, JSONArray(clean).toString()).apply()
    }

    fun hideApp(packageName: String): Set<String> {
        val clean = packageName.trim()
        if (clean.isEmpty()) return getHiddenPackages()
        val updated = getHiddenPackages().toMutableSet().apply { add(clean) }
        setHiddenPackages(updated)
        return updated
    }

    fun unhideApp(packageName: String): Set<String> {
        val clean = packageName.trim()
        val updated = getHiddenPackages().toMutableSet().apply { remove(clean) }
        setHiddenPackages(updated)
        return updated
    }

    fun isNotificationBadgesEnabled(): Boolean {
        return prefs.getBoolean(KEY_NOTIFICATION_BADGES_ENABLED, true)
    }

    fun setNotificationBadgesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFICATION_BADGES_ENABLED, enabled).apply()
    }

    fun isHudClockWidgetEnabled(): Boolean {
        return prefs.getBoolean(KEY_HUD_WIDGET_CLOCK_ENABLED, false)
    }

    fun setHudClockWidgetEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HUD_WIDGET_CLOCK_ENABLED, enabled).apply()
    }

    fun isHudBatteryWidgetEnabled(): Boolean {
        return prefs.getBoolean(KEY_HUD_WIDGET_BATTERY_ENABLED, false)
    }

    fun setHudBatteryWidgetEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HUD_WIDGET_BATTERY_ENABLED, enabled).apply()
    }

    fun isHudMediaWidgetEnabled(): Boolean {
        return prefs.getBoolean(KEY_HUD_WIDGET_MEDIA_ENABLED, false)
    }

    fun setHudMediaWidgetEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HUD_WIDGET_MEDIA_ENABLED, enabled).apply()
    }

    fun getAppLanguage(): HilmLanguageId {
        return HilmLanguageId.fromPrefValue(prefs.getString(KEY_APP_LANGUAGE, HilmLanguageId.SYSTEM.prefValue))
    }

    fun setAppLanguage(language: HilmLanguageId) {
        prefs.edit().putString(KEY_APP_LANGUAGE, language.prefValue).apply()
    }

    fun isCommandPtFallbackEnabled(): Boolean {
        return prefs.getBoolean(KEY_COMMAND_PT_FALLBACK, false)
    }

    fun setCommandPtFallbackEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_COMMAND_PT_FALLBACK, enabled).apply()
    }

    fun getRecentPackages(): List<String> {
        val raw = prefs.getString(KEY_RECENT_PACKAGES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optString(i).takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun recordRecentPackage(packageName: String) {
        if (packageName.isBlank()) return
        val updated = (listOf(packageName) + getRecentPackages().filter { it != packageName }).take(5)
        prefs.edit().putString(KEY_RECENT_PACKAGES, JSONArray(updated).toString()).apply()
    }

    fun exportBackupJson(): String {
        val slotsObj = JSONObject()
        val loaded = loadSlots()
        SlotPosition.values().forEach { pos ->
            val slot = loaded[pos] ?: ShortcutSlot(pos)
            slotsObj.put(
                pos.id,
                JSONObject().apply {
                    put("slotId", pos.id)
                    put("packageName", slot.packageName ?: JSONObject.NULL)
                    if (!slot.activityName.isNullOrBlank()) put("activityName", slot.activityName)
                    if (!slot.customLabel.isNullOrBlank()) put("customLabel", slot.customLabel)
                    if (!slot.customIconUri.isNullOrBlank()) put("customIconUri", slot.customIconUri)
                    if (slot.folderItems.isNotEmpty()) {
                        put("folderItems", folderItemsToJson(slot.folderItems))
                    }
                }
            )
        }
        val transition = getTransitionConfig()
        val theme = getLauncherTheme()
        val snippetsArr = JSONArray()
        getKeyboardSnippets().forEach { s ->
            snippetsArr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("trigger", s.trigger)
                    put("text", s.text)
                }
            )
        }
        val appRulesObj = JSONObject()
        getKeyboardAppRules().forEach { (pkg, style) ->
            appRulesObj.put(pkg, style)
        }
        val aliasesObj = JSONObject()
        getAppAliases().forEach { (pkg, aliases) ->
            aliasesObj.put(pkg, JSONArray(aliases))
        }
        val gesturesObj = JSONObject().apply {
            put("swipeUp", getGestureAction(GESTURE_SWIPE_UP))
            put("swipeDown", getGestureAction(GESTURE_SWIPE_DOWN))
            put("doubleTap", getGestureAction(GESTURE_DOUBLE_TAP))
            put("coreLongPress", getGestureAction(GESTURE_CORE_LONG_PRESS))
        }
        val hudAccentObj = JSONObject().apply {
            put("enabled", isHudCustomAccentEnabled())
            put("primaryHex", getHudPrimaryAccentHex())
            put("secondaryHex", getHudSecondaryAccentHex())
            put("glowIntensity", getHudGlowIntensity())
        }
        return JSONObject().apply {
            put("schema", "nosso_universo_layout_v2")
            put("exportedAtMillis", System.currentTimeMillis())
            put(
                "themeId",
                when (theme) {
                    THEME_LUNA -> "luna-entre-luz-e-sombra"
                    THEME_MAYA -> "maya-holographic-presence"
                    THEME_IRIS -> "iris-lumen"
                    THEME_HAGALEL -> "hagalel-protocolo-tatico"
                    THEME_AURA_QUARTZ -> "aura-quartz-rose-crystal"
                    THEME_FLORA_ETEREA -> "flora-eterea-bioluminescent"
                    THEME_KINTSUGI_LUNAR -> "kintsugi-lunar-porcelain"
                    THEME_RELOJOARIA_ASTRAL -> "relojoaria-astral-horology"
                    else -> "default"
                }
            )
            put("launcherTheme", theme)
            put("activeWallpaperId", getActiveWallpaperId() ?: "")
            put("useSystemWallpaper", isUseSystemWallpaper())
            put("showMainCore", isMainCoreVisible())
            put("iriunayaEntityHudEnabled", isIriunayaEntityHudEnabled())
            put("coreSkinId", getSelectedCoreSkinId())
            put("coreSkinHudColorMode", getCoreSkinHudColorMode().prefValue)
            put("coreSizeMode", getCoreSizeMode().prefValue)
            val skinSizeModesObj = JSONObject()
            getAllCoreSkinSizeModes().forEach { (skinId, mode) ->
                skinSizeModesObj.put(skinId, mode.prefValue)
            }
            put("coreSkinSizeModes", skinSizeModesObj)
            put("appLanguage", getAppLanguage().prefValue)
            put("commandPtFallback", isCommandPtFallbackEnabled())
            put("iconPack", getSelectedIconPackId())
            put("panelOpacity", getPanelOpacityPercent())
            put("notificationBadgesEnabled", isNotificationBadgesEnabled())
            put("hiddenPackages", JSONArray(getHiddenPackages().toList()))
            put("recentPackages", JSONArray(getRecentPackages()))
            put("appAliases", aliasesObj)
            put("keyboardStyle", getKeyboardStyle())
            put("keyboardKeyShape", getKeyboardKeyShape())
            put("keyboardAutocorrect", isKeyboardAutocorrectEnabled())
            put("keyboardPressEffect", isKeyboardPressEffectEnabled())
            put("keyboardDedicatedCedilla", isKeyboardDedicatedCedillaEnabled())
            put("keyboardTranslatorPair", getKeyboardTranslatorPairId())
            put("keyboardSnippets", snippetsArr)
            put("keyboardNightAdaptive", isKeyboardNightAdaptiveEnabled())
            put("keyboardNightStyle", getKeyboardNightStyle())
            put("keyboardAppRules", appRulesObj)
            put("gestures", gesturesObj)
            put("hudAccent", hudAccentObj)
            put(
                "hudWidgets",
                JSONObject().apply {
                    put("clockEnabled", isHudClockWidgetEnabled())
                    put("batteryEnabled", isHudBatteryWidgetEnabled())
                    put("mediaEnabled", isHudMediaWidgetEnabled())
                }
            )
            put(
                "transition",
                JSONObject().apply {
                    put("enabled", transition.enabled)
                    put("effect", transition.effect.id)
                    put("durationMs", transition.durationMs)
                }
            )
            put("slots", slotsObj)
        }.toString(2)
    }

    fun importBackupJson(rawJson: String): Boolean {
        return try {
            val root = JSONObject(rawJson)
            val current = SlotPosition.values().associateWith { ShortcutSlot(it) }.toMutableMap()
            val slotsNode = root.opt("slots")
            when (slotsNode) {
                is JSONObject -> {
                    SlotPosition.values().forEach { pos ->
                        val item = slotsNode.optJSONObject(pos.id) ?: return@forEach
                        val folderList = parseFolderItems(item.optJSONArray("folderItems"))
                        current[pos] = ShortcutSlot(
                            position = pos,
                            packageName = item.optString("packageName").takeIf {
                                it.isNotBlank() && it != "null"
                            },
                            activityName = item.optString("activityName").takeIf { it.isNotBlank() },
                            customLabel = item.optString("customLabel").takeIf { it.isNotBlank() },
                            customIconUri = item.optString("customIconUri").takeIf { it.isNotBlank() },
                            folderItems = folderList
                        )
                    }
                }
                is JSONArray -> {
                    for (i in 0 until slotsNode.length()) {
                        val item = slotsNode.optJSONObject(i) ?: continue
                        val pos = SlotPosition.fromId(item.optString("position")) ?: continue
                        val folderList = parseFolderItems(item.optJSONArray("folderItems"))
                        current[pos] = ShortcutSlot(
                            position = pos,
                            packageName = item.optString("packageName").takeIf {
                                it.isNotBlank() && it != "null"
                            },
                            activityName = item.optString("activityName").takeIf { it.isNotBlank() },
                            customLabel = item.optString("customLabel").takeIf { it.isNotBlank() },
                            customIconUri = item.optString("customIconUri").takeIf { it.isNotBlank() },
                            folderItems = folderList
                        )
                    }
                }
                else -> return false
            }

            saveSlots(current)
            if (root.has("panelOpacity")) {
                setPanelOpacityPercent(root.optInt("panelOpacity", 78))
            }
            if (root.has("notificationBadgesEnabled")) {
                setNotificationBadgesEnabled(root.optBoolean("notificationBadgesEnabled", true))
            }
            val hiddenNode = root.optJSONArray("hiddenPackages")
            if (hiddenNode != null) {
                val hiddenList = (0 until hiddenNode.length()).mapNotNull { idx ->
                    hiddenNode.optString(idx).trim().takeIf { it.isNotEmpty() && it != "null" }
                }
                setHiddenPackages(hiddenList)
            }
            val recentNode = root.optJSONArray("recentPackages")
            if (recentNode != null) {
                val recents = (0 until recentNode.length()).mapNotNull { idx ->
                    recentNode.optString(idx).trim().takeIf { it.isNotEmpty() && it != "null" }
                }.take(5)
                prefs.edit().putString(KEY_RECENT_PACKAGES, JSONArray(recents).toString()).apply()
            }
            val aliasesNode = root.optJSONObject("appAliases")
            if (aliasesNode != null) {
                val cleanedAliases = JSONObject()
                val keys = aliasesNode.keys()
                while (keys.hasNext()) {
                    val pkg = keys.next().trim()
                    val arr = aliasesNode.optJSONArray(pkg) ?: continue
                    val list = (0 until arr.length()).mapNotNull { idx ->
                        arr.optString(idx).trim().takeIf { it.isNotEmpty() }
                    }.distinct().take(8)
                    if (pkg.isNotEmpty() && list.isNotEmpty()) {
                        cleanedAliases.put(pkg, JSONArray(list))
                    }
                }
                prefs.edit().putString(KEY_APP_ALIASES, cleanedAliases.toString()).apply()
            }
            val importedThemeRaw = root.optString("themeId")
                .ifBlank { root.optString("launcherTheme") }
            if (importedThemeRaw.isNotBlank()) {
                val mappedTheme = when (importedThemeRaw.lowercase()) {
                    "luna-entre-luz-e-sombra", "luna_entre_luz_e_sombra", THEME_LUNA -> THEME_LUNA
                    "maya-holographic-presence", "maya_holographic_presence", THEME_MAYA -> THEME_MAYA
                    "iris-lumen", "iris-lumen-holographic-presence", "iris_lumen_holographic_presence", "iris", THEME_IRIS -> THEME_IRIS
                    "hagalel-protocolo-tatico", "hagalel_protocolo_tatico", "hagalel-tatico", "hagalel", THEME_HAGALEL -> THEME_HAGALEL
                    "aura-quartz-rose-crystal", "aura_quartz_rose_crystal", "aura-quartz", "aura_quartz", "aura quartz", THEME_AURA_QUARTZ -> THEME_AURA_QUARTZ
                    "flora-eterea-bioluminescent", "flora_eterea_bioluminescent", "flora-eterea", "flora_eterea", "flora eterea", "flora", THEME_FLORA_ETEREA -> THEME_FLORA_ETEREA
                    "kintsugi-lunar-porcelain", "kintsugi_lunar_porcelain", "kintsugi-lunar", "kintsugi_lunar", "kintsugi lunar", "kintsugi", THEME_KINTSUGI_LUNAR -> THEME_KINTSUGI_LUNAR
                    "relojoaria-astral-horology", "relojoaria_astral_horology", "relojoaria-astral", "relojoaria_astral", "relojoaria astral", "astral-horology", "astral_horology", THEME_RELOJOARIA_ASTRAL -> THEME_RELOJOARIA_ASTRAL
                    else -> THEME_DEFAULT
                }
                setLauncherTheme(mappedTheme)
            }
            if (root.has("activeWallpaperId")) {
                setActiveWallpaperId(root.optString("activeWallpaperId"))
            } else {
                setActiveWallpaperId(null)
            }
            if (root.has("useSystemWallpaper")) {
                setUseSystemWallpaper(root.optBoolean("useSystemWallpaper", false))
            }
            if (root.has("showMainCore")) {
                setMainCoreVisible(root.optBoolean("showMainCore", true))
            } else {
                setMainCoreVisible(true)
            }
            if (root.has("iriunayaEntityHudEnabled")) {
                setIriunayaEntityHudEnabled(root.optBoolean("iriunayaEntityHudEnabled", true))
            } else {
                setIriunayaEntityHudEnabled(true)
            }
            if (root.has("coreSkinId")) {
                setSelectedCoreSkinId(root.optString("coreSkinId", CORE_SKIN_AUTO))
            } else {
                setSelectedCoreSkinId(CORE_SKIN_AUTO)
            }
            if (root.has("coreSkinHudColorMode")) {
                setCoreSkinHudColorMode(
                    CoreSkinHudColorMode.fromPrefValue(root.optString("coreSkinHudColorMode"))
                )
            } else {
                setCoreSkinHudColorMode(CoreSkinHudColorMode.ORIGINAL)
            }
            if (root.has("coreSizeMode")) {
                setCoreSizeMode(CoreSizeMode.fromPrefValue(root.optString("coreSizeMode")))
            } else {
                setCoreSizeMode(CoreSizeMode.COMPACT)
            }
            val skinSizeModesNode = root.optJSONObject("coreSkinSizeModes")
            if (skinSizeModesNode != null) {
                val parsedModes = LinkedHashMap<String, CoreSizeMode>()
                val keys = skinSizeModesNode.keys()
                while (keys.hasNext()) {
                    val skinId = keys.next().trim()
                    if (skinId.isNotEmpty() && !CoreSkinManager.isRetiredSkinId(skinId)) {
                        parsedModes[skinId] = CoreSizeMode.fromPrefValue(skinSizeModesNode.optString(skinId))
                    }
                }
                saveAllCoreSkinSizeModes(parsedModes)
            }
            val importedPack = root.optString("iconPack")
            if (importedPack.isNotBlank()) {
                val mappedPack = when (importedPack) {
                    "hilm-artifacts", IconPackInfo.LEGACY_STYLE_HILM_ARTIFACTS -> IconPackInfo.STYLE_HILM_ARTIFACTS
                    "obsidian-core", "obsidian_core" -> IconPackInfo.STYLE_OBSIDIAN_CORE
                    "cyberpunk-holo", "cyberpunk_holo" -> IconPackInfo.STYLE_CYBERPUNK_HOLO
                    "tron-neon", "tron_neon" -> IconPackInfo.STYLE_TRON_NEON
                    "plasma-chrome", "plasma_chrome" -> IconPackInfo.STYLE_PLASMA_CHROME
                    "liquid-gold-obsidian", "liquid_gold_obsidian", IconPackInfo.LEGACY_STYLE_LIQUID_GOLD_OBSIDIAN, IconPackInfo.STYLE_LIQUID_GOLD_OBSIDIAN -> IconPackInfo.STYLE_LIQUID_GOLD_OBSIDIAN
                    "aura-rose", "aura_rose", IconPackInfo.STYLE_AURA_ROSE -> IconPackInfo.STYLE_AURA_ROSE
                    "cyber-sakura", "cyber_sakura", IconPackInfo.STYLE_CYBER_SAKURA -> IconPackInfo.STYLE_CYBER_SAKURA
                    "pearl-ivory", "pearl_ivory", IconPackInfo.STYLE_PEARL_IVORY -> IconPackInfo.STYLE_PEARL_IVORY
                    "heartbeat-pulse", "heartbeat_pulse", IconPackInfo.STYLE_HEARTBEAT_PULSE -> IconPackInfo.STYLE_HEARTBEAT_PULSE
                    "aura-quartz", "aura_quartz", "aura-crystal", "aura_crystal", IconPackInfo.STYLE_AURA_QUARTZ -> IconPackInfo.STYLE_AURA_QUARTZ
                    "flora-bioluminescent", "flora_bioluminescent", "flora-eterea", "flora_eterea", IconPackInfo.STYLE_FLORA_BIOLUMINESCENT -> IconPackInfo.STYLE_FLORA_BIOLUMINESCENT
                    "kintsugi-lunar", "kintsugi_lunar", "kintsugi-obsidian-gold", "kintsugi_obsidian_gold", IconPackInfo.STYLE_KINTSUGI_LUNAR -> IconPackInfo.STYLE_KINTSUGI_LUNAR
                    "astral-horology", "astral_horology", "relojoaria-astral", "relojoaria_astral", IconPackInfo.STYLE_ASTRAL_HOROLOGY -> IconPackInfo.STYLE_ASTRAL_HOROLOGY
                    "luna-holographic", "luna_holographic", IconPackInfo.STYLE_LUNA_HOLOGRAPHIC -> IconPackInfo.STYLE_HILM_ARTIFACTS
                    "maya-ceramic-gold", "maya_ceramic_gold", IconPackInfo.STYLE_MAYA_CERAMIC_GOLD -> IconPackInfo.STYLE_HILM_ARTIFACTS
                    "titanium-liquid" -> IconPackInfo.ASSET_PACK_PREFIX + "titanium_liquid"
                    "nosso-universo" -> IconPackInfo.STYLE_NOSSO_UNIVERSO
                    "monochrome-hud" -> IconPackInfo.STYLE_MONOCHROME_HUD
                    "system-default" -> IconPackInfo.STYLE_SYSTEM_DEFAULT
                    else -> importedPack
                }
                setSelectedIconPackId(mappedPack)
            }
            val transitionNode = root.optJSONObject("transition")
            if (transitionNode != null) {
                val importedTransition = HilmTransitionConfig(
                    enabled = transitionNode.optBoolean("enabled", true),
                    effect = HilmTransitionEffect.fromId(transitionNode.optString("effect")),
                    durationMs = transitionNode.optInt(
                        "durationMs",
                        HilmTransitionConfig.DEFAULT_DURATION_MS
                    )
                ).sanitized()
                saveTransitionConfig(importedTransition)
            }
            if (root.has("keyboardStyle")) {
                setKeyboardStyle(normalizeKeyboardStyle(root.optString("keyboardStyle"), allowAuto = true))
            }
            if (root.has("keyboardAutocorrect")) {
                setKeyboardAutocorrectEnabled(root.optBoolean("keyboardAutocorrect", true))
            }
            if (root.has("keyboardKeyShape")) {
                setKeyboardKeyShape(root.optString("keyboardKeyShape", KEY_SHAPE_AUTO))
            }
            if (root.has("keyboardPressEffect")) {
                setKeyboardPressEffectEnabled(root.optBoolean("keyboardPressEffect", true))
            }
            if (root.has("keyboardDedicatedCedilla")) {
                setKeyboardDedicatedCedillaEnabled(root.optBoolean("keyboardDedicatedCedilla", false))
            }
            if (root.has("keyboardTranslatorPair")) {
                setKeyboardTranslatorPairId(root.optString("keyboardTranslatorPair", "pt_en"))
            }
            val snippetsNode = root.optJSONArray("keyboardSnippets")
            if (snippetsNode != null) {
                val parsedSnippets = mutableListOf<HilmKeyboardSnippet>()
                for (i in 0 until snippetsNode.length()) {
                    val item = snippetsNode.optJSONObject(i) ?: continue
                    val trigger = sanitizeSnippetTrigger(item.optString("trigger"))
                    val text = item.optString("text").trim()
                    if (trigger.isNotEmpty() && text.isNotEmpty()) {
                        parsedSnippets.add(
                            HilmKeyboardSnippet(
                                id = item.optString("id").ifBlank { "snip_${UUID.randomUUID()}" },
                                trigger = trigger,
                                text = text
                            )
                        )
                    }
                }
                saveKeyboardSnippets(parsedSnippets)
            }
            if (root.has("keyboardNightAdaptive")) {
                setKeyboardNightAdaptiveEnabled(root.optBoolean("keyboardNightAdaptive", false))
            }
            if (root.has("keyboardNightStyle")) {
                setKeyboardNightStyle(root.optString("keyboardNightStyle", KEYBOARD_STYLE_OBSIDIAN))
            }
            val rulesNode = root.optJSONObject("keyboardAppRules")
            if (rulesNode != null) {
                val mapped = LinkedHashMap<String, String>()
                val keys = rulesNode.keys()
                while (keys.hasNext()) {
                    val pkg = keys.next().trim()
                    val style = normalizeKeyboardStyle(rulesNode.optString(pkg), allowAuto = false)
                    if (pkg.isNotEmpty()) mapped[pkg] = style
                }
                saveKeyboardAppRules(mapped)
            }
            val gesturesNode = root.optJSONObject("gestures")
            if (gesturesNode != null) {
                if (gesturesNode.has("swipeUp")) setGestureAction(GESTURE_SWIPE_UP, gesturesNode.optString("swipeUp"))
                if (gesturesNode.has("swipeDown")) setGestureAction(GESTURE_SWIPE_DOWN, gesturesNode.optString("swipeDown"))
                if (gesturesNode.has("doubleTap")) setGestureAction(GESTURE_DOUBLE_TAP, gesturesNode.optString("doubleTap"))
                if (gesturesNode.has("coreLongPress")) setGestureAction(GESTURE_CORE_LONG_PRESS, gesturesNode.optString("coreLongPress"))
            }
            val accentNode = root.optJSONObject("hudAccent")
            if (accentNode != null) {
                if (accentNode.has("enabled")) setHudCustomAccentEnabled(accentNode.optBoolean("enabled", false))
                if (accentNode.has("primaryHex")) setHudPrimaryAccentHex(accentNode.optString("primaryHex", DEFAULT_PRIMARY_ACCENT_HEX))
                if (accentNode.has("secondaryHex")) setHudSecondaryAccentHex(accentNode.optString("secondaryHex", DEFAULT_SECONDARY_ACCENT_HEX))
                if (accentNode.has("glowIntensity")) setHudGlowIntensity(accentNode.optInt("glowIntensity", 68))
            }
            val widgetsNode = root.optJSONObject("hudWidgets")
            if (widgetsNode != null) {
                if (widgetsNode.has("clockEnabled")) setHudClockWidgetEnabled(widgetsNode.optBoolean("clockEnabled", false))
                if (widgetsNode.has("batteryEnabled")) setHudBatteryWidgetEnabled(widgetsNode.optBoolean("batteryEnabled", false))
                if (widgetsNode.has("mediaEnabled")) setHudMediaWidgetEnabled(widgetsNode.optBoolean("mediaEnabled", false))
            }
            if (root.has("appLanguage")) {
                setAppLanguage(HilmLanguageId.fromPrefValue(root.optString("appLanguage")))
            }
            if (root.has("commandPtFallback")) {
                setCommandPtFallbackEnabled(root.optBoolean("commandPtFallback", false))
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getLauncherTheme(): String {
        val raw = prefs.getString(KEY_LAUNCHER_THEME, THEME_DEFAULT) ?: THEME_DEFAULT
        return when (raw) {
            THEME_LUNA, "luna-entre-luz-e-sombra" -> THEME_LUNA
            THEME_MAYA, "maya-holographic-presence", "maya_holographic_presence" -> THEME_MAYA
            THEME_IRIS, "iris-lumen", "iris-lumen-holographic-presence", "iris_lumen_holographic_presence" -> THEME_IRIS
            THEME_HAGALEL, "hagalel-protocolo-tatico", "hagalel-tatico", "hagalel" -> THEME_HAGALEL
            THEME_AURA_QUARTZ, "aura-quartz-rose-crystal", "aura_quartz_rose_crystal", "aura-quartz", "aura_quartz" -> THEME_AURA_QUARTZ
            THEME_FLORA_ETEREA, "flora-eterea-bioluminescent", "flora_eterea_bioluminescent", "flora-eterea", "flora_eterea", "flora eterea", "flora" -> THEME_FLORA_ETEREA
            THEME_KINTSUGI_LUNAR, "kintsugi-lunar-porcelain", "kintsugi_lunar_porcelain", "kintsugi-lunar", "kintsugi_lunar", "kintsugi lunar", "kintsugi" -> THEME_KINTSUGI_LUNAR
            THEME_RELOJOARIA_ASTRAL, "relojoaria-astral-horology", "relojoaria_astral_horology", "relojoaria-astral", "relojoaria_astral", "relojoaria astral", "astral-horology", "astral_horology" -> THEME_RELOJOARIA_ASTRAL
            else -> THEME_DEFAULT
        }
    }

    fun setLauncherTheme(themeId: String) {
        val clean = when (themeId) {
            THEME_LUNA, "luna-entre-luz-e-sombra" -> THEME_LUNA
            THEME_MAYA, "maya-holographic-presence", "maya_holographic_presence" -> THEME_MAYA
            THEME_IRIS, "iris-lumen", "iris-lumen-holographic-presence", "iris_lumen_holographic_presence" -> THEME_IRIS
            THEME_HAGALEL, "hagalel-protocolo-tatico", "hagalel-tatico", "hagalel" -> THEME_HAGALEL
            THEME_AURA_QUARTZ, "aura-quartz-rose-crystal", "aura_quartz_rose_crystal", "aura-quartz", "aura_quartz" -> THEME_AURA_QUARTZ
            THEME_FLORA_ETEREA, "flora-eterea-bioluminescent", "flora_eterea_bioluminescent", "flora-eterea", "flora_eterea", "flora eterea", "flora" -> THEME_FLORA_ETEREA
            THEME_KINTSUGI_LUNAR, "kintsugi-lunar-porcelain", "kintsugi_lunar_porcelain", "kintsugi-lunar", "kintsugi_lunar", "kintsugi lunar", "kintsugi" -> THEME_KINTSUGI_LUNAR
            THEME_RELOJOARIA_ASTRAL, "relojoaria-astral-horology", "relojoaria_astral_horology", "relojoaria-astral", "relojoaria_astral", "relojoaria astral", "astral-horology", "astral_horology" -> THEME_RELOJOARIA_ASTRAL
            else -> THEME_DEFAULT
        }
        prefs.edit().putString(KEY_LAUNCHER_THEME, clean).apply()
    }

    fun isMainCoreVisible(): Boolean {
        return prefs.getBoolean(KEY_SHOW_MAIN_CORE, true)
    }

    fun setMainCoreVisible(visible: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_MAIN_CORE, visible).apply()
    }

    fun isIriunayaEntityHudEnabled(): Boolean {
        return prefs.getBoolean(KEY_IRIUNAYA_ENTITY_HUD_ENABLED, true)
    }

    fun setIriunayaEntityHudEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_IRIUNAYA_ENTITY_HUD_ENABLED, enabled).apply()
    }

    fun getThemeWallpaperConfig(themeId: String): ThemeWallpaperConfig? {
        val clean = ThemeWallpaperManager.normalizeThemeId(themeId)
        val raw = prefs.getString(KEY_THEME_WALLPAPERS, null) ?: return null
        return try {
            val root = JSONObject(raw)
            val entry = root.optJSONObject(clean) ?: return null
            val path = entry.optString("filePath").trim()
            if (path.isEmpty() || !java.io.File(path).exists()) return null
            ThemeWallpaperConfig(
                themeId = clean,
                filePath = path,
                zoom = entry.optDouble("zoom", 1.0).toFloat()
                    .coerceIn(ThemeWallpaperManager.MIN_ZOOM, ThemeWallpaperManager.MAX_ZOOM),
                panX = entry.optDouble("panX", 0.0).toFloat().coerceIn(-1f, 1f),
                panY = entry.optDouble("panY", 0.0).toFloat().coerceIn(-1f, 1f)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun setThemeWallpaperConfig(config: ThemeWallpaperConfig) {
        val clean = ThemeWallpaperManager.normalizeThemeId(config.themeId)
        val root = try {
            val existing = prefs.getString(KEY_THEME_WALLPAPERS, null)
            if (existing.isNullOrBlank()) JSONObject() else JSONObject(existing)
        } catch (_: Exception) {
            JSONObject()
        }
        root.put(
            clean,
            JSONObject().apply {
                put("filePath", config.filePath)
                put("zoom", config.zoom.coerceIn(ThemeWallpaperManager.MIN_ZOOM, ThemeWallpaperManager.MAX_ZOOM).toDouble())
                put("panX", config.panX.coerceIn(-1f, 1f).toDouble())
                put("panY", config.panY.coerceIn(-1f, 1f).toDouble())
            }
        )
        prefs.edit().putString(KEY_THEME_WALLPAPERS, root.toString()).apply()
    }

    fun clearThemeWallpaper(themeId: String) {
        val clean = ThemeWallpaperManager.normalizeThemeId(themeId)
        val existing = prefs.getString(KEY_THEME_WALLPAPERS, null) ?: return
        try {
            val root = JSONObject(existing)
            if (root.has(clean)) {
                root.remove(clean)
                prefs.edit().putString(KEY_THEME_WALLPAPERS, root.toString()).apply()
            }
        } catch (_: Exception) {
        }
    }

    fun hasCustomThemeWallpaper(themeId: String): Boolean {
        return getThemeWallpaperConfig(themeId) != null
    }

    fun getActiveWallpaperId(): String? {
        return WallpaperCatalog.normalizeId(prefs.getString(KEY_ACTIVE_WALLPAPER_ID, null))
    }

    fun setActiveWallpaperId(wallpaperId: String?) {
        val clean = WallpaperCatalog.normalizeId(wallpaperId)
        val editor = prefs.edit()
        if (clean == null) {
            editor.remove(KEY_ACTIVE_WALLPAPER_ID)
        } else {
            editor.putString(KEY_ACTIVE_WALLPAPER_ID, clean)
            editor.putBoolean(KEY_USE_SYSTEM_WALLPAPER, false)
        }
        editor.apply()
    }

    fun isUseSystemWallpaper(): Boolean {
        return prefs.getBoolean(KEY_USE_SYSTEM_WALLPAPER, false)
    }

    fun setUseSystemWallpaper(enabled: Boolean) {
        val editor = prefs.edit().putBoolean(KEY_USE_SYSTEM_WALLPAPER, enabled)
        if (enabled) {
            editor.remove(KEY_ACTIVE_WALLPAPER_ID)
        }
        editor.apply()
    }

    fun restoreSystemDefaultWallpaper() {
        setUseSystemWallpaper(true)
    }

    private fun normalizeCoreSkinId(skinId: String?): String {
        val clean = skinId?.trim().orEmpty()
        return if (clean.isEmpty() || CoreSkinManager.isRetiredSkinId(clean)) {
            CORE_SKIN_AUTO
        } else {
            clean
        }
    }

    fun getSelectedCoreSkinId(): String {
        return normalizeCoreSkinId(prefs.getString(KEY_CORE_SKIN_ID, CORE_SKIN_AUTO))
    }

    fun setSelectedCoreSkinId(skinId: String?) {
        prefs.edit().putString(KEY_CORE_SKIN_ID, normalizeCoreSkinId(skinId)).apply()
    }

    fun getCoreSkinHudColorMode(): CoreSkinHudColorMode {
        return CoreSkinHudColorMode.fromPrefValue(
            prefs.getString(KEY_CORE_SKIN_HUD_COLOR_MODE, CoreSkinHudColorMode.ORIGINAL.prefValue)
        )
    }

    fun setCoreSkinHudColorMode(mode: CoreSkinHudColorMode) {
        prefs.edit().putString(KEY_CORE_SKIN_HUD_COLOR_MODE, mode.prefValue).apply()
    }

    fun getCoreSizeMode(): CoreSizeMode {
        return CoreSizeMode.fromPrefValue(
            prefs.getString(KEY_CORE_SIZE_MODE, CoreSizeMode.COMPACT.prefValue)
        )
    }

    fun setCoreSizeMode(mode: CoreSizeMode) {
        prefs.edit().putString(KEY_CORE_SIZE_MODE, mode.prefValue).apply()
    }

    fun getAllCoreSkinSizeModes(): Map<String, CoreSizeMode> {
        val raw = prefs.getString(KEY_CORE_SKIN_SIZE_MODES, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val result = LinkedHashMap<String, CoreSizeMode>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val skinId = keys.next().trim()
                if (skinId.isNotEmpty() && !CoreSkinManager.isRetiredSkinId(skinId)) {
                    result[skinId] = CoreSizeMode.fromPrefValue(obj.optString(skinId))
                }
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun saveAllCoreSkinSizeModes(modes: Map<String, CoreSizeMode>) {
        val obj = JSONObject()
        modes.forEach { (skinId, mode) ->
            val cleanId = skinId.trim()
            if (cleanId.isNotEmpty() && !CoreSkinManager.isRetiredSkinId(cleanId)) {
                obj.put(cleanId, mode.prefValue)
            }
        }
        prefs.edit().putString(KEY_CORE_SKIN_SIZE_MODES, obj.toString()).apply()
    }

    fun getCoreSizeModeForSkin(skinId: String?): CoreSizeMode {
        val cleanId = normalizeCoreSkinId(skinId)
        return getAllCoreSkinSizeModes()[cleanId] ?: getCoreSizeMode()
    }

    fun setCoreSizeModeForSkin(skinId: String?, mode: CoreSizeMode) {
        val cleanId = normalizeCoreSkinId(skinId)
        if (cleanId == CORE_SKIN_AUTO) {
            setCoreSizeMode(mode)
            val current = getAllCoreSkinSizeModes().toMutableMap()
            current[CORE_SKIN_AUTO] = mode
            saveAllCoreSkinSizeModes(current)
            return
        }
        val current = getAllCoreSkinSizeModes().toMutableMap()
        current[cleanId] = mode
        saveAllCoreSkinSizeModes(current)
    }

    fun clearCoreSizeModeForSkin(skinId: String?) {
        val cleanId = skinId?.trim().orEmpty()
        if (cleanId.isEmpty() || cleanId == CORE_SKIN_AUTO) return
        val current = getAllCoreSkinSizeModes().toMutableMap()
        if (current.remove(cleanId) != null) {
            saveAllCoreSkinSizeModes(current)
        }
    }

    fun getSelectedIconPackId(): String {
        val raw = prefs.getString(KEY_ICON_PACK, IconPackInfo.STYLE_HILM_ARTIFACTS)
            ?: IconPackInfo.STYLE_HILM_ARTIFACTS
        return when (raw) {
            IconPackInfo.LEGACY_STYLE_HILM_ARTIFACTS,
            "hilm-artifacts",
            IconPackInfo.STYLE_LUNA_HOLOGRAPHIC,
            "luna-holographic",
            "luna_holographic",
            IconPackInfo.STYLE_MAYA_CERAMIC_GOLD,
            "maya-ceramic-gold",
            "maya_ceramic_gold" -> IconPackInfo.STYLE_HILM_ARTIFACTS
            else -> raw
        }
    }

    fun setSelectedIconPackId(id: String) {
        val clean = when (id) {
            IconPackInfo.STYLE_LUNA_HOLOGRAPHIC,
            "luna-holographic",
            "luna_holographic",
            IconPackInfo.STYLE_MAYA_CERAMIC_GOLD,
            "maya-ceramic-gold",
            "maya_ceramic_gold" -> IconPackInfo.STYLE_HILM_ARTIFACTS
            else -> id
        }
        prefs.edit().putString(KEY_ICON_PACK, clean).apply()
    }

    fun getPanelOpacityPercent(): Int {
        return prefs.getInt(KEY_PANEL_OPACITY, 78).coerceIn(25, 95)
    }

    fun setPanelOpacityPercent(percent: Int) {
        prefs.edit().putInt(KEY_PANEL_OPACITY, percent.coerceIn(25, 95)).apply()
    }

    fun getTransitionConfig(): HilmTransitionConfig {
        val enabled = prefs.getBoolean(KEY_TRANSITION_ENABLED, true)
        val effect = HilmTransitionEffect.fromId(prefs.getString(KEY_TRANSITION_EFFECT, null))
        val durationMs = prefs.getInt(
            KEY_TRANSITION_DURATION_MS,
            HilmTransitionConfig.DEFAULT_DURATION_MS
        )
        return HilmTransitionConfig(
            enabled = enabled,
            effect = effect,
            durationMs = durationMs
        ).sanitized()
    }

    fun saveTransitionConfig(config: HilmTransitionConfig) {
        val clean = config.sanitized()
        prefs.edit()
            .putBoolean(KEY_TRANSITION_ENABLED, clean.enabled)
            .putString(KEY_TRANSITION_EFFECT, clean.effect.id)
            .putInt(KEY_TRANSITION_DURATION_MS, clean.durationMs)
            .apply()
    }

    fun isKeyboardAutocorrectEnabled(): Boolean {
        return prefs.getBoolean(KEY_KEYBOARD_AUTOCORRECT, true)
    }

    fun setKeyboardAutocorrectEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEYBOARD_AUTOCORRECT, enabled).apply()
    }

    fun isKeyboardPressEffectEnabled(): Boolean {
        return prefs.getBoolean(KEY_KEYBOARD_PRESS_EFFECT, true)
    }

    fun setKeyboardPressEffectEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEYBOARD_PRESS_EFFECT, enabled).apply()
    }

    fun isKeyboardDedicatedCedillaEnabled(): Boolean {
        return prefs.getBoolean(KEY_KEYBOARD_DEDICATED_CEDILLA, false)
    }

    fun setKeyboardDedicatedCedillaEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEYBOARD_DEDICATED_CEDILLA, enabled).apply()
    }

    fun getKeyboardTranslatorPairId(): String {
        val raw = prefs.getString(KEY_KEYBOARD_TRANSLATOR_PAIR, "pt_en")?.trim().orEmpty()
        return raw.ifEmpty { "pt_en" }
    }

    fun setKeyboardTranslatorPairId(pairId: String) {
        val clean = pairId.trim().ifEmpty { "pt_en" }
        prefs.edit().putString(KEY_KEYBOARD_TRANSLATOR_PAIR, clean).apply()
    }

    fun getKeyboardUnicodeFontId(): String {
        val raw = prefs.getString(KEY_KEYBOARD_UNICODE_FONT, HilmUnicodeFont.NORMAL.id)
        return HilmUnicodeFont.fromId(raw).id
    }

    fun setKeyboardUnicodeFontId(fontId: String) {
        val clean = HilmUnicodeFont.fromId(fontId).id
        prefs.edit().putString(KEY_KEYBOARD_UNICODE_FONT, clean).apply()
    }

    fun getKeyboardStyle(): String {
        val raw = prefs.getString(KEY_KEYBOARD_STYLE, KEYBOARD_STYLE_AUTO) ?: KEYBOARD_STYLE_AUTO
        return when (raw) {
            THEME_DEFAULT,
            THEME_LUNA,
            THEME_MAYA,
            THEME_IRIS,
            THEME_HAGALEL,
            THEME_AURA_QUARTZ,
            THEME_FLORA_ETEREA,
            THEME_KINTSUGI_LUNAR,
            THEME_RELOJOARIA_ASTRAL,
            KEYBOARD_STYLE_IRIS,
            KEYBOARD_STYLE_OBSIDIAN,
            KEYBOARD_STYLE_TRON,
            KEYBOARD_STYLE_TITANIUM,
            KEYBOARD_STYLE_TERMINAL,
            KEYBOARD_STYLE_HEX_HIVE,
            KEYBOARD_STYLE_PIXEL_8BIT,
            KEYBOARD_STYLE_AUTO -> raw
            "luna-entre-luz-e-sombra" -> THEME_LUNA
            "maya-holographic-presence", "maya_holographic_presence" -> THEME_MAYA
            "iris-lumen", "iris-lumen-holographic-presence" -> KEYBOARD_STYLE_IRIS_LUMEN
            "hagalel-protocolo-tatico", "hagalel-tatico", "hagalel" -> THEME_HAGALEL
            "aura-quartz-rose-crystal", "aura_quartz_rose_crystal", "aura-quartz", "aura_quartz" -> THEME_AURA_QUARTZ
            "flora-eterea-bioluminescent", "flora_eterea_bioluminescent", "flora-eterea", "flora_eterea", "flora" -> THEME_FLORA_ETEREA
            "kintsugi-lunar-porcelain", "kintsugi_lunar_porcelain", "kintsugi-lunar", "kintsugi_lunar", "kintsugi lunar", "kintsugi" -> THEME_KINTSUGI_LUNAR
            "relojoaria-astral-horology", "relojoaria_astral_horology", "relojoaria-astral", "relojoaria_astral", "relojoaria astral", "astral-horology", "astral_horology" -> THEME_RELOJOARIA_ASTRAL
            "iris-solar" -> KEYBOARD_STYLE_IRIS
            "obsidiana-stealth" -> KEYBOARD_STYLE_OBSIDIAN
            "hud-tron" -> KEYBOARD_STYLE_TRON
            "titanio-liquido" -> KEYBOARD_STYLE_TITANIUM
            "terminal-retro" -> KEYBOARD_STYLE_TERMINAL
            "colmeia-hexagonal" -> KEYBOARD_STYLE_HEX_HIVE
            "pixel-8bits" -> KEYBOARD_STYLE_PIXEL_8BIT
            else -> KEYBOARD_STYLE_AUTO
        }
    }

    fun setKeyboardStyle(styleId: String) {
        val clean = when (styleId) {
            THEME_DEFAULT -> THEME_DEFAULT
            THEME_LUNA, "luna-entre-luz-e-sombra" -> THEME_LUNA
            THEME_MAYA, "maya-holographic-presence", "maya_holographic_presence" -> THEME_MAYA
            KEYBOARD_STYLE_IRIS_LUMEN, "iris-lumen", "iris-lumen-holographic-presence" -> KEYBOARD_STYLE_IRIS_LUMEN
            THEME_HAGALEL, "hagalel-protocolo-tatico", "hagalel-tatico", "hagalel" -> THEME_HAGALEL
            THEME_AURA_QUARTZ, "aura-quartz-rose-crystal", "aura_quartz_rose_crystal", "aura-quartz", "aura_quartz" -> THEME_AURA_QUARTZ
            THEME_FLORA_ETEREA, "flora-eterea-bioluminescent", "flora_eterea_bioluminescent", "flora-eterea", "flora_eterea", "flora" -> THEME_FLORA_ETEREA
            THEME_KINTSUGI_LUNAR, "kintsugi-lunar-porcelain", "kintsugi_lunar_porcelain", "kintsugi-lunar", "kintsugi_lunar", "kintsugi lunar", "kintsugi" -> THEME_KINTSUGI_LUNAR
            THEME_RELOJOARIA_ASTRAL, "relojoaria-astral-horology", "relojoaria_astral_horology", "relojoaria-astral", "relojoaria_astral", "relojoaria astral", "astral-horology", "astral_horology" -> THEME_RELOJOARIA_ASTRAL
            KEYBOARD_STYLE_IRIS, "iris-solar" -> KEYBOARD_STYLE_IRIS
            KEYBOARD_STYLE_OBSIDIAN, "obsidiana-stealth" -> KEYBOARD_STYLE_OBSIDIAN
            KEYBOARD_STYLE_TRON, "hud-tron" -> KEYBOARD_STYLE_TRON
            KEYBOARD_STYLE_TITANIUM, "titanio-liquido" -> KEYBOARD_STYLE_TITANIUM
            KEYBOARD_STYLE_TERMINAL, "terminal-retro" -> KEYBOARD_STYLE_TERMINAL
            KEYBOARD_STYLE_HEX_HIVE, "colmeia-hexagonal" -> KEYBOARD_STYLE_HEX_HIVE
            KEYBOARD_STYLE_PIXEL_8BIT, "pixel-8bits" -> KEYBOARD_STYLE_PIXEL_8BIT
            else -> KEYBOARD_STYLE_AUTO
        }
        prefs.edit().putString(KEY_KEYBOARD_STYLE, clean).apply()
    }

    fun getEffectiveKeyboardTheme(): String {
        val style = getKeyboardStyle()
        return if (style == KEYBOARD_STYLE_AUTO) getLauncherTheme() else style
    }

    fun getKeyboardKeyShape(): String {
        val raw = prefs.getString(KEY_KEYBOARD_SHAPE, KEY_SHAPE_AUTO) ?: KEY_SHAPE_AUTO
        return when (raw) {
            KEY_SHAPE_ROUNDED,
            KEY_SHAPE_CHAMFERED,
            KEY_SHAPE_PILL,
            KEY_SHAPE_SQUARE,
            KEY_SHAPE_UNDERLINE,
            KEY_SHAPE_HEXAGON,
            KEY_SHAPE_PIXEL,
            KEY_SHAPE_AUTO -> raw
            else -> KEY_SHAPE_AUTO
        }
    }

    fun setKeyboardKeyShape(shapeId: String) {
        val clean = when (shapeId) {
            KEY_SHAPE_ROUNDED,
            KEY_SHAPE_CHAMFERED,
            KEY_SHAPE_PILL,
            KEY_SHAPE_SQUARE,
            KEY_SHAPE_UNDERLINE,
            KEY_SHAPE_HEXAGON,
            KEY_SHAPE_PIXEL -> shapeId
            else -> KEY_SHAPE_AUTO
        }
        prefs.edit().putString(KEY_KEYBOARD_SHAPE, clean).apply()
    }

    fun getClipboardHistoryJson(): String {
        return prefs.getString(KEY_CLIPBOARD_HISTORY, "") ?: ""
    }

    fun saveClipboardHistoryJson(rawJson: String) {
        prefs.edit().putString(KEY_CLIPBOARD_HISTORY, rawJson).apply()
    }

    fun getRecentEmojis(): List<String> {
        val raw = prefs.getString(KEY_RECENT_EMOJIS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                arr.optString(idx).takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun recordRecentEmoji(emoji: String) {
        if (emoji.isBlank()) return
        val updated = (listOf(emoji) + getRecentEmojis().filter { it != emoji }).take(24)
        prefs.edit().putString(KEY_RECENT_EMOJIS, JSONArray(updated).toString()).apply()
    }

    fun getAppAliases(): Map<String, List<String>> {
        val raw = prefs.getString(KEY_APP_ALIASES, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val result = LinkedHashMap<String, List<String>>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val pkg = keys.next()
                val arr = obj.optJSONArray(pkg) ?: continue
                val list = (0 until arr.length()).mapNotNull { idx ->
                    arr.optString(idx).trim().takeIf { it.isNotEmpty() }
                }
                if (list.isNotEmpty()) {
                    result[pkg] = list
                }
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun getAliasesForPackage(packageName: String): List<String> {
        return getAppAliases()[packageName].orEmpty()
    }

    fun setAliasesForPackage(packageName: String, rawCsv: String): Map<String, List<String>> {
        val current = getAppAliases().toMutableMap()
        val parsed = rawCsv.split(',', ';', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(8)

        if (parsed.isEmpty()) {
            current.remove(packageName)
        } else {
            current[packageName] = parsed
        }

        val obj = JSONObject()
        current.forEach { (pkg, aliases) ->
            obj.put(pkg, JSONArray(aliases))
        }
        prefs.edit().putString(KEY_APP_ALIASES, obj.toString()).apply()
        return current
    }

    fun getLearnedSearchMatches(): Map<String, String> {
        val raw = prefs.getString(KEY_SEARCH_TYPO_MAP, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val out = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val queryKey = keys.next()
                val pkg = obj.optString(queryKey)
                if (queryKey.isNotBlank() && pkg.isNotBlank()) {
                    out[queryKey] = pkg
                }
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun recordSearchSelection(rawQuery: String, packageName: String) {
        val norm = HilmCommandEngine.normalize(rawQuery)
        if (norm.length < 2 || packageName.isBlank()) return
        val current = getLearnedSearchMatches().toMutableMap()
        current.remove(norm)
        current[norm] = packageName
        while (current.size > 60) {
            val firstKey = current.keys.firstOrNull() ?: break
            current.remove(firstKey)
        }
        val obj = JSONObject()
        current.forEach { (q, pkg) -> obj.put(q, pkg) }
        prefs.edit().putString(KEY_SEARCH_TYPO_MAP, obj.toString()).apply()
    }

    fun getCurrentTimeBucket(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when {
            hour < 6 -> "madrugada"
            hour < 12 -> "manha"
            hour < 18 -> "tarde"
            else -> "noite"
        }
    }

    fun getTimeBucketScores(): Map<String, Int> {
        val raw = prefs.getString(KEY_TIME_LAUNCH_COUNTS, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val out = LinkedHashMap<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val count = obj.optInt(key, 0)
                if (count > 0) out[key] = count
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun recordTimeLaunch(packageName: String) {
        if (packageName.isBlank()) return
        val key = "${getCurrentTimeBucket()}|$packageName"
        val current = getTimeBucketScores().toMutableMap()
        current[key] = (current[key] ?: 0) + 1
        val obj = JSONObject()
        current.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(KEY_TIME_LAUNCH_COUNTS, obj.toString()).apply()
    }

    fun normalizeKeyboardStyle(styleId: String?, allowAuto: Boolean = true): String {
        val clean = when (styleId?.lowercase()) {
            THEME_DEFAULT, "default" -> THEME_DEFAULT
            THEME_LUNA, "luna-entre-luz-e-sombra", "luna_entre_luz_e_sombra" -> THEME_LUNA
            THEME_MAYA, "maya-holographic-presence", "maya_holographic_presence" -> THEME_MAYA
            THEME_IRIS, KEYBOARD_STYLE_IRIS_LUMEN, "iris-lumen", "iris-lumen-holographic-presence", "iris_lumen_holographic_presence" -> KEYBOARD_STYLE_IRIS_LUMEN
            THEME_HAGALEL, "hagalel-protocolo-tatico", "hagalel-tatico", "hagalel" -> THEME_HAGALEL
            THEME_AURA_QUARTZ, "aura-quartz-rose-crystal", "aura_quartz_rose_crystal", "aura-quartz", "aura_quartz", "aura quartz" -> THEME_AURA_QUARTZ
            THEME_FLORA_ETEREA, "flora-eterea-bioluminescent", "flora_eterea_bioluminescent", "flora-eterea", "flora_eterea", "flora eterea", "flora" -> THEME_FLORA_ETEREA
            THEME_KINTSUGI_LUNAR, "kintsugi-lunar-porcelain", "kintsugi_lunar_porcelain", "kintsugi-lunar", "kintsugi_lunar", "kintsugi lunar", "kintsugi" -> THEME_KINTSUGI_LUNAR
            THEME_RELOJOARIA_ASTRAL, "relojoaria-astral-horology", "relojoaria_astral_horology", "relojoaria-astral", "relojoaria_astral", "relojoaria astral", "astral-horology", "astral_horology" -> THEME_RELOJOARIA_ASTRAL
            KEYBOARD_STYLE_IRIS, "iris-solar" -> KEYBOARD_STYLE_IRIS
            KEYBOARD_STYLE_OBSIDIAN, "obsidiana-stealth" -> KEYBOARD_STYLE_OBSIDIAN
            KEYBOARD_STYLE_TRON, "hud-tron" -> KEYBOARD_STYLE_TRON
            KEYBOARD_STYLE_TITANIUM, "titanio-liquido" -> KEYBOARD_STYLE_TITANIUM
            KEYBOARD_STYLE_TERMINAL, "terminal-retro" -> KEYBOARD_STYLE_TERMINAL
            KEYBOARD_STYLE_HEX_HIVE, "colmeia-hexagonal" -> KEYBOARD_STYLE_HEX_HIVE
            KEYBOARD_STYLE_PIXEL_8BIT, "pixel-8bits", "pixel_8_bits" -> KEYBOARD_STYLE_PIXEL_8BIT
            else -> if (allowAuto) KEYBOARD_STYLE_AUTO else THEME_DEFAULT
        }
        return clean
    }

    fun getKeyboardSnippets(): List<HilmKeyboardSnippet> {
        if (!prefs.contains(KEY_KEYBOARD_SNIPPETS)) {
            val localizedCtx = appContext?.withHilmLocale(this)
            val starter = listOf(
                HilmKeyboardSnippet(
                    id = "snip_pix",
                    trigger = localizedCtx?.getString(R.string.snippet_default_pix_trigger) ?: "pix",
                    text = localizedCtx?.getString(R.string.snippet_default_pix_text) ?: "chave-pix@meudominio.com"
                ),
                HilmKeyboardSnippet(
                    id = "snip_email",
                    trigger = "email",
                    text = localizedCtx?.getString(R.string.snippet_default_email_text) ?: "contato@nossouniverso.app"
                ),
                HilmKeyboardSnippet(
                    id = "snip_ok",
                    trigger = "ok",
                    text = localizedCtx?.getString(R.string.snippet_default_ok_text)
                        ?: "Combinado! Qualquer novidade te aviso por aqui."
                )
            )
            saveKeyboardSnippets(starter)
            return starter
        }
        val raw = prefs.getString(KEY_KEYBOARD_SNIPPETS, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<HilmKeyboardSnippet>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val trigger = sanitizeSnippetTrigger(obj.optString("trigger"))
                val text = obj.optString("text").trim()
                if (trigger.isNotEmpty() && text.isNotEmpty()) {
                    list.add(
                        HilmKeyboardSnippet(
                            id = obj.optString("id").ifBlank { "snip_$i" },
                            trigger = trigger,
                            text = text
                        )
                    )
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveKeyboardSnippets(snippets: List<HilmKeyboardSnippet>) {
        val arr = JSONArray()
        snippets.forEach { s ->
            val cleanTrigger = sanitizeSnippetTrigger(s.trigger)
            val cleanText = s.text.trim()
            if (cleanTrigger.isNotEmpty() && cleanText.isNotEmpty()) {
                arr.put(
                    JSONObject().apply {
                        put("id", s.id.ifBlank { "snip_${UUID.randomUUID()}" })
                        put("trigger", cleanTrigger)
                        put("text", cleanText)
                    }
                )
            }
        }
        prefs.edit().putString(KEY_KEYBOARD_SNIPPETS, arr.toString()).apply()
    }

    fun upsertKeyboardSnippet(trigger: String, text: String, id: String? = null): List<HilmKeyboardSnippet> {
        val cleanTrigger = sanitizeSnippetTrigger(trigger)
        val cleanText = text.trim()
        if (cleanTrigger.isEmpty() || cleanText.isEmpty()) return getKeyboardSnippets()
        val current = getKeyboardSnippets().toMutableList()
        val existingIdx = current.indexOfFirst { (id != null && it.id == id) || it.trigger == cleanTrigger }
        val entry = HilmKeyboardSnippet(
            id = if (existingIdx >= 0) current[existingIdx].id else (id ?: "snip_${UUID.randomUUID()}"),
            trigger = cleanTrigger,
            text = cleanText
        )
        if (existingIdx >= 0) {
            current[existingIdx] = entry
        } else {
            current.add(0, entry)
        }
        saveKeyboardSnippets(current)
        return current
    }

    fun deleteKeyboardSnippet(id: String): List<HilmKeyboardSnippet> {
        val updated = getKeyboardSnippets().filterNot { it.id == id }
        saveKeyboardSnippets(updated)
        return updated
    }

    fun sanitizeSnippetTrigger(raw: String): String {
        val stripped = raw.trim().removePrefix("/").lowercase()
        val sb = StringBuilder()
        for (ch in stripped) {
            if (ch in 'a'..'z' || ch in '0'..'9' || ch == '_' || ch == '-') {
                sb.append(ch)
            }
        }
        return sb.toString().take(20)
    }

    fun isKeyboardNightAdaptiveEnabled(): Boolean {
        return prefs.getBoolean(KEY_KEYBOARD_NIGHT_ADAPTIVE, false)
    }

    fun setKeyboardNightAdaptiveEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEYBOARD_NIGHT_ADAPTIVE, enabled).apply()
    }

    fun getKeyboardNightStyle(): String {
        val raw = prefs.getString(KEY_KEYBOARD_NIGHT_STYLE, KEYBOARD_STYLE_OBSIDIAN)
        return normalizeKeyboardStyle(raw, allowAuto = false)
    }

    fun setKeyboardNightStyle(styleId: String) {
        prefs.edit().putString(KEY_KEYBOARD_NIGHT_STYLE, normalizeKeyboardStyle(styleId, allowAuto = false)).apply()
    }

    fun getKeyboardAppRules(): Map<String, String> {
        val raw = prefs.getString(KEY_KEYBOARD_APP_RULES, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val result = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val pkg = keys.next().trim()
                val style = normalizeKeyboardStyle(obj.optString(pkg), allowAuto = false)
                if (pkg.isNotEmpty()) {
                    result[pkg] = style
                }
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun saveKeyboardAppRules(rules: Map<String, String>) {
        val obj = JSONObject()
        rules.forEach { (pkg, style) ->
            if (pkg.isNotBlank()) obj.put(pkg.trim(), normalizeKeyboardStyle(style, allowAuto = false))
        }
        prefs.edit().putString(KEY_KEYBOARD_APP_RULES, obj.toString()).apply()
    }

    fun setKeyboardAppRule(packageName: String, styleId: String): Map<String, String> {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return getKeyboardAppRules()
        val current = getKeyboardAppRules().toMutableMap()
        current[pkg] = normalizeKeyboardStyle(styleId, allowAuto = false)
        saveKeyboardAppRules(current)
        return current
    }

    fun removeKeyboardAppRule(packageName: String): Map<String, String> {
        val current = getKeyboardAppRules().toMutableMap()
        current.remove(packageName)
        saveKeyboardAppRules(current)
        return current
    }

    fun resolveEffectiveKeyboardThemeForPackage(
        packageName: String?,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): String {
        if (!packageName.isNullOrBlank()) {
            val appRule = getKeyboardAppRules()[packageName]
            if (!appRule.isNullOrBlank()) {
                return appRule
            }
        }
        if (isKeyboardNightAdaptiveEnabled() && (hourOfDay >= 20 || hourOfDay < 6)) {
            return getKeyboardNightStyle()
        }
        return getEffectiveKeyboardTheme()
    }

    fun getGestureAction(trigger: String): String {
        val defaultAction = when (trigger) {
            GESTURE_SWIPE_UP -> ACTION_COMMAND_HUD
            GESTURE_SWIPE_DOWN -> ACTION_NOTIFICATIONS
            GESTURE_DOUBLE_TAP -> ACTION_COMMAND_HUD
            GESTURE_CORE_LONG_PRESS -> ACTION_SETTINGS
            else -> ACTION_NONE
        }
        val key = when (trigger) {
            GESTURE_SWIPE_UP -> KEY_GESTURE_SWIPE_UP
            GESTURE_SWIPE_DOWN -> KEY_GESTURE_SWIPE_DOWN
            GESTURE_DOUBLE_TAP -> KEY_GESTURE_DOUBLE_TAP
            GESTURE_CORE_LONG_PRESS -> KEY_GESTURE_CORE_LONG_PRESS
            else -> return ACTION_NONE
        }
        return normalizeGestureAction(prefs.getString(key, defaultAction))
    }

    fun setGestureAction(trigger: String, actionId: String) {
        val key = when (trigger) {
            GESTURE_SWIPE_UP -> KEY_GESTURE_SWIPE_UP
            GESTURE_SWIPE_DOWN -> KEY_GESTURE_SWIPE_DOWN
            GESTURE_DOUBLE_TAP -> KEY_GESTURE_DOUBLE_TAP
            GESTURE_CORE_LONG_PRESS -> KEY_GESTURE_CORE_LONG_PRESS
            else -> return
        }
        prefs.edit().putString(key, normalizeGestureAction(actionId)).apply()
    }

    fun normalizeGestureAction(raw: String?): String {
        return when (raw?.lowercase()) {
            ACTION_COMMAND_HUD -> ACTION_COMMAND_HUD
            ACTION_APP_DRAWER -> ACTION_APP_DRAWER
            ACTION_NOTIFICATIONS -> ACTION_NOTIFICATIONS
            ACTION_EDIT_MODE -> ACTION_EDIT_MODE
            ACTION_SETTINGS -> ACTION_SETTINGS
            ACTION_TOP_DRAWER -> ACTION_TOP_DRAWER
            ACTION_CAMERA -> ACTION_CAMERA
            ACTION_LOCK_SCREEN -> ACTION_LOCK_SCREEN
            ACTION_NONE -> ACTION_NONE
            else -> ACTION_COMMAND_HUD
        }
    }

    fun isHudCustomAccentEnabled(): Boolean {
        return prefs.getBoolean(KEY_HUD_ACCENT_ENABLED, false)
    }

    fun setHudCustomAccentEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HUD_ACCENT_ENABLED, enabled).apply()
    }

    fun getHudPrimaryAccentHex(): String {
        val raw = prefs.getString(KEY_HUD_ACCENT_PRIMARY, DEFAULT_PRIMARY_ACCENT_HEX)
        return normalizeHexColor(raw, DEFAULT_PRIMARY_ACCENT_HEX)
    }

    fun setHudPrimaryAccentHex(hex: String) {
        prefs.edit().putString(KEY_HUD_ACCENT_PRIMARY, normalizeHexColor(hex, DEFAULT_PRIMARY_ACCENT_HEX)).apply()
    }

    fun getHudSecondaryAccentHex(): String {
        val raw = prefs.getString(KEY_HUD_ACCENT_SECONDARY, DEFAULT_SECONDARY_ACCENT_HEX)
        return normalizeHexColor(raw, DEFAULT_SECONDARY_ACCENT_HEX)
    }

    fun setHudSecondaryAccentHex(hex: String) {
        prefs.edit().putString(KEY_HUD_ACCENT_SECONDARY, normalizeHexColor(hex, DEFAULT_SECONDARY_ACCENT_HEX)).apply()
    }

    fun getHudGlowIntensity(): Int {
        return prefs.getInt(KEY_HUD_GLOW_INTENSITY, 68).coerceIn(0, 100)
    }

    fun setHudGlowIntensity(percent: Int) {
        prefs.edit().putInt(KEY_HUD_GLOW_INTENSITY, percent.coerceIn(0, 100)).apply()
    }

    fun parseColorSafe(hex: String?, fallback: Int): Int {
        if (hex.isNullOrBlank()) return fallback
        return try {
            Color.parseColor(normalizeHexColor(hex, DEFAULT_PRIMARY_ACCENT_HEX))
        } catch (_: Exception) {
            fallback
        }
    }

    fun normalizeHexColor(raw: String?, fallback: String): String {
        val cleaned = raw?.trim()?.removePrefix("#")?.uppercase().orEmpty()
        if (cleaned.length == 6 && cleaned.all { it in '0'..'9' || it in 'A'..'F' }) {
            return "#$cleaned"
        }
        return fallback
    }

    companion object {
        const val THEME_DEFAULT = "default"
        const val THEME_LUNA = "luna_entre_luz_e_sombra"
        const val THEME_MAYA = "maya_holographic_presence"
        const val THEME_IRIS = "iris_lumen"
        const val THEME_HAGALEL = "hagalel_protocolo_tatico"
        const val THEME_AURA_QUARTZ = "aura_quartz_rose_crystal"
        const val THEME_FLORA_ETEREA = "flora_eterea_bioluminescent"
        const val THEME_KINTSUGI_LUNAR = "kintsugi_lunar_porcelain"
        const val THEME_RELOJOARIA_ASTRAL = "relojoaria_astral_horology"
        const val KEYBOARD_STYLE_AUTO = "auto"
        const val KEYBOARD_STYLE_IRIS_LUMEN = "iris_lumen"
        const val KEYBOARD_STYLE_IRIS = "iris_solar"
        const val KEYBOARD_STYLE_OBSIDIAN = "obsidiana_stealth"
        const val KEYBOARD_STYLE_TRON = "hud_tron"
        const val KEYBOARD_STYLE_TITANIUM = "titanio_liquido"
        const val KEYBOARD_STYLE_TERMINAL = "terminal_retro"
        const val KEYBOARD_STYLE_HEX_HIVE = "colmeia_hexagonal"
        const val KEYBOARD_STYLE_PIXEL_8BIT = "pixel_8bits"

        const val KEY_SHAPE_AUTO = "auto"
        const val KEY_SHAPE_ROUNDED = "rounded"
        const val KEY_SHAPE_CHAMFERED = "chamfered"
        const val KEY_SHAPE_PILL = "pill"
        const val KEY_SHAPE_SQUARE = "square"
        const val KEY_SHAPE_UNDERLINE = "underline"
        const val KEY_SHAPE_HEXAGON = "hexagon"
        const val KEY_SHAPE_PIXEL = "pixel"

        const val GESTURE_SWIPE_UP = "swipeUp"
        const val GESTURE_SWIPE_DOWN = "swipeDown"
        const val GESTURE_DOUBLE_TAP = "doubleTap"
        const val GESTURE_CORE_LONG_PRESS = "coreLongPress"

        const val ACTION_COMMAND_HUD = "command_hud"
        const val ACTION_APP_DRAWER = "app_drawer"
        const val ACTION_NOTIFICATIONS = "notifications"
        const val ACTION_EDIT_MODE = "edit_mode"
        const val ACTION_SETTINGS = "settings"
        const val ACTION_TOP_DRAWER = "top_drawer"
        const val ACTION_CAMERA = "camera"
        const val ACTION_LOCK_SCREEN = "lock_screen"
        const val ACTION_NONE = "none"

        const val DEFAULT_PRIMARY_ACCENT_HEX = "#22D3EE"
        const val DEFAULT_SECONDARY_ACCENT_HEX = "#F59E0B"

        const val PREFS_NAME = "nosso_universo_prefs"
        const val CORE_SKIN_AUTO = "auto_theme"
        const val KEY_APP_LANGUAGE = "hilm_app_language_v1"
        const val KEY_COMMAND_PT_FALLBACK = "hilm_command_pt_fallback_v1"
        private const val KEY_CORE_SKIN_ID = "hilm_core_skin_id_v1"
        private const val KEY_CORE_SKIN_HUD_COLOR_MODE = "hilm_core_skin_hud_color_mode_v1"
        private const val KEY_CORE_SIZE_MODE = "hilm_core_size_mode_v1"
        private const val KEY_CORE_SKIN_SIZE_MODES = "hilm_core_skin_size_modes_v1"
        private const val KEY_SLOTS = "shortcut_slots_v1"
        private const val KEY_LAUNCHER_THEME = "launcher_theme_v1"
        private const val KEY_SHOW_MAIN_CORE = "hilm_show_main_core_v1"
        private const val KEY_IRIUNAYA_ENTITY_HUD_ENABLED = "hilm_iriunaya_entity_hud_enabled_v1"
        private const val KEY_ICON_PACK = "selected_icon_pack_v1"
        private const val KEY_PANEL_OPACITY = "hud_panel_opacity_v1"
        private const val KEY_RECENT_PACKAGES = "recent_packages_v1"
        private const val KEY_HIDDEN_PACKAGES = "hilm_hidden_packages_v1"
        private const val KEY_NOTIFICATION_BADGES_ENABLED = "hilm_notification_badges_v1"
        private const val KEY_HUD_WIDGET_CLOCK_ENABLED = "hilm_hud_widget_clock_v1"
        private const val KEY_HUD_WIDGET_BATTERY_ENABLED = "hilm_hud_widget_battery_v1"
        private const val KEY_HUD_WIDGET_MEDIA_ENABLED = "hilm_hud_widget_media_v1"
        private const val KEY_TRANSITION_ENABLED = "hilm_transition_enabled_v1"
        private const val KEY_TRANSITION_EFFECT = "hilm_transition_effect_v1"
        private const val KEY_TRANSITION_DURATION_MS = "hilm_transition_duration_ms_v1"
        const val KEY_KEYBOARD_AUTOCORRECT = "hilm_keyboard_autocorrect_v1"
        const val KEY_KEYBOARD_PRESS_EFFECT = "hilm_keyboard_press_effect_v1"
        const val KEY_KEYBOARD_DEDICATED_CEDILLA = "hilm_keyboard_dedicated_cedilla_v1"
        const val KEY_KEYBOARD_TRANSLATOR_PAIR = "hilm_keyboard_translator_pair_v1"
        const val KEY_KEYBOARD_UNICODE_FONT = "hilm_keyboard_unicode_font_v1"
        const val KEY_KEYBOARD_STYLE = "hilm_keyboard_style_v1"
        const val KEY_KEYBOARD_SHAPE = "hilm_keyboard_shape_v1"
        private const val KEY_KEYBOARD_SNIPPETS = "hilm_keyboard_snippets_v1"
        private const val KEY_KEYBOARD_NIGHT_ADAPTIVE = "hilm_keyboard_night_adaptive_v1"
        private const val KEY_KEYBOARD_NIGHT_STYLE = "hilm_keyboard_night_style_v1"
        private const val KEY_KEYBOARD_APP_RULES = "hilm_keyboard_app_rules_v1"
        private const val KEY_GESTURE_SWIPE_UP = "hilm_gesture_swipe_up_v1"
        private const val KEY_GESTURE_SWIPE_DOWN = "hilm_gesture_swipe_down_v1"
        private const val KEY_GESTURE_DOUBLE_TAP = "hilm_gesture_double_tap_v1"
        private const val KEY_GESTURE_CORE_LONG_PRESS = "hilm_gesture_core_long_v1"
        private const val KEY_HUD_ACCENT_ENABLED = "hilm_hud_accent_enabled_v1"
        private const val KEY_HUD_ACCENT_PRIMARY = "hilm_hud_accent_primary_v1"
        private const val KEY_HUD_ACCENT_SECONDARY = "hilm_hud_accent_secondary_v1"
        private const val KEY_HUD_GLOW_INTENSITY = "hilm_hud_glow_intensity_v1"
        private const val KEY_CLIPBOARD_HISTORY = "hilm_keyboard_clipboard_v1"
        private const val KEY_RECENT_EMOJIS = "hilm_keyboard_recent_emojis_v1"
        private const val KEY_APP_ALIASES = "hilm_cmd_aliases_v1"
        private const val KEY_SEARCH_TYPO_MAP = "hilm_cmd_typos_v1"
        private const val KEY_TIME_LAUNCH_COUNTS = "hilm_cmd_time_counts_v1"
        private const val KEY_THEME_WALLPAPERS = "hilm_theme_wallpapers_v1"
        private const val KEY_ACTIVE_WALLPAPER_ID = "hilm_active_wallpaper_id_v1"
        private const val KEY_USE_SYSTEM_WALLPAPER = "hilm_use_system_wallpaper_v1"
    }
}
