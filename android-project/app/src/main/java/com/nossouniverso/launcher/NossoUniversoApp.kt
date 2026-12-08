package com.nossouniverso.launcher

import android.app.Application
import com.nossouniverso.launcher.data.AppRepository
import com.nossouniverso.launcher.data.CoreSkinManager
import com.nossouniverso.launcher.data.IconPackManager
import com.nossouniverso.launcher.data.ShortcutStorage
import com.nossouniverso.launcher.i18n.HilmLocaleManager
import com.nossouniverso.launcher.system.StealthPowerManager

class NossoUniversoApp : Application() {

    lateinit var shortcutStorage: ShortcutStorage
        private set

    lateinit var iconPackManager: IconPackManager
        private set

    lateinit var coreSkinManager: CoreSkinManager
        private set

    lateinit var appRepository: AppRepository
        private set

    lateinit var stealthPowerManager: StealthPowerManager
        private set

    override fun onCreate() {
        super.onCreate()
        shortcutStorage = ShortcutStorage(this)
        HilmLocaleManager.applyProcessLocale(shortcutStorage)
        iconPackManager = IconPackManager(this, shortcutStorage)
        coreSkinManager = CoreSkinManager(this, shortcutStorage)
        appRepository = AppRepository(this, iconPackManager)
        stealthPowerManager = StealthPowerManager(this)
    }
}
