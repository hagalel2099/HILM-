package com.nossouniverso.launcher.data

import android.content.SharedPreferences
import com.nossouniverso.launcher.i18n.HilmLanguageId
import com.nossouniverso.launcher.model.CoreSkinHudColorMode
import com.nossouniverso.launcher.model.SlotFolderApp
import com.nossouniverso.launcher.model.SlotPosition
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutStorageBackupTest {

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = HashMap(data)
        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int =
            (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long =
            (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float =
            (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private val removals = HashSet<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values?.toSet()
            }
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) removals.add(key)
            }
            override fun clear(): SharedPreferences.Editor = apply { clearAll = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) data.clear()
                removals.forEach { data.remove(it) }
                pending.forEach { (k, v) ->
                    if (v == null) data.remove(k) else data[k] = v
                }
            }
        }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit
    }

    @Test
    fun backupRoundTripPreservesV2SchemaAndLanguagePreferences() {
        val source = ShortcutStorage(InMemorySharedPreferences())
        source.setAppLanguage(HilmLanguageId.ES)
        source.setCommandPtFallbackEnabled(true)
        source.setSelectedCoreSkinId("reator_solar")
        source.setCoreSkinHudColorMode(CoreSkinHudColorMode.HARMONIZE_HUD)
        source.setMainCoreVisible(false)
        source.assignSlot(SlotPosition.DOCK_1, "com.example.dialer", "com.example.DialerActivity")
        source.createFolder(
            position = SlotPosition.DOCK_2,
            initialApps = listOf(
                SlotFolderApp("com.example.one"),
                SlotFolderApp("com.example.two")
            )
        )

        val jsonStr = source.exportBackupJson()
        val parsed = JSONObject(jsonStr)
        assertEquals("nosso_universo_layout_v2", parsed.getString("schema"))
        assertEquals("es", parsed.getString("appLanguage"))
        assertTrue(parsed.getBoolean("commandPtFallback"))
        assertEquals("reator_solar", parsed.getString("coreSkinId"))
        assertEquals("harmonize_hud", parsed.getString("coreSkinHudColorMode"))
        assertFalse(parsed.getBoolean("showMainCore"))

        val target = ShortcutStorage(InMemorySharedPreferences())
        assertTrue(target.isMainCoreVisible())
        assertTrue(target.importBackupJson(jsonStr))
        assertEquals(HilmLanguageId.ES, target.getAppLanguage())
        assertTrue(target.isCommandPtFallbackEnabled())
        assertEquals("reator_solar", target.getSelectedCoreSkinId())
        assertEquals(CoreSkinHudColorMode.HARMONIZE_HUD, target.getCoreSkinHudColorMode())
        assertFalse(target.isMainCoreVisible())

        val slots = target.loadSlots()
        assertEquals("com.example.dialer", slots[SlotPosition.DOCK_1]?.packageName)
        assertNull(slots[SlotPosition.DOCK_2]?.customLabel)
        assertEquals(2, slots[SlotPosition.DOCK_2]?.folderItems?.size)
    }

    @Test
    fun legacyBackupWithoutLanguageKeysImportsSafelyWithSystemDefault() {
        val legacyJson = """
            {
              "schema": "nosso_universo_layout_v2",
              "themeId": "luna-entre-luz-e-sombra",
              "panelOpacity": 82,
              "slots": {
                "dock_1": {
                  "slotId": "dock_1",
                  "packageName": "com.whatsapp"
                }
              }
            }
        """.trimIndent()

        val storage = ShortcutStorage(InMemorySharedPreferences())
        assertTrue(storage.importBackupJson(legacyJson))
        assertEquals(HilmLanguageId.SYSTEM, storage.getAppLanguage())
        assertFalse(storage.isCommandPtFallbackEnabled())
        assertEquals(ShortcutStorage.CORE_SKIN_AUTO, storage.getSelectedCoreSkinId())
        assertEquals(CoreSkinHudColorMode.ORIGINAL, storage.getCoreSkinHudColorMode())
        assertTrue(storage.isMainCoreVisible())
        assertEquals(ShortcutStorage.THEME_LUNA, storage.getLauncherTheme())
        assertEquals(82, storage.getPanelOpacityPercent())
        assertEquals("com.whatsapp", storage.loadSlots()[SlotPosition.DOCK_1]?.packageName)
    }

    @Test
    fun hagalelThemeBackupRoundTripAndAliasImport() {
        val source = ShortcutStorage(InMemorySharedPreferences())
        source.setLauncherTheme(ShortcutStorage.THEME_HAGALEL)
        source.assignSlot(SlotPosition.DOCK_1, "com.example.tactical", null)

        val exported = source.exportBackupJson()
        val parsed = JSONObject(exported)
        assertEquals("hagalel-protocolo-tatico", parsed.getString("themeId"))
        assertEquals(ShortcutStorage.THEME_HAGALEL, parsed.getString("launcherTheme"))

        val target = ShortcutStorage(InMemorySharedPreferences())
        assertTrue(target.importBackupJson(exported))
        assertEquals(ShortcutStorage.THEME_HAGALEL, target.getLauncherTheme())
        assertEquals(ShortcutStorage.THEME_HAGALEL, target.getEffectiveKeyboardTheme())
    }

    @Test
    fun auraQuartzThemeBackupRoundTripAndAliasImport() {
        val source = ShortcutStorage(InMemorySharedPreferences())
        source.setLauncherTheme(ShortcutStorage.THEME_AURA_QUARTZ)
        source.assignSlot(SlotPosition.DOCK_1, "com.example.crystal", null)

        val exported = source.exportBackupJson()
        val parsed = JSONObject(exported)
        assertEquals("aura-quartz-rose-crystal", parsed.getString("themeId"))
        assertEquals(ShortcutStorage.THEME_AURA_QUARTZ, parsed.getString("launcherTheme"))

        val target = ShortcutStorage(InMemorySharedPreferences())
        assertTrue(target.importBackupJson(exported))
        assertEquals(ShortcutStorage.THEME_AURA_QUARTZ, target.getLauncherTheme())
        assertEquals(ShortcutStorage.THEME_AURA_QUARTZ, target.getEffectiveKeyboardTheme())

        val aliasJson = """
            {
              "schema": "nosso_universo_layout_v2",
              "themeId": "aura-quartz",
              "slots": {
                "dock_1": {
                  "slotId": "dock_1",
                  "packageName": "com.example.quartz"
                }
              }
            }
        """.trimIndent()
        val aliasTarget = ShortcutStorage(InMemorySharedPreferences())
        assertTrue(aliasTarget.importBackupJson(aliasJson))
        assertEquals(ShortcutStorage.THEME_AURA_QUARTZ, aliasTarget.getLauncherTheme())
    }

    @Test
    fun floraEtereaThemeBackupRoundTripAndAliasImport() {
        val source = ShortcutStorage(InMemorySharedPreferences())
        source.setLauncherTheme(ShortcutStorage.THEME_FLORA_ETEREA)
        source.assignSlot(SlotPosition.DOCK_1, "com.example.botanical", null)

        val exported = source.exportBackupJson()
        val parsed = JSONObject(exported)
        assertEquals("flora-eterea-bioluminescent", parsed.getString("themeId"))
        assertEquals(ShortcutStorage.THEME_FLORA_ETEREA, parsed.getString("launcherTheme"))

        val target = ShortcutStorage(InMemorySharedPreferences())
        assertTrue(target.importBackupJson(exported))
        assertEquals(ShortcutStorage.THEME_FLORA_ETEREA, target.getLauncherTheme())
        assertEquals(ShortcutStorage.THEME_FLORA_ETEREA, target.getEffectiveKeyboardTheme())

        val aliasJson = """
            {
              "schema": "nosso_universo_layout_v2",
              "themeId": "flora-eterea",
              "slots": {
                "dock_1": {
                  "slotId": "dock_1",
                  "packageName": "com.example.flora"
                }
              }
            }
        """.trimIndent()
        val aliasTarget = ShortcutStorage(InMemorySharedPreferences())
        assertTrue(aliasTarget.importBackupJson(aliasJson))
        assertEquals(ShortcutStorage.THEME_FLORA_ETEREA, aliasTarget.getLauncherTheme())
    }

    @Test
    fun kintsugiLunarThemeBackupRoundTripAndAliasImport() {
        val source = ShortcutStorage(InMemorySharedPreferences())
        source.setLauncherTheme(ShortcutStorage.THEME_KINTSUGI_LUNAR)
        source.assignSlot(SlotPosition.DOCK_1, "com.example.kintsugi", null)

        val exported = source.exportBackupJson()
        val parsed = JSONObject(exported)
        assertEquals("kintsugi-lunar-porcelain", parsed.getString("themeId"))
        assertEquals(ShortcutStorage.THEME_KINTSUGI_LUNAR, parsed.getString("launcherTheme"))

        val target = ShortcutStorage(InMemorySharedPreferences())
        assertTrue(target.importBackupJson(exported))
        assertEquals(ShortcutStorage.THEME_KINTSUGI_LUNAR, target.getLauncherTheme())
        assertEquals(ShortcutStorage.THEME_KINTSUGI_LUNAR, target.getEffectiveKeyboardTheme())

        val aliasJson = """
            {
              "schema": "nosso_universo_layout_v2",
              "themeId": "kintsugi-lunar",
              "slots": {
                "dock_1": {
                  "slotId": "dock_1",
                  "packageName": "com.example.lunar"
                }
              }
            }
        """.trimIndent()
        val aliasTarget = ShortcutStorage(InMemorySharedPreferences())
        assertTrue(aliasTarget.importBackupJson(aliasJson))
        assertEquals(ShortcutStorage.THEME_KINTSUGI_LUNAR, aliasTarget.getLauncherTheme())
    }

    @Test
    fun relojoariaAstralThemeBackupRoundTripAndAliasImport() {
        val source = ShortcutStorage(InMemorySharedPreferences())
        source.setLauncherTheme(ShortcutStorage.THEME_RELOJOARIA_ASTRAL)
        source.assignSlot(SlotPosition.DOCK_1, "com.example.astrolabe", null)

        val exported = source.exportBackupJson()
        val parsed = JSONObject(exported)
        assertEquals("relojoaria-astral-horology", parsed.getString("themeId"))
        assertEquals(ShortcutStorage.THEME_RELOJOARIA_ASTRAL, parsed.getString("launcherTheme"))

        val target = ShortcutStorage(InMemorySharedPreferences())
        assertTrue(target.importBackupJson(exported))
        assertEquals(ShortcutStorage.THEME_RELOJOARIA_ASTRAL, target.getLauncherTheme())
        assertEquals(ShortcutStorage.THEME_RELOJOARIA_ASTRAL, target.getEffectiveKeyboardTheme())

        val aliasJson = """
            {
              "schema": "nosso_universo_layout_v2",
              "themeId": "relojoaria-astral",
              "slots": {
                "dock_1": {
                  "slotId": "dock_1",
                  "packageName": "com.example.horology"
                }
              }
            }
        """.trimIndent()
        val aliasTarget = ShortcutStorage(InMemorySharedPreferences())
        assertTrue(aliasTarget.importBackupJson(aliasJson))
        assertEquals(ShortcutStorage.THEME_RELOJOARIA_ASTRAL, aliasTarget.getLauncherTheme())
    }

    @Test
    fun retiredCoreSkinIdFallsBackSafelyToAuto() {
        val legacyPrefs = InMemorySharedPreferences()
        legacyPrefs.edit()
            .putString("hilm_core_skin_id_v1", "batimento_cardiaco")
            .putString(
                "hilm_core_skin_size_modes_v1",
                """{"batimento_cardiaco":"expanded","reator_solar":"immersive"}"""
            )
            .apply()
        val storage = ShortcutStorage(legacyPrefs)
        assertEquals(ShortcutStorage.CORE_SKIN_AUTO, storage.getSelectedCoreSkinId())
        assertFalse(storage.getAllCoreSkinSizeModes().containsKey("batimento_cardiaco"))
        assertEquals(
            com.nossouniverso.launcher.model.CoreSizeMode.IMMERSIVE,
            storage.getCoreSizeModeForSkin("reator_solar")
        )

        val backupJson = """
            {
              "schema": "nosso_universo_layout_v2",
              "coreSkinId": "batimento_cardiaco",
              "coreSkinSizeModes": {
                "batimento_cardiaco": "immersive",
                "kitsune_astral": "expanded"
              },
              "slots": {
                "dock_1": {
                  "slotId": "dock_1",
                  "packageName": "com.example.app"
                }
              }
            }
        """.trimIndent()
        val imported = ShortcutStorage(InMemorySharedPreferences())
        assertTrue(imported.importBackupJson(backupJson))
        assertEquals(ShortcutStorage.CORE_SKIN_AUTO, imported.getSelectedCoreSkinId())
        assertFalse(imported.getAllCoreSkinSizeModes().containsKey("batimento_cardiaco"))
        assertEquals(
            com.nossouniverso.launcher.model.CoreSizeMode.EXPANDED,
            imported.getCoreSizeModeForSkin("kitsune_astral")
        )
    }
}
