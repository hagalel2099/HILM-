package com.nossouniverso.launcher.data

import com.nossouniverso.launcher.model.BatimentoCardiacoBodyConfig
import com.nossouniverso.launcher.model.CidadelaOrbitalBodyConfig
import com.nossouniverso.launcher.model.CoreBodyMode
import com.nossouniverso.launcher.model.FendaDimensionalBodyConfig
import com.nossouniverso.launcher.model.CoreMaterialFinish
import com.nossouniverso.launcher.model.CoreOrbVisualSpec
import com.nossouniverso.launcher.model.CoreParticleSpec
import com.nossouniverso.launcher.model.CoreSkinSpec
import com.nossouniverso.launcher.model.CoreTelemetryStyle
import com.nossouniverso.launcher.model.DragaoPlasmaBodyConfig
import com.nossouniverso.launcher.model.KitsuneAstralBodyConfig
import com.nossouniverso.launcher.model.LumenSolarBodyConfig
import com.nossouniverso.launcher.model.SphereBodyConfig
import com.nossouniverso.launcher.model.VorticeNebulosaBodyConfig
import com.nossouniverso.launcher.model.SingularidadeAbissalBodyConfig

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

    fun auraQuartzOrbSpecs(): List<CoreOrbVisualSpec> = listOf(
        // Anel Ouro Rosé com trilha Lavanda suave
        CoreOrbVisualSpec(
            periodMs = 5400f,
            basePhase = 0.42f,
            semiMajorRatio = 55.0f / 214f,
            eccentricity = 0.11f,
            argPeriapsisRad = 0.98f,
            inclinationDeg = 62.5f,
            yawDeg = 11.2f,
            rollDeg = -25.0f,
            coreColor = 0xFFFFF0F5.toInt(),
            midColor = 0xFFF4A2B8.toInt(),
            edgeColor = 0xFFBA6885.toInt(),
            haloColor = 0xB8F4A2B8.toInt(),
            trailR = 224,
            trailG = 170,
            trailB = 255,
            trailCoreR = 255,
            trailCoreG = 240,
            trailCoreB = 245,
            trailThicknessScale = 0.66f,
            trailAlphaScale = 0.88f
        ),
        // Órbita Lavanda etérea
        CoreOrbVisualSpec(
            periodMs = 6800f,
            basePhase = 2.52f,
            semiMajorRatio = 59.0f / 214f,
            eccentricity = 0.13f,
            argPeriapsisRad = 1.68f,
            inclinationDeg = -64.0f,
            yawDeg = 4.5f,
            rollDeg = 27.0f,
            coreColor = 0xFFFFF0F5.toInt(),
            midColor = 0xFFE0AAFF.toInt(),
            edgeColor = 0xFF9D4EDD.toInt(),
            haloColor = 0xB6E0AAFF.toInt(),
            trailR = 224,
            trailG = 170,
            trailB = 255,
            trailCoreR = 244,
            trailCoreG = 162,
            trailCoreB = 184,
            trailThicknessScale = 0.62f,
            trailAlphaScale = 0.84f
        ),
        // Órbita Pérola & Quartzo Rosa
        CoreOrbVisualSpec(
            periodMs = 8300f,
            basePhase = 4.68f,
            semiMajorRatio = 62.5f / 214f,
            eccentricity = 0.10f,
            argPeriapsisRad = 2.28f,
            inclinationDeg = 67.5f,
            yawDeg = -3.2f,
            rollDeg = 71.0f,
            coreColor = 0xFFFFFFFF.toInt(),
            midColor = 0xFFFFD6E4.toInt(),
            edgeColor = 0xFFF4A2B8.toInt(),
            haloColor = 0xB0FFF0F5.toInt(),
            trailR = 244,
            trailG = 162,
            trailB = 184,
            trailCoreR = 255,
            trailCoreG = 240,
            trailCoreB = 245,
            trailThicknessScale = 0.58f,
            trailAlphaScale = 0.80f
        )
    )

    fun auraQuartzNativeSpec(): CoreSkinSpec = CoreSkinSpec(
        skinId = "native_aura_quartz",
        displayName = "Aura Quartz — Ouro Rosé & Cristal",
        bodyMode = CoreBodyMode.AURA_QUARTZ,
        primaryColor = 0xFFF4A2B8.toInt(),
        secondaryColor = 0xFFE0AAFF.toInt(),
        auraColor = 0xFFF4A2B8.toInt(),
        glowIntensity = 1.04f,
        auraRadiusRatio = 1.28f,
        breathPeriodMs = 4400f,
        breathScaleAmp = 0.028f,
        orbs = auraQuartzOrbSpecs(),
        particles = CoreParticleSpec(
            enabled = true,
            count = 16,
            primaryColor = 0xFFFFF0F5.toInt(),
            secondaryColor = 0xFFE0AAFF.toInt(),
            speedScale = 0.58f,
            minRadiusDp = 0.8f,
            maxRadiusDp = 1.85f,
            orbitDriftScale = 0.62f,
            alphaScale = 0.68f
        ),
        telemetry = CoreTelemetryStyle(
            batteryChargingColor = 0xFFE0AAFF.toInt(),
            batteryLowColor = 0xFFF4A2B8.toInt(),
            pillBgColor = 0xE8160D18.toInt(),
            pillStrokeColor = 0xFFF4A2B8.toInt(),
            pillDotColor = 0xFFE0AAFF.toInt(),
            pillTextColor = 0xFFFFF0F5.toInt()
        ),
        allowsHudHarmonize = true,
        bodyConfig = SphereBodyConfig(
            materialFinish = CoreMaterialFinish.ENERGY_CRYSTAL,
            coreTintColor = 0xFFFFF0F5.toInt(),
            specularColor = 0xFFF4A2B8.toInt(),
            rimHighlightColor = 0xFFFFF0F5.toInt()
        )
    )

    fun floraEtereaOrbSpecs(): List<CoreOrbVisualSpec> = listOf(
        // Órbita delicada em Coral Luminoso (#FF8A7A)
        CoreOrbVisualSpec(
            periodMs = 5600f,
            basePhase = 0.52f,
            semiMajorRatio = 53.5f / 214f,
            eccentricity = 0.10f,
            argPeriapsisRad = 0.94f,
            inclinationDeg = 63.0f,
            yawDeg = 10.0f,
            rollDeg = -24.0f,
            coreColor = 0xFFFFF8EE.toInt(),
            midColor = 0xFFFF8A7A.toInt(),
            edgeColor = 0xFFC94B3E.toInt(),
            haloColor = 0xBCFF8A7A.toInt(),
            trailR = 255,
            trailG = 138,
            trailB = 122,
            trailCoreR = 255,
            trailCoreG = 248,
            trailCoreB = 238,
            trailThicknessScale = 0.56f,
            trailAlphaScale = 0.84f
        ),
        // Órbita em Verde Esmeralda Bioluminescente (#00F59B)
        CoreOrbVisualSpec(
            periodMs = 7000f,
            basePhase = 2.62f,
            semiMajorRatio = 57.0f / 214f,
            eccentricity = 0.12f,
            argPeriapsisRad = 1.72f,
            inclinationDeg = -64.5f,
            yawDeg = 4.0f,
            rollDeg = 28.0f,
            coreColor = 0xFFFFF8EE.toInt(),
            midColor = 0xFF00F59B.toInt(),
            edgeColor = 0xFF068F60.toInt(),
            haloColor = 0xBA00F59B.toInt(),
            trailR = 0,
            trailG = 245,
            trailB = 155,
            trailCoreR = 255,
            trailCoreG = 248,
            trailCoreB = 238,
            trailThicknessScale = 0.54f,
            trailAlphaScale = 0.82f
        ),
        // Órbita de Pólen Coral & Marfim
        CoreOrbVisualSpec(
            periodMs = 8500f,
            basePhase = 4.74f,
            semiMajorRatio = 60.5f / 214f,
            eccentricity = 0.09f,
            argPeriapsisRad = 2.34f,
            inclinationDeg = 68.0f,
            yawDeg = -3.0f,
            rollDeg = 70.0f,
            coreColor = 0xFFFFF8EE.toInt(),
            midColor = 0xFFFFB2A6.toInt(),
            edgeColor = 0xFFFF8A7A.toInt(),
            haloColor = 0xB0FFF8EE.toInt(),
            trailR = 255,
            trailG = 138,
            trailB = 122,
            trailCoreR = 0,
            trailCoreG = 245,
            trailCoreB = 155,
            trailThicknessScale = 0.50f,
            trailAlphaScale = 0.78f
        )
    )

    fun floraEtereaNativeSpec(): CoreSkinSpec = CoreSkinSpec(
        skinId = "native_flora_eterea",
        displayName = "Flora Etérea — Botânica Bioluminescente",
        bodyMode = CoreBodyMode.FLORA_ETEREA,
        primaryColor = 0xFF00F59B.toInt(),
        secondaryColor = 0xFFFF8A7A.toInt(),
        auraColor = 0xFF00F59B.toInt(),
        glowIntensity = 1.06f,
        auraRadiusRatio = 1.26f,
        breathPeriodMs = 4200f,
        breathScaleAmp = 0.030f,
        orbs = floraEtereaOrbSpecs(),
        particles = CoreParticleSpec(
            enabled = true,
            count = 20,
            primaryColor = 0xFF00F59B.toInt(),
            secondaryColor = 0xFFFF8A7A.toInt(),
            speedScale = 0.44f,
            minRadiusDp = 0.85f,
            maxRadiusDp = 2.0f,
            orbitDriftScale = 0.48f,
            alphaScale = 0.74f
        ),
        telemetry = CoreTelemetryStyle(
            batteryChargingColor = 0xFF00F59B.toInt(),
            batteryLowColor = 0xFFFF8A7A.toInt(),
            pillBgColor = 0xEB071410.toInt(),
            pillStrokeColor = 0xFF00F59B.toInt(),
            pillDotColor = 0xFFFF8A7A.toInt(),
            pillTextColor = 0xFFFFF8EE.toInt()
        ),
        allowsHudHarmonize = true,
        bodyConfig = SphereBodyConfig(
            materialFinish = CoreMaterialFinish.ENERGY_CRYSTAL,
            coreTintColor = 0xFF00F59B.toInt(),
            specularColor = 0xFFFF8A7A.toInt(),
            rimHighlightColor = 0xFF00F59B.toInt()
        )
    )

    fun kintsugiLunarOrbSpecs(): List<CoreOrbVisualSpec> = listOf(
        // Órbita fina em Ouro Líquido (#E6B85C)
        CoreOrbVisualSpec(
            periodMs = 6000f,
            basePhase = 0.48f,
            semiMajorRatio = 55.5f / 214f,
            eccentricity = 0.08f,
            argPeriapsisRad = 0.92f,
            inclinationDeg = 64.0f,
            yawDeg = 9.5f,
            rollDeg = -22.0f,
            coreColor = 0xFFF5F2EB.toInt(),
            midColor = 0xFFE6B85C.toInt(),
            edgeColor = 0xFF9E7630.toInt(),
            haloColor = 0xA8E6B85C.toInt(),
            trailR = 230,
            trailG = 184,
            trailB = 92,
            trailCoreR = 245,
            trailCoreG = 242,
            trailCoreB = 235,
            trailThicknessScale = 0.48f,
            trailAlphaScale = 0.78f
        ),
        // Órbita fina em Branco Marfim Lunar (#F5F2EB)
        CoreOrbVisualSpec(
            periodMs = 7400f,
            basePhase = 2.60f,
            semiMajorRatio = 59.0f / 214f,
            eccentricity = 0.10f,
            argPeriapsisRad = 1.74f,
            inclinationDeg = -65.0f,
            yawDeg = 3.8f,
            rollDeg = 27.0f,
            coreColor = 0xFFFFFFFF.toInt(),
            midColor = 0xFFF5F2EB.toInt(),
            edgeColor = 0xFFC8C2B6.toInt(),
            haloColor = 0x9EF5F2EB.toInt(),
            trailR = 245,
            trailG = 242,
            trailB = 235,
            trailCoreR = 230,
            trailCoreG = 184,
            trailCoreB = 92,
            trailThicknessScale = 0.44f,
            trailAlphaScale = 0.74f
        ),
        // Órbita artesanal Ouro Envelhecido & Marfim
        CoreOrbVisualSpec(
            periodMs = 8900f,
            basePhase = 4.72f,
            semiMajorRatio = 62.5f / 214f,
            eccentricity = 0.08f,
            argPeriapsisRad = 2.30f,
            inclinationDeg = 67.5f,
            yawDeg = -3.0f,
            rollDeg = 72.0f,
            coreColor = 0xFFF5F2EB.toInt(),
            midColor = 0xFFC99738.toInt(),
            edgeColor = 0xFF7D5A1E.toInt(),
            haloColor = 0x9AE6B85C.toInt(),
            trailR = 201,
            trailG = 151,
            trailB = 56,
            trailCoreR = 245,
            trailCoreG = 242,
            trailCoreB = 235,
            trailThicknessScale = 0.42f,
            trailAlphaScale = 0.70f
        )
    )

    fun kintsugiLunarNativeSpec(): CoreSkinSpec = CoreSkinSpec(
        skinId = "native_kintsugi_lunar",
        displayName = "Kintsugi Lunar — Porcelana & Ouro",
        bodyMode = CoreBodyMode.KINTSUGI_LUNAR,
        primaryColor = 0xFFE6B85C.toInt(),
        secondaryColor = 0xFFF5F2EB.toInt(),
        auraColor = 0xFFE6B85C.toInt(),
        glowIntensity = 0.86f,
        auraRadiusRatio = 1.18f,
        breathPeriodMs = 4800f,
        breathScaleAmp = 0.020f,
        orbs = kintsugiLunarOrbSpecs(),
        particles = CoreParticleSpec(
            enabled = true,
            count = 14,
            primaryColor = 0xFFE6B85C.toInt(),
            secondaryColor = 0xFFF5F2EB.toInt(),
            speedScale = 0.40f,
            minRadiusDp = 0.75f,
            maxRadiusDp = 1.65f,
            orbitDriftScale = 0.42f,
            alphaScale = 0.62f
        ),
        telemetry = CoreTelemetryStyle(
            batteryChargingColor = 0xFFE6B85C.toInt(),
            batteryLowColor = 0xFFF5F2EB.toInt(),
            pillBgColor = 0xEB111114.toInt(),
            pillStrokeColor = 0xFFE6B85C.toInt(),
            pillDotColor = 0xFFF5F2EB.toInt(),
            pillTextColor = 0xFFF5F2EB.toInt()
        ),
        allowsHudHarmonize = true,
        bodyConfig = SphereBodyConfig(
            materialFinish = CoreMaterialFinish.STEALTH_MATTE,
            coreTintColor = 0xFFE6B85C.toInt(),
            specularColor = 0xFFF5F2EB.toInt(),
            rimHighlightColor = 0xFFE6B85C.toInt()
        )
    )

    fun relojoariaAstralOrbSpecs(): List<CoreOrbVisualSpec> = listOf(
        // Órbita de precisão em Ouro Champanhe (#F2D0A9)
        CoreOrbVisualSpec(
            periodMs = 5800f,
            basePhase = 0.40f,
            semiMajorRatio = 54.0f / 214f,
            eccentricity = 0.06f,
            argPeriapsisRad = 0.90f,
            inclinationDeg = 63.0f,
            yawDeg = 9.0f,
            rollDeg = -20.0f,
            coreColor = 0xFFFFF8EF.toInt(),
            midColor = 0xFFF2D0A9.toInt(),
            edgeColor = 0xFFB5946B.toInt(),
            haloColor = 0xA6F2D0A9.toInt(),
            trailR = 242,
            trailG = 208,
            trailB = 169,
            trailCoreR = 216,
            trailCoreG = 226,
            trailCoreB = 220,
            trailThicknessScale = 0.44f,
            trailAlphaScale = 0.78f
        ),
        // Órbita de precisão em Prata Lunar (#D8E2DC)
        CoreOrbVisualSpec(
            periodMs = 7200f,
            basePhase = 2.50f,
            semiMajorRatio = 58.0f / 214f,
            eccentricity = 0.08f,
            argPeriapsisRad = 1.72f,
            inclinationDeg = -64.0f,
            yawDeg = 4.0f,
            rollDeg = 26.0f,
            coreColor = 0xFFFFFFFF.toInt(),
            midColor = 0xFFD8E2DC.toInt(),
            edgeColor = 0xFF93A39E.toInt(),
            haloColor = 0x9CD8E2DC.toInt(),
            trailR = 216,
            trailG = 226,
            trailB = 220,
            trailCoreR = 242,
            trailCoreG = 208,
            trailCoreB = 169,
            trailThicknessScale = 0.40f,
            trailAlphaScale = 0.74f
        ),
        // Órbita astrolábio Latão Antigo & Champanhe
        CoreOrbVisualSpec(
            periodMs = 8600f,
            basePhase = 4.62f,
            semiMajorRatio = 61.5f / 214f,
            eccentricity = 0.06f,
            argPeriapsisRad = 2.28f,
            inclinationDeg = 67.0f,
            yawDeg = -3.0f,
            rollDeg = 70.0f,
            coreColor = 0xFFF2D0A9.toInt(),
            midColor = 0xFFB5946B.toInt(),
            edgeColor = 0xFF6B5335.toInt(),
            haloColor = 0x94F2D0A9.toInt(),
            trailR = 181,
            trailG = 148,
            trailB = 107,
            trailCoreR = 242,
            trailCoreG = 208,
            trailCoreB = 169,
            trailThicknessScale = 0.38f,
            trailAlphaScale = 0.68f
        )
    )

    fun relojoariaAstralNativeSpec(): CoreSkinSpec = CoreSkinSpec(
        skinId = "native_relojoaria_astral",
        displayName = "Relojoaria Astral — Astrolábio & Seda Noturna",
        bodyMode = CoreBodyMode.RELOJOARIA_ASTRAL,
        primaryColor = 0xFFF2D0A9.toInt(),
        secondaryColor = 0xFFD8E2DC.toInt(),
        auraColor = 0xFFF2D0A9.toInt(),
        glowIntensity = 0.82f,
        auraRadiusRatio = 1.16f,
        breathPeriodMs = 4800f,
        breathScaleAmp = 0.012f,
        orbs = relojoariaAstralOrbSpecs(),
        particles = CoreParticleSpec(
            enabled = true,
            count = 10,
            primaryColor = 0xFFF2D0A9.toInt(),
            secondaryColor = 0xFFD8E2DC.toInt(),
            speedScale = 0.35f,
            minRadiusDp = 0.70f,
            maxRadiusDp = 1.45f,
            orbitDriftScale = 0.38f,
            alphaScale = 0.54f
        ),
        telemetry = CoreTelemetryStyle(
            batteryChargingColor = 0xFFF2D0A9.toInt(),
            batteryLowColor = 0xFFD8E2DC.toInt(),
            pillBgColor = 0xEB0B132B.toInt(),
            pillStrokeColor = 0xFFF2D0A9.toInt(),
            pillDotColor = 0xFFD8E2DC.toInt(),
            pillTextColor = 0xFFD8E2DC.toInt()
        ),
        allowsHudHarmonize = true,
        bodyConfig = SphereBodyConfig(
            materialFinish = CoreMaterialFinish.METALLIC_TITANIUM,
            coreTintColor = 0xFFF2D0A9.toInt(),
            specularColor = 0xFFD8E2DC.toInt(),
            rimHighlightColor = 0xFFF2D0A9.toInt()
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
            is LumenSolarBodyConfig -> body.copy(
                bodyLightColor = blend(hudPrimaryColor, COLOR_WHITE, 0.32f),
                bodyAmberColor = hudSecondaryColor,
                coreGlowColor = blend(hudPrimaryColor, COLOR_WHITE, 0.78f)
            )
            is DragaoPlasmaBodyConfig -> body.copy(
                plasmaCyanColor = hudPrimaryColor,
                plasmaVioletColor = hudSecondaryColor,
                eyeCyanColor = blend(hudPrimaryColor, COLOR_WHITE, 0.25f)
            )
            is VorticeNebulosaBodyConfig -> body.copy(
                violetColor = hudPrimaryColor,
                magentaColor = hudSecondaryColor,
                cyanSparkColor = blend(hudPrimaryColor, COLOR_WHITE, 0.35f),
                stellarBlueColor = blend(hudPrimaryColor, hudSecondaryColor, 0.35f),
                stellarCoreColor = blend(hudPrimaryColor, COLOR_WHITE, 0.78f)
            )
            is SingularidadeAbissalBodyConfig -> body.copy(
                rimHighlightColor = blend(hudPrimaryColor, COLOR_WHITE, 0.72f),
                rimAmberColor = hudPrimaryColor,
                copperDustColor = blend(hudPrimaryColor, COLOR_BLACK, 0.25f),
                nebulaCyanColor = hudSecondaryColor,
                nebulaDeepBlueColor = blend(hudSecondaryColor, COLOR_BLACK, 0.45f)
            )
            is KitsuneAstralBodyConfig -> body.copy(
                astralCyanColor = hudPrimaryColor,
                astralVioletColor = hudSecondaryColor,
                runeGlowColor = blend(hudPrimaryColor, COLOR_WHITE, 0.55f)
            )
            is BatimentoCardiacoBodyConfig -> body.copy(
                ecgColor = hudPrimaryColor,
                ecgCoreColor = blend(hudPrimaryColor, COLOR_WHITE, 0.80f),
                heartGlowColor = hudSecondaryColor
            )
            is CidadelaOrbitalBodyConfig -> body.copy(
                sunCoreColor = blend(hudPrimaryColor, COLOR_WHITE, 0.80f),
                sunCyanColor = hudPrimaryColor,
                thrusterBlueColor = hudSecondaryColor
            )
            is FendaDimensionalBodyConfig -> body.copy(
                violetColor = hudPrimaryColor,
                goldColor = hudSecondaryColor,
                cyanColor = blend(hudPrimaryColor, COLOR_WHITE, 0.35f),
                starCoreColor = blend(hudSecondaryColor, COLOR_WHITE, 0.72f)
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
