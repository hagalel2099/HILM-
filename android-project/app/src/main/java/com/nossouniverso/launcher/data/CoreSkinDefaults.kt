package com.nossouniverso.launcher.data

import com.nossouniverso.launcher.model.CoreBodyMode
import com.nossouniverso.launcher.model.CoreMaterialFinish
import com.nossouniverso.launcher.model.CoreOrbVisualSpec
import com.nossouniverso.launcher.model.CoreParticleSpec
import com.nossouniverso.launcher.model.CoreSkinSpec
import com.nossouniverso.launcher.model.CoreTelemetryStyle
import com.nossouniverso.launcher.model.SphereBodyConfig

object CoreSkinDefaults {

    fun classicOrbSpecs(): List<CoreOrbVisualSpec> = listOf(
        // Íris: cobre luminoso
        CoreOrbVisualSpec(
            periodMs = 4900f,
            basePhase = 0.45f,
            semiMajorRatio = 53.5f / 214f,
            eccentricity = 0.12f,
            argPeriapsisRad = 1.11f,
            inclinationDeg = 61.5f,
            yawDeg = 9.9f,
            rollDeg = -28.0f,
            coreColor = 0xFFFFF3E0.toInt(),
            midColor = 0xFFFB923C.toInt(),
            edgeColor = 0xFFC2410C.toInt(),
            haloColor = 0xB2EA580C.toInt(),
            trailR = 234,
            trailG = 88,
            trailB = 12,
            trailCoreR = 253,
            trailCoreG = 186,
            trailCoreB = 116
        ),
        // Luna: violeta elétrico
        CoreOrbVisualSpec(
            periodMs = 6300f,
            basePhase = 2.55f,
            semiMajorRatio = 57.5f / 214f,
            eccentricity = 0.14f,
            argPeriapsisRad = 1.66f,
            inclinationDeg = -63.1f,
            yawDeg = 3.9f,
            rollDeg = 26.0f,
            coreColor = 0xFFF5F3FF.toInt(),
            midColor = 0xFFA855F7.toInt(),
            edgeColor = 0xFF6D28D9.toInt(),
            haloColor = 0xB88B5CF6.toInt(),
            trailR = 139,
            trailG = 92,
            trailB = 246,
            trailCoreR = 221,
            trailCoreG = 214,
            trailCoreB = 254
        ),
        // Maya: dourado com reflexos de mel
        CoreOrbVisualSpec(
            periodMs = 7900f,
            basePhase = 4.65f,
            semiMajorRatio = 61.5f / 214f,
            eccentricity = 0.12f,
            argPeriapsisRad = 2.19f,
            inclinationDeg = 67.0f,
            yawDeg = -2.5f,
            rollDeg = 72.0f,
            coreColor = 0xFFFFFDF2.toInt(),
            midColor = 0xFFFBBF24.toInt(),
            edgeColor = 0xFFB45309.toInt(),
            haloColor = 0xB2F59E0B.toInt(),
            trailR = 217,
            trailG = 119,
            trailB = 6,
            trailCoreR = 253,
            trailCoreG = 224,
            trailCoreB = 71
        )
    )

    fun mayaOrbSpecs(): List<CoreOrbVisualSpec> = listOf(
        // Dourado-mel
        CoreOrbVisualSpec(
            periodMs = 5200f,
            basePhase = 0.35f,
            semiMajorRatio = 54.5f / 214f,
            eccentricity = 0.12f,
            argPeriapsisRad = 1.05f,
            inclinationDeg = 60.0f,
            yawDeg = 10.5f,
            rollDeg = -26.0f,
            coreColor = 0xFFFFFDF2.toInt(),
            midColor = 0xFFF5B942.toInt(),
            edgeColor = 0xFFB87614.toInt(),
            haloColor = 0xB6F5B942.toInt(),
            trailR = 217,
            trailG = 148,
            trailB = 26,
            trailCoreR = 255,
            trailCoreG = 228,
            trailCoreB = 158
        ),
        // Azul elétrico / ciano holográfico
        CoreOrbVisualSpec(
            periodMs = 6500f,
            basePhase = 2.45f,
            semiMajorRatio = 58.5f / 214f,
            eccentricity = 0.14f,
            argPeriapsisRad = 1.62f,
            inclinationDeg = -63.0f,
            yawDeg = 4.2f,
            rollDeg = 28.0f,
            coreColor = 0xFFE4FAFF.toInt(),
            midColor = 0xFF38BDF8.toInt(),
            edgeColor = 0xFF2563EB.toInt(),
            haloColor = 0xB638BDF8.toInt(),
            trailR = 37,
            trailG = 99,
            trailB = 235,
            trailCoreR = 147,
            trailCoreG = 215,
            trailCoreB = 253
        ),
        // Cobre metálico
        CoreOrbVisualSpec(
            periodMs = 7800f,
            basePhase = 4.55f,
            semiMajorRatio = 61.5f / 214f,
            eccentricity = 0.11f,
            argPeriapsisRad = 2.24f,
            inclinationDeg = 66.5f,
            yawDeg = -3.0f,
            rollDeg = 70.0f,
            coreColor = 0xFFFFE8D6.toInt(),
            midColor = 0xFFC47A48.toInt(),
            edgeColor = 0xFF7C3F1C.toInt(),
            haloColor = 0xB0C47A48.toInt(),
            trailR = 196,
            trailG = 122,
            trailB = 72,
            trailCoreR = 253,
            trailCoreG = 186,
            trailCoreB = 116
        )
    )

    fun classicDefaultSpec(): CoreSkinSpec = CoreSkinSpec(
        skinId = ShortcutStorage.CORE_SKIN_AUTO,
        displayName = "IRIUNAYA Core",
        bodyMode = CoreBodyMode.CLASSIC_BITMAP,
        primaryColor = 0xFF22D3EE.toInt(),
        secondaryColor = 0xFFF59E0B.toInt(),
        auraColor = 0xFF22D3EE.toInt(),
        breathPeriodMs = 4000f,
        breathScaleAmp = 0.042f,
        orbs = classicOrbSpecs(),
        particles = CoreParticleSpec(enabled = false),
        telemetry = CoreTelemetryStyle(
            batteryChargingColor = 0xFF22D3EE.toInt(),
            batteryLowColor = 0xFFF59E0B.toInt(),
            pillBgColor = 0xE8090F1B.toInt(),
            pillStrokeColor = 0xFF22D3EE.toInt(),
            pillDotColor = 0xFFF59E0B.toInt(),
            pillTextColor = 0xFFFFFFFF.toInt()
        ),
        allowsHudHarmonize = true,
        bodyConfig = SphereBodyConfig(
            materialFinish = CoreMaterialFinish.CLASSIC
        )
    )

    fun mayaNativeSpec(): CoreSkinSpec = CoreSkinSpec(
        skinId = "native_maya",
        displayName = "Maya Holographic Presence",
        bodyMode = CoreBodyMode.MAYA_HOLOGRAM,
        primaryColor = 0xFFF5B942.toInt(),
        secondaryColor = 0xFF38BDF8.toInt(),
        auraColor = 0xFF38BDF8.toInt(),
        breathPeriodMs = 4600f,
        breathScaleAmp = 0.0f,
        orbs = mayaOrbSpecs(),
        particles = CoreParticleSpec(enabled = false),
        telemetry = CoreTelemetryStyle(
            batteryChargingColor = 0xFF38BDF8.toInt(),
            batteryLowColor = 0xFFF5B942.toInt(),
            pillBgColor = 0xE8090F1B.toInt(),
            pillStrokeColor = 0xFFF5B942.toInt(),
            pillDotColor = 0xFF38BDF8.toInt(),
            pillTextColor = 0xFFFFFFFF.toInt()
        ),
        allowsHudHarmonize = true,
        bodyConfig = SphereBodyConfig(
            materialFinish = CoreMaterialFinish.METALLIC_TITANIUM
        )
    )
}

object CoreSkinColorHarmonizer {

    private const val COLOR_WHITE = 0xFFFFFFFF.toInt()
    private const val COLOR_BLACK = 0xFF000000.toInt()

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int {
        return ((a and 0xFF) shl 24) or
            ((r and 0xFF) shl 16) or
            ((g and 0xFF) shl 8) or
            (b and 0xFF)
    }

    private fun alphaOf(color: Int): Int = (color ushr 24) and 0xFF
    private fun redOf(color: Int): Int = (color ushr 16) and 0xFF
    private fun greenOf(color: Int): Int = (color ushr 8) and 0xFF
    private fun blueOf(color: Int): Int = color and 0xFF

    fun blend(c0: Int, c1: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val a = (alphaOf(c0) + (alphaOf(c1) - alphaOf(c0)) * f).toInt().coerceIn(0, 255)
        val r = (redOf(c0) + (redOf(c1) - redOf(c0)) * f).toInt().coerceIn(0, 255)
        val g = (greenOf(c0) + (greenOf(c1) - greenOf(c0)) * f).toInt().coerceIn(0, 255)
        val b = (blueOf(c0) + (blueOf(c1) - blueOf(c0)) * f).toInt().coerceIn(0, 255)
        return argb(a, r, g, b)
    }

    fun harmonizeWithHud(
        spec: CoreSkinSpec,
        hudPrimaryColor: Int,
        hudSecondaryColor: Int,
        glowIntensityPercent: Int
    ): CoreSkinSpec {
        if (!spec.allowsHudHarmonize || spec.bodyMode != CoreBodyMode.SKIN_PACKAGE) {
            return spec
        }
        val midMix = blend(hudPrimaryColor, hudSecondaryColor, 0.50f)
        val primaryCore = blend(hudPrimaryColor, COLOR_WHITE, 0.78f)
        val primaryEdge = blend(hudPrimaryColor, COLOR_BLACK, 0.42f)
        val secondaryCore = blend(hudSecondaryColor, COLOR_WHITE, 0.78f)
        val secondaryEdge = blend(hudSecondaryColor, COLOR_BLACK, 0.42f)
        val triCore = blend(midMix, COLOR_WHITE, 0.80f)
        val triEdge = blend(midMix, COLOR_BLACK, 0.45f)

        val harmonizedOrbs = if (spec.usesOrbitalSystem) {
            val baseOrbs = if (spec.orbs.size == 3) spec.orbs else CoreSkinDefaults.classicOrbSpecs()
            listOf(
                recolorOrb(baseOrbs[0], primaryCore, hudPrimaryColor, primaryEdge),
                recolorOrb(baseOrbs[1], secondaryCore, hudSecondaryColor, secondaryEdge),
                recolorOrb(baseOrbs[2], triCore, midMix, triEdge)
            )
        } else {
            spec.orbs
        }

        val updatedBodyConfig = when (val body = spec.bodyConfig) {
            is SphereBodyConfig -> body.copy(
                coreTintColor = blend(hudPrimaryColor, COLOR_WHITE, 0.65f),
                specularColor = blend(hudSecondaryColor, COLOR_WHITE, 0.55f),
                rimHighlightColor = blend(hudPrimaryColor, COLOR_WHITE, 0.35f)
            )
            else -> body
        }

        val glowScale = (glowIntensityPercent / 68f).coerceIn(0.15f, 1.45f)
        return spec.copy(
            primaryColor = hudPrimaryColor,
            secondaryColor = hudSecondaryColor,
            auraColor = hudPrimaryColor,
            glowIntensity = (spec.glowIntensity * glowScale).coerceIn(0.15f, 1.55f),
            orbs = harmonizedOrbs,
            particles = spec.particles.copy(
                primaryColor = hudPrimaryColor,
                secondaryColor = hudSecondaryColor
            ),
            telemetry = spec.telemetry.copy(
                batteryChargingColor = hudPrimaryColor,
                batteryLowColor = hudSecondaryColor,
                pillStrokeColor = hudPrimaryColor,
                pillDotColor = hudSecondaryColor
            ),
            bodyConfig = updatedBodyConfig
        )
    }

    private fun recolorOrb(
        source: CoreOrbVisualSpec,
        coreColor: Int,
        midColor: Int,
        edgeColor: Int
    ): CoreOrbVisualSpec {
        val coreTrail = blend(midColor, COLOR_WHITE, 0.52f)
        return source.copy(
            coreColor = coreColor,
            midColor = midColor,
            edgeColor = edgeColor,
            haloColor = argb(180, redOf(midColor), greenOf(midColor), blueOf(midColor)),
            trailR = redOf(midColor),
            trailG = greenOf(midColor),
            trailB = blueOf(midColor),
            trailCoreR = redOf(coreTrail),
            trailCoreG = greenOf(coreTrail),
            trailCoreB = blueOf(coreTrail)
        )
    }
}
