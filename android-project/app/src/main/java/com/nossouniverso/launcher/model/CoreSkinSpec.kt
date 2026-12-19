package com.nossouniverso.launcher.model

import android.graphics.Bitmap

enum class CoreBodyMode {
    CLASSIC_BITMAP,
    MAYA_HOLOGRAM,
    AURA_QUARTZ,
    FLORA_ETEREA,
    KINTSUGI_LUNAR,
    RELOJOARIA_ASTRAL,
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

enum class CoreSizeMode(val prefValue: String) {
    COMPACT("compact"),
    EXPANDED("expanded"),
    IMMERSIVE("immersive");

    companion object {
        fun fromPrefValue(raw: String?): CoreSizeMode {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return values().firstOrNull { it.prefValue == normalized } ?: COMPACT
        }
    }
}

data class SkinDimensionSpec(
    val supportedModes: Set<CoreSizeMode> = setOf(
        CoreSizeMode.COMPACT,
        CoreSizeMode.EXPANDED,
        CoreSizeMode.IMMERSIVE
    ),
    val naturalAspectRatio: Float = 1.0f,
    val expandedAspectRatio: Float? = null,
    val immersiveAspectRatio: Float? = null,
    val compactScale: Float = 1.0f,
    val expandedScale: Float = 1.32f,
    val immersiveScale: Float = 1.62f,
    val marginRatio: Float = 0.06f,
    val compactAnchorOffsetY: Float = 0.0f,
    val expandedAnchorOffsetY: Float = -0.04f,
    val immersiveAnchorOffsetY: Float = -0.07f,
    val hitBoxRadiusRatio: Float = 0.46f
) {
    fun supports(mode: CoreSizeMode): Boolean = mode in supportedModes

    fun resolveMode(requested: CoreSizeMode): CoreSizeMode {
        if (requested in supportedModes) return requested
        if (CoreSizeMode.COMPACT in supportedModes) return CoreSizeMode.COMPACT
        return supportedModes.firstOrNull() ?: CoreSizeMode.COMPACT
    }

    fun aspectRatioFor(mode: CoreSizeMode): Float {
        val raw = when (resolveMode(mode)) {
            CoreSizeMode.COMPACT -> naturalAspectRatio
            CoreSizeMode.EXPANDED -> expandedAspectRatio ?: naturalAspectRatio
            CoreSizeMode.IMMERSIVE -> immersiveAspectRatio ?: naturalAspectRatio
        }
        return raw.coerceIn(0.48f, 1.75f)
    }

    fun scaleFor(mode: CoreSizeMode): Float {
        return when (resolveMode(mode)) {
            CoreSizeMode.COMPACT -> compactScale
            CoreSizeMode.EXPANDED -> expandedScale
            CoreSizeMode.IMMERSIVE -> immersiveScale
        }.coerceIn(0.75f, 2.25f)
    }

    fun anchorOffsetYFor(mode: CoreSizeMode): Float {
        return when (resolveMode(mode)) {
            CoreSizeMode.COMPACT -> compactAnchorOffsetY
            CoreSizeMode.EXPANDED -> expandedAnchorOffsetY
            CoreSizeMode.IMMERSIVE -> immersiveAnchorOffsetY
        }.coerceIn(-0.45f, 0.35f)
    }

    companion object {
        val DEFAULT_MODES: Set<CoreSizeMode> = setOf(
            CoreSizeMode.COMPACT,
            CoreSizeMode.EXPANDED,
            CoreSizeMode.IMMERSIVE
        )

        fun defaultFor(
            bodyMode: CoreBodyMode,
            geometryType: String = CoreSkinCompatibility.GEOMETRY_SPHERE_V1
        ): SkinDimensionSpec {
            return when {
                bodyMode == CoreBodyMode.MAYA_HOLOGRAM -> SkinDimensionSpec(
                    supportedModes = DEFAULT_MODES,
                    naturalAspectRatio = 1.0f,
                    expandedAspectRatio = 0.94f,
                    immersiveAspectRatio = 0.74f,
                    compactScale = 1.0f,
                    expandedScale = 1.32f,
                    immersiveScale = 1.56f,
                    marginRatio = 0.06f,
                    compactAnchorOffsetY = 0f,
                    expandedAnchorOffsetY = -0.04f,
                    immersiveAnchorOffsetY = -0.07f,
                    hitBoxRadiusRatio = 0.45f
                )
                bodyMode == CoreBodyMode.SKIN_PACKAGE &&
                    geometryType == CoreSkinCompatibility.GEOMETRY_LUMEN_SOLAR_V1 -> SkinDimensionSpec(
                    supportedModes = DEFAULT_MODES,
                    naturalAspectRatio = 1.02f,
                    immersiveAspectRatio = 0.86f,
                    compactScale = 1.0f,
                    expandedScale = 1.32f,
                    immersiveScale = 1.60f,
                    marginRatio = 0.06f,
                    compactAnchorOffsetY = 0f,
                    expandedAnchorOffsetY = -0.04f,
                    immersiveAnchorOffsetY = -0.07f,
                    hitBoxRadiusRatio = 0.44f
                )
                bodyMode == CoreBodyMode.SKIN_PACKAGE &&
                    geometryType == CoreSkinCompatibility.GEOMETRY_DRAGAO_PLASMA_V1 -> SkinDimensionSpec(
                    supportedModes = DEFAULT_MODES,
                    naturalAspectRatio = 1.12f,
                    expandedAspectRatio = 1.14f,
                    immersiveAspectRatio = 1.10f,
                    compactScale = 1.0f,
                    expandedScale = 1.34f,
                    immersiveScale = 1.64f,
                    marginRatio = 0.08f,
                    compactAnchorOffsetY = 0f,
                    expandedAnchorOffsetY = -0.04f,
                    immersiveAnchorOffsetY = -0.08f,
                    hitBoxRadiusRatio = 0.42f
                )
                bodyMode == CoreBodyMode.SKIN_PACKAGE &&
                    geometryType == CoreSkinCompatibility.GEOMETRY_VORTICE_NEBULOSA_V1 -> SkinDimensionSpec(
                    supportedModes = DEFAULT_MODES,
                    naturalAspectRatio = 1.0f,
                    compactScale = 1.0f,
                    expandedScale = 1.34f,
                    immersiveScale = 1.64f,
                    marginRatio = 0.06f,
                    compactAnchorOffsetY = 0f,
                    expandedAnchorOffsetY = -0.03f,
                    immersiveAnchorOffsetY = -0.06f,
                    hitBoxRadiusRatio = 0.44f
                )
                bodyMode == CoreBodyMode.SKIN_PACKAGE &&
                    geometryType == CoreSkinCompatibility.GEOMETRY_SINGULARIDADE_ABISSAL_V1 -> SkinDimensionSpec(
                    supportedModes = DEFAULT_MODES,
                    naturalAspectRatio = 1.08f,
                    expandedAspectRatio = 1.12f,
                    immersiveAspectRatio = 1.14f,
                    compactScale = 1.0f,
                    expandedScale = 1.32f,
                    immersiveScale = 1.58f,
                    marginRatio = 0.07f,
                    compactAnchorOffsetY = 0f,
                    expandedAnchorOffsetY = -0.03f,
                    immersiveAnchorOffsetY = -0.06f,
                    hitBoxRadiusRatio = 0.43f
                )
                bodyMode == CoreBodyMode.SKIN_PACKAGE &&
                    geometryType == CoreSkinCompatibility.GEOMETRY_KITSUNE_ASTRAL_V1 -> SkinDimensionSpec(
                    supportedModes = DEFAULT_MODES,
                    naturalAspectRatio = 1.06f,
                    expandedAspectRatio = 1.02f,
                    immersiveAspectRatio = 0.88f,
                    compactScale = 1.0f,
                    expandedScale = 1.34f,
                    immersiveScale = 1.64f,
                    marginRatio = 0.07f,
                    compactAnchorOffsetY = 0f,
                    expandedAnchorOffsetY = -0.04f,
                    immersiveAnchorOffsetY = -0.08f,
                    hitBoxRadiusRatio = 0.42f
                )
                bodyMode == CoreBodyMode.SKIN_PACKAGE &&
                    geometryType == CoreSkinCompatibility.GEOMETRY_CIDADELA_ORBITAL_V1 -> SkinDimensionSpec(
                    supportedModes = DEFAULT_MODES,
                    naturalAspectRatio = 1.08f,
                    expandedAspectRatio = 1.12f,
                    immersiveAspectRatio = 1.16f,
                    compactScale = 1.0f,
                    expandedScale = 1.34f,
                    immersiveScale = 1.62f,
                    marginRatio = 0.07f,
                    compactAnchorOffsetY = 0f,
                    expandedAnchorOffsetY = -0.04f,
                    immersiveAnchorOffsetY = -0.07f,
                    hitBoxRadiusRatio = 0.44f
                )
                bodyMode == CoreBodyMode.SKIN_PACKAGE &&
                    geometryType == CoreSkinCompatibility.GEOMETRY_FENDA_DIMENSIONAL_V1 -> SkinDimensionSpec(
                    supportedModes = DEFAULT_MODES,
                    naturalAspectRatio = 1.0f,
                    compactScale = 1.0f,
                    expandedScale = 1.35f,
                    immersiveScale = 1.65f,
                    marginRatio = 0.06f,
                    compactAnchorOffsetY = 0f,
                    expandedAnchorOffsetY = -0.04f,
                    immersiveAnchorOffsetY = -0.07f,
                    hitBoxRadiusRatio = 0.44f
                )
                bodyMode == CoreBodyMode.SKIN_PACKAGE &&
                    geometryType == CoreSkinCompatibility.GEOMETRY_RELIQUIA_ASTRAL_V1 -> SkinDimensionSpec(
                    supportedModes = DEFAULT_MODES,
                    naturalAspectRatio = 1.0f,
                    compactScale = 1.0f,
                    expandedScale = 1.34f,
                    immersiveScale = 1.62f,
                    marginRatio = 0.06f,
                    compactAnchorOffsetY = 0f,
                    expandedAnchorOffsetY = -0.04f,
                    immersiveAnchorOffsetY = -0.07f,
                    hitBoxRadiusRatio = 0.44f
                )
                bodyMode == CoreBodyMode.SKIN_PACKAGE &&
                    geometryType == CoreSkinCompatibility.GEOMETRY_ESFERA_PRIMORDIAL_V1 -> SkinDimensionSpec(
                    supportedModes = DEFAULT_MODES,
                    naturalAspectRatio = 1.0f,
                    compactScale = 1.0f,
                    expandedScale = 1.35f,
                    immersiveScale = 1.62f,
                    marginRatio = 0.04f,
                    compactAnchorOffsetY = 0f,
                    expandedAnchorOffsetY = -0.04f,
                    immersiveAnchorOffsetY = -0.07f,
                    hitBoxRadiusRatio = 0.42f
                )
                bodyMode == CoreBodyMode.SKIN_PACKAGE &&
                    geometryType == CoreSkinCompatibility.GEOMETRY_RUNA_CIBERNETICA_V1 -> SkinDimensionSpec(
                    supportedModes = DEFAULT_MODES,
                    naturalAspectRatio = 1.0f,
                    compactScale = 1.0f,
                    expandedScale = 1.35f,
                    immersiveScale = 1.62f,
                    marginRatio = 0.05f,
                    compactAnchorOffsetY = 0f,
                    expandedAnchorOffsetY = -0.04f,
                    immersiveAnchorOffsetY = -0.07f,
                    hitBoxRadiusRatio = 0.43f
                )
                bodyMode == CoreBodyMode.SKIN_PACKAGE &&
                    geometryType == CoreSkinCompatibility.GEOMETRY_HOLOGRAM_PORTRAIT_V1 -> SkinDimensionSpec(
                    supportedModes = DEFAULT_MODES,
                    naturalAspectRatio = 0.75f,
                    expandedAspectRatio = 0.75f,
                    immersiveAspectRatio = 0.75f,
                    compactScale = 0.94f,
                    expandedScale = 1.18f,
                    immersiveScale = 1.44f,
                    marginRatio = 0.06f,
                    compactAnchorOffsetY = 0f,
                    expandedAnchorOffsetY = 0.02f,
                    immersiveAnchorOffsetY = 0.08f,
                    hitBoxRadiusRatio = 0.44f
                )
                else -> SkinDimensionSpec()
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

object CoreRendererIds {
    const val CLASSIC_SPHERE = "classic_sphere_v1"
    const val MAYA_HOLOGRAM = "maya_hologram_v1"
    const val AURA_QUARTZ_CRYSTAL = "aura_quartz_crystal_v1"
    const val FLORA_ETEREA_SEED = "flora_eterea_seed_v1"
    const val KINTSUGI_LUNAR_ORB = "kintsugi_lunar_orb_v1"
    const val RELOJOARIA_ASTRAL_ORB = "relojoaria_astral_orb_v1"
    const val SPHERE_PACKAGE = "sphere_package_v1"
    const val LUMEN_SOLAR_ENTITY = "lumen_solar_v1"
    const val DRAGAO_PLASMA_ENTITY = "dragao_plasma_v1"
    const val VORTICE_NEBULOSA_ENTITY = "vortice_nebulosa_v1"
    const val SINGULARIDADE_ABISSAL_ENTITY = "singularidade_abissal_v1"
    const val KITSUNE_ASTRAL_ENTITY = "kitsune_astral_v1"
    const val CIDADELA_ORBITAL_ENTITY = "cidadela_orbital_v1"
    const val FENDA_DIMENSIONAL_ENTITY = "fenda_dimensional_v1"
    const val RELIQUIA_ASTRAL_ENTITY = "reliquia_astral_v1"
    const val ESFERA_PRIMORDIAL_ENTITY = "esfera_primordial_v1"
    const val RUNA_CIBERNETICA_ENTITY = "runa_cibernetica_v1"
    const val HOLOGRAM_PORTRAIT_V1 = "hologram_portrait_v1"

    fun defaultFor(bodyMode: CoreBodyMode, geometryType: String): String {
        if (bodyMode == CoreBodyMode.SKIN_PACKAGE &&
            geometryType != CoreSkinCompatibility.GEOMETRY_SPHERE_V1
        ) {
            return geometryType
        }
        return when (bodyMode) {
            CoreBodyMode.CLASSIC_BITMAP -> CLASSIC_SPHERE
            CoreBodyMode.MAYA_HOLOGRAM -> MAYA_HOLOGRAM
            CoreBodyMode.AURA_QUARTZ -> AURA_QUARTZ_CRYSTAL
            CoreBodyMode.FLORA_ETEREA -> FLORA_ETEREA_SEED
            CoreBodyMode.KINTSUGI_LUNAR -> KINTSUGI_LUNAR_ORB
            CoreBodyMode.RELOJOARIA_ASTRAL -> RELOJOARIA_ASTRAL_ORB
            CoreBodyMode.SKIN_PACKAGE -> SPHERE_PACKAGE
        }
    }
}

interface CoreBodyConfig {
    val geometryType: String
    val usesOrbitalSystem: Boolean
}

data class SphereBodyConfig(
    override val geometryType: String = CoreSkinCompatibility.GEOMETRY_SPHERE_V1,
    override val usesOrbitalSystem: Boolean = true,
    val materialFinish: CoreMaterialFinish = CoreMaterialFinish.CLASSIC,
    val coreTintColor: Int = 0xFFFFFFFF.toInt(),
    val specularColor: Int = 0xFFE2E8F0.toInt(),
    val metalBaseDarkColor: Int = 0xFF111622.toInt(),
    val metalBaseLightColor: Int = 0xFF334155.toInt(),
    val rimHighlightColor: Int = 0xFF94A3B8.toInt(),
    val rimWidthRatio: Float = 0.048f,
    val bodyTextureAlpha: Float = 0.45f,
    val specularSweepSpeed: Float = 0.35f,
    val specularIntensity: Float = 0.55f,
    val innerEnergyIntensity: Float = 0.78f,
    val innerRingCount: Int = 2,
    val innerRingRotationSpeed: Float = 0.40f,
    val bodyTextureBitmap: Bitmap? = null,
    val emissiveBitmap: Bitmap? = null,
    val specularMaskBitmap: Bitmap? = null
) : CoreBodyConfig

data class LumenSolarBodyConfig(
    override val geometryType: String = CoreSkinCompatibility.GEOMETRY_LUMEN_SOLAR_V1,
    override val usesOrbitalSystem: Boolean = false,
    val bodyLightColor: Int = 0xFFFFD166.toInt(),
    val bodyAmberColor: Int = 0xFFFF9F1C.toInt(),
    val coreGlowColor: Int = 0xFFFFF7D6.toInt(),
    val cheekGlowColor: Int = 0xFFFF8C69.toInt(),
    val eyeIrisColor: Int = 0xFF9A4608.toInt(),
    val eyePupilColor: Int = 0xFF281004.toInt(),
    val levitationAmplitudeRatio: Float = 0.055f,
    val levitationPeriodMs: Float = 3200f,
    val blinkIntervalMs: Float = 3900f
) : CoreBodyConfig

data class DragaoPlasmaBodyConfig(
    override val geometryType: String = CoreSkinCompatibility.GEOMETRY_DRAGAO_PLASMA_V1,
    override val usesOrbitalSystem: Boolean = false,
    val scaleDarkColor: Int = 0xFF11131B.toInt(),
    val scaleMidColor: Int = 0xFF2A2E3F.toInt(),
    val scaleHighlightColor: Int = 0xFF565E78.toInt(),
    val plasmaCyanColor: Int = 0xFF00F5D4.toInt(),
    val plasmaVioletColor: Int = 0xFF9D4EDD.toInt(),
    val eyeCyanColor: Int = 0xFF00F5D4.toInt(),
    val wingBeatPeriodMs: Float = 2600f,
    val levitationPeriodMs: Float = 3400f,
    val blinkIntervalMs: Float = 4200f
) : CoreBodyConfig

data class VorticeNebulosaBodyConfig(
    override val geometryType: String = CoreSkinCompatibility.GEOMETRY_VORTICE_NEBULOSA_V1,
    override val usesOrbitalSystem: Boolean = false,
    val voidColor: Int = 0xFF05040D.toInt(),
    val violetColor: Int = 0xFF9D4EDD.toInt(),
    val magentaColor: Int = 0xFFFF007F.toInt(),
    val cyanSparkColor: Int = 0xFF00F5D4.toInt(),
    val stellarBlueColor: Int = 0xFF0B74FF.toInt(),
    val stellarCoreColor: Int = 0xFFB8E8FF.toInt(),
    val rotationPeriodMs: Float = 5800f,
    val corePulsePeriodMs: Float = 2900f
) : CoreBodyConfig

data class SingularidadeAbissalBodyConfig(
    override val geometryType: String = CoreSkinCompatibility.GEOMETRY_SINGULARIDADE_ABISSAL_V1,
    override val usesOrbitalSystem: Boolean = false,
    val horizonColor: Int = 0xFF000000.toInt(),
    val rimHighlightColor: Int = 0xFFFFF3B0.toInt(),
    val rimAmberColor: Int = 0xFFFF9E00.toInt(),
    val copperDustColor: Int = 0xFFC47A48.toInt(),
    val nebulaCyanColor: Int = 0xFF0096C7.toInt(),
    val nebulaDeepBlueColor: Int = 0xFF023E8A.toInt(),
    val rotationPeriodMs: Float = 8600f,
    val suctionCyclePeriodMs: Float = 4200f
) : CoreBodyConfig

data class KitsuneAstralBodyConfig(
    override val geometryType: String = CoreSkinCompatibility.GEOMETRY_KITSUNE_ASTRAL_V1,
    override val usesOrbitalSystem: Boolean = false,
    val astralCyanColor: Int = 0xFF00F5D4.toInt(),
    val astralVioletColor: Int = 0xFFFFF3B0.toInt(),
    val runeGlowColor: Int = 0xFFFFF3B0.toInt(),
    val levitationPeriodMs: Float = 3500f
) : CoreBodyConfig

data class CidadelaOrbitalBodyConfig(
    override val geometryType: String = CoreSkinCompatibility.GEOMETRY_CIDADELA_ORBITAL_V1,
    override val usesOrbitalSystem: Boolean = false,
    val sunCoreColor: Int = 0xFFFFFFFF.toInt(),
    val sunCyanColor: Int = 0xFF00E5FF.toInt(),
    val thrusterBlueColor: Int = 0xFF38BDF8.toInt(),
    val levitationPeriodMs: Float = 4200f
) : CoreBodyConfig

data class FendaDimensionalBodyConfig(
    override val geometryType: String = CoreSkinCompatibility.GEOMETRY_FENDA_DIMENSIONAL_V1,
    override val usesOrbitalSystem: Boolean = false,
    val violetColor: Int = 0xFF9D4EDD.toInt(),
    val goldColor: Int = 0xFFFF9E00.toInt(),
    val cyanColor: Int = 0xFF00F5D4.toInt(),
    val starCoreColor: Int = 0xFFFFF3B0.toInt(),
    val tunnelPulsePeriodMs: Float = 2800f
) : CoreBodyConfig

data class ReliquiaAstralBodyConfig(
    override val geometryType: String = CoreSkinCompatibility.GEOMETRY_RELIQUIA_ASTRAL_V1,
    override val usesOrbitalSystem: Boolean = false,
    val goldColor: Int = 0xFFFFC94D.toInt(),
    val plasmaVioletColor: Int = 0xFFD946EF.toInt(),
    val galaxyBlueColor: Int = 0xFF38BDF8.toInt(),
    val crystalCyanColor: Int = 0xFF22D3EE.toInt(),
    val levitationPeriodMs: Float = 3600f
) : CoreBodyConfig

data class EsferaPrimordialBodyConfig(
    override val geometryType: String = CoreSkinCompatibility.GEOMETRY_ESFERA_PRIMORDIAL_V1,
    override val usesOrbitalSystem: Boolean = false,
    val plasmaCyanColor: Int = 0xFF00F0FF.toInt(),
    val plasmaMagentaColor: Int = 0xFFFF3ED6.toInt(),
    val coreBlueColor: Int = 0xFF3B82F6.toInt(),
    val plasmaPulsePeriodMs: Float = 2600f
) : CoreBodyConfig

data class RunaCiberneticaBodyConfig(
    override val geometryType: String = CoreSkinCompatibility.GEOMETRY_RUNA_CIBERNETICA_V1,
    override val usesOrbitalSystem: Boolean = false,
    val crimsonCoreColor: Int = 0xFFFF1E56.toInt(),
    val electricVioletColor: Int = 0xFFA855F7.toInt(),
    val prismCyanColor: Int = 0xFF38BDF8.toInt(),
    val levitationPeriodMs: Float = 3400f
) : CoreBodyConfig

enum class HologramAnimationPreset(val id: String) {
    PLAYFUL_3D("playful_3d"),
    ORGANIC_IRIS("organic_iris"),
    MAYA_INTERACTIVE("maya_interactive"),
    LUNA_EXPRESSIVE("luna_expressive"),
    HAGALEL_TACTICAL("hagalel_tactical");

    companion object {
        fun fromId(raw: String?): HologramAnimationPreset {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return values().firstOrNull { it.id == clean } ?: PLAYFUL_3D
        }
    }
}

data class HologramPortraitBodyConfig(
    override val geometryType: String = CoreSkinCompatibility.GEOMETRY_HOLOGRAM_PORTRAIT_V1,
    override val usesOrbitalSystem: Boolean = false,
    val drawableName: String = DEFAULT_DRAWABLE_NAME,
    val animationPreset: HologramAnimationPreset = HologramAnimationPreset.PLAYFUL_3D,
    val neonCyanColor: Int = 0xFF00F0FF.toInt(),
    val neonPinkColor: Int = 0xFFFF4FD8.toInt(),
    val scanlineAlpha: Float = 0.24f
) : CoreBodyConfig {
    companion object {
        const val DEFAULT_DRAWABLE_NAME = "skin_hologram_amore"
        const val IRIS_DRAWABLE_NAME = "skin_hologram_iris"
        const val MAYA_DRAWABLE_NAME = "skin_hologram_maya"
        const val LUNA_DRAWABLE_NAME = "skin_hologram_luna"
        const val HAGALEL_DRAWABLE_NAME = "hagalel_hologram"
    }
}

data class CoreSkinSpec(
    val skinId: String,
    val displayName: String,
    val bodyMode: CoreBodyMode,
    val geometryType: String = CoreSkinCompatibility.GEOMETRY_SPHERE_V1,
    val rendererId: String = "",
    val primaryColor: Int = 0xFF22D3EE.toInt(),
    val secondaryColor: Int = 0xFFF59E0B.toInt(),
    val auraColor: Int = 0xFF22D3EE.toInt(),
    val glowIntensity: Float = 1f,
    val auraRadiusRatio: Float = 1.24f,
    val breathPeriodMs: Float = 4000f,
    val breathScaleAmp: Float = 0.042f,
    val orbs: List<CoreOrbVisualSpec> = emptyList(),
    val particles: CoreParticleSpec = CoreParticleSpec(),
    val telemetry: CoreTelemetryStyle = CoreTelemetryStyle(),
    val allowsHudHarmonize: Boolean = true,
    val dimensionSpec: SkinDimensionSpec = SkinDimensionSpec.defaultFor(bodyMode, geometryType),
    val bodyConfig: CoreBodyConfig = SphereBodyConfig(),
    val recommendedWallpaperId: String? = null,
    val hasIriunayaEntityHud: Boolean = false,
    val hudTagline: String = ""
) {
    val usesOrbitalSystem: Boolean
        get() = bodyConfig.usesOrbitalSystem

    fun resolveRendererId(): String {
        return rendererId.ifBlank { CoreRendererIds.defaultFor(bodyMode, geometryType) }
    }

    fun sphereBodyOrDefault(): SphereBodyConfig {
        return (bodyConfig as? SphereBodyConfig) ?: SphereBodyConfig()
    }

    fun lumenSolarBodyOrDefault(): LumenSolarBodyConfig {
        return (bodyConfig as? LumenSolarBodyConfig) ?: LumenSolarBodyConfig()
    }

    fun dragaoPlasmaBodyOrDefault(): DragaoPlasmaBodyConfig {
        return (bodyConfig as? DragaoPlasmaBodyConfig) ?: DragaoPlasmaBodyConfig()
    }

    fun vorticeNebulosaBodyOrDefault(): VorticeNebulosaBodyConfig {
        return (bodyConfig as? VorticeNebulosaBodyConfig) ?: VorticeNebulosaBodyConfig()
    }

    fun singularidadeAbissalBodyOrDefault(): SingularidadeAbissalBodyConfig {
        return (bodyConfig as? SingularidadeAbissalBodyConfig) ?: SingularidadeAbissalBodyConfig()
    }

    fun kitsuneAstralBodyOrDefault(): KitsuneAstralBodyConfig {
        return (bodyConfig as? KitsuneAstralBodyConfig) ?: KitsuneAstralBodyConfig()
    }

    fun cidadelaOrbitalBodyOrDefault(): CidadelaOrbitalBodyConfig {
        return (bodyConfig as? CidadelaOrbitalBodyConfig) ?: CidadelaOrbitalBodyConfig()
    }

    fun fendaDimensionalBodyOrDefault(): FendaDimensionalBodyConfig {
        return (bodyConfig as? FendaDimensionalBodyConfig) ?: FendaDimensionalBodyConfig()
    }

    fun reliquiaAstralBodyOrDefault(): ReliquiaAstralBodyConfig {
        return (bodyConfig as? ReliquiaAstralBodyConfig) ?: ReliquiaAstralBodyConfig()
    }

    fun esferaPrimordialBodyOrDefault(): EsferaPrimordialBodyConfig {
        return (bodyConfig as? EsferaPrimordialBodyConfig) ?: EsferaPrimordialBodyConfig()
    }

    fun runaCiberneticaBodyOrDefault(): RunaCiberneticaBodyConfig {
        return (bodyConfig as? RunaCiberneticaBodyConfig) ?: RunaCiberneticaBodyConfig()
    }

    fun hologramPortraitBodyOrDefault(): HologramPortraitBodyConfig {
        return (bodyConfig as? HologramPortraitBodyConfig) ?: HologramPortraitBodyConfig()
    }
}

data class CoreSkinCompatibility(
    val minHilmVersionCode: Int = 1,
    val maxHilmVersionCode: Int? = null,
    val minApiLevel: Int = 23,
    val geometryType: String = GEOMETRY_SPHERE_V1
) {
    companion object {
        const val GEOMETRY_SPHERE_V1 = "sphere_v1"
        const val GEOMETRY_LUMEN_SOLAR_V1 = "lumen_solar_v1"
        const val GEOMETRY_DRAGAO_PLASMA_V1 = "dragao_plasma_v1"
        const val GEOMETRY_VORTICE_NEBULOSA_V1 = "vortice_nebulosa_v1"
        const val GEOMETRY_SINGULARIDADE_ABISSAL_V1 = "singularidade_abissal_v1"
        const val GEOMETRY_KITSUNE_ASTRAL_V1 = "kitsune_astral_v1"
        const val GEOMETRY_CIDADELA_ORBITAL_V1 = "cidadela_orbital_v1"
        const val GEOMETRY_FENDA_DIMENSIONAL_V1 = "fenda_dimensional_v1"
        const val GEOMETRY_RELIQUIA_ASTRAL_V1 = "reliquia_astral_v1"
        const val GEOMETRY_ESFERA_PRIMORDIAL_V1 = "esfera_primordial_v1"
        const val GEOMETRY_RUNA_CIBERNETICA_V1 = "runa_cibernetica_v1"
        const val GEOMETRY_HOLOGRAM_PORTRAIT_V1 = "hologram_portrait_v1"
        val SUPPORTED_GEOMETRY_TYPES = setOf(
            GEOMETRY_SPHERE_V1,
            GEOMETRY_LUMEN_SOLAR_V1,
            GEOMETRY_DRAGAO_PLASMA_V1,
            GEOMETRY_VORTICE_NEBULOSA_V1,
            GEOMETRY_SINGULARIDADE_ABISSAL_V1,
            GEOMETRY_KITSUNE_ASTRAL_V1,
            GEOMETRY_CIDADELA_ORBITAL_V1,
            GEOMETRY_FENDA_DIMENSIONAL_V1,
            GEOMETRY_RELIQUIA_ASTRAL_V1,
            GEOMETRY_ESFERA_PRIMORDIAL_V1,
            GEOMETRY_RUNA_CIBERNETICA_V1,
            GEOMETRY_HOLOGRAM_PORTRAIT_V1
        )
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
    val installedDirPath: String? = null,
    val recommendedWallpaperId: String? = null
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
