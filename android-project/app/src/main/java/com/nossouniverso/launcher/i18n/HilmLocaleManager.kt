package com.nossouniverso.launcher.i18n

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.ConfigurationCompat
import androidx.core.os.LocaleListCompat
import com.nossouniverso.launcher.data.ShortcutStorage
import java.util.Locale

enum class HilmLanguageId(
    val prefValue: String,
    val bcp47Tag: String,
    val assetPackDir: String,
    val locale: Locale
) {
    SYSTEM(
        prefValue = "system",
        bcp47Tag = "",
        assetPackDir = "",
        locale = Locale.ROOT
    ),
    PT_BR(
        prefValue = "pt-BR",
        bcp47Tag = "pt-BR",
        assetPackDir = "pt-BR",
        locale = Locale("pt", "BR")
    ),
    EN_US(
        prefValue = "en-US",
        bcp47Tag = "en-US",
        assetPackDir = "en-US",
        locale = Locale("en", "US")
    ),
    ES(
        prefValue = "es",
        bcp47Tag = "es",
        assetPackDir = "es",
        locale = Locale("es")
    );

    companion object {
        fun fromPrefValue(raw: String?): HilmLanguageId {
            val clean = raw?.trim()?.lowercase(Locale.US).orEmpty()
            return when {
                clean == "system" || clean.isEmpty() -> SYSTEM
                clean.startsWith("pt") -> PT_BR
                clean.startsWith("es") -> ES
                clean.startsWith("en") -> EN_US
                else -> SYSTEM
            }
        }
    }
}

object HilmLocaleManager {

    /**
     * Pure deterministic mapping for SYSTEM/AUTO mode:
     * - pt* -> PT_BR
     * - es* -> ES
     * - en* -> EN_US
     * - any other OS language -> EN_US (deterministic fallback, never empty)
     */
    fun mapOsLocaleToLanguageId(osLocale: Locale?): HilmLanguageId {
        val lang = osLocale?.language?.lowercase(Locale.US).orEmpty()
        return when {
            lang.startsWith("pt") -> HilmLanguageId.PT_BR
            lang.startsWith("es") -> HilmLanguageId.ES
            lang.startsWith("en") -> HilmLanguageId.EN_US
            else -> HilmLanguageId.EN_US
        }
    }

    fun readOsPrimaryLocale(): Locale {
        val locales = ConfigurationCompat.getLocales(Resources.getSystem().configuration)
        return if (!locales.isEmpty) {
            locales[0] ?: Locale.getDefault()
        } else {
            Locale.getDefault()
        }
    }

    fun resolveEffectiveLanguage(
        configured: HilmLanguageId,
        osLocaleOverride: Locale? = null
    ): HilmLanguageId {
        return when (configured) {
            HilmLanguageId.SYSTEM -> mapOsLocaleToLanguageId(osLocaleOverride ?: readOsPrimaryLocale())
            HilmLanguageId.PT_BR -> HilmLanguageId.PT_BR
            HilmLanguageId.EN_US -> HilmLanguageId.EN_US
            HilmLanguageId.ES -> HilmLanguageId.ES
        }
    }

    fun resolveEffectiveLanguage(storage: ShortcutStorage): HilmLanguageId {
        return resolveEffectiveLanguage(storage.getAppLanguage())
    }

    fun resolveTargetLocale(
        configured: HilmLanguageId,
        osLocaleOverride: Locale? = null
    ): Locale {
        return resolveEffectiveLanguage(configured, osLocaleOverride).locale
    }

    fun applyProcessLocale(storage: ShortcutStorage) {
        applyResolvedLocale(resolveEffectiveLanguage(storage))
    }

    fun applyGlobalLocale(storage: ShortcutStorage, newLanguage: HilmLanguageId): HilmLanguageId {
        storage.setAppLanguage(newLanguage)
        val effective = resolveEffectiveLanguage(newLanguage)
        applyResolvedLocale(effective)
        return effective
    }

    private fun applyResolvedLocale(effective: HilmLanguageId) {
        Locale.setDefault(effective.locale)
        AppCompatDelegate.setApplicationLocales(
            LocaleListCompat.forLanguageTags(effective.bcp47Tag)
        )
    }

    fun applyConfigurationLocale(base: Context, language: HilmLanguageId): Context {
        val effective = resolveEffectiveLanguage(language)
        val targetLocale = effective.locale
        val currentConfig = base.resources.configuration
        val currentLocale = ConfigurationCompat.getLocales(currentConfig)[0]
        if (currentLocale != null &&
            currentLocale.language == targetLocale.language &&
            currentLocale.country == targetLocale.country
        ) {
            return base
        }
        val config = Configuration(currentConfig)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocales(LocaleList(targetLocale))
        } else {
            @Suppress("DEPRECATION")
            config.locale = targetLocale
        }
        config.setLayoutDirection(targetLocale)
        return base.createConfigurationContext(config)
    }
}

fun Context.withHilmLocale(language: HilmLanguageId): Context {
    return HilmLocaleManager.applyConfigurationLocale(this, language)
}

fun Context.withHilmLocale(storage: ShortcutStorage): Context {
    return HilmLocaleManager.applyConfigurationLocale(this, storage.getAppLanguage())
}
