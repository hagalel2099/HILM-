package com.nossouniverso.launcher.model

import android.graphics.Bitmap

enum class CoreBodyMode {
    CLASSIC_BITMAP,
    MAYA_HOLOGRAM,
    SKIN_PACKAGE
}

enum class CoreMaterialFinish(val id: String) {
    CLASSIC("classic"),
    METALLIC_TITANIUM("metallic_titanium"),
    ENERGY_CRYSTAL("energy_crystal"),
    STEALTH_MATTE("stealth_matte");

    companion object {
        fun fromId(raw: String?): CoreMaterialFinish {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return values().firstOrNull { it.id == normalized } ?: METALLIC_TITANIUM
        }
    }
}

enum class CoreSkinHudColorMode(val prefValue: String) {
    ORIGINAL("original"),
    HARMONIZE_HUD("harmonize_hud");

    companion object {
        fun fromPrefValue(raw: String?): CoreSkinHudColorMode {
            return if (raw?.trim()?.lowercase() == HARMONIZE_HUD.prefValue) {
                HARMONIZE_HUD
            } else {
                ORIGINAL
            }
        }
    }
}

data class CoreOrbVisualSpec(
    val periodMs: Float,
    val basePhase: Float,
    val semiMajorRatio: Float,
    val eccentricity: Float,
    val argPeriapsisRad: Float,
    val inclinationDeg: Float,
    val yawDeg: Float,
    val rollDeg: Float,
    val coreColor: Int,
    val midColor: Int,
    val edgeColor: Int,
    val haloColor: Int,
    val trailR: Int,
    val trailG: Int,
    val trailB: Int,
    val trailCoreR: Int,
    val trailCoreG: Int,
    val trailCoreB: Int,
    val trailThicknessScale: Float = 1f,
    val trailAlphaScale: Float = 1f,
    val plasmaStyle: Boolean = false
)

data class CoreParticleSpec(
    val enabled: Boolean = false,
    val count: Int = 0,
    val primaryColor: Int = 0xFFFBBF24.toInt(),
    val secondaryColor: Int = 0xFFF59E0B.toInt(),
    val speedScale: Float = 1f,
    val minRadiusDp: Float = 1.0f,
    val maxRadiusDp: Float = 2.1f,
    val orbitDriftScale: Float = 1f,
    val alphaScale: Float = 0.72f
)

data class CoreTelemetryStyle(
    val batteryChargingColor: Int = 0xFF22D3EE.toInt(),
    val batteryLowColor: Int = 0xFFF59E0B.toInt(),
    val pillBgColor: Int = 0xE8090F1B.toInt(),
    val pillStrokeColor: Int = 0xFF22D3EE.toInt(),
    val pillDotColor: Int = 0xFFF59E0B.toInt(),
    val pillTextColor: Int = 0xFFFFFFFF.toInt()
)

data class CoreSkinSpec(
    val skinId: String,
    val displayName: String,
    val bodyMode: CoreBodyMode,
    val materialFinish: CoreMaterialFinish = CoreMaterialFinish.CLASSIC,
    val primaryColor: Int = 0xFF22D3EE.toInt(),
    val secondaryColor: Int = 0xFFF59E0B.toInt(),
    val coreTintColor: Int = 0xFFFFFFFF.toInt(),
    val auraColor: Int = 0xFF22D3EE.toInt(),
    val specularColor: Int = 0xFFE2E8F0.toInt(),
    val metalBaseDarkColor: Int = 0xFF111622.toInt(),
    val metalBaseLightColor: Int = 0xFF334155.toInt(),
    val rimHighlightColor: Int = 0xFF94A3B8.toInt(),
    val rimWidthRatio: Float = 0.048f,
    val bodyTextureAlpha: Float = 0.45f,
    val glowIntensity: Float = 1f,
    val auraRadiusRatio: Float = 1.24f,
    val breathPeriodMs: Float = 4000f,
    val breathScaleAmp: Float = 0.042f,
    val specularSweepSpeed: Float = 0.35f,
    val specularIntensity: Float = 0.55f,
    val innerEnergyIntensity: Float = 0.78f,
    val innerRingCount: Int = 2,
    val innerRingRotationSpeed: Float = 0.40f,
    val bodyTextureBitmap: Bitmap? = null,
    val emissiveBitmap: Bitmap? = null,
    val specularMaskBitmap: Bitmap? = null,
    val orbs: List<CoreOrbVisualSpec> = emptyList(),
    val particles: CoreParticleSpec = CoreParticleSpec(),
    val telemetry: CoreTelemetryStyle = CoreTelemetryStyle(),
    val allowsHudHarmonize: Boolean = true
)

data class CoreSkinCompatibility(
    val minHilmVersionCode: Int = 1,
    val maxHilmVersionCode: Int? = null,
    val minApiLevel: Int = 23,
    val geometryType: String = GEOMETRY_SPHERE_V1
) {
    companion object {
        const val GEOMETRY_SPHERE_V1 = "sphere_v1"
    }
}

enum class CoreSkinTier(val id: String) {
    FREE("free"),
    COMMERCIAL("commercial");

    companion object {
        fun fromId(raw: String?): CoreSkinTier {
            return if (raw?.trim()?.lowercase() == COMMERCIAL.id) COMMERCIAL else FREE
        }
    }
}

data class CoreSkinCommerceInfo(
    val tier: CoreSkinTier = CoreSkinTier.FREE,
    val sku: String = "",
    val priceLabel: String = "",
    val distributionChannel: String = "catalog"
)

data class CoreSkinPackageManifest(
    val schemaVersion: Int,
    val skinId: String,
    val name: String,
    val description: String,
    val localizedNames: Map<String, String> = emptyMap(),
    val localizedDescriptions: Map<String, String> = emptyMap(),
    val author: String,
    val version: String,
    val versionCode: Int,
    val compatibility: CoreSkinCompatibility,
    val commerce: CoreSkinCommerceInfo,
    val coverImagePath: String,
    val integrityAlgorithm: String,
    val fileChecksums: Map<String, String>,
    val rawVisualJson: String
)

enum class CoreSkinInstallSource {
    AUTO_THEME,
    CATALOG_PACKAGE,
    IMPORTED_EXTERNAL
}

enum class CoreSkinAvailabilityState {
    ACTIVE,
    INSTALLED,
    ACQUIRED_NOT_INSTALLED,
    AVAILABLE_COMMERCIAL,
    AVAILABLE_FREE,
    INCOMPATIBLE
}

data class CoreSkinCatalogEntry(
    val skinId: String,
    val name: String,
    val description: String,
    val author: String,
    val version: String,
    val versionCode: Int,
    val source: CoreSkinInstallSource,
    val commerce: CoreSkinCommerceInfo,
    val compatibility: CoreSkinCompatibility,
    val isCompatible: Boolean,
    val isOwned: Boolean,
    val isInstalled: Boolean,
    val isApplied: Boolean,
    val coverImageFilePath: String?,
    val catalogPackageAssetPath: String? = null,
    val installedDirPath: String? = null
) {
    val availabilityState: CoreSkinAvailabilityState
        get() = when {
            !isCompatible -> CoreSkinAvailabilityState.INCOMPATIBLE
            isApplied -> CoreSkinAvailabilityState.ACTIVE
            isInstalled -> CoreSkinAvailabilityState.INSTALLED
            isOwned -> CoreSkinAvailabilityState.ACQUIRED_NOT_INSTALLED
            commerce.tier == CoreSkinTier.COMMERCIAL -> CoreSkinAvailabilityState.AVAILABLE_COMMERCIAL
            else -> CoreSkinAvailabilityState.AVAILABLE_FREE
        }
}
