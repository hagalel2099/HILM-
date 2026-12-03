package com.nossouniverso.launcher.data

import android.content.Context
import android.content.SharedPreferences
import com.nossouniverso.launcher.model.CoreSkinCommerceInfo
import com.nossouniverso.launcher.model.CoreSkinTier

/**
 * Abstracts commercial ownership / licensing for Core Skins so Play Billing,
 * store receipts, or server-side entitlements can replace the local provider
 * without altering the catalog, package loader, or renderer.
 */
interface CoreSkinEntitlementProvider {
    fun isOwned(skinId: String, commerce: CoreSkinCommerceInfo): Boolean
    fun acquire(skinId: String, commerce: CoreSkinCommerceInfo): Result<Unit>
    fun revokeOwnership(skinId: String)
}

class LocalCoreSkinEntitlementProvider(
    private val prefs: SharedPreferences
) : CoreSkinEntitlementProvider {

    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    override fun isOwned(skinId: String, commerce: CoreSkinCommerceInfo): Boolean {
        if (commerce.tier == CoreSkinTier.FREE) return true
        val ownedSet = prefs.getStringSet(KEY_OWNED_SKINS, emptySet()).orEmpty()
        return skinId in ownedSet || (commerce.sku.isNotBlank() && commerce.sku in ownedSet)
    }

    override fun acquire(skinId: String, commerce: CoreSkinCommerceInfo): Result<Unit> {
        if (commerce.tier == CoreSkinTier.FREE) {
            return Result.success(Unit)
        }
        val updated = prefs.getStringSet(KEY_OWNED_SKINS, emptySet()).orEmpty().toMutableSet()
        updated.add(skinId)
        if (commerce.sku.isNotBlank()) {
            updated.add(commerce.sku)
        }
        prefs.edit().putStringSet(KEY_OWNED_SKINS, updated).apply()
        return Result.success(Unit)
    }

    override fun revokeOwnership(skinId: String) {
        val updated = prefs.getStringSet(KEY_OWNED_SKINS, emptySet()).orEmpty().toMutableSet()
        if (updated.remove(skinId)) {
            prefs.edit().putStringSet(KEY_OWNED_SKINS, updated).apply()
        }
    }

    companion object {
        const val PREFS_NAME = "hilm_core_skin_entitlements"
        private const val KEY_OWNED_SKINS = "owned_core_skin_ids_v1"
    }
}
