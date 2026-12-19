package com.nossouniverso.launcher.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.nossouniverso.launcher.model.CoreBodyMode
import com.nossouniverso.launcher.model.CoreMaterialFinish
import com.nossouniverso.launcher.model.CoreOrbVisualSpec
import com.nossouniverso.launcher.model.CoreParticleSpec
import com.nossouniverso.launcher.model.CoreRendererIds
import com.nossouniverso.launcher.model.CoreSizeMode
import com.nossouniverso.launcher.model.CoreSkinCompatibility
import com.nossouniverso.launcher.model.CoreSkinPackageManifest
import com.nossouniverso.launcher.model.CoreSkinSpec
import com.nossouniverso.launcher.model.CoreTelemetryStyle
import com.nossouniverso.launcher.model.SkinDimensionSpec
import com.nossouniverso.launcher.model.CidadelaOrbitalBodyConfig
import com.nossouniverso.launcher.model.DragaoPlasmaBodyConfig
import com.nossouniverso.launcher.model.EsferaPrimordialBodyConfig
import com.nossouniverso.launcher.model.FendaDimensionalBodyConfig
import com.nossouniverso.launcher.model.HologramAnimationPreset
import com.nossouniverso.launcher.model.HologramPortraitBodyConfig
import com.nossouniverso.launcher.model.KitsuneAstralBodyConfig
import com.nossouniverso.launcher.model.LumenSolarBodyConfig
import com.nossouniverso.launcher.model.ReliquiaAstralBodyConfig
import com.nossouniverso.launcher.model.RunaCiberneticaBodyConfig
import com.nossouniverso.launcher.model.SphereBodyConfig
import com.nossouniverso.launcher.model.VorticeNebulosaBodyConfig
import com.nossouniverso.launcher.model.SingularidadeAbissalBodyConfig
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.max

object CoreSkinSpecLoader {

    private const val MAX_RUNTIME_TEXTURE_EDGE_PX = 512

    fun loadFromDirectory(
        packageDir: File,
        manifest: CoreSkinPackageManifest,
        localizedTitle: String = manifest.name,
        decodeBitmaps: Boolean = true
    ): Result<CoreSkinSpec> {
        val loaded = when (manifest.compatibility.geometryType) {
            CoreSkinCompatibility.GEOMETRY_SPHERE_V1 -> loadSphereV1Spec(
                packageDir = packageDir,
                manifest = manifest,
                localizedTitle = localizedTitle,
                decodeBitmaps = decodeBitmaps
            )
            CoreSkinCompatibility.GEOMETRY_LUMEN_SOLAR_V1 -> loadLumenSolarV1Spec(
                manifest = manifest,
                localizedTitle = localizedTitle
            )
            CoreSkinCompatibility.GEOMETRY_DRAGAO_PLASMA_V1 -> loadDragaoPlasmaV1Spec(
                manifest = manifest,
                localizedTitle = localizedTitle
            )
            CoreSkinCompatibility.GEOMETRY_VORTICE_NEBULOSA_V1 -> loadVorticeNebulosaV1Spec(
                manifest = manifest,
                localizedTitle = localizedTitle
            )
            CoreSkinCompatibility.GEOMETRY_SINGULARIDADE_ABISSAL_V1 -> loadSingularidadeAbissalV1Spec(
                manifest = manifest,
                localizedTitle = localizedTitle
            )
            CoreSkinCompatibility.GEOMETRY_KITSUNE_ASTRAL_V1 -> loadKitsuneAstralV1Spec(
                manifest = manifest,
                localizedTitle = localizedTitle
            )
            CoreSkinCompatibility.GEOMETRY_CIDADELA_ORBITAL_V1 -> loadCidadelaOrbitalV1Spec(
                manifest = manifest,
                localizedTitle = localizedTitle
            )
            CoreSkinCompatibility.GEOMETRY_FENDA_DIMENSIONAL_V1 -> loadFendaDimensionalV1Spec(
                manifest = manifest,
                localizedTitle = localizedTitle
            )
            CoreSkinCompatibility.GEOMETRY_RELIQUIA_ASTRAL_V1 -> loadReliquiaAstralV1Spec(
                manifest = manifest,
                localizedTitle = localizedTitle
            )
            CoreSkinCompatibility.GEOMETRY_ESFERA_PRIMORDIAL_V1 -> loadEsferaPrimordialV1Spec(
                manifest = manifest,
                localizedTitle = localizedTitle
            )
            CoreSkinCompatibility.GEOMETRY_RUNA_CIBERNETICA_V1 -> loadRunaCiberneticaV1Spec(
                manifest = manifest,
                localizedTitle = localizedTitle
            )
            CoreSkinCompatibility.GEOMETRY_HOLOGRAM_PORTRAIT_V1 -> loadHologramPortraitV1Spec(
                manifest = manifest,
                localizedTitle = localizedTitle
            )
            else -> Result.failure(
                IllegalStateException(
                    "Unsupported core geometryType '${manifest.compatibility.geometryType}'."
                )
            )
        }
        return loaded.map { spec ->
            val explicitWallpaperId = runCatching {
                JSONObject(manifest.rawVisualJson)
                    .optString("recommendedWallpaperId")
                    .trim()
                    .takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            }.getOrNull()
            val resolvedWallpaperId = spec.recommendedWallpaperId
                ?: explicitWallpaperId
                ?: CoreSkinManager.recommendedWallpaperIdForSkin(manifest.skinId)
            if (resolvedWallpaperId == spec.recommendedWallpaperId) {
                spec
            } else {
                spec.copy(recommendedWallpaperId = resolvedWallpaperId)
            }
        }
    }

    private fun parseDimensionSpec(
        visual: JSONObject,
        geometryType: String
    ): SkinDimensionSpec {
        val base = SkinDimensionSpec.defaultFor(CoreBodyMode.SKIN_PACKAGE, geometryType)
        val dimObj = visual.optJSONObject("dimensions") ?: return base

        val supportedModes = dimObj.optJSONArray("supportedModes")?.let { arr ->
            val parsed = LinkedHashSet<CoreSizeMode>()
            for (i in 0 until arr.length()) {
                val raw = arr.optString(i).trim().lowercase()
                if (raw.isNotEmpty()) {
                    parsed.add(CoreSizeMode.fromPrefValue(raw))
                }
            }
            if (parsed.isEmpty()) base.supportedModes else parsed
        } ?: base.supportedModes

        val scalesObj = dimObj.optJSONObject("scales")
        val compactScale = (scalesObj?.optDouble("compact", dimObj.optDouble("compactScale", base.compactScale.toDouble()))
            ?: dimObj.optDouble("compactScale", base.compactScale.toDouble()))
            .toFloat().coerceIn(0.75f, 1.35f)
        val expandedScale = (scalesObj?.optDouble("expanded", dimObj.optDouble("expandedScale", base.expandedScale.toDouble()))
            ?: dimObj.optDouble("expandedScale", base.expandedScale.toDouble()))
            .toFloat().coerceIn(1.0f, 1.80f)
        val immersiveScale = (scalesObj?.optDouble("immersive", dimObj.optDouble("immersiveScale", base.immersiveScale.toDouble()))
            ?: dimObj.optDouble("immersiveScale", base.immersiveScale.toDouble()))
            .toFloat().coerceIn(1.05f, 2.25f)

        val anchorNode = dimObj.opt("anchorOffsetY")
        val compactAnchorY: Float
        val expandedAnchorY: Float
        val immersiveAnchorY: Float
        when (anchorNode) {
            is JSONObject -> {
                compactAnchorY = anchorNode.optDouble("compact", base.compactAnchorOffsetY.toDouble())
                    .toFloat().coerceIn(-0.35f, 0.35f)
                expandedAnchorY = anchorNode.optDouble("expanded", base.expandedAnchorOffsetY.toDouble())
                    .toFloat().coerceIn(-0.40f, 0.35f)
                immersiveAnchorY = anchorNode.optDouble("immersive", base.immersiveAnchorOffsetY.toDouble())
                    .toFloat().coerceIn(-0.45f, 0.35f)
            }
            is Number -> {
                val offset = anchorNode.toFloat().coerceIn(-0.45f, 0.35f)
                compactAnchorY = base.compactAnchorOffsetY
                expandedAnchorY = offset
                immersiveAnchorY = (offset * 1.4f).coerceIn(-0.45f, 0.35f)
            }
            else -> {
                compactAnchorY = dimObj.optDouble("compactAnchorOffsetY", base.compactAnchorOffsetY.toDouble())
                    .toFloat().coerceIn(-0.35f, 0.35f)
                expandedAnchorY = dimObj.optDouble("expandedAnchorOffsetY", base.expandedAnchorOffsetY.toDouble())
                    .toFloat().coerceIn(-0.40f, 0.35f)
                immersiveAnchorY = dimObj.optDouble("immersiveAnchorOffsetY", base.immersiveAnchorOffsetY.toDouble())
                    .toFloat().coerceIn(-0.45f, 0.35f)
            }
        }

        val aspectRatiosObj = dimObj.optJSONObject("aspectRatios")
        val naturalAspectRatio = (aspectRatiosObj?.optDouble(
            "compact",
            dimObj.optDouble("naturalAspectRatio", base.naturalAspectRatio.toDouble())
        ) ?: dimObj.optDouble("naturalAspectRatio", base.naturalAspectRatio.toDouble()))
            .toFloat().coerceIn(0.48f, 1.75f)
        val expandedAspectRaw = when {
            aspectRatiosObj?.has("expanded") == true -> aspectRatiosObj.optDouble("expanded")
            dimObj.has("expandedAspectRatio") -> dimObj.optDouble("expandedAspectRatio")
            else -> Double.NaN
        }
        val expandedAspectRatio = if (!expandedAspectRaw.isNaN()) {
            expandedAspectRaw.toFloat().coerceIn(0.48f, 1.75f)
        } else {
            base.expandedAspectRatio
        }
        val immersiveAspectRaw = when {
            aspectRatiosObj?.has("immersive") == true -> aspectRatiosObj.optDouble("immersive")
            dimObj.has("immersiveAspectRatio") -> dimObj.optDouble("immersiveAspectRatio")
            else -> Double.NaN
        }
        val immersiveAspectRatio = if (!immersiveAspectRaw.isNaN()) {
            immersiveAspectRaw.toFloat().coerceIn(0.48f, 1.75f)
        } else {
            base.immersiveAspectRatio
        }

        return SkinDimensionSpec(
            supportedModes = supportedModes,
            naturalAspectRatio = naturalAspectRatio,
            expandedAspectRatio = expandedAspectRatio,
            immersiveAspectRatio = immersiveAspectRatio,
            compactScale = compactScale,
            expandedScale = expandedScale,
            immersiveScale = immersiveScale,
            marginRatio = dimObj.optDouble("marginRatio", base.marginRatio.toDouble())
                .toFloat().coerceIn(0f, 0.25f),
            compactAnchorOffsetY = compactAnchorY,
            expandedAnchorOffsetY = expandedAnchorY,
            immersiveAnchorOffsetY = immersiveAnchorY,
            hitBoxRadiusRatio = dimObj.optDouble("hitBoxRadiusRatio", base.hitBoxRadiusRatio.toDouble())
                .toFloat().coerceIn(0.28f, 0.62f)
        )
    }

    private fun loadHologramPortraitV1Spec(
        manifest: CoreSkinPackageManifest,
        localizedTitle: String
    ): Result<CoreSkinSpec> {
        return try {
            val visual = JSONObject(manifest.rawVisualJson)
            val colors = visual.optJSONObject("colors") ?: JSONObject()
            val holoObj = visual.optJSONObject("hologram") ?: JSONObject()
            val lighting = visual.optJSONObject("lighting") ?: JSONObject()
            val telemetryObj = visual.optJSONObject("telemetry")

            val primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("primary"),
                0xFF00F0FF.toInt()
            )
            val secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("secondary"),
                0xFFFF4FD8.toInt()
            )
            val auraColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("aura"),
                primaryColor
            )
            val neonCyan = CoreSkinPackageValidator.parseHexColorInt(
                holoObj.optString("neonCyan"),
                primaryColor
            )
            val neonPink = CoreSkinPackageValidator.parseHexColorInt(
                holoObj.optString("neonPink"),
                secondaryColor
            )
            val drawableName = holoObj.optString("drawableName")
                .trim()
                .ifEmpty { HologramPortraitBodyConfig.DEFAULT_DRAWABLE_NAME }
            val preset = HologramAnimationPreset.fromId(holoObj.optString("preset"))
            val scanlineAlpha = holoObj.optDouble("scanlineAlpha", 0.24)
                .toFloat().coerceIn(0.05f, 0.70f)

            val telemetryStyle = if (telemetryObj != null) {
                CoreTelemetryStyle(
                    batteryChargingColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryChargingColor"),
                        neonCyan
                    ),
                    batteryLowColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryLowColor"),
                        neonPink
                    ),
                    pillBgColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillBgColor"),
                        0xEB070C18.toInt()
                    ),
                    pillStrokeColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillStrokeColor"),
                        neonCyan
                    ),
                    pillDotColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillDotColor"),
                        neonPink
                    ),
                    pillTextColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillTextColor"),
                        0xFFECFEFF.toInt()
                    )
                )
            } else {
                CoreTelemetryStyle(
                    batteryChargingColor = neonCyan,
                    batteryLowColor = neonPink,
                    pillBgColor = 0xEB070C18.toInt(),
                    pillStrokeColor = neonCyan,
                    pillDotColor = neonPink,
                    pillTextColor = 0xFFECFEFF.toInt()
                )
            }

            val cleanSkinId = manifest.skinId.trim().lowercase(Locale.US)
            val isEntityHud = when (cleanSkinId) {
                "hagalel", "iris_holografica", "luna_holografica", "maya_holografica" -> true
                "amore_holografica" -> false
                else -> preset == HologramAnimationPreset.HAGALEL_TACTICAL ||
                    preset == HologramAnimationPreset.ORGANIC_IRIS ||
                    preset == HologramAnimationPreset.LUNA_EXPRESSIVE ||
                    preset == HologramAnimationPreset.MAYA_INTERACTIVE
            }
            val hudTagline = if (!isEntityHud) {
                ""
            } else {
                holoObj.optString("hudTagline").trim().ifEmpty {
                    when {
                        cleanSkinId == "hagalel" ||
                            preset == HologramAnimationPreset.HAGALEL_TACTICAL -> "Canal tático ativo. ⚡"
                        cleanSkinId == "iris_holografica" ||
                            preset == HologramAnimationPreset.ORGANIC_IRIS -> "Sempre com você. ♡"
                        cleanSkinId == "luna_holografica" ||
                            preset == HologramAnimationPreset.LUNA_EXPRESSIVE -> "Em sintonia. ♡"
                        cleanSkinId == "maya_holografica" ||
                            preset == HologramAnimationPreset.MAYA_INTERACTIVE -> "Sempre aqui. ♡"
                        else -> ""
                    }
                }
            }

            Result.success(
                CoreSkinSpec(
                    skinId = manifest.skinId,
                    displayName = localizedTitle,
                    bodyMode = CoreBodyMode.SKIN_PACKAGE,
                    geometryType = manifest.compatibility.geometryType,
                    rendererId = CoreRendererIds.HOLOGRAM_PORTRAIT_V1,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    auraColor = auraColor,
                    glowIntensity = lighting.optDouble("glowIntensity", 1.12).toFloat().coerceIn(0.2f, 1.6f),
                    auraRadiusRatio = lighting.optDouble("auraRadiusRatio", 1.28).toFloat().coerceIn(1.02f, 1.52f),
                    breathPeriodMs = lighting.optDouble("breathPeriodMs", 3600.0).toFloat().coerceIn(1400f, 9000f),
                    breathScaleAmp = lighting.optDouble("breathScaleAmp", 0.015).toFloat().coerceIn(0f, 0.08f),
                    orbs = emptyList(),
                    particles = CoreParticleSpec(
                        enabled = true,
                        count = 24,
                        primaryColor = neonCyan,
                        secondaryColor = neonPink,
                        alphaScale = 0.85f
                    ),
                    telemetry = telemetryStyle,
                    allowsHudHarmonize = visual.optBoolean("allowsHudHarmonize", true),
                    dimensionSpec = parseDimensionSpec(visual, manifest.compatibility.geometryType),
                    bodyConfig = HologramPortraitBodyConfig(
                        geometryType = manifest.compatibility.geometryType,
                        usesOrbitalSystem = false,
                        drawableName = drawableName,
                        animationPreset = preset,
                        neonCyanColor = neonCyan,
                        neonPinkColor = neonPink,
                        scanlineAlpha = scanlineAlpha
                    ),
                    recommendedWallpaperId = if (cleanSkinId == "amore_holografica") {
                        WallpaperCatalog.ID_AMORE_NEBULA
                    } else {
                        null
                    },
                    hasIriunayaEntityHud = isEntityHud,
                    hudTagline = hudTagline
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun loadFendaDimensionalV1Spec(
        manifest: CoreSkinPackageManifest,
        localizedTitle: String
    ): Result<CoreSkinSpec> {
        return try {
            val visual = JSONObject(manifest.rawVisualJson)
            val colors = visual.optJSONObject("colors") ?: JSONObject()
            val riftObj = visual.optJSONObject("rift") ?: JSONObject()
            val lighting = visual.optJSONObject("lighting") ?: JSONObject()
            val particlesObj = visual.optJSONObject("particles")
            val telemetryObj = visual.optJSONObject("telemetry")

            val primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("primary"),
                0xFF9D4EDD.toInt()
            )
            val secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("secondary"),
                0xFFFF9E00.toInt()
            )
            val auraColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("aura"),
                primaryColor
            )
            val violetColor = CoreSkinPackageValidator.parseHexColorInt(
                riftObj.optString("violetColor"),
                primaryColor
            )
            val goldColor = CoreSkinPackageValidator.parseHexColorInt(
                riftObj.optString("goldColor"),
                secondaryColor
            )
            val cyanColor = CoreSkinPackageValidator.parseHexColorInt(
                riftObj.optString("cyanColor"),
                0xFF00F5D4.toInt()
            )
            val starCoreColor = CoreSkinPackageValidator.parseHexColorInt(
                riftObj.optString("starCoreColor"),
                0xFFFFF3B0.toInt()
            )

            val particleSpec = if (particlesObj != null) {
                CoreParticleSpec(
                    enabled = particlesObj.optBoolean("enabled", true),
                    count = particlesObj.optInt("count", 22).coerceIn(0, 24),
                    primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("primaryColor"),
                        violetColor
                    ),
                    secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("secondaryColor"),
                        goldColor
                    ),
                    speedScale = particlesObj.optDouble("speedScale", 1.05).toFloat().coerceIn(0.2f, 2.5f),
                    minRadiusDp = particlesObj.optDouble("minRadiusDp", 0.8).toFloat().coerceIn(0.5f, 4.0f),
                    maxRadiusDp = particlesObj.optDouble("maxRadiusDp", 1.9).toFloat().coerceIn(0.8f, 5.0f),
                    orbitDriftScale = particlesObj.optDouble("orbitDriftScale", 0.90).toFloat().coerceIn(0.1f, 2.5f),
                    alphaScale = particlesObj.optDouble("alphaScale", 0.84).toFloat().coerceIn(0.1f, 1.0f)
                )
            } else {
                CoreParticleSpec(
                    enabled = true,
                    count = 22,
                    primaryColor = violetColor,
                    secondaryColor = goldColor,
                    alphaScale = 0.84f
                )
            }

            val telemetryStyle = if (telemetryObj != null) {
                CoreTelemetryStyle(
                    batteryChargingColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryChargingColor"),
                        cyanColor
                    ),
                    batteryLowColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryLowColor"),
                        goldColor
                    ),
                    pillBgColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillBgColor"),
                        0xEB0A0716.toInt()
                    ),
                    pillStrokeColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillStrokeColor"),
                        violetColor
                    ),
                    pillDotColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillDotColor"),
                        goldColor
                    ),
                    pillTextColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillTextColor"),
                        0xFFFFF8E7.toInt()
                    )
                )
            } else {
                CoreTelemetryStyle(
                    batteryChargingColor = cyanColor,
                    batteryLowColor = goldColor,
                    pillBgColor = 0xEB0A0716.toInt(),
                    pillStrokeColor = violetColor,
                    pillDotColor = goldColor,
                    pillTextColor = 0xFFFFF8E7.toInt()
                )
            }

            Result.success(
                CoreSkinSpec(
                    skinId = manifest.skinId,
                    displayName = localizedTitle,
                    bodyMode = CoreBodyMode.SKIN_PACKAGE,
                    geometryType = manifest.compatibility.geometryType,
                    rendererId = CoreRendererIds.FENDA_DIMENSIONAL_ENTITY,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    auraColor = auraColor,
                    glowIntensity = lighting.optDouble("glowIntensity", 1.18).toFloat().coerceIn(0.2f, 1.6f),
                    auraRadiusRatio = lighting.optDouble("auraRadiusRatio", 1.36).toFloat().coerceIn(1.02f, 1.52f),
                    breathPeriodMs = lighting.optDouble("breathPeriodMs", 3200.0).toFloat().coerceIn(1400f, 9000f),
                    breathScaleAmp = lighting.optDouble("breathScaleAmp", 0.024).toFloat().coerceIn(0f, 0.08f),
                    orbs = emptyList(),
                    particles = particleSpec,
                    telemetry = telemetryStyle,
                    allowsHudHarmonize = visual.optBoolean("allowsHudHarmonize", true),
                    dimensionSpec = parseDimensionSpec(visual, manifest.compatibility.geometryType),
                    bodyConfig = FendaDimensionalBodyConfig(
                        geometryType = manifest.compatibility.geometryType,
                        usesOrbitalSystem = false,
                        violetColor = violetColor,
                        goldColor = goldColor,
                        cyanColor = cyanColor,
                        starCoreColor = starCoreColor,
                        tunnelPulsePeriodMs = riftObj.optDouble("tunnelPulsePeriodMs", 2800.0)
                            .toFloat().coerceIn(1200f, 8000f)
                    )
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun loadReliquiaAstralV1Spec(
        manifest: CoreSkinPackageManifest,
        localizedTitle: String
    ): Result<CoreSkinSpec> {
        return try {
            val visual = JSONObject(manifest.rawVisualJson)
            val colors = visual.optJSONObject("colors") ?: JSONObject()
            val relicObj = visual.optJSONObject("relic") ?: JSONObject()
            val lighting = visual.optJSONObject("lighting") ?: JSONObject()
            val particlesObj = visual.optJSONObject("particles")
            val telemetryObj = visual.optJSONObject("telemetry")

            val primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("primary"),
                0xFFD946EF.toInt()
            )
            val secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("secondary"),
                0xFFFFC94D.toInt()
            )
            val auraColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("aura"),
                primaryColor
            )
            val goldColor = CoreSkinPackageValidator.parseHexColorInt(
                relicObj.optString("goldColor"),
                secondaryColor
            )
            val plasmaVioletColor = CoreSkinPackageValidator.parseHexColorInt(
                relicObj.optString("plasmaVioletColor"),
                primaryColor
            )
            val galaxyBlueColor = CoreSkinPackageValidator.parseHexColorInt(
                relicObj.optString("galaxyBlueColor"),
                0xFF38BDF8.toInt()
            )
            val crystalCyanColor = CoreSkinPackageValidator.parseHexColorInt(
                relicObj.optString("crystalCyanColor"),
                0xFF22D3EE.toInt()
            )

            val particleSpec = if (particlesObj != null) {
                CoreParticleSpec(
                    enabled = particlesObj.optBoolean("enabled", true),
                    count = particlesObj.optInt("count", 24).coerceIn(0, 28),
                    primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("primaryColor"),
                        goldColor
                    ),
                    secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("secondaryColor"),
                        plasmaVioletColor
                    ),
                    speedScale = particlesObj.optDouble("speedScale", 0.90).toFloat().coerceIn(0.2f, 2.5f),
                    minRadiusDp = particlesObj.optDouble("minRadiusDp", 0.9).toFloat().coerceIn(0.5f, 4.0f),
                    maxRadiusDp = particlesObj.optDouble("maxRadiusDp", 2.2).toFloat().coerceIn(0.8f, 5.0f),
                    orbitDriftScale = particlesObj.optDouble("orbitDriftScale", 0.85).toFloat().coerceIn(0.1f, 2.5f),
                    alphaScale = particlesObj.optDouble("alphaScale", 0.84).toFloat().coerceIn(0.1f, 1.0f)
                )
            } else {
                CoreParticleSpec(
                    enabled = true,
                    count = 24,
                    primaryColor = goldColor,
                    secondaryColor = plasmaVioletColor,
                    alphaScale = 0.84f
                )
            }

            val telemetryStyle = if (telemetryObj != null) {
                CoreTelemetryStyle(
                    batteryChargingColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryChargingColor"),
                        galaxyBlueColor
                    ),
                    batteryLowColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryLowColor"),
                        goldColor
                    ),
                    pillBgColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillBgColor"),
                        0xEB0B0816.toInt()
                    ),
                    pillStrokeColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillStrokeColor"),
                        goldColor
                    ),
                    pillDotColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillDotColor"),
                        plasmaVioletColor
                    ),
                    pillTextColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillTextColor"),
                        0xFFFFF8E7.toInt()
                    )
                )
            } else {
                CoreTelemetryStyle(
                    batteryChargingColor = galaxyBlueColor,
                    batteryLowColor = goldColor,
                    pillBgColor = 0xEB0B0816.toInt(),
                    pillStrokeColor = goldColor,
                    pillDotColor = plasmaVioletColor,
                    pillTextColor = 0xFFFFF8E7.toInt()
                )
            }

            Result.success(
                CoreSkinSpec(
                    skinId = manifest.skinId,
                    displayName = localizedTitle,
                    bodyMode = CoreBodyMode.SKIN_PACKAGE,
                    geometryType = manifest.compatibility.geometryType,
                    rendererId = CoreRendererIds.RELIQUIA_ASTRAL_ENTITY,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    auraColor = auraColor,
                    glowIntensity = lighting.optDouble("glowIntensity", 1.16).toFloat().coerceIn(0.2f, 1.6f),
                    auraRadiusRatio = lighting.optDouble("auraRadiusRatio", 1.35).toFloat().coerceIn(1.02f, 1.52f),
                    breathPeriodMs = lighting.optDouble("breathPeriodMs", 3600.0).toFloat().coerceIn(1400f, 9000f),
                    breathScaleAmp = lighting.optDouble("breathScaleAmp", 0.020).toFloat().coerceIn(0f, 0.08f),
                    orbs = emptyList(),
                    particles = particleSpec,
                    telemetry = telemetryStyle,
                    allowsHudHarmonize = visual.optBoolean("allowsHudHarmonize", true),
                    dimensionSpec = parseDimensionSpec(visual, manifest.compatibility.geometryType),
                    bodyConfig = ReliquiaAstralBodyConfig(
                        geometryType = manifest.compatibility.geometryType,
                        usesOrbitalSystem = false,
                        goldColor = goldColor,
                        plasmaVioletColor = plasmaVioletColor,
                        galaxyBlueColor = galaxyBlueColor,
                        crystalCyanColor = crystalCyanColor,
                        levitationPeriodMs = relicObj.optDouble("levitationPeriodMs", 3600.0)
                            .toFloat().coerceIn(1400f, 8000f)
                    )
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun loadEsferaPrimordialV1Spec(
        manifest: CoreSkinPackageManifest,
        localizedTitle: String
    ): Result<CoreSkinSpec> {
        return try {
            val visual = JSONObject(manifest.rawVisualJson)
            val colors = visual.optJSONObject("colors") ?: JSONObject()
            val primordialObj = visual.optJSONObject("primordial") ?: JSONObject()
            val lighting = visual.optJSONObject("lighting") ?: JSONObject()
            val particlesObj = visual.optJSONObject("particles")
            val telemetryObj = visual.optJSONObject("telemetry")

            val primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("primary"),
                0xFF00F0FF.toInt()
            )
            val secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("secondary"),
                0xFFFF3ED6.toInt()
            )
            val auraColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("aura"),
                secondaryColor
            )
            val plasmaCyanColor = CoreSkinPackageValidator.parseHexColorInt(
                primordialObj.optString("plasmaCyanColor"),
                primaryColor
            )
            val plasmaMagentaColor = CoreSkinPackageValidator.parseHexColorInt(
                primordialObj.optString("plasmaMagentaColor"),
                secondaryColor
            )
            val coreBlueColor = CoreSkinPackageValidator.parseHexColorInt(
                primordialObj.optString("coreBlueColor"),
                0xFF3B82F6.toInt()
            )

            val particleSpec = if (particlesObj != null) {
                CoreParticleSpec(
                    enabled = particlesObj.optBoolean("enabled", true),
                    count = particlesObj.optInt("count", 28).coerceIn(0, 32),
                    primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("primaryColor"),
                        plasmaCyanColor
                    ),
                    secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("secondaryColor"),
                        plasmaMagentaColor
                    ),
                    speedScale = particlesObj.optDouble("speedScale", 1.0).toFloat().coerceIn(0.2f, 2.5f),
                    minRadiusDp = particlesObj.optDouble("minRadiusDp", 0.9).toFloat().coerceIn(0.5f, 4.0f),
                    maxRadiusDp = particlesObj.optDouble("maxRadiusDp", 2.2).toFloat().coerceIn(0.8f, 5.0f),
                    orbitDriftScale = particlesObj.optDouble("orbitDriftScale", 0.90).toFloat().coerceIn(0.1f, 2.5f),
                    alphaScale = particlesObj.optDouble("alphaScale", 0.88).toFloat().coerceIn(0.1f, 1.0f)
                )
            } else {
                CoreParticleSpec(
                    enabled = true,
                    count = 28,
                    primaryColor = plasmaCyanColor,
                    secondaryColor = plasmaMagentaColor,
                    alphaScale = 0.88f
                )
            }

            val telemetryStyle = if (telemetryObj != null) {
                CoreTelemetryStyle(
                    batteryChargingColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryChargingColor"),
                        plasmaCyanColor
                    ),
                    batteryLowColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryLowColor"),
                        plasmaMagentaColor
                    ),
                    pillBgColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillBgColor"),
                        0xEB090A18.toInt()
                    ),
                    pillStrokeColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillStrokeColor"),
                        plasmaCyanColor
                    ),
                    pillDotColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillDotColor"),
                        plasmaMagentaColor
                    ),
                    pillTextColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillTextColor"),
                        0xFFF8FAFC.toInt()
                    )
                )
            } else {
                CoreTelemetryStyle(
                    batteryChargingColor = plasmaCyanColor,
                    batteryLowColor = plasmaMagentaColor,
                    pillBgColor = 0xEB090A18.toInt(),
                    pillStrokeColor = plasmaCyanColor,
                    pillDotColor = plasmaMagentaColor,
                    pillTextColor = 0xFFF8FAFC.toInt()
                )
            }

            Result.success(
                CoreSkinSpec(
                    skinId = manifest.skinId,
                    displayName = localizedTitle,
                    bodyMode = CoreBodyMode.SKIN_PACKAGE,
                    geometryType = manifest.compatibility.geometryType,
                    rendererId = CoreRendererIds.ESFERA_PRIMORDIAL_ENTITY,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    auraColor = auraColor,
                    glowIntensity = lighting.optDouble("glowIntensity", 1.16).toFloat().coerceIn(0.2f, 1.6f),
                    auraRadiusRatio = lighting.optDouble("auraRadiusRatio", 1.32).toFloat().coerceIn(1.02f, 1.52f),
                    breathPeriodMs = lighting.optDouble("breathPeriodMs", 2600.0).toFloat().coerceIn(1400f, 9000f),
                    breathScaleAmp = lighting.optDouble("breathScaleAmp", 0.020).toFloat().coerceIn(0f, 0.08f),
                    orbs = emptyList(),
                    particles = particleSpec,
                    telemetry = telemetryStyle,
                    allowsHudHarmonize = visual.optBoolean("allowsHudHarmonize", true),
                    dimensionSpec = parseDimensionSpec(visual, manifest.compatibility.geometryType),
                    bodyConfig = EsferaPrimordialBodyConfig(
                        geometryType = manifest.compatibility.geometryType,
                        usesOrbitalSystem = false,
                        plasmaCyanColor = plasmaCyanColor,
                        plasmaMagentaColor = plasmaMagentaColor,
                        coreBlueColor = coreBlueColor,
                        plasmaPulsePeriodMs = primordialObj.optDouble("plasmaPulsePeriodMs", 2600.0)
                            .toFloat().coerceIn(1200f, 8000f)
                    )
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun loadRunaCiberneticaV1Spec(
        manifest: CoreSkinPackageManifest,
        localizedTitle: String
    ): Result<CoreSkinSpec> {
        return try {
            val visual = JSONObject(manifest.rawVisualJson)
            val colors = visual.optJSONObject("colors") ?: JSONObject()
            val runeObj = visual.optJSONObject("rune") ?: JSONObject()
            val lighting = visual.optJSONObject("lighting") ?: JSONObject()
            val particlesObj = visual.optJSONObject("particles")
            val telemetryObj = visual.optJSONObject("telemetry")

            val primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("primary"),
                0xFFFF1E56.toInt()
            )
            val secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("secondary"),
                0xFFA855F7.toInt()
            )
            val auraColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("aura"),
                primaryColor
            )
            val crimsonCoreColor = CoreSkinPackageValidator.parseHexColorInt(
                runeObj.optString("crimsonCoreColor"),
                primaryColor
            )
            val electricVioletColor = CoreSkinPackageValidator.parseHexColorInt(
                runeObj.optString("electricVioletColor"),
                secondaryColor
            )
            val prismCyanColor = CoreSkinPackageValidator.parseHexColorInt(
                runeObj.optString("prismCyanColor"),
                0xFF38BDF8.toInt()
            )

            val particleSpec = if (particlesObj != null) {
                CoreParticleSpec(
                    enabled = particlesObj.optBoolean("enabled", true),
                    count = particlesObj.optInt("count", 26).coerceIn(0, 32),
                    primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("primaryColor"),
                        crimsonCoreColor
                    ),
                    secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("secondaryColor"),
                        electricVioletColor
                    ),
                    speedScale = particlesObj.optDouble("speedScale", 1.05).toFloat().coerceIn(0.2f, 2.5f),
                    minRadiusDp = particlesObj.optDouble("minRadiusDp", 0.9).toFloat().coerceIn(0.5f, 4.0f),
                    maxRadiusDp = particlesObj.optDouble("maxRadiusDp", 2.1).toFloat().coerceIn(0.8f, 5.0f),
                    orbitDriftScale = particlesObj.optDouble("orbitDriftScale", 0.90).toFloat().coerceIn(0.1f, 2.5f),
                    alphaScale = particlesObj.optDouble("alphaScale", 0.90).toFloat().coerceIn(0.1f, 1.0f)
                )
            } else {
                CoreParticleSpec(
                    enabled = true,
                    count = 26,
                    primaryColor = crimsonCoreColor,
                    secondaryColor = electricVioletColor,
                    alphaScale = 0.90f
                )
            }

            val telemetryStyle = if (telemetryObj != null) {
                CoreTelemetryStyle(
                    batteryChargingColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryChargingColor"),
                        crimsonCoreColor
                    ),
                    batteryLowColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryLowColor"),
                        electricVioletColor
                    ),
                    pillBgColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillBgColor"),
                        0xEB14060E.toInt()
                    ),
                    pillStrokeColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillStrokeColor"),
                        crimsonCoreColor
                    ),
                    pillDotColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillDotColor"),
                        electricVioletColor
                    ),
                    pillTextColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillTextColor"),
                        0xFFF8FAFC.toInt()
                    )
                )
            } else {
                CoreTelemetryStyle(
                    batteryChargingColor = crimsonCoreColor,
                    batteryLowColor = electricVioletColor,
                    pillBgColor = 0xEB14060E.toInt(),
                    pillStrokeColor = crimsonCoreColor,
                    pillDotColor = electricVioletColor,
                    pillTextColor = 0xFFF8FAFC.toInt()
                )
            }

            Result.success(
                CoreSkinSpec(
                    skinId = manifest.skinId,
                    displayName = localizedTitle,
                    bodyMode = CoreBodyMode.SKIN_PACKAGE,
                    geometryType = manifest.compatibility.geometryType,
                    rendererId = CoreRendererIds.RUNA_CIBERNETICA_ENTITY,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    auraColor = auraColor,
                    glowIntensity = lighting.optDouble("glowIntensity", 1.18).toFloat().coerceIn(0.2f, 1.6f),
                    auraRadiusRatio = lighting.optDouble("auraRadiusRatio", 1.32).toFloat().coerceIn(1.02f, 1.52f),
                    breathPeriodMs = lighting.optDouble("breathPeriodMs", 2800.0).toFloat().coerceIn(1400f, 9000f),
                    breathScaleAmp = lighting.optDouble("breathScaleAmp", 0.020).toFloat().coerceIn(0f, 0.08f),
                    orbs = emptyList(),
                    particles = particleSpec,
                    telemetry = telemetryStyle,
                    allowsHudHarmonize = visual.optBoolean("allowsHudHarmonize", true),
                    dimensionSpec = parseDimensionSpec(visual, manifest.compatibility.geometryType),
                    bodyConfig = RunaCiberneticaBodyConfig(
                        geometryType = manifest.compatibility.geometryType,
                        usesOrbitalSystem = false,
                        crimsonCoreColor = crimsonCoreColor,
                        electricVioletColor = electricVioletColor,
                        prismCyanColor = prismCyanColor,
                        levitationPeriodMs = runeObj.optDouble("levitationPeriodMs", 3400.0)
                            .toFloat().coerceIn(1400f, 8000f)
                    )
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun loadCidadelaOrbitalV1Spec(
        manifest: CoreSkinPackageManifest,
        localizedTitle: String
    ): Result<CoreSkinSpec> {
        return try {
            val visual = JSONObject(manifest.rawVisualJson)
            val colors = visual.optJSONObject("colors") ?: JSONObject()
            val citadelObj = visual.optJSONObject("citadel") ?: JSONObject()
            val lighting = visual.optJSONObject("lighting") ?: JSONObject()
            val particlesObj = visual.optJSONObject("particles")
            val telemetryObj = visual.optJSONObject("telemetry")

            val primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("primary"),
                0xFF00E5FF.toInt()
            )
            val secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("secondary"),
                0xFF3B82F6.toInt()
            )
            val auraColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("aura"),
                primaryColor
            )
            val sunCoreColor = CoreSkinPackageValidator.parseHexColorInt(
                citadelObj.optString("sunCoreColor"),
                0xFFFFFFFF.toInt()
            )
            val sunCyanColor = CoreSkinPackageValidator.parseHexColorInt(
                citadelObj.optString("sunCyanColor"),
                primaryColor
            )
            val thrusterBlueColor = CoreSkinPackageValidator.parseHexColorInt(
                citadelObj.optString("thrusterBlueColor"),
                0xFF38BDF8.toInt()
            )

            val particleSpec = if (particlesObj != null) {
                CoreParticleSpec(
                    enabled = particlesObj.optBoolean("enabled", true),
                    count = particlesObj.optInt("count", 20).coerceIn(0, 24),
                    primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("primaryColor"),
                        sunCyanColor
                    ),
                    secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("secondaryColor"),
                        sunCoreColor
                    ),
                    speedScale = particlesObj.optDouble("speedScale", 0.85).toFloat().coerceIn(0.2f, 2.5f),
                    minRadiusDp = particlesObj.optDouble("minRadiusDp", 0.8).toFloat().coerceIn(0.5f, 4.0f),
                    maxRadiusDp = particlesObj.optDouble("maxRadiusDp", 1.8).toFloat().coerceIn(0.8f, 5.0f),
                    orbitDriftScale = particlesObj.optDouble("orbitDriftScale", 0.70).toFloat().coerceIn(0.1f, 2.5f),
                    alphaScale = particlesObj.optDouble("alphaScale", 0.80).toFloat().coerceIn(0.1f, 1.0f)
                )
            } else {
                CoreParticleSpec(
                    enabled = true,
                    count = 20,
                    primaryColor = sunCyanColor,
                    secondaryColor = sunCoreColor,
                    alphaScale = 0.80f
                )
            }

            val telemetryStyle = if (telemetryObj != null) {
                CoreTelemetryStyle(
                    batteryChargingColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryChargingColor"),
                        sunCyanColor
                    ),
                    batteryLowColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryLowColor"),
                        0xFFF59E0B.toInt()
                    ),
                    pillBgColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillBgColor"),
                        0xEB06101B.toInt()
                    ),
                    pillStrokeColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillStrokeColor"),
                        sunCyanColor
                    ),
                    pillDotColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillDotColor"),
                        sunCoreColor
                    ),
                    pillTextColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillTextColor"),
                        0xFFECFEFF.toInt()
                    )
                )
            } else {
                CoreTelemetryStyle(
                    batteryChargingColor = sunCyanColor,
                    batteryLowColor = 0xFFF59E0B.toInt(),
                    pillBgColor = 0xEB06101B.toInt(),
                    pillStrokeColor = sunCyanColor,
                    pillDotColor = sunCoreColor,
                    pillTextColor = 0xFFECFEFF.toInt()
                )
            }

            Result.success(
                CoreSkinSpec(
                    skinId = manifest.skinId,
                    displayName = localizedTitle,
                    bodyMode = CoreBodyMode.SKIN_PACKAGE,
                    geometryType = manifest.compatibility.geometryType,
                    rendererId = CoreRendererIds.CIDADELA_ORBITAL_ENTITY,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    auraColor = auraColor,
                    glowIntensity = lighting.optDouble("glowIntensity", 1.15).toFloat().coerceIn(0.2f, 1.6f),
                    auraRadiusRatio = lighting.optDouble("auraRadiusRatio", 1.34).toFloat().coerceIn(1.02f, 1.52f),
                    breathPeriodMs = lighting.optDouble("breathPeriodMs", 3600.0).toFloat().coerceIn(1400f, 9000f),
                    breathScaleAmp = lighting.optDouble("breathScaleAmp", 0.022).toFloat().coerceIn(0f, 0.08f),
                    orbs = emptyList(),
                    particles = particleSpec,
                    telemetry = telemetryStyle,
                    allowsHudHarmonize = visual.optBoolean("allowsHudHarmonize", true),
                    dimensionSpec = parseDimensionSpec(visual, manifest.compatibility.geometryType),
                    bodyConfig = CidadelaOrbitalBodyConfig(
                        geometryType = manifest.compatibility.geometryType,
                        usesOrbitalSystem = false,
                        sunCoreColor = sunCoreColor,
                        sunCyanColor = sunCyanColor,
                        thrusterBlueColor = thrusterBlueColor,
                        levitationPeriodMs = citadelObj.optDouble("levitationPeriodMs", 4200.0)
                            .toFloat().coerceIn(1600f, 9000f)
                    )
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun loadKitsuneAstralV1Spec(
        manifest: CoreSkinPackageManifest,
        localizedTitle: String
    ): Result<CoreSkinSpec> {
        return try {
            val visual = JSONObject(manifest.rawVisualJson)
            val colors = visual.optJSONObject("colors") ?: JSONObject()
            val kitsuneObj = visual.optJSONObject("kitsune") ?: JSONObject()
            val lighting = visual.optJSONObject("lighting") ?: JSONObject()
            val particlesObj = visual.optJSONObject("particles")
            val telemetryObj = visual.optJSONObject("telemetry")

            val primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("primary"),
                0xFF00F5D4.toInt()
            )
            val secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("secondary"),
                0xFFFFF3B0.toInt()
            )
            val auraColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("aura"),
                secondaryColor
            )
            val astralCyan = CoreSkinPackageValidator.parseHexColorInt(
                kitsuneObj.optString("astralCyan"),
                primaryColor
            )
            val astralViolet = CoreSkinPackageValidator.parseHexColorInt(
                kitsuneObj.optString("astralViolet"),
                secondaryColor
            )
            val runeGlow = CoreSkinPackageValidator.parseHexColorInt(
                kitsuneObj.optString("runeGlow"),
                0xFFFFF3B0.toInt()
            )

            val particleSpec = if (particlesObj != null) {
                CoreParticleSpec(
                    enabled = particlesObj.optBoolean("enabled", true),
                    count = particlesObj.optInt("count", 22).coerceIn(0, 28),
                    primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("primaryColor"),
                        astralCyan
                    ),
                    secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("secondaryColor"),
                        astralViolet
                    ),
                    speedScale = particlesObj.optDouble("speedScale", 0.85).toFloat().coerceIn(0.2f, 2.5f),
                    minRadiusDp = particlesObj.optDouble("minRadiusDp", 0.8).toFloat().coerceIn(0.5f, 4.0f),
                    maxRadiusDp = particlesObj.optDouble("maxRadiusDp", 1.9).toFloat().coerceIn(0.8f, 5.0f),
                    orbitDriftScale = particlesObj.optDouble("orbitDriftScale", 0.80).toFloat().coerceIn(0.1f, 2.5f),
                    alphaScale = particlesObj.optDouble("alphaScale", 0.82).toFloat().coerceIn(0.1f, 1.0f)
                )
            } else {
                CoreParticleSpec(
                    enabled = true,
                    count = 22,
                    primaryColor = astralCyan,
                    secondaryColor = astralViolet,
                    alphaScale = 0.82f
                )
            }

            val telemetryStyle = if (telemetryObj != null) {
                CoreTelemetryStyle(
                    batteryChargingColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryChargingColor"),
                        astralCyan
                    ),
                    batteryLowColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryLowColor"),
                        astralViolet
                    ),
                    pillBgColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillBgColor"),
                        0xEB0B0A1A.toInt()
                    ),
                    pillStrokeColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillStrokeColor"),
                        astralCyan
                    ),
                    pillDotColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillDotColor"),
                        astralViolet
                    ),
                    pillTextColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillTextColor"),
                        0xFFECFEFF.toInt()
                    )
                )
            } else {
                CoreTelemetryStyle(
                    batteryChargingColor = astralCyan,
                    batteryLowColor = astralViolet,
                    pillBgColor = 0xEB0B0A1A.toInt(),
                    pillStrokeColor = astralCyan,
                    pillDotColor = astralViolet,
                    pillTextColor = 0xFFECFEFF.toInt()
                )
            }

            Result.success(
                CoreSkinSpec(
                    skinId = manifest.skinId,
                    displayName = localizedTitle,
                    bodyMode = CoreBodyMode.SKIN_PACKAGE,
                    geometryType = manifest.compatibility.geometryType,
                    rendererId = CoreRendererIds.KITSUNE_ASTRAL_ENTITY,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    auraColor = auraColor,
                    glowIntensity = lighting.optDouble("glowIntensity", 1.12).toFloat().coerceIn(0.2f, 1.6f),
                    auraRadiusRatio = lighting.optDouble("auraRadiusRatio", 1.32).toFloat().coerceIn(1.02f, 1.52f),
                    breathPeriodMs = lighting.optDouble("breathPeriodMs", 3700.0).toFloat().coerceIn(1500f, 9000f),
                    breathScaleAmp = lighting.optDouble("breathScaleAmp", 0.025).toFloat().coerceIn(0f, 0.08f),
                    orbs = emptyList(),
                    particles = particleSpec,
                    telemetry = telemetryStyle,
                    allowsHudHarmonize = visual.optBoolean("allowsHudHarmonize", true),
                    dimensionSpec = parseDimensionSpec(visual, manifest.compatibility.geometryType),
                    bodyConfig = KitsuneAstralBodyConfig(
                        geometryType = manifest.compatibility.geometryType,
                        usesOrbitalSystem = false,
                        astralCyanColor = astralCyan,
                        astralVioletColor = astralViolet,
                        runeGlowColor = runeGlow,
                        levitationPeriodMs = kitsuneObj.optDouble("levitationPeriodMs", 3500.0)
                            .toFloat().coerceIn(1400f, 8000f)
                    )
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun loadSingularidadeAbissalV1Spec(
        manifest: CoreSkinPackageManifest,
        localizedTitle: String
    ): Result<CoreSkinSpec> {
        return try {
            val visual = JSONObject(manifest.rawVisualJson)
            val colors = visual.optJSONObject("colors") ?: JSONObject()
            val singObj = visual.optJSONObject("singularity") ?: JSONObject()
            val lighting = visual.optJSONObject("lighting") ?: JSONObject()
            val particlesObj = visual.optJSONObject("particles")
            val telemetryObj = visual.optJSONObject("telemetry")

            val primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("primary"),
                0xFFFF9E00.toInt()
            )
            val secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("secondary"),
                0xFF0096C7.toInt()
            )
            val auraColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("aura"),
                secondaryColor
            )
            val horizonColor = CoreSkinPackageValidator.parseHexColorInt(
                singObj.optString("horizonColor"),
                0xFF000000.toInt()
            )
            val rimHighlight = CoreSkinPackageValidator.parseHexColorInt(
                singObj.optString("rimHighlight"),
                0xFFFFF3B0.toInt()
            )
            val rimAmber = CoreSkinPackageValidator.parseHexColorInt(
                singObj.optString("rimAmber"),
                primaryColor
            )
            val copperDust = CoreSkinPackageValidator.parseHexColorInt(
                singObj.optString("copperDust"),
                0xFFC47A48.toInt()
            )
            val nebulaCyan = CoreSkinPackageValidator.parseHexColorInt(
                singObj.optString("nebulaCyan"),
                secondaryColor
            )
            val nebulaDeepBlue = CoreSkinPackageValidator.parseHexColorInt(
                singObj.optString("nebulaDeepBlue"),
                0xFF023E8A.toInt()
            )

            val particleSpec = if (particlesObj != null) {
                CoreParticleSpec(
                    enabled = particlesObj.optBoolean("enabled", true),
                    count = particlesObj.optInt("count", 22).coerceIn(0, 24),
                    primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("primaryColor"),
                        rimHighlight
                    ),
                    secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("secondaryColor"),
                        nebulaCyan
                    ),
                    speedScale = particlesObj.optDouble("speedScale", 0.85).toFloat().coerceIn(0.2f, 2.5f),
                    minRadiusDp = particlesObj.optDouble("minRadiusDp", 0.8).toFloat().coerceIn(0.5f, 4.0f),
                    maxRadiusDp = particlesObj.optDouble("maxRadiusDp", 1.9).toFloat().coerceIn(0.8f, 5.0f),
                    orbitDriftScale = particlesObj.optDouble("orbitDriftScale", 0.90).toFloat().coerceIn(0.1f, 2.5f),
                    alphaScale = particlesObj.optDouble("alphaScale", 0.82).toFloat().coerceIn(0.1f, 1.0f)
                )
            } else {
                CoreParticleSpec(
                    enabled = true,
                    count = 22,
                    primaryColor = rimHighlight,
                    secondaryColor = nebulaCyan,
                    alphaScale = 0.82f
                )
            }

            val telemetryStyle = if (telemetryObj != null) {
                CoreTelemetryStyle(
                    batteryChargingColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryChargingColor"),
                        nebulaCyan
                    ),
                    batteryLowColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryLowColor"),
                        rimAmber
                    ),
                    pillBgColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillBgColor"),
                        0xEB050812.toInt()
                    ),
                    pillStrokeColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillStrokeColor"),
                        rimAmber
                    ),
                    pillDotColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillDotColor"),
                        nebulaCyan
                    ),
                    pillTextColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillTextColor"),
                        0xFFFFF8E7.toInt()
                    )
                )
            } else {
                CoreTelemetryStyle(
                    batteryChargingColor = nebulaCyan,
                    batteryLowColor = rimAmber,
                    pillBgColor = 0xEB050812.toInt(),
                    pillStrokeColor = rimAmber,
                    pillDotColor = nebulaCyan,
                    pillTextColor = 0xFFFFF8E7.toInt()
                )
            }

            Result.success(
                CoreSkinSpec(
                    skinId = manifest.skinId,
                    displayName = localizedTitle,
                    bodyMode = CoreBodyMode.SKIN_PACKAGE,
                    geometryType = manifest.compatibility.geometryType,
                    rendererId = CoreRendererIds.SINGULARIDADE_ABISSAL_ENTITY,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    auraColor = auraColor,
                    glowIntensity = lighting.optDouble("glowIntensity", 1.14).toFloat().coerceIn(0.2f, 1.6f),
                    auraRadiusRatio = lighting.optDouble("auraRadiusRatio", 1.36).toFloat().coerceIn(1.02f, 1.52f),
                    breathPeriodMs = lighting.optDouble("breathPeriodMs", 4200.0).toFloat().coerceIn(1500f, 9000f),
                    breathScaleAmp = lighting.optDouble("breathScaleAmp", 0.022).toFloat().coerceIn(0f, 0.08f),
                    orbs = emptyList(),
                    particles = particleSpec,
                    telemetry = telemetryStyle,
                    allowsHudHarmonize = visual.optBoolean("allowsHudHarmonize", true),
                    dimensionSpec = parseDimensionSpec(visual, manifest.compatibility.geometryType),
                    bodyConfig = SingularidadeAbissalBodyConfig(
                        geometryType = manifest.compatibility.geometryType,
                        usesOrbitalSystem = false,
                        horizonColor = horizonColor,
                        rimHighlightColor = rimHighlight,
                        rimAmberColor = rimAmber,
                        copperDustColor = copperDust,
                        nebulaCyanColor = nebulaCyan,
                        nebulaDeepBlueColor = nebulaDeepBlue,
                        rotationPeriodMs = singObj.optDouble("rotationPeriodMs", 8600.0)
                            .toFloat().coerceIn(2400f, 18000f),
                        suctionCyclePeriodMs = singObj.optDouble("suctionCyclePeriodMs", 4200.0)
                            .toFloat().coerceIn(1500f, 9000f)
                    )
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun loadVorticeNebulosaV1Spec(
        manifest: CoreSkinPackageManifest,
        localizedTitle: String
    ): Result<CoreSkinSpec> {
        return try {
            val visual = JSONObject(manifest.rawVisualJson)
            val colors = visual.optJSONObject("colors") ?: JSONObject()
            val vortexObj = visual.optJSONObject("vortex") ?: JSONObject()
            val lighting = visual.optJSONObject("lighting") ?: JSONObject()
            val particlesObj = visual.optJSONObject("particles")
            val telemetryObj = visual.optJSONObject("telemetry")

            val primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("primary"),
                0xFF9D4EDD.toInt()
            )
            val secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("secondary"),
                0xFFFF007F.toInt()
            )
            val auraColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("aura"),
                primaryColor
            )
            val voidColor = CoreSkinPackageValidator.parseHexColorInt(
                vortexObj.optString("voidColor"),
                0xFF05040D.toInt()
            )
            val violetColor = CoreSkinPackageValidator.parseHexColorInt(
                vortexObj.optString("violet"),
                primaryColor
            )
            val magentaColor = CoreSkinPackageValidator.parseHexColorInt(
                vortexObj.optString("magenta"),
                secondaryColor
            )
            val cyanSparkColor = CoreSkinPackageValidator.parseHexColorInt(
                vortexObj.optString("cyanSpark"),
                0xFF00F5D4.toInt()
            )
            val stellarBlueColor = CoreSkinPackageValidator.parseHexColorInt(
                vortexObj.optString("stellarBlue"),
                0xFF0B74FF.toInt()
            )
            val stellarCoreColor = CoreSkinPackageValidator.parseHexColorInt(
                vortexObj.optString("stellarCore"),
                0xFFB8E8FF.toInt()
            )

            val particleSpec = if (particlesObj != null) {
                CoreParticleSpec(
                    enabled = particlesObj.optBoolean("enabled", true),
                    count = particlesObj.optInt("count", 22).coerceIn(0, 24),
                    primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("primaryColor"),
                        magentaColor
                    ),
                    secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("secondaryColor"),
                        cyanSparkColor
                    ),
                    speedScale = particlesObj.optDouble("speedScale", 1.0).toFloat().coerceIn(0.2f, 2.5f),
                    minRadiusDp = particlesObj.optDouble("minRadiusDp", 0.9).toFloat().coerceIn(0.5f, 4.0f),
                    maxRadiusDp = particlesObj.optDouble("maxRadiusDp", 2.2).toFloat().coerceIn(0.8f, 5.0f),
                    orbitDriftScale = particlesObj.optDouble("orbitDriftScale", 1.0).toFloat().coerceIn(0.1f, 2.5f),
                    alphaScale = particlesObj.optDouble("alphaScale", 0.85).toFloat().coerceIn(0.1f, 1.0f)
                )
            } else {
                CoreParticleSpec(
                    enabled = true,
                    count = 22,
                    primaryColor = magentaColor,
                    secondaryColor = cyanSparkColor,
                    alphaScale = 0.85f
                )
            }

            val telemetryStyle = if (telemetryObj != null) {
                CoreTelemetryStyle(
                    batteryChargingColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryChargingColor"),
                        cyanSparkColor
                    ),
                    batteryLowColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryLowColor"),
                        magentaColor
                    ),
                    pillBgColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillBgColor"),
                        0xEB0A0716.toInt()
                    ),
                    pillStrokeColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillStrokeColor"),
                        violetColor
                    ),
                    pillDotColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillDotColor"),
                        cyanSparkColor
                    ),
                    pillTextColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillTextColor"),
                        0xFFF5F3FF.toInt()
                    )
                )
            } else {
                CoreTelemetryStyle(
                    batteryChargingColor = cyanSparkColor,
                    batteryLowColor = magentaColor,
                    pillBgColor = 0xEB0A0716.toInt(),
                    pillStrokeColor = violetColor,
                    pillDotColor = cyanSparkColor,
                    pillTextColor = 0xFFF5F3FF.toInt()
                )
            }

            Result.success(
                CoreSkinSpec(
                    skinId = manifest.skinId,
                    displayName = localizedTitle,
                    bodyMode = CoreBodyMode.SKIN_PACKAGE,
                    geometryType = manifest.compatibility.geometryType,
                    rendererId = CoreRendererIds.VORTICE_NEBULOSA_ENTITY,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    auraColor = auraColor,
                    glowIntensity = lighting.optDouble("glowIntensity", 1.16).toFloat().coerceIn(0.2f, 1.6f),
                    auraRadiusRatio = lighting.optDouble("auraRadiusRatio", 1.34).toFloat().coerceIn(1.02f, 1.52f),
                    breathPeriodMs = lighting.optDouble("breathPeriodMs", 3600.0).toFloat().coerceIn(1500f, 9000f),
                    breathScaleAmp = lighting.optDouble("breathScaleAmp", 0.026).toFloat().coerceIn(0f, 0.08f),
                    orbs = emptyList(),
                    particles = particleSpec,
                    telemetry = telemetryStyle,
                    allowsHudHarmonize = visual.optBoolean("allowsHudHarmonize", true),
                    dimensionSpec = parseDimensionSpec(visual, manifest.compatibility.geometryType),
                    bodyConfig = VorticeNebulosaBodyConfig(
                        geometryType = manifest.compatibility.geometryType,
                        usesOrbitalSystem = false,
                        voidColor = voidColor,
                        violetColor = violetColor,
                        magentaColor = magentaColor,
                        cyanSparkColor = cyanSparkColor,
                        stellarBlueColor = stellarBlueColor,
                        stellarCoreColor = stellarCoreColor,
                        rotationPeriodMs = vortexObj.optDouble("rotationPeriodMs", 5800.0)
                            .toFloat().coerceIn(2000f, 14000f),
                        corePulsePeriodMs = vortexObj.optDouble("corePulsePeriodMs", 2900.0)
                            .toFloat().coerceIn(1200f, 8000f)
                    )
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun loadDragaoPlasmaV1Spec(
        manifest: CoreSkinPackageManifest,
        localizedTitle: String
    ): Result<CoreSkinSpec> {
        return try {
            val visual = JSONObject(manifest.rawVisualJson)
            val colors = visual.optJSONObject("colors") ?: JSONObject()
            val dragonObj = visual.optJSONObject("dragon") ?: JSONObject()
            val lighting = visual.optJSONObject("lighting") ?: JSONObject()
            val particlesObj = visual.optJSONObject("particles")
            val telemetryObj = visual.optJSONObject("telemetry")

            val primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("primary"),
                0xFF00F5D4.toInt()
            )
            val secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("secondary"),
                0xFF9D4EDD.toInt()
            )
            val auraColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("aura"),
                secondaryColor
            )
            val scaleDark = CoreSkinPackageValidator.parseHexColorInt(
                dragonObj.optString("scaleDark"),
                0xFF11131B.toInt()
            )
            val scaleMid = CoreSkinPackageValidator.parseHexColorInt(
                dragonObj.optString("scaleMid"),
                0xFF2A2E3F.toInt()
            )
            val scaleHighlight = CoreSkinPackageValidator.parseHexColorInt(
                dragonObj.optString("scaleHighlight"),
                0xFF565E78.toInt()
            )
            val plasmaCyan = CoreSkinPackageValidator.parseHexColorInt(
                dragonObj.optString("plasmaCyan"),
                primaryColor
            )
            val plasmaViolet = CoreSkinPackageValidator.parseHexColorInt(
                dragonObj.optString("plasmaViolet"),
                secondaryColor
            )
            val eyeCyan = CoreSkinPackageValidator.parseHexColorInt(
                dragonObj.optString("eyeCyan"),
                plasmaCyan
            )

            val particleSpec = if (particlesObj != null) {
                CoreParticleSpec(
                    enabled = particlesObj.optBoolean("enabled", true),
                    count = particlesObj.optInt("count", 18).coerceIn(0, 24),
                    primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("primaryColor"),
                        plasmaCyan
                    ),
                    secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("secondaryColor"),
                        plasmaViolet
                    ),
                    speedScale = particlesObj.optDouble("speedScale", 0.90).toFloat().coerceIn(0.2f, 2.5f),
                    minRadiusDp = particlesObj.optDouble("minRadiusDp", 0.8).toFloat().coerceIn(0.5f, 4.0f),
                    maxRadiusDp = particlesObj.optDouble("maxRadiusDp", 1.9).toFloat().coerceIn(0.8f, 5.0f),
                    orbitDriftScale = particlesObj.optDouble("orbitDriftScale", 0.80).toFloat().coerceIn(0.1f, 2.5f),
                    alphaScale = particlesObj.optDouble("alphaScale", 0.78).toFloat().coerceIn(0.1f, 1.0f)
                )
            } else {
                CoreParticleSpec(
                    enabled = true,
                    count = 18,
                    primaryColor = plasmaCyan,
                    secondaryColor = plasmaViolet,
                    alphaScale = 0.78f
                )
            }

            val telemetryStyle = if (telemetryObj != null) {
                CoreTelemetryStyle(
                    batteryChargingColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryChargingColor"),
                        plasmaCyan
                    ),
                    batteryLowColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryLowColor"),
                        plasmaViolet
                    ),
                    pillBgColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillBgColor"),
                        0xEB0D0B18.toInt()
                    ),
                    pillStrokeColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillStrokeColor"),
                        plasmaCyan
                    ),
                    pillDotColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillDotColor"),
                        plasmaViolet
                    ),
                    pillTextColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillTextColor"),
                        0xFFECFEFF.toInt()
                    )
                )
            } else {
                CoreTelemetryStyle(
                    batteryChargingColor = plasmaCyan,
                    batteryLowColor = plasmaViolet,
                    pillBgColor = 0xEB0D0B18.toInt(),
                    pillStrokeColor = plasmaCyan,
                    pillDotColor = plasmaViolet,
                    pillTextColor = 0xFFECFEFF.toInt()
                )
            }

            Result.success(
                CoreSkinSpec(
                    skinId = manifest.skinId,
                    displayName = localizedTitle,
                    bodyMode = CoreBodyMode.SKIN_PACKAGE,
                    geometryType = manifest.compatibility.geometryType,
                    rendererId = CoreRendererIds.DRAGAO_PLASMA_ENTITY,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    auraColor = auraColor,
                    glowIntensity = lighting.optDouble("glowIntensity", 1.15).toFloat().coerceIn(0.2f, 1.6f),
                    auraRadiusRatio = lighting.optDouble("auraRadiusRatio", 1.32).toFloat().coerceIn(1.02f, 1.52f),
                    breathPeriodMs = lighting.optDouble("breathPeriodMs", 3600.0).toFloat().coerceIn(1500f, 9000f),
                    breathScaleAmp = lighting.optDouble("breathScaleAmp", 0.028).toFloat().coerceIn(0f, 0.08f),
                    orbs = emptyList(),
                    particles = particleSpec,
                    telemetry = telemetryStyle,
                    allowsHudHarmonize = visual.optBoolean("allowsHudHarmonize", true),
                    dimensionSpec = parseDimensionSpec(visual, manifest.compatibility.geometryType),
                    bodyConfig = DragaoPlasmaBodyConfig(
                        geometryType = manifest.compatibility.geometryType,
                        usesOrbitalSystem = false,
                        scaleDarkColor = scaleDark,
                        scaleMidColor = scaleMid,
                        scaleHighlightColor = scaleHighlight,
                        plasmaCyanColor = plasmaCyan,
                        plasmaVioletColor = plasmaViolet,
                        eyeCyanColor = eyeCyan,
                        wingBeatPeriodMs = dragonObj.optDouble("wingBeatPeriodMs", 2600.0)
                            .toFloat().coerceIn(1200f, 7000f),
                        levitationPeriodMs = dragonObj.optDouble("levitationPeriodMs", 3400.0)
                            .toFloat().coerceIn(1400f, 8000f),
                        blinkIntervalMs = dragonObj.optDouble("blinkIntervalMs", 4200.0)
                            .toFloat().coerceIn(1800f, 9000f)
                    )
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun loadLumenSolarV1Spec(
        manifest: CoreSkinPackageManifest,
        localizedTitle: String
    ): Result<CoreSkinSpec> {
        return try {
            val visual = JSONObject(manifest.rawVisualJson)
            val colors = visual.optJSONObject("colors") ?: JSONObject()
            val entityObj = visual.optJSONObject("entity") ?: JSONObject()
            val lighting = visual.optJSONObject("lighting") ?: JSONObject()
            val particlesObj = visual.optJSONObject("particles")
            val telemetryObj = visual.optJSONObject("telemetry")

            val primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("primary"),
                0xFFFFD166.toInt()
            )
            val secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("secondary"),
                0xFFFF9F1C.toInt()
            )
            val auraColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("aura"),
                primaryColor
            )
            val coreGlowColor = CoreSkinPackageValidator.parseHexColorInt(
                entityObj.optString("coreGlow"),
                CoreSkinPackageValidator.parseHexColorInt(colors.optString("coreTint"), 0xFFFFF7D6.toInt())
            )
            val bodyLightColor = CoreSkinPackageValidator.parseHexColorInt(
                entityObj.optString("bodyLight"),
                primaryColor
            )
            val bodyAmberColor = CoreSkinPackageValidator.parseHexColorInt(
                entityObj.optString("bodyAmber"),
                secondaryColor
            )
            val cheekGlowColor = CoreSkinPackageValidator.parseHexColorInt(
                entityObj.optString("cheekGlow"),
                0xFFFF8C69.toInt()
            )
            val eyeIrisColor = CoreSkinPackageValidator.parseHexColorInt(
                entityObj.optString("eyeIris"),
                0xFF9A4608.toInt()
            )
            val eyePupilColor = CoreSkinPackageValidator.parseHexColorInt(
                entityObj.optString("eyePupil"),
                0xFF281004.toInt()
            )

            val particleSpec = if (particlesObj != null) {
                CoreParticleSpec(
                    enabled = particlesObj.optBoolean("enabled", true),
                    count = particlesObj.optInt("count", 20).coerceIn(0, 24),
                    primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("primaryColor"),
                        primaryColor
                    ),
                    secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("secondaryColor"),
                        secondaryColor
                    ),
                    speedScale = particlesObj.optDouble("speedScale", 0.95).toFloat().coerceIn(0.2f, 2.5f),
                    minRadiusDp = particlesObj.optDouble("minRadiusDp", 0.9).toFloat().coerceIn(0.5f, 4.0f),
                    maxRadiusDp = particlesObj.optDouble("maxRadiusDp", 2.3).toFloat().coerceIn(0.8f, 5.0f),
                    orbitDriftScale = particlesObj.optDouble("orbitDriftScale", 0.85).toFloat().coerceIn(0.1f, 2.5f),
                    alphaScale = particlesObj.optDouble("alphaScale", 0.82).toFloat().coerceIn(0.1f, 1.0f)
                )
            } else {
                CoreParticleSpec(
                    enabled = true,
                    count = 20,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    alphaScale = 0.82f
                )
            }

            val telemetryStyle = if (telemetryObj != null) {
                CoreTelemetryStyle(
                    batteryChargingColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryChargingColor"),
                        primaryColor
                    ),
                    batteryLowColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryLowColor"),
                        0xFFFF6B6B.toInt()
                    ),
                    pillBgColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillBgColor"),
                        0xEB161006.toInt()
                    ),
                    pillStrokeColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillStrokeColor"),
                        primaryColor
                    ),
                    pillDotColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillDotColor"),
                        secondaryColor
                    ),
                    pillTextColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillTextColor"),
                        0xFFFFFBEB.toInt()
                    )
                )
            } else {
                CoreTelemetryStyle(
                    batteryChargingColor = primaryColor,
                    batteryLowColor = 0xFFFF6B6B.toInt(),
                    pillBgColor = 0xEB161006.toInt(),
                    pillStrokeColor = primaryColor,
                    pillDotColor = secondaryColor,
                    pillTextColor = 0xFFFFFBEB.toInt()
                )
            }

            Result.success(
                CoreSkinSpec(
                    skinId = manifest.skinId,
                    displayName = localizedTitle,
                    bodyMode = CoreBodyMode.SKIN_PACKAGE,
                    geometryType = manifest.compatibility.geometryType,
                    rendererId = CoreRendererIds.LUMEN_SOLAR_ENTITY,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    auraColor = auraColor,
                    glowIntensity = lighting.optDouble("glowIntensity", 1.14).toFloat().coerceIn(0.2f, 1.6f),
                    auraRadiusRatio = lighting.optDouble("auraRadiusRatio", 1.34).toFloat().coerceIn(1.02f, 1.52f),
                    breathPeriodMs = lighting.optDouble("breathPeriodMs", 3400.0).toFloat().coerceIn(1500f, 9000f),
                    breathScaleAmp = lighting.optDouble("breathScaleAmp", 0.036).toFloat().coerceIn(0f, 0.08f),
                    orbs = emptyList(),
                    particles = particleSpec,
                    telemetry = telemetryStyle,
                    allowsHudHarmonize = visual.optBoolean("allowsHudHarmonize", true),
                    dimensionSpec = parseDimensionSpec(visual, manifest.compatibility.geometryType),
                    bodyConfig = LumenSolarBodyConfig(
                        geometryType = manifest.compatibility.geometryType,
                        usesOrbitalSystem = false,
                        bodyLightColor = bodyLightColor,
                        bodyAmberColor = bodyAmberColor,
                        coreGlowColor = coreGlowColor,
                        cheekGlowColor = cheekGlowColor,
                        eyeIrisColor = eyeIrisColor,
                        eyePupilColor = eyePupilColor,
                        levitationAmplitudeRatio = entityObj.optDouble("levitationAmplitudeRatio", 0.055)
                            .toFloat().coerceIn(0.01f, 0.12f),
                        levitationPeriodMs = entityObj.optDouble("levitationPeriodMs", 3200.0)
                            .toFloat().coerceIn(1400f, 8000f),
                        blinkIntervalMs = entityObj.optDouble("blinkIntervalMs", 3900.0)
                            .toFloat().coerceIn(1800f, 9000f)
                    )
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun loadSphereV1Spec(
        packageDir: File,
        manifest: CoreSkinPackageManifest,
        localizedTitle: String,
        decodeBitmaps: Boolean
    ): Result<CoreSkinSpec> {
        return try {
            val visual = JSONObject(manifest.rawVisualJson)
            val material = visual.optJSONObject("material") ?: JSONObject()
            val colors = visual.optJSONObject("colors") ?: JSONObject()
            val lighting = visual.optJSONObject("lighting") ?: JSONObject()
            val particlesObj = visual.optJSONObject("particles")
            val telemetryObj = visual.optJSONObject("telemetry")
            val orbsArr = visual.optJSONArray("orbs")

            val primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("primary"),
                0xFF22D3EE.toInt()
            )
            val secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("secondary"),
                0xFFF59E0B.toInt()
            )
            val coreTintColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("coreTint"),
                0xFFFFFFFF.toInt()
            )
            val auraColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("aura"),
                primaryColor
            )
            val specularColor = CoreSkinPackageValidator.parseHexColorInt(
                colors.optString("specular"),
                0xFFE2E8F0.toInt()
            )

            val metalBaseDark = CoreSkinPackageValidator.parseHexColorInt(
                material.optString("metalBaseDark"),
                0xFF111622.toInt()
            )
            val metalBaseLight = CoreSkinPackageValidator.parseHexColorInt(
                material.optString("metalBaseLight"),
                0xFF334155.toInt()
            )
            val rimHighlight = CoreSkinPackageValidator.parseHexColorInt(
                material.optString("rimHighlight"),
                0xFF94A3B8.toInt()
            )

            val bodyTexRel = material.optString("bodyTexture").trim().takeIf { it.isNotEmpty() && it != "null" }
            val emissiveRel = material.optString("emissiveMap").trim().takeIf { it.isNotEmpty() && it != "null" }
            val specMaskRel = material.optString("specularMask").trim().takeIf { it.isNotEmpty() && it != "null" }

            val bodyTexBmp = if (decodeBitmaps && bodyTexRel != null) {
                decodeAssetBitmap(packageDir, bodyTexRel)
            } else {
                null
            }
            val emissiveBmp = if (decodeBitmaps && emissiveRel != null) {
                decodeAssetBitmap(packageDir, emissiveRel)
            } else {
                null
            }
            val specMaskBmp = if (decodeBitmaps && specMaskRel != null) {
                decodeAssetBitmap(packageDir, specMaskRel)
            } else {
                null
            }

            val defaults = CoreSkinDefaults.classicOrbSpecs()
            val orbSpecs = ArrayList<CoreOrbVisualSpec>(3)
            for (i in 0 until 3) {
                val base = defaults[i]
                val item = orbsArr?.optJSONObject(i)
                if (item == null) {
                    orbSpecs.add(base)
                } else {
                    val mid = CoreSkinPackageValidator.parseHexColorInt(item.optString("midColor"), base.midColor)
                    val trailColor = CoreSkinPackageValidator.parseHexColorInt(item.optString("trailColor"), mid)
                    val trailCoreColor = CoreSkinPackageValidator.parseHexColorInt(
                        item.optString("trailCoreColor"),
                        CoreSkinColorHarmonizer.blend(mid, 0xFFFFFFFF.toInt(), 0.50f)
                    )
                    orbSpecs.add(
                        CoreOrbVisualSpec(
                            periodMs = item.optDouble("periodMs", base.periodMs.toDouble()).toFloat()
                                .coerceIn(800f, 45000f),
                            basePhase = item.optDouble("basePhase", base.basePhase.toDouble()).toFloat(),
                            semiMajorRatio = item.optDouble("semiMajorRatio", base.semiMajorRatio.toDouble())
                                .toFloat().coerceIn(0.18f, 0.36f),
                            eccentricity = item.optDouble("eccentricity", base.eccentricity.toDouble())
                                .toFloat().coerceIn(0f, 0.45f),
                            argPeriapsisRad = item.optDouble("argPeriapsisRad", base.argPeriapsisRad.toDouble()).toFloat(),
                            inclinationDeg = item.optDouble("inclinationDeg", base.inclinationDeg.toDouble()).toFloat(),
                            yawDeg = item.optDouble("yawDeg", base.yawDeg.toDouble()).toFloat(),
                            rollDeg = item.optDouble("rollDeg", base.rollDeg.toDouble()).toFloat(),
                            coreColor = CoreSkinPackageValidator.parseHexColorInt(item.optString("coreColor"), base.coreColor),
                            midColor = mid,
                            edgeColor = CoreSkinPackageValidator.parseHexColorInt(item.optString("edgeColor"), base.edgeColor),
                            haloColor = CoreSkinPackageValidator.parseHexColorInt(item.optString("haloColor"), base.haloColor),
                            trailR = (trailColor ushr 16) and 0xFF,
                            trailG = (trailColor ushr 8) and 0xFF,
                            trailB = trailColor and 0xFF,
                            trailCoreR = (trailCoreColor ushr 16) and 0xFF,
                            trailCoreG = (trailCoreColor ushr 8) and 0xFF,
                            trailCoreB = trailCoreColor and 0xFF,
                            trailThicknessScale = item.optDouble("trailThicknessScale", 1.0)
                                .toFloat().coerceIn(0.35f, 1.50f),
                            trailAlphaScale = item.optDouble("trailAlphaScale", 1.0)
                                .toFloat().coerceIn(0.35f, 1.45f),
                            plasmaStyle = item.optBoolean("plasmaStyle", false)
                        )
                    )
                }
            }

            val particleSpec = if (particlesObj != null) {
                CoreParticleSpec(
                    enabled = particlesObj.optBoolean("enabled", false),
                    count = particlesObj.optInt("count", 0).coerceIn(0, 24),
                    primaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("primaryColor"),
                        primaryColor
                    ),
                    secondaryColor = CoreSkinPackageValidator.parseHexColorInt(
                        particlesObj.optString("secondaryColor"),
                        secondaryColor
                    ),
                    speedScale = particlesObj.optDouble("speedScale", 1.0).toFloat().coerceIn(0.2f, 2.5f),
                    minRadiusDp = particlesObj.optDouble("minRadiusDp", 1.0).toFloat().coerceIn(0.5f, 4.0f),
                    maxRadiusDp = particlesObj.optDouble("maxRadiusDp", 2.0).toFloat().coerceIn(0.8f, 5.0f),
                    orbitDriftScale = particlesObj.optDouble("orbitDriftScale", 1.0).toFloat().coerceIn(0.1f, 2.5f),
                    alphaScale = particlesObj.optDouble("alphaScale", 0.72).toFloat().coerceIn(0.1f, 1.0f)
                )
            } else {
                CoreParticleSpec(enabled = false)
            }

            val telemetryStyle = if (telemetryObj != null) {
                CoreTelemetryStyle(
                    batteryChargingColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryChargingColor"),
                        primaryColor
                    ),
                    batteryLowColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("batteryLowColor"),
                        secondaryColor
                    ),
                    pillBgColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillBgColor"),
                        0xE8090F1B.toInt()
                    ),
                    pillStrokeColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillStrokeColor"),
                        primaryColor
                    ),
                    pillDotColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillDotColor"),
                        secondaryColor
                    ),
                    pillTextColor = CoreSkinPackageValidator.parseHexColorInt(
                        telemetryObj.optString("pillTextColor"),
                        0xFFFFFFFF.toInt()
                    )
                )
            } else {
                CoreTelemetryStyle(
                    batteryChargingColor = primaryColor,
                    batteryLowColor = secondaryColor,
                    pillStrokeColor = primaryColor,
                    pillDotColor = secondaryColor
                )
            }

            Result.success(
                CoreSkinSpec(
                    skinId = manifest.skinId,
                    displayName = localizedTitle,
                    bodyMode = CoreBodyMode.SKIN_PACKAGE,
                    geometryType = manifest.compatibility.geometryType,
                    rendererId = CoreRendererIds.SPHERE_PACKAGE,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    auraColor = auraColor,
                    glowIntensity = lighting.optDouble("glowIntensity", 1.0).toFloat().coerceIn(0.2f, 1.6f),
                    auraRadiusRatio = lighting.optDouble("auraRadiusRatio", 1.24).toFloat().coerceIn(1.02f, 1.48f),
                    breathPeriodMs = lighting.optDouble("breathPeriodMs", 4000.0).toFloat().coerceIn(1500f, 9000f),
                    breathScaleAmp = lighting.optDouble("breathScaleAmp", 0.040).toFloat().coerceIn(0f, 0.08f),
                    orbs = orbSpecs,
                    particles = particleSpec,
                    telemetry = telemetryStyle,
                    allowsHudHarmonize = visual.optBoolean("allowsHudHarmonize", true),
                    dimensionSpec = parseDimensionSpec(visual, manifest.compatibility.geometryType),
                    bodyConfig = SphereBodyConfig(
                        geometryType = manifest.compatibility.geometryType,
                        usesOrbitalSystem = true,
                        materialFinish = CoreMaterialFinish.fromId(material.optString("finish")),
                        coreTintColor = coreTintColor,
                        specularColor = specularColor,
                        metalBaseDarkColor = metalBaseDark,
                        metalBaseLightColor = metalBaseLight,
                        rimHighlightColor = rimHighlight,
                        rimWidthRatio = material.optDouble("rimWidthRatio", 0.048).toFloat().coerceIn(0.015f, 0.10f),
                        bodyTextureAlpha = material.optDouble("bodyTextureAlpha", 0.50).toFloat().coerceIn(0f, 1f),
                        specularSweepSpeed = lighting.optDouble("specularSweepSpeed", 0.45).toFloat().coerceIn(0f, 2.0f),
                        specularIntensity = lighting.optDouble("specularIntensity", 0.65).toFloat().coerceIn(0f, 1.0f),
                        innerEnergyIntensity = lighting.optDouble("innerEnergyIntensity", 0.80).toFloat().coerceIn(0f, 1.2f),
                        innerRingCount = lighting.optInt("innerRingCount", 2).coerceIn(0, 3),
                        innerRingRotationSpeed = lighting.optDouble("innerRingRotationSpeed", 0.45).toFloat().coerceIn(0f, 2.0f),
                        bodyTextureBitmap = bodyTexBmp,
                        emissiveBitmap = emissiveBmp,
                        specularMaskBitmap = specMaskBmp
                    )
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun decodeBoundedBitmap(file: File, maxEdgePx: Int = MAX_RUNTIME_TEXTURE_EDGE_PX): Bitmap? {
        if (!file.exists() || !file.isFile) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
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
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            if (max(decoded.width, decoded.height) > maxEdgePx) {
                val scale = maxEdgePx.toFloat() / max(decoded.width, decoded.height).toFloat()
                val targetW = max(1, (decoded.width * scale).toInt())
                val targetH = max(1, (decoded.height * scale).toInt())
                val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
                if (scaled !== decoded) decoded.recycle()
                scaled
            } else {
                decoded
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeAssetBitmap(packageDir: File, relPath: String): Bitmap? {
        val target = File(packageDir, relPath)
        val rootCanonical = packageDir.canonicalPath
        val targetCanonical = target.canonicalPath
        if (!targetCanonical.startsWith("$rootCanonical${File.separator}")) return null
        return decodeBoundedBitmap(target, MAX_RUNTIME_TEXTURE_EDGE_PX)
    }
}
